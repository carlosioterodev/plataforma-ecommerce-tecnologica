package pa.ac.unachi.g6.http;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sesiones opacas del cliente tras verificación exitosa de OTP.
 *
 * El navegador recibe una cookie HttpOnly {@code g6_cliente_sesion} con un token
 * aleatorio. Las peticiones posteriores usan solo ese cookie para identificar al
 * cliente autenticado sin volver a enviar el OTP.
 *
 * Las sesiones caducan tras un periodo corto (por defecto 30 minutos) para
 * forzar re-verificación periódica y reducir el window de ataque.
 */
public final class SesionCliente {

    public static final String COOKIE = "g6_cliente_sesion";
    /** Duración de la cookie HttpOnly, en segundos (Max-Age). */
    public static final int DURACION_SEGUNDOS = 30 * 60;
    private static final long DURACION_MS = DURACION_SEGUNDOS * 1000L; // 30 minutos

    private final Map<String, SesionInfo> vigentes = new ConcurrentHashMap<String, SesionInfo>();

    /** Crea un token nuevo y lo asocia al teléfono del cliente. */
    public String crear(String telefono) {
        limpiarVencidas();
        String token = UUID.randomUUID().toString().replace("-", "");
        vigentes.put(token, new SesionInfo(telefono, System.currentTimeMillis() + DURACION_MS));
        return token;
    }

    public boolean validar(String token) {
        if (token == null || token.isEmpty()) return false;
        SesionInfo info = vigentes.get(token);
        if (info == null) return false;
        if (info.venceEn < System.currentTimeMillis()) {
            vigentes.remove(token);
            return false;
        }
        return true;
    }

    /** Devuelve el teléfono asociado al token, o null si el token no es válido. */
    public String telefonoDe(String token) {
        if (!validar(token)) return null;
        return vigentes.get(token).telefono;
    }

    public void cerrar(String token) {
        if (token != null) vigentes.remove(token);
    }

    /** Extrae el token de la cabecera Cookie (g6_cliente_sesion=...). */
    public String tokenDe(Peticion p) {
        String cabecera = p.cabecera("Cookie");
        if (cabecera == null) return null;
        for (String parte : cabecera.split(";")) {
            String[] par = parte.trim().split("=", 2);
            if (par.length == 2 && COOKIE.equals(par[0].trim())) return par[1].trim();
        }
        return null;
    }

    /** Verdadero si el cliente tiene una sesión válida. */
    public boolean estaAutenticado(Peticion p) {
        return validar(tokenDe(p));
    }

    public void cerrarTodas(String telefono) {
        Iterator<Map.Entry<String, SesionInfo>> it = vigentes.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, SesionInfo> e = it.next();
            if (telefono.equals(e.getValue().telefono)) it.remove();
        }
    }

    private void limpiarVencidas() {
        long ahora = System.currentTimeMillis();
        Iterator<Map.Entry<String, SesionInfo>> it = vigentes.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().venceEn < ahora) it.remove();
        }
    }

    private static final class SesionInfo {
        final String telefono;
        final long venceEn;

        SesionInfo(String telefono, long venceEn) {
            this.telefono = telefono;
            this.venceEn = venceEn;
        }
    }
}
