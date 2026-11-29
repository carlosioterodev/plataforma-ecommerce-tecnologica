package pa.ac.unachi.g6.http;

import com.sun.net.httpserver.HttpExchange;
import pa.ac.unachi.g6.exception.ApiException;
import pa.ac.unachi.g6.exception.DatosInvalidosException;
import pa.ac.unachi.g6.util.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lo que llegó del cliente, ya separado en partes fáciles de usar:
 *   metodo      GET, POST, PUT, PATCH, DELETE
 *   segmentos   "/api/pedidos/5/cancelar" -> ["api", "pedidos", "5", "cancelar"]
 *   parametros  "?estado=PAGADO" -> {estado=PAGADO}
 *   cuerpoJson()  el cuerpo convertido en Map
 */
public class Peticion {

    /** Límite duro del cuerpo JSON para evitar peticiones enormes (413). */
    private static final int LIMITE_CUERPO = 64 * 1024;

    private final HttpExchange intercambio;
    private final String metodo;
    private final List<String> segmentos = new ArrayList<String>();
    private final Map<String, String> parametros = new HashMap<String, String>();

    public Peticion(HttpExchange intercambio) {
        this.intercambio = intercambio;
        this.metodo = intercambio.getRequestMethod().toUpperCase();
        for (String s : intercambio.getRequestURI().getPath().split("/")) {
            if (!s.isEmpty()) segmentos.add(s);
        }
        String query = intercambio.getRequestURI().getRawQuery();
        if (query != null) {
            for (String par : query.split("&")) {
                int igual = par.indexOf('=');
                if (igual > 0) {
                    parametros.put(decodificar(par.substring(0, igual)), decodificar(par.substring(igual + 1)));
                }
            }
        }
    }

    public String getMetodo() { return metodo; }

    /** Valor de una cabecera HTTP (ej. "X-Api-Key") o null si no viene. */
    public String cabecera(String nombre) {
        String v = intercambio.getRequestHeaders().getFirst(nombre);
        return v == null || v.trim().isEmpty() ? null : v.trim();
    }

    public String getRuta() { return intercambio.getRequestURI().getPath(); }

    public List<String> getSegmentos() { return Collections.unmodifiableList(segmentos); }

    /** Parámetro de la URL (?nombre=valor) o null si no viene. */
    public String parametro(String nombre) {
        String v = parametros.get(nombre);
        return v == null || v.trim().isEmpty() ? null : v.trim();
    }

    /** Lee el cuerpo y lo convierte en un objeto JSON (Map). 400 si no es un objeto JSON válido. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> cuerpoJson() {
        String texto = leerCuerpo();
        Object valor;
        try {
            valor = Json.leer(texto.trim().isEmpty() ? "{}" : texto);
        } catch (IllegalArgumentException ex) {
            List<String> detalle = new ArrayList<String>();
            detalle.add(ex.getMessage());
            throw new DatosInvalidosException("El cuerpo no es un JSON válido", detalle);
        }
        if (!(valor instanceof Map)) {
            throw new DatosInvalidosException("Se esperaba un objeto JSON { ... }", null);
        }
        return (Map<String, Object>) valor;
    }

    /** URL base con la que llegó el cliente, para armar la cabecera Location. Ej: http://192.168.1.10:8081 */
    public String urlBase() {
        String host = intercambio.getRequestHeaders().getFirst("Host");
        if (host == null) host = "localhost";
        return "http://" + host;
    }

    private String leerCuerpo() {
        try (InputStream in = intercambio.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buffer)) != -1) {
                total += n;
                if (total > LIMITE_CUERPO) {
                    throw new ApiException(413, "El cuerpo de la petición supera el límite de 64 KB", null);
                }
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), "UTF-8");
        } catch (IOException ex) {
            throw new DatosInvalidosException("No se pudo leer el cuerpo de la petición", null);
        }
    }

    private static String decodificar(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException ex) {
            return s;
        }
    }
}
