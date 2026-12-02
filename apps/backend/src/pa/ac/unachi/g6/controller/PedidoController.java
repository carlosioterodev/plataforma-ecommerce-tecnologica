package pa.ac.unachi.g6.controller;

import pa.ac.unachi.g6.exception.ApiException;
import pa.ac.unachi.g6.exception.DatosInvalidosException;
import pa.ac.unachi.g6.exception.NoAutorizadoException;
import pa.ac.unachi.g6.exception.NoEncontradoException;
import pa.ac.unachi.g6.http.AdminSesion;
import pa.ac.unachi.g6.http.ManejadorBase;
import pa.ac.unachi.g6.http.Peticion;
import pa.ac.unachi.g6.http.Respuesta;
import pa.ac.unachi.g6.http.SesionCliente;
import pa.ac.unachi.g6.http.Validador;
import pa.ac.unachi.g6.integracion.PagaYaCliente;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.model.Factura;
import pa.ac.unachi.g6.model.ItemPedido;
import pa.ac.unachi.g6.model.Pedido;
import pa.ac.unachi.g6.repository.InventarioRepository;
import pa.ac.unachi.g6.service.ClienteService;
import pa.ac.unachi.g6.service.PedidoService;
import pa.ac.unachi.g6.util.IdempotenciaPedidos;
import pa.ac.unachi.g6.util.Json;

import java.util.ArrayList;
import java.util.Collection;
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
 *                                cabecera opcional Idempotency-Key: un doble clic
 *                                devuelve el pedido ya creado, sin otro cobro
 *                                -> 201 {id, estado:"PENDIENTE"} · errores 400/422/503
 *   GET  /api/pedidos/{id}       -> 200 {id, estado, monto}
 *                                estado ∈ PENDIENTE | PAGADO | RECHAZADO | ANULADO | VENCIDO | REEMBOLSADO
 *   GET  /api/pedidos/{id}/factura
 *                                -> 200 factura digital {numero, comercio, cliente,
 *                                items, subtotal, impuestos, granTotal, pago}
 *                                SOLO admin (g6_admin) o cliente dueño (g6_cliente_sesion)
 *   GET  /api/clientes/mis-pedidos
 *                                cookie g6_cliente_sesion -> 200 {telefono, pedidos:[...]}
 *                                solo los pedidos del teléfono de la sesión, con
 *                                items, total, cobroPagaYa y metadata de factura
 *
 * Rutas adicionales de apoyo:
 *   GET  /api/salud              estado del backend, URL configurada de PagaYa y conexión
 *   GET  /api/pedidos            últimos 100 pedidos (SOLO admin del CRM)
 *   POST /api/pedidos/{id}/cancelar
 *                                admin: anula pendientes o reembolsa pagados;
 *                                cliente autenticado ({telefono, pin}): solo
 *                                anula SUS pedidos PENDIENTE (nunca reembolsa)
 */
public class PedidoController extends ManejadorBase {

    private final PedidoService servicio;
    private final InventarioRepository inventario;
    private final PagaYaCliente pagaYa;
    private final AdminSesion sesiones;
    private final ClienteService clientes;
    private final SesionCliente sesionesCliente;
    private final IdempotenciaPedidos idempotencia = new IdempotenciaPedidos();

