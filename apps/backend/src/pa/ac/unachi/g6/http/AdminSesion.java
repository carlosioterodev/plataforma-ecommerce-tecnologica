package pa.ac.unachi.g6.http;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sesiones del panel de administración de G6 TechStore.
 *
 * El PIN NEVER se guarda en el navegador: se envía una sola vez a
 * POST /api/admin/login, el servidor devuelve una cookie HttpOnly con un token
 * aleatorio y las siguientes peticiones usan solo esa cookie.
 */
public final class AdminSesion {

    public static final String COOKIE = "g6_admin";
    private static final long DURACION_MS = 8 * 60 * 60 * 1000L; // 8 horas

    private final Map<String, Long> vigentes = new ConcurrentHashMap<String, Long>();

    /** Crea un token nuevo y devuelve su valor para la cookie. */
    public String crear() {
        limpiarVencidas();
        String token = UUID.randomUUID().toString().replace("-", "");
        vigentes.put(token, System.currentTimeMillis() + DURACION_MS);
        return token;
    }

    public boolean validar(String token) {
        if (token == null || token.isEmpty()) return false;
        Long vence = vigentes.get(token);
        if (vence == null) return false;
        if (vence < System.currentTimeMillis()) {
            vigentes.remove(token);
            return false;
        }
        return true;
    }

    public void cerrar(String token) {
        if (token != null) vigentes.remove(token);
    }

    /** Extrae el token de la cabecera Cookie (g6_admin=...). */
    public String tokenDe(Peticion p) {
        String cabecera = p.cabecera("Cookie");
        if (cabecera == null) return null;
        for (String parte : cabecera.split(";")) {
            String[] par = parte.trim().split("=", 2);
            if (par.length == 2 && COOKIE.equals(par[0].trim())) return par[1].trim();
        }
        return null;
    }

    public boolean esAdmin(Peticion p) {
        return validar(tokenDe(p));
    }

    private void limpiarVencidas() {
        long ahora = System.currentTimeMillis();
        Iterator<Map.Entry<String, Long>> it = vigentes.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < ahora) it.remove();
        }
    }
}
