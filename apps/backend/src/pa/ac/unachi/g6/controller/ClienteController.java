package pa.ac.unachi.g6.controller;

import pa.ac.unachi.g6.exception.ApiException;
import pa.ac.unachi.g6.exception.DatosInvalidosException;
import pa.ac.unachi.g6.http.AdminSesion;
import pa.ac.unachi.g6.http.ManejadorBase;
import pa.ac.unachi.g6.http.Peticion;
import pa.ac.unachi.g6.http.Respuesta;
import pa.ac.unachi.g6.http.SesionCliente;
import pa.ac.unachi.g6.http.Validador;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.service.ClienteService;
import pa.ac.unachi.g6.service.OtpService;
import pa.ac.unachi.g6.util.Json;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Registro y login en dos pasos de los clientes de G6 TechStore.
 *
 * Contrato:
 *   POST /api/clientes                  {nombre, telefono, pin, email?} -> 201 (SOLO admin)
 *   POST /api/clientes/registro         {nombre, telefono, email, pin} -> 201 (PÚBLICO)
 *                                       guarda el cliente y dispara su OTP por email;
 *                                       responde {cliente, desafio} (sin PIN ni hash)
 *   POST /api/clientes/login           {telefono, pin}         -> 200 {telefono, nombre, creadoEn}
 *   POST /api/clientes/otp/enviar      {telefono, pin, canal?} -> 200 desafío OTP
 *   POST /api/clientes/otp/verificar   {telefono, codigo}      -> 200 + cookie g6_cliente_sesion
 *   GET  /api/clientes/sesion          -> {autenticado, telefono}
 *   POST /api/clientes/logout          -> invalida la cookie
 *   GET  /api/clientes/{telefono}      -> 200 cliente sin credenciales (SOLO admin)
 *   GET  /api/clientes                 -> 200 últimos 100 clientes (SOLO admin)
 *
 * El PIN valida la primera factor; el OTP, la segunda. La cookie resultante es
 * opaca y HttpOnly. El PIN NUNCA se devuelve ni se guarda en el navegador.
 *
 * Errores: 400 formato, 401 PIN/código incorrectos o sin sesión admin, 409 teléfono
 * repetido, 404 cliente inexistente, 429 cupo de 5 registros/min por IP agotado,
 * 503 base de datos no disponible.
 */
public class ClienteController extends ManejadorBase {

    private final ClienteService servicio;
    private final AdminSesion sesiones;
    private final OtpService otp;
    private final SesionCliente sesionesCliente;

    public ClienteController(ClienteService servicio, AdminSesion sesiones,
                             OtpService otp, SesionCliente sesionesCliente,
                             Collection<String> origenesPermitidos) {
        super(origenesPermitidos);
        this.servicio = servicio;
        this.sesiones = sesiones;
        this.otp = otp;
        this.sesionesCliente = sesionesCliente;
    }

    @Override
    protected Respuesta atender(Peticion p) {
        List<String> s = p.getSegmentos();
        String m = p.getMetodo();
        if (s.size() < 2) return rutaNoEncontrada(p);

        if (s.size() == 3 && "registro".equals(s.get(2))) {
            return m.equals("POST") ? registrarPublico(p) : metodoNoPermitido(p);
        }
        if (s.size() == 4 && "otp".equals(s.get(2)) && "enviar".equals(s.get(3)) && m.equals("POST")) {
            return enviarOtp(p);
        }
        if (s.size() == 4 && "otp".equals(s.get(2)) && "verificar".equals(s.get(3)) && m.equals("POST")) {
            return verificarOtp(p);
        }
        if (s.size() == 3 && "sesion".equals(s.get(2)) && m.equals("GET")) return sesion(p);
        if (s.size() == 3 && "logout".equals(s.get(2)) && m.equals("POST")) return logout(p);

        if (s.size() == 2 && m.equals("POST")) {
            exigirAdmin(p);
            return registrar(p);
        }
        if (s.size() == 2 && m.equals("GET")) {
            exigirAdmin(p);
            List<Map<String, Object>> lista = new ArrayList<Map<String, Object>>();
            for (Cliente c : servicio.listar()) lista.add(c.aMapa());
            return Respuesta.ok(lista);
        }
        if (s.size() == 3 && s.get(2).equals("login") && m.equals("POST")) return login(p);
        if (s.size() == 3 && m.equals("GET")) {
            exigirAdmin(p);
            return Respuesta.ok(servicio.obtener(s.get(2)).aMapa());
        }
        return s.size() <= 4 ? metodoNoPermitido(p) : rutaNoEncontrada(p);
    }

