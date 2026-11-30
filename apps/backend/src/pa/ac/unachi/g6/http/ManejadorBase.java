package pa.ac.unachi.g6.http;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import pa.ac.unachi.g6.exception.ApiException;
import pa.ac.unachi.g6.exception.NoEncontradoException;
import pa.ac.unachi.g6.exception.ServicioNoDisponibleException;
import pa.ac.unachi.g6.util.Json;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Base de todos los controladores. Resuelve lo que se repite en cada petición:
 *  - Cabeceras CORS restringidas a cors.origenes y al mismo origen de la petición.
 *  - Cabeceras de seguridad y Cache-Control: no-store en TODA respuesta /api/*.
 *  - Límite por IP con ventana deslizante: 5/min en login y OTP, 5/min en el
 *    registro público (cupo propio) y 60/min en el resto (429 + Retry-After).
 *  - Responder OPTIONS (pregunta previa que hace el navegador antes de un POST).
 *  - Convertir errores (ApiException) en el formato JSON único de error.
 *  - Escribir la respuesta como JSON UTF-8 y registrar cada petición en la consola.
 *
 * Cada controlador solo implementa atender(peticion).
 */
public abstract class ManejadorBase implements HttpHandler {

    /** Origen permitido por defecto cuando no se configura cors.origenes. */
    private static final String ORIGEN_LOCAL = "http://localhost:8085";

    /** Ventana deslizante de un minuto; compartida por los tres controladores. */
    private static final Limitador LIMITADOR = new Limitador();

    protected final Set<String> origenesPermitidos;

    protected ManejadorBase() {
        this(java.util.Collections.singleton(ORIGEN_LOCAL));
    }

    protected ManejadorBase(Collection<String> origenesPermitidos) {
        Set<String> copia = new LinkedHashSet<String>();
        if (origenesPermitidos != null) {
            for (String origen : origenesPermitidos) {
                if (origen != null && !origen.trim().isEmpty()) copia.add(origen.trim());
            }
        }
        if (copia.isEmpty()) copia.add(ORIGEN_LOCAL);
        this.origenesPermitidos = java.util.Collections.unmodifiableSet(copia);
    }

    protected abstract Respuesta atender(Peticion p);

