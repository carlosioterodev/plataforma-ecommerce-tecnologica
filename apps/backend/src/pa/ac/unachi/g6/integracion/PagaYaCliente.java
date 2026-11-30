package pa.ac.unachi.g6.integracion;

import pa.ac.unachi.g6.util.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Map;

/**
 * Capa de INTEGRACIÓN: la única clase del backend G6 que habla con PagaYa.
 * Aquí la tienda es CLIENTE de PagaYa. La API Key vive solo en el servidor
 * (tienda-g6.properties), nunca en la página web: si estuviera en el navegador,
 * cualquiera podría cobrar a nombre del comercio.
 *
 * Endpoints de PagaYa que usa:
 *   POST /api/cobros                    crear cobro (con Idempotency-Key)
 *   GET  /api/cobros/{id}               consultar estado (polling)
 *   POST /api/cobros/{id}/anular        anular un cobro pendiente
 *   POST /api/cobros/{id}/reembolso     devolver un cobro pagado
 */
public class PagaYaCliente {

    /** Timeouts estrictos: ni la demo ni el polling se quedan colgados. */
    private static final int TIEMPO_CONEXION_MS = 5000;
    private static final int TIEMPO_LECTURA_MS = 10000;

    private final String urlBase;
    private final String apiKey;

    public PagaYaCliente(String urlBase, String apiKey) {
        this.urlBase = normalizarUrlBase(urlBase);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    /** Quita espacios y TODAS las barras finales: /api/salud nunca queda con //. */
    private static String normalizarUrlBase(String urlBase) {
        String base = urlBase == null ? "" : urlBase.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    /** La URL normalizada, para los mensajes de arranque (nunca incluye la API Key). */
    public String urlBase() {
        return urlBase;
    }

    /** Solo para /api/salud: saber si hay una clave configurada sin revelarla. */
    public boolean tieneApiKey() {
        return !apiKey.isEmpty();
    }

    public boolean disponible() {
        try {
            return "OK".equals(enviar("GET", "/api/salud", null, null).get("estado"));
        } catch (ErrorPagaYa e) {
            return false;
        }
    }

    /**
     * Crea el cobro. La Idempotency-Key (ej. "g6-pedido-15") garantiza que, si la red falla y se reintenta,
     * PagaYa devuelve el mismo cobro en lugar de cobrar dos veces.
     */
    public Map<String, Object> crearCobro(String telefono, BigDecimal monto, String descripcion,
                                          String referencia, String idempotencyKey) throws ErrorPagaYa {
        String cuerpo = Json.escribir(Json.mapa(
                "telefonoCliente", telefono,
                "monto", monto,
                "descripcion", descripcion,
                "referencia", referencia));
        return enviar("POST", "/api/cobros", cuerpo, idempotencyKey);
    }

    public Map<String, Object> consultarCobro(long cobroId) throws ErrorPagaYa {
        return enviar("GET", "/api/cobros/" + cobroId, null, null);
    }

    public Map<String, Object> anularCobro(long cobroId) throws ErrorPagaYa {
        return enviar("POST", "/api/cobros/" + cobroId + "/anular", null, null);
    }

    public Map<String, Object> reembolsar(long cobroId) throws ErrorPagaYa {
        return enviar("POST", "/api/cobros/" + cobroId + "/reembolso", null, null);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> enviar(String metodo, String ruta, String cuerpoJson, String idempotencyKey) throws ErrorPagaYa {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) URI.create(urlBase + ruta).toURL().openConnection();
            con.setRequestMethod(metodo);
            con.setConnectTimeout(TIEMPO_CONEXION_MS);
            con.setReadTimeout(TIEMPO_LECTURA_MS);
            con.setRequestProperty("Accept", "application/json");
            con.setRequestProperty("X-Api-Key", apiKey);
            if (idempotencyKey != null) con.setRequestProperty("Idempotency-Key", idempotencyKey);
            if ("POST".equals(metodo)) {
                con.setDoOutput(true);
                byte[] bytes = (cuerpoJson == null ? "" : cuerpoJson).getBytes("UTF-8");
                con.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                con.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = con.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = con.getResponseCode();
            String texto = leer(status >= 400 ? con.getErrorStream() : con.getInputStream());
            Map<String, Object> json = texto.isEmpty() ? Json.mapa() : (Map<String, Object>) Json.leer(texto);
            if (status >= 200 && status < 300) {
                return json;
            }
            Object mensaje = json.get("mensaje");
            throw new ErrorPagaYa(status, mensaje == null ? "PagaYa respondió HTTP " + status : mensaje.toString());
        } catch (ConnectException | SocketTimeoutException | UnknownHostException e) {
            throw new ErrorPagaYa(0, ErrorPagaYa.MENSAJE_SIN_RESPUESTA, e);
        } catch (IOException | RuntimeException e) {
            // SSL, DNS, rutas sin salida, respuestas truncadas... todo se traduce
            // al MISMO error de servicio: nunca se filtra el mensaje crudo ni la clave.
            throw new ErrorPagaYa(0, ErrorPagaYa.MENSAJE_SIN_RESPUESTA, e);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static String leer(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream entrada = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = entrada.read(buffer)) != -1) out.write(buffer, 0, n);
            return new String(out.toByteArray(), "UTF-8");
        }
    }
}