    private Respuesta registrar(Peticion p) {
        Validador v = new Validador(p.cuerpoJson());
        String nombre = v.texto("nombre", 80);
        String telefono = v.telefono("telefono");
        String pin = v.pin("pin");
        String email = v.correo("email");   // opcional; destino del OTP por SMTP
        v.terminar();                       // 400 con todos los errores de formato

        Cliente c = servicio.registrar(nombre, telefono, pin, email);
        return Respuesta.creado(c.aMapa(), p.urlBase() + "/api/clientes/" + c.getTelefono());
    }

    /**
     * Alta pública (Fase 2D): los cuatro campos son obligatorios. El PIN se guarda
     * con PBKDF2(120000) y el código OTP se dispara AQUÍ MISMO, para que la web
     * pase directamente al paso 2 sin una segunda llamada. El desafío respeta el
     * modo dev y el fallback a consola de OtpService.
     */
    private Respuesta registrarPublico(Peticion p) {
        Validador v = new Validador(p.cuerpoJson());
        String nombre = v.texto("nombre", 80);
        String telefono = v.telefono("telefono");
        String email = v.correoObligatorio("email");
        String pin = v.pin("pin");
        v.terminar();                       // 400 con todos los errores de formato

        Cliente c = servicio.registrar(nombre, telefono, pin, email);
        Map<String, Object> desafio = otp.enviar(telefono, pin, "email");
        Map<String, Object> cuerpo = Json.mapa("cliente", c.aMapa(), "desafio", desafio);
        return Respuesta.creado(cuerpo, p.urlBase() + "/api/clientes/" + c.getTelefono());
    }

    private Respuesta login(Peticion p) {
        Validador v = new Validador(p.cuerpoJson());
        String telefono = v.telefono("telefono");
        String pin = v.pin("pin");
        v.terminar();

        return Respuesta.ok(servicio.ingresar(telefono, pin).aMapa());
    }

    /** Paso 1: comprueba el PIN y devuelve un desafío (con código solo en modo dev). */
    private Respuesta enviarOtp(Peticion p) {
        Validador v = new Validador(p.cuerpoJson());
        String telefono = v.telefono("telefono");
        String pin = v.pin("pin");
        String canal = v.textoOpcional("canal", 10);
        v.terminar();
        if (canal != null && !Arrays.asList("email", "sms").contains(canal)) {
            throw new DatosInvalidosException("canal: usa 'email' o 'sms'", null);
        }
        return Respuesta.ok(otp.enviar(telefono, pin, canal == null ? "email" : canal));
    }

    /** Paso 2: comprueba el código y emite la cookie opaca de cliente. */
    private Respuesta verificarOtp(Peticion p) {
        Validador v = new Validador(p.cuerpoJson());
        String telefono = v.telefono("telefono");
        String codigo = v.codigo("codigo", OtpService.DIGITOS);
        v.terminar();

        Cliente cliente = otp.verificar(telefono, codigo);
        String token = sesionesCliente.crear(cliente.getTelefono());
        Map<String, Object> cuerpo = Json.mapa("autenticado", true);
        cuerpo.putAll(cliente.aMapa());
        return Respuesta.ok(cuerpo).conCabecera("Set-Cookie", cookie(p, token, SesionCliente.DURACION_SEGUNDOS));
    }

    private Respuesta sesion(Peticion p) {
        String telefono = sesionesCliente.telefonoDe(sesionesCliente.tokenDe(p));
        if (telefono == null) {
            return Respuesta.ok(Json.mapa("autenticado", false, "telefono", null));
        }
        // El portal /cuenta/ es una página independiente: además del teléfono
        // devolvemos el perfil público para que no dependa de localStorage.
        Cliente cliente = servicio.obtener(telefono);
        Map<String, Object> cuerpo = Json.mapa("autenticado", true);
        cuerpo.putAll(cliente.aMapa());
        return Respuesta.ok(cuerpo);
    }

    private Respuesta logout(Peticion p) {
        sesionesCliente.cerrar(sesionesCliente.tokenDe(p));
        return Respuesta.ok(Json.mapa("autenticado", false))
                .conCabecera("Set-Cookie", cookie(p, "", 0));
    }

    private void exigirAdmin(Peticion p) {
        if (!sesiones.esAdmin(p)) {
            throw new ApiException(401, "Sesión de administrador requerida", null);
        }
    }

    /** SameSite + HttpOnly; Secure solo detrás de HTTPS (ngrok). */
    private static String cookie(Peticion p, String valor, int maxAge) {
        String seguro = "https".equalsIgnoreCase(p.cabecera("X-Forwarded-Proto")) ? "; Secure" : "";
        return SesionCliente.COOKIE + "=" + valor + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + maxAge + seguro;
    }
}
