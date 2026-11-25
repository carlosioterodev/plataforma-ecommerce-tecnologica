package pa.ac.unachi.tienda.http;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import pa.ac.unachi.tienda.exception.ApiException;
import pa.ac.unachi.tienda.exception.NoEncontradoException;
import pa.ac.unachi.tienda.exception.ServicioNoDisponibleException;
import pa.ac.unachi.tienda.util.Json;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Base de todos los controladores. Resuelve lo que se repite en cada petición:
 *  - Cabeceras CORS (para que la billetera y otros clientes web puedan llamar desde el navegador).
 *  - Responder OPTIONS (pregunta previa que hace el navegador antes de POST/PUT/PATCH/DELETE).
 *  - Convertir errores (ApiException) en el formato JSON único de error.
 *  - Escribir la respuesta como JSON UTF-8 y registrar cada petición en la consola.
 *
 * Cada controlador solo implementa atender(peticion).
 */
public abstract class ManejadorBase implements HttpHandler {

    protected abstract Respuesta atender(Peticion p);

    @Override
    public final void handle(HttpExchange ex) throws IOException {
        long inicio = System.currentTimeMillis();
        Headers h = ex.getResponseHeaders();
        h.set("Access-Control-Allow-Origin", "*");
        h.set("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type");
        h.set("Access-Control-Expose-Headers", "Location");

        int status;
        try {
            if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
                status = 204;
                ex.sendResponseHeaders(204, -1);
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
        } finally {
            ex.close();
        }
        System.out.printf("%s %-7s %-40s -> %d (%d ms)%n",
                LocalDateTime.now(ZoneId.of("America/Panama")).withNano(0).toLocalTime(),
                ex.getRequestMethod(), ex.getRequestURI(), status, System.currentTimeMillis() - inicio);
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

    /** Formato ÚNICO de error de toda la API. */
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
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 409: return "Conflict";
            case 422: return "Unprocessable Entity";
            case 423: return "Locked";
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
