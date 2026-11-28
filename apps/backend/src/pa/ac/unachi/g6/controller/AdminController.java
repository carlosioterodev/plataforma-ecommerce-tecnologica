package pa.ac.unachi.g6.controller;

import pa.ac.unachi.g6.exception.ApiException;
import pa.ac.unachi.g6.http.AdminSesion;
import pa.ac.unachi.g6.http.ManejadorBase;
import pa.ac.unachi.g6.http.Peticion;
import pa.ac.unachi.g6.http.Respuesta;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.model.Pedido;
import pa.ac.unachi.g6.repository.ClienteRepository;
import pa.ac.unachi.g6.repository.InventarioRepository;
import pa.ac.unachi.g6.repository.PedidoRepository;
import pa.ac.unachi.g6.util.Json;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * CRM de solo lectura de G6 TechStore.
 *
 * Contrato:
 *   GET  /api/admin/sesion  -> {autenticado: true|false}
 *   POST /api/admin/login   {pin} -> cookie HttpOnly g6_admin
 *   POST /api/admin/logout  -> invalida la cookie
 *   GET  /api/admin/datos   -> {resumen, pedidos, clientes, productos}
 *
 * El PIN se compara SOLO en el servidor (configuración admin.pin). El navegador
 * recibe una cookie opaca; nunca ve el PIN ni un token en localStorage.
 */
public class AdminController extends ManejadorBase {

    private final PedidoRepository pedidos;
    private final ClienteRepository clientes;
    private final InventarioRepository inventario;
    private final String pin;
    private final AdminSesion sesiones;

    public AdminController(PedidoRepository pedidos, ClienteRepository clientes,
                           InventarioRepository inventario, String pin, AdminSesion sesiones) {
        this.pedidos = pedidos;
        this.clientes = clientes;
        this.inventario = inventario;
        this.pin = pin == null ? "" : pin;
        this.sesiones = sesiones;
    }

    @Override
    protected Respuesta atender(Peticion p) {
        List<String> s = p.getSegmentos();
        if (s.size() < 3 || !"admin".equals(s.get(1))) return rutaNoEncontrada(p);
        String accion = s.get(2);
        String m = p.getMetodo();

        if ("sesion".equals(accion) && s.size() == 3 && m.equals("GET")) {
            return Respuesta.ok(Json.mapa("autenticado", sesiones.esAdmin(p)));
        }
        if ("login".equals(accion) && s.size() == 3 && m.equals("POST")) return login(p);
        if ("logout".equals(accion) && s.size() == 3 && m.equals("POST")) return logout(p);
        if ("datos".equals(accion) && s.size() == 3 && m.equals("GET")) return datos(p);

        if (sesiones.esAdmin(p)) return metodoNoPermitido(p);
        throw new ApiException(401, "Sesión de administrador requerida", null);
    }

    private Respuesta login(Peticion p) {
        if (pin.isEmpty()) {
            throw new ApiException(503, "El CRM no tiene un PIN configurado en el servidor (admin.pin)", null);
        }
        Object valor = p.cuerpoJson().get("pin");
        String enviado = valor instanceof String ? (String) valor : "";
        if (!mismoPin(enviado, pin)) {
            throw new ApiException(401, "PIN de administrador incorrecto", null);
        }
        String token = sesiones.crear();
        return Respuesta.ok(Json.mapa("autenticado", true))
                .conCabecera("Set-Cookie", cookie(p, token, 8 * 60 * 60));
    }

    private Respuesta logout(Peticion p) {
        sesiones.cerrar(sesiones.tokenDe(p));
        return Respuesta.ok(Json.mapa("autenticado", false))
                .conCabecera("Set-Cookie", cookie(p, "", 0));
    }

    private Respuesta datos(Peticion p) {
        if (!sesiones.esAdmin(p)) {
            throw new ApiException(401, "Sesión de administrador requerida", null);
        }

        List<Map<String, Object>> listaPedidos = new ArrayList<Map<String, Object>>();
        BigDecimal ingresos = BigDecimal.ZERO;
        int pagados = 0;
        int pendientes = 0;
        int cancelados = 0;
        for (Pedido pe : pedidos.listar()) {
            Map<String, Object> mapa = new java.util.LinkedHashMap<String, Object>(pe.aMapa());
            mapa.put("telefono", pe.getTelefono());
            mapa.put("nombre", pe.getNombre());
            mapa.put("descripcion", pe.getDescripcion());
            mapa.put("detalle", pe.getDetalle());
            listaPedidos.add(mapa);
            if ("PAGADO".equals(pe.getEstado())) {
                pagados++;
                ingresos = ingresos.add(pe.getMonto() == null ? BigDecimal.ZERO : pe.getMonto());
            } else if ("PENDIENTE".equals(pe.getEstado())) {
                pendientes++;
            } else {
                cancelados++;
            }
        }

        List<Map<String, Object>> listaClientes = new ArrayList<Map<String, Object>>();
        for (Cliente c : clientes.listar()) listaClientes.add(c.aMapa());

        List<Map<String, Object>> listaProductos = inventario.listarProductos();
        int stockBajo = 0;
        int reservado = 0;
        for (Map<String, Object> producto : listaProductos) {
            Object bajo = producto.get("stockBajo");
            if (Boolean.TRUE.equals(bajo)) stockBajo++;
            Object res = producto.get("reservado");
            if (res instanceof Number) reservado += ((Number) res).intValue();
        }

        Map<String, Object> resumen = Json.mapa(
                "pedidos", listaPedidos.size(),
                "pagados", pagados,
                "pendientes", pendientes,
                "cancelados", cancelados,
                "clientes", listaClientes.size(),
                "productos", listaProductos.size(),
                "ingresos", ingresos.setScale(2),
                "stockBajo", stockBajo,
                "reservado", reservado);

        return Respuesta.ok(Json.mapa("resumen", resumen, "pedidos", listaPedidos,
                "clientes", listaClientes, "productos", listaProductos));
    }

    /** Comparación a prueba de tiempo: el PIN nunca se escribe en logs ni se devuelve. */
    private static boolean mismoPin(String enviado, String esperado) {
        try {
            Charset utf8 = Charset.forName("UTF-8");
            return MessageDigest.isEqual(enviado.getBytes(utf8), esperado.getBytes(utf8));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** SameSite + HttpOnly; Secure solo detrás de HTTPS (ngrok). */
    private static String cookie(Peticion p, String valor, int maxAge) {
        String seguro = "https".equalsIgnoreCase(p.cabecera("X-Forwarded-Proto")) ? "; Secure" : "";
        return AdminSesion.COOKIE + "=" + valor + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + maxAge + seguro;
    }
}
