package pa.ac.unachi.g6.controller;

import pa.ac.unachi.g6.exception.ApiException;
import pa.ac.unachi.g6.exception.DatosInvalidosException;
import pa.ac.unachi.g6.http.AdminSesion;
import pa.ac.unachi.g6.http.ManejadorBase;
import pa.ac.unachi.g6.http.Peticion;
import pa.ac.unachi.g6.http.Respuesta;
import pa.ac.unachi.g6.http.Validador;
import pa.ac.unachi.g6.integracion.PagaYaCliente;
import pa.ac.unachi.g6.model.ItemPedido;
import pa.ac.unachi.g6.model.Pedido;
import pa.ac.unachi.g6.repository.InventarioRepository;
import pa.ac.unachi.g6.service.PedidoService;
import pa.ac.unachi.g6.util.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * API PROPIA de G6 TechStore (la que consume la página web del grupo). La tienda
 * es SERVIDOR para su web y CLIENTE de PagaYa a la vez.
 *
 * Contrato asumido con el frontend (apps/storefront/lib/g6-api.ts):
 *   GET  /api/productos          catálogo con disponible y alerta de stock bajo
 *   POST /api/pedidos            cuerpo {telefono, nombre, descripcion, referencia,
 *                                monto, detalle, items:[{id,cantidad}]}
 *                                -> 201 {id, estado:"PENDIENTE"} · errores 400/422/503
 *   GET  /api/pedidos/{id}       -> 200 {id, estado, monto}
 *                                estado ∈ PENDIENTE | PAGADO | RECHAZADO | ANULADO | VENCIDO | REEMBOLSADO
 *
 * Rutas adicionales de apoyo:
 *   GET  /api/salud              estado del backend y de la conexión con PagaYa
 *   GET  /api/pedidos            últimos 100 pedidos (SOLO admin del CRM)
 *   POST /api/pedidos/{id}/cancelar   anular (pendiente) o reembolsar (pagado)
 */
public class PedidoController extends ManejadorBase {

    private final PedidoService servicio;
    private final InventarioRepository inventario;
    private final PagaYaCliente pagaYa;
    private final AdminSesion sesiones;

    public PedidoController(PedidoService servicio, InventarioRepository inventario,
                            PagaYaCliente pagaYa, AdminSesion sesiones) {
        this.servicio = servicio;
        this.inventario = inventario;
        this.pagaYa = pagaYa;
        this.sesiones = sesiones;
    }

    @Override
    protected Respuesta atender(Peticion p) {
        List<String> s = p.getSegmentos();
        String m = p.getMetodo();
        if (s.size() < 2) return rutaNoEncontrada(p);

        switch (s.get(1)) {
            case "salud":
                if (s.size() != 2 || !m.equals("GET")) return metodoNoPermitido(p);
                return Respuesta.ok(Json.mapa("estado", "OK", "servicio", "G6 TechStore",
                        "pagaYa", pagaYa.disponible() ? "OK" : "SIN CONEXIÓN"));

            case "productos":
                if (s.size() != 2 || !m.equals("GET")) return metodoNoPermitido(p);
                return Respuesta.ok(inventario.listarProductos());

            case "pedidos":
                return pedidos(p, s, m);

            default:
                return rutaNoEncontrada(p);
        }
    }

    private Respuesta pedidos(Peticion p, List<String> s, String m) {
        if (s.size() == 2 && m.equals("POST")) return crear(p);
        if (s.size() == 2 && m.equals("GET")) {
            exigirAdmin(p);
            List<Map<String, Object>> lista = new ArrayList<Map<String, Object>>();
            for (Pedido pe : servicio.listar()) lista.add(pe.aMapa());
            return Respuesta.ok(lista);
        }
        if (s.size() == 3 && m.equals("GET")) return Respuesta.ok(servicio.obtener(idDeRuta(s.get(2))).aMapa());
        if (s.size() == 4 && s.get(3).equals("cancelar") && m.equals("POST")) {
            return Respuesta.ok(servicio.cancelar(idDeRuta(s.get(2))).aMapa());
        }
        return s.size() <= 4 ? metodoNoPermitido(p) : rutaNoEncontrada(p);
    }

    /** Solo el panel /admin/ puede listar todos los pedidos; el polling por id es público. */
    private void exigirAdmin(Peticion p) {
        if (!sesiones.esAdmin(p)) {
            throw new ApiException(401, "Sesión de administrador requerida", null);
        }
    }

    /** POST /api/pedidos: valida el contrato y delega en el servicio. */
    private Respuesta crear(Peticion p) {
        Map<String, Object> json = p.cuerpoJson();
        Validador v = new Validador(json);
        String telefono = v.telefono("telefono");        // el frontend envía "telefono"
        String nombre = v.texto("nombre", 80);
        String descripcion = v.texto("descripcion", 120);
        String referencia = v.texto("referencia", 40);
        java.math.BigDecimal monto = v.monto("monto");
        String detalle = v.textoOpcional("detalle", 500);
        List<ItemPedido> items = items(json);            // regla propia: inventario
        v.terminar();                                    // 400 con la lista completa si hay errores de formato

        Validador.validarTopeMonto(monto);               // regla del contrato: tope B/. 500 (422)

        Pedido pedido = servicio.crear(telefono, nombre, descripcion, referencia, monto, detalle, items);
        return Respuesta.creado(pedido.aMapaCreacion(), p.urlBase() + "/api/pedidos/" + pedido.getId());
    }

    /** Convierte items:[{id,cantidad}] del carrito en objetos del dominio. */
    private static List<ItemPedido> items(Map<String, Object> json) {
        List<ItemPedido> lista = new ArrayList<ItemPedido>();
        Object raw = json.get("items");
        if (raw == null) return lista;                   // compatibilidad con pedidos sin líneas
        if (!(raw instanceof List)) {
            List<String> d = new ArrayList<String>();
            d.add("items: debe ser una lista de {id, cantidad}");
            throw new DatosInvalidosException("El carrito no tiene un formato válido", d);
        }
        List<String> errores = new ArrayList<String>();
        for (Object o : (List<?>) raw) {
            if (!(o instanceof Map)) {
                errores.add("items: cada producto debe ser un objeto {id, cantidad}");
                continue;
            }
            Map<?, ?> m = (Map<?, ?>) o;
            Object id = m.get("id");
            Object cantidad = m.get("cantidad");
            Long productoId = id instanceof Number ? ((Number) id).longValue() : null;
            Long unidades = cantidad instanceof Number ? ((Number) cantidad).longValue() : null;
            if (productoId == null || unidades == null) {
                errores.add("items: id y cantidad deben ser números");
            } else if (unidades < 1 || unidades > 99) {
                errores.add("items: la cantidad debe estar entre 1 y 99");
            } else {
                lista.add(new ItemPedido(productoId, unidades.intValue()));
            }
        }
        if (!errores.isEmpty()) {
            throw new DatosInvalidosException("Hay productos inválidos en el carrito", errores);
        }
        return lista;
    }
}
