package pa.ac.unachi.tienda.controller;

import pa.ac.unachi.tienda.exception.DatosInvalidosException;
import pa.ac.unachi.tienda.http.ManejadorBase;
import pa.ac.unachi.tienda.http.Peticion;
import pa.ac.unachi.tienda.http.Respuesta;
import pa.ac.unachi.tienda.http.Validador;
import pa.ac.unachi.tienda.integracion.PagaYaCliente;
import pa.ac.unachi.tienda.model.Pedido;
import pa.ac.unachi.tienda.model.Producto;
import pa.ac.unachi.tienda.service.PedidoService;
import pa.ac.unachi.tienda.util.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * API PROPIA de la Tienda (la que consume su cliente web). La Tienda es SERVIDOR para su página
 * y CLIENTE de PagaYa a la vez.
 *
 *   GET  /api/salud                    estado de la Tienda y de su conexión con PagaYa
 *   GET  /api/productos                catálogo con stock
 *   POST /api/pedidos                  crear pedido y su cobro  {telefonoCliente, items:[{productoId, cantidad}]}
 *   GET  /api/pedidos                  listar pedidos
 *   GET  /api/pedidos/{id}             consultar pedido (verifica el pago en PagaYa)
 *   POST /api/pedidos/{id}/cancelar    anular o reembolsar
 */
public class TiendaController extends ManejadorBase {

    private final PedidoService servicio;
    private final PagaYaCliente pagaYa;

    public TiendaController(PedidoService servicio, PagaYaCliente pagaYa) {
        this.servicio = servicio;
        this.pagaYa = pagaYa;
    }

    @Override
    protected Respuesta atender(Peticion p) {
        List<String> s = p.getSegmentos();
        String m = p.getMetodo();
        if (s.size() < 2) return rutaNoEncontrada(p);

        switch (s.get(1)) {
            case "salud":
                return Respuesta.ok(Json.mapa("estado", "OK", "servicio", "Tienda Modelo",
                        "pagaYa", pagaYa.disponible() ? "OK" : "SIN CONEXIÓN"));
            case "productos":
                if (s.size() != 2 || !m.equals("GET")) return metodoNoPermitido(p);
                List<Map<String, Object>> productos = new ArrayList<Map<String, Object>>();
                for (Producto pr : servicio.productos()) productos.add(pr.aMapa());
                return Respuesta.ok(productos);
            case "pedidos":
                return pedidos(p, s, m);
            default:
                return rutaNoEncontrada(p);
        }
    }

    private Respuesta pedidos(Peticion p, List<String> s, String m) {
        if (s.size() == 2 && m.equals("POST")) return crear(p);
        if (s.size() == 2 && m.equals("GET")) {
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

    @SuppressWarnings("unchecked")
    private Respuesta crear(Peticion p) {
        Map<String, Object> json = p.cuerpoJson();
        Validador v = new Validador(json);
        String telefono = v.telefono("telefonoCliente");
        List<String> errores = new ArrayList<String>();
        List<long[]> cantidades = new ArrayList<long[]>();
        Object items = json.get("items");
        if (!(items instanceof List) || ((List<Object>) items).isEmpty()) {
            errores.add("items: debe ser una lista con al menos un producto");
        } else {
            int i = 0;
            for (Object o : (List<Object>) items) {
                Object prod = o instanceof Map ? ((Map<String, Object>) o).get("productoId") : null;
                Object cant = o instanceof Map ? ((Map<String, Object>) o).get("cantidad") : null;
                if (!(prod instanceof Long) || !(cant instanceof Long) || (Long) cant < 1 || (Long) cant > 10) {
                    errores.add("items[" + i + "]: requiere productoId numérico y cantidad de 1 a 10");
                } else {
                    cantidades.add(new long[]{(Long) prod, (Long) cant});
                }
                i++;
            }
        }
        try {
            v.terminar();
        } catch (DatosInvalidosException e) {
            errores.addAll(0, e.getDetalles());
        }
        if (!errores.isEmpty()) throw new DatosInvalidosException("Hay datos inválidos en el pedido", errores);

        Pedido pedido = servicio.crear(telefono, cantidades);
        return Respuesta.creado(pedido.aMapa(), p.urlBase() + "/api/pedidos/" + pedido.getId());
    }
}