    public PedidoController(PedidoService servicio, InventarioRepository inventario,
                            PagaYaCliente pagaYa, AdminSesion sesiones, ClienteService clientes,
                            SesionCliente sesionesCliente, Collection<String> origenesPermitidos) {
        super(origenesPermitidos);
        this.servicio = servicio;
        this.inventario = inventario;
        this.pagaYa = pagaYa;
        this.sesiones = sesiones;
        this.clientes = clientes;
        this.sesionesCliente = sesionesCliente;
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
                        "pagaYa", pagaYa.disponible() ? "OK" : "SIN CONEXIÓN",
                        "pagayaUrl", pagaYa.urlBase(),
                        "apiKeyConfigurada", pagaYa.tieneApiKey()));

            case "productos":
                if (!m.equals("GET")) return metodoNoPermitido(p);
                if (s.size() == 2) {
                    String marca = p.parametro("marca");
                    return Respuesta.ok(inventario.listarProductos(marca));
                }
                if (s.size() == 3 && "marcas".equals(s.get(2))) {
                    return Respuesta.ok(inventario.listarMarcas());
                }
                return metodoNoPermitido(p);

            case "pedidos":
                return pedidos(p, s, m);

            case "clientes":
                if (s.size() == 3 && "mis-pedidos".equals(s.get(2))) {
                    return m.equals("GET") ? misPedidos(p) : metodoNoPermitido(p);
                }
                return rutaNoEncontrada(p);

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
        if (s.size() == 4 && "factura".equals(s.get(3))) {
            if (!m.equals("GET")) return metodoNoPermitido(p);
            return factura(p, idDeRuta(s.get(2)));
        }
        if (s.size() == 4 && s.get(3).equals("cancelar") && m.equals("POST")) {
            long id = idDeRuta(s.get(2));
            if (sesiones.esAdmin(p)) return Respuesta.ok(servicio.cancelar(id).aMapa());
            return cancelarComoCliente(p, id);
        }
        return s.size() <= 4 ? metodoNoPermitido(p) : rutaNoEncontrada(p);
    }

    /**
     * GET /api/pedidos/{id}/factura. Admin ve cualquier pedido; el cliente solo
     * el suyo. Se autentica ANTES de buscar el pedido para no revelar si existe.
     */
    private Respuesta factura(Peticion p, long id) {
        boolean admin = sesiones.esAdmin(p);
        String telefonoSesion = sesionesCliente.telefonoDe(sesionesCliente.tokenDe(p));
        if (!admin && telefonoSesion == null) {
            throw new ApiException(401, "Sesión requerida para consultar la factura", null);
        }

        Pedido pedido = servicio.factura(id);
        if (!admin && !telefonoSesion.equals(pedido.getTelefono())) {
            throw new ApiException(403, "La factura pertenece a otro cliente", null);
        }

        String email = null;
        try {
            email = clientes.obtener(pedido.getTelefono()).getEmail();
        } catch (NoEncontradoException ignorado) {
            // Pedido antiguo sin cliente activo: la factura sigue siendo válida.
        }
        return Respuesta.ok(Factura.de(pedido, email));
    }

    /**
     * GET /api/clientes/mis-pedidos. El teléfono sale SOLO de la cookie opaca;
     * un parámetro ?telefono=... o un cuerpo nunca puede ampliar el historial.
     */
    private Respuesta misPedidos(Peticion p) {
        String telefono = sesionesCliente.telefonoDe(sesionesCliente.tokenDe(p));
        if (telefono == null) {
            throw new ApiException(401, "Sesión de cliente requerida para ver tus pedidos", null);
        }
        List<Map<String, Object>> lista = new ArrayList<Map<String, Object>>();
        for (Pedido pedido : servicio.historial(telefono)) {
            if (!telefono.equals(pedido.getTelefono())) continue; // defensa en profundidad
            lista.add(pedido.aMapaHistorial());
        }
        return Respuesta.ok(Json.mapa("telefono", telefono, "pedidos", lista));
    }

    /** Solo el panel /admin/ puede listar todos los pedidos; el polling por id es público. */
    private void exigirAdmin(Peticion p) {
        if (!sesiones.esAdmin(p)) {
            throw new ApiException(401, "Sesión de administrador requerida", null);
        }
    }

    /**
     * Sin cookie de admin, el cliente demuestra quién es con su teléfono y PIN.
     * El PIN viaja al servidor, se comprueba contra el hash PBKDF2 y no se guarda.
     * El servicio vuelve a comprobar la propiedad sobre la fila bloqueada.
     */
    private Respuesta cancelarComoCliente(Peticion p, long id) {
        // Tras el login en dos pasos, la cookie opaca ya identifica al cliente.
        String telefonoSesion = sesionesCliente.telefonoDe(sesionesCliente.tokenDe(p));
        if (telefonoSesion != null) {
            return Respuesta.ok(servicio.cancelarPendiente(id, telefonoSesion).aMapa());
        }
        // Compatibilidad con la tienda verificada: teléfono + PIN sin OTP.
        Map<String, Object> json = p.cuerpoJson();
        Object telefono = json.get("telefono");
        Object pin = json.get("pin");
        if (!(telefono instanceof String) || !(pin instanceof String)) {
            throw new DatosInvalidosException("Para cancelar tu pedido envía {telefono, pin}", null);
        }
        Cliente cliente;
        try {
            cliente = clientes.ingresar((String) telefono, (String) pin);
        } catch (NoAutorizadoException e) {
            throw new ApiException(401, "Credenciales G6 incorrectas", null);
        }
        return Respuesta.ok(servicio.cancelarPendiente(id, cliente.getTelefono()).aMapa());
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

        // Doble clic: la misma clave devuelve el pedido ya creado en vez de
        // reservar stock y crear un segundo cobro en PagaYa.
        String claveHttp = p.cabecera("Idempotency-Key");
        String clave = claveHttp == null || claveHttp.isEmpty() || claveHttp.length() > 200
                ? null : telefono + "|" + claveHttp;
        if (clave != null) {
            Pedido previo = idempotencia.reutilizar(clave);
            if (previo != null) return creado(p, previo);
            if (!idempotencia.iniciar(clave)) return creado(p, idempotencia.reutilizar(clave));
        }

        try {
            Pedido pedido = servicio.crear(telefono, nombre, descripcion, referencia, monto, detalle, items);
            if (clave != null) idempotencia.completar(clave, pedido);
            return creado(p, pedido);
        } catch (RuntimeException e) {
            if (clave != null) idempotencia.fallar(clave, e);
            throw e;
        }
    }

    private Respuesta creado(Peticion p, Pedido pedido) {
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