    @Override
    public final void handle(HttpExchange ex) throws IOException {
        long inicio = System.currentTimeMillis();
        aplicarCabeceras(ex);

        int status;
        try {
            if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
                status = 204;
                ex.sendResponseHeaders(204, -1);
            } else {
                String ruta = ex.getRequestURI().getPath();
                int reintento = LIMITADOR.rechazar(ipDe(ex), esRutaAuth(ruta), esRutaRegistro(ruta));
                if (reintento > 0) {
                    Respuesta r = error(429, "Demasiadas peticiones. Reintente en " + reintento + " segundos", ruta, null)
                            .conCabecera("Retry-After", String.valueOf(reintento));
                    status = r.status;
                    escribir(ex, r);
                } else {
                    Peticion p = new Peticion(ex);
                    Respuesta r;
                    try {
                        r = atender(p);
                    } catch (ServicioNoDisponibleException error) {
                        System.err.println("Servicio externo no disponible: " + error.getMessage());
                        r = error(503, error.getMessage(), p.getRuta(), null);
                    } catch (ApiException error) {
                        r = error(error.getStatus(), error.getMessage(), p.getRuta(), error.getDetalles());
                    } catch (RuntimeException error) {
                        System.err.println("Error no controlado en " + p.getRuta() + ": " + error);
                        error.printStackTrace();
                        r = error(500, "Error interno del servidor", p.getRuta(), null);
                    }
                    status = r.status;
                    escribir(ex, r);
                }
            }
        } finally {
            ex.close();
        }
        System.out.printf("%s %-7s %-40s -> %d (%d ms)%n",
                LocalDateTime.now(ZoneId.of("America/Panama")).withNano(0).toLocalTime(),
                ex.getRequestMethod(), ex.getRequestURI(), status, System.currentTimeMillis() - inicio);
    }

    /** Cabeceras comunes a TODA respuesta /api/*, incluidos errores y OPTIONS. */
    private void aplicarCabeceras(HttpExchange ex) {
        Headers h = ex.getResponseHeaders();
        h.set("X-Content-Type-Options", "nosniff");
        h.set("X-Frame-Options", "DENY");
        h.set("Referrer-Policy", "strict-origin-when-cross-origin");
        h.set("Cache-Control", "no-store");

        String origen = ex.getRequestHeaders().getFirst("Origin");
        if (origen == null || origen.trim().isEmpty() || !origenPermitido(ex, origen.trim())) {
            return; // sin ACAO: el navegador bloquea cualquier origen no autorizado
        }
        h.set("Access-Control-Allow-Origin", origen.trim());
        h.set("Vary", "Origin");
        h.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type, Idempotency-Key");
        h.set("Access-Control-Expose-Headers", "Location");
    }

    /** Configura cors.origenes; además se acepta siempre el mismo origen de la petición. */
    private boolean origenPermitido(HttpExchange ex, String origen) {
        if (origenesPermitidos.contains(origen)) return true;
        String host = ex.getRequestHeaders().getFirst("Host");
        return host != null
                && (origen.equalsIgnoreCase("http://" + host) || origen.equalsIgnoreCase("https://" + host));
    }

    /** Login y OTP de clientes y login del CRM: cupo más estricto que el del resto de la API. */
    private static boolean esRutaAuth(String ruta) {
        return ruta.endsWith("/login") || ruta.contains("/otp/");
    }

    /** Alta pública: 5 registros/min por IP, sin consumir el cupo de login/OTP. */
    private static boolean esRutaRegistro(String ruta) {
        return ruta.endsWith("/registro");
    }

    /** IP del cliente: primero X-Forwarded-For (ngrok/proxy), si no, la del socket. */
    private static String ipDe(HttpExchange ex) {
        String ip = ex.getRequestHeaders().getFirst("X-Forwarded-For");
        if (ip != null && !ip.trim().isEmpty()) ip = ip.split(",")[0].trim();
        if (ip == null || ip.isEmpty()) {
            ip = ex.getRemoteAddress() == null ? "desconocida"
                    : ex.getRemoteAddress().getAddress().getHostAddress();
        }
        if (ip.length() > 64) ip = ip.substring(0, 64);
        return ip.replaceAll("[^A-Za-z0-9.:_\\[\\]-]", "_");
    }

    /**
     * Limitador deslizante por IP. Los tres controladores comparten la misma
     * instancia estática, de modo que los intentos contra /api/admin y
     * /api/clientes/login consumen el mismo cupo de autenticación. El registro
     * público tiene su propio cupo para no bloquear el login durante la demo.
     */
    private static final class Limitador {
        private static final long VENTANA_MS = 60 * 1000L;
        private static final int LIMITE_AUTH = 5;
        private static final int LIMITE_REGISTRO = 5;
        private static final int LIMITE_GENERAL = 60;
        private static final int IP_MAXIMAS = 512;

        private final ConcurrentHashMap<String, Ventana> porIp = new ConcurrentHashMap<String, Ventana>();

        /** Devuelve los segundos que faltan, o 0 si la petición puede pasar. */
        private int rechazar(String ip, boolean auth, boolean registro) {
            long ahora = System.currentTimeMillis();
            Ventana ventana = porIp.get(ip);
            if (ventana == null) {
                Ventana nueva = new Ventana(ahora);
                ventana = porIp.putIfAbsent(ip, nueva);
                if (ventana == null) ventana = nueva;
            }
            ventana.ultimoUso = ahora;

            Deque<Long> tiempos = registro ? ventana.registro : (auth ? ventana.auth : ventana.general);
            int limite = registro ? LIMITE_REGISTRO : (auth ? LIMITE_AUTH : LIMITE_GENERAL);
            int espera;
            synchronized (tiempos) {
                while (!tiempos.isEmpty() && ahora - tiempos.peekFirst() >= VENTANA_MS) {
                    tiempos.pollFirst();
                }
                if (tiempos.size() >= limite) {
                    espera = (int) ((VENTANA_MS - (ahora - tiempos.peekFirst()) + 999) / 1000);
                    return Math.max(1, espera);
                }
                tiempos.addLast(ahora);
            }
            if (porIp.size() > IP_MAXIMAS) limpiar(ahora);
            return 0;
        }

        /** Evita que un atacante con muchas IP falsas crezca el mapa sin límite. */
        private void limpiar(long ahora) {
            for (Map.Entry<String, Ventana> e : porIp.entrySet()) {
                if (ahora - e.getValue().ultimoUso > 5 * VENTANA_MS) {
                    porIp.remove(e.getKey(), e.getValue());
                }
            }
        }

        private static final class Ventana {
            private final Deque<Long> auth = new ArrayDeque<Long>();
            private final Deque<Long> registro = new ArrayDeque<Long>();
            private final Deque<Long> general = new ArrayDeque<Long>();
            private volatile long ultimoUso;

            private Ventana(long ahora) {
                this.ultimoUso = ahora;
            }
        }
    }

    /** Para rutas que no existen en este controlador. */
    protected Respuesta rutaNoEncontrada(Peticion p) {
        throw new NoEncontradoException("No existe la ruta " + p.getMetodo() + " " + p.getRuta());
    }

    /** 405: la ruta existe pero no acepta ese método. */
    protected Respuesta metodoNoPermitido(Peticion p) {
        throw new ApiException(405, "Método " + p.getMetodo() + " no permitido en " + p.getRuta(), null);
    }

    /** Convierte el texto de un segmento de la ruta en id numérico. 404 si no es un número. */
    protected Long idDeRuta(String segmento) {
        try {
            return Long.valueOf(segmento);
        } catch (NumberFormatException e) {
            throw new NoEncontradoException("'" + segmento + "' no es un id válido");
        }
    }

    /** Formato ÚNICO de error de toda la API (igual al del contrato de PagaYa). */
    private static Respuesta error(int status, String mensaje, String ruta, List<String> detalles) {
        Map<String, Object> cuerpo = Json.mapa(
                "timestamp", LocalDateTime.now(ZoneId.of("America/Panama")).withNano(0).toString(),
                "status", status,
                "error", nombreDeStatus(status),
                "mensaje", mensaje,
                "ruta", ruta,
                "detalles", detalles == null ? new ArrayList<String>() : detalles);
        return Respuesta.conStatus(status, cuerpo);
    }

    private static String nombreDeStatus(int s) {
        switch (s) {
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 409: return "Conflict";
            case 413: return "Payload Too Large";
            case 422: return "Unprocessable Entity";
            case 429: return "Too Many Requests";
            case 503: return "Service Unavailable";
            default: return "Internal Server Error";
        }
    }

    private static void escribir(HttpExchange ex, Respuesta r) throws IOException {
        for (Map.Entry<String, String> c : r.cabeceras.entrySet()) {
            ex.getResponseHeaders().set(c.getKey(), c.getValue());
        }
        if (r.cuerpo == null) {
            ex.sendResponseHeaders(r.status, -1);
            return;
        }
        byte[] bytes = Json.escribir(r.cuerpo).getBytes("UTF-8");
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.sendResponseHeaders(r.status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

}
