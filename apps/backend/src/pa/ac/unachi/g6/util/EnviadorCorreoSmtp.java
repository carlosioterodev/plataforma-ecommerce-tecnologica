package pa.ac.unachi.g6.util;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.net.ssl.SSLSocketFactory;

/**
 * Cliente SMTP mínimo, SIN dependencias externas: solo sockets del JDK.
 *
 * Entrega el código OTP de G6 TechStore por correo cuando el servidor tiene
 * {@code smtp.habilitado=true}. Usa STARTTLS en puertos normales (587/25) y TLS
 * implícito en el 465; nunca envía credenciales por una conexión sin cifrar.
 * Soporta AUTH PLAIN y AUTH LOGIN y compone un mensaje MIME multipart/alternative
 * con versión de texto y HTML de marca.
 *
 * Si el servidor SMTP falla (red, firewall, credenciales), OtpService atrapa la
 * excepción y deja el código en la consola: la demo NUNCA queda bloqueada.
 * Esta clase jamás imprime la clave SMTP ni el código OTP.
 */
public class EnviadorCorreoSmtp {

    private static final int TIEMPO_ESPERA_MS = 8000;
    private static final int PUERTO_TLS_IMPLICITO = 465;
    private static final String LIMITE = "----=_G6_OTP_Limite";

    private final boolean habilitado;
    private final String host;
    private final int puerto;
    private final String usuario;
    private final String clave;
    private final String remitente;

    public EnviadorCorreoSmtp(boolean habilitado, String host, int puerto,
                              String usuario, String clave, String remitente) {
        this.habilitado = habilitado;
        this.host = host == null ? "" : host.trim();
        this.puerto = puerto;
        this.usuario = usuario == null ? "" : usuario.trim();
        this.clave = clave == null ? "" : clave;
        this.remitente = remitente == null ? "" : remitente.trim();
    }

    public boolean estaHabilitado() { return habilitado; }

    /**
     * Envía el código con texto plano + HTML. Lanza IOException para que el
     * llamador decida caer al log del servidor sin interrumpir el login.
     */
    public void enviarCodigo(String destinatario, String nombre, String codigo, String expiraEn)
            throws IOException {
        if (!habilitado) throw new IOException("SMTP deshabilitado");
        validarCorreo(remitente, "smtp.remitente");
        validarCorreo(destinatario, "destinatario");

        Conexion conexion = null;
        try {
            if (puerto == PUERTO_TLS_IMPLICITO) {
                conexion = new Conexion(fabricaSsl().createSocket(host, puerto));
            } else {
                Socket socket = new Socket();
                socket.connect(new InetSocketAddress(host, puerto), TIEMPO_ESPERA_MS);
                conexion = new Conexion(socket);
            }

            Set<String> capacidades = saludar(conexion);
            if (puerto != PUERTO_TLS_IMPLICITO) {
                if (!capacidades.contains("STARTTLS")) {
                    throw new IOException("El servidor SMTP no anuncia STARTTLS");
                }
                conexion.enviar("STARTTLS", 220);
                conexion.ascenderTls(host, puerto);
                capacidades = ehlo(conexion);
            }
            autenticar(conexion, capacidades);

            conexion.enviar("MAIL FROM:<" + remitente + ">", 250);
            conexion.enviar("RCPT TO:<" + destinatario + ">", 250);
            conexion.enviar("DATA", 354);
            conexion.enviarMensaje(mensaje(destinatario, nombre, codigo, expiraEn));
            try {
                conexion.enviar("QUIT", 221);
            } catch (IOException ignorado) {
                // El correo ya fue aceptado: no convertimos un adiós en fallo.
            }
        } finally {
            if (conexion != null) conexion.cerrar();
        }
    }

    private static SSLSocketFactory fabricaSsl() {
        return (SSLSocketFactory) SSLSocketFactory.getDefault();
    }

    /** Texto de error apto para logs: una línea, sin saltos y sin secretos. */
    public static String detalleSeguro(Exception error) {
        if (error == null) return "error desconocido";
        String mensaje = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        mensaje = mensaje.replace('\r', ' ').replace('\n', ' ').trim();
        return mensaje.length() > 160 ? mensaje.substring(0, 160) : mensaje;
    }

    private Set<String> saludar(Conexion conexion) throws IOException {
        conexion.leer(220);                    // saludo del servidor
        return ehlo(conexion);
    }

    /** EHLO devuelve capacidades en las líneas 250-...; las guardamos en MAYÚSCULAS. */
    private Set<String> ehlo(Conexion conexion) throws IOException {
        Respuesta respuesta = conexion.enviar("EHLO g6-techstore.local", 250);
        Set<String> capacidades = new HashSet<String>();
        for (int i = 1; i < respuesta.lineas.size(); i++) {
            String restante = respuesta.lineas.get(i).substring(4).replace('=', ' ');
            for (String palabra : restante.trim().toUpperCase(Locale.ROOT).split("\\s+")) {
                if (!palabra.isEmpty()) capacidades.add(palabra);
            }
        }
        return capacidades;
    }

    /** AUTH PLAIN es de una sola línea; LOGIN pregunta usuario y clave por separado. */
    private void autenticar(Conexion conexion, Set<String> capacidades) throws IOException {
        if (usuario.isEmpty()) return;         // relay local sin autenticación
        if (!capacidades.contains("AUTH") && !capacidades.contains("PLAIN")
                && !capacidades.contains("LOGIN")) {
            throw new IOException("El servidor SMTP no anuncia AUTH");
        }
        if (capacidades.contains("PLAIN")) {
            conexion.enviar("AUTH PLAIN " + base64("\0" + usuario + "\0" + clave), 235);
        } else if (capacidades.contains("LOGIN")) {
            conexion.enviar("AUTH LOGIN", 334);
            conexion.enviar(base64(usuario), 334);
            conexion.enviar(base64(clave), 235);
        } else {
            throw new IOException("El servidor SMTP no admite AUTH PLAIN ni LOGIN");
        }
    }

    private static void validarCorreo(String correo, String campo) throws IOException {
        if (correo == null || correo.length() > 100
                || !correo.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")) {
            throw new IOException(campo + " no es una dirección de correo válida");
        }
    }

    private List<String> mensaje(String destinatario, String nombre, String codigo, String expiraEn) {
        String asunto = codificarCabecera("G6 TechStore - tu código de verificación");
        String ahora = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(new Date());
        String texto = "Hola" + (nombre == null || nombre.trim().isEmpty() ? "" : " " + nombre.trim()) + ":\n\n"
                + "Tu código de verificación de G6 TechStore es " + codigo + ".\n\n"
                + "Vence el " + expiraEn + " (5 minutos). Si no solicitaste este acceso, ignora este correo.\n\n"
                + "G6 TechStore · Panamá";
        String html = "<!doctype html><html lang=\"es\"><body style=\"margin:0;padding:24px;background:#f4f2fb;font-family:Arial,sans-serif;color:#211f31\">"
                + "<div style=\"max-width:560px;margin:auto;background:#fff;border-radius:16px;padding:32px;border:1px solid #e5e1f2\">"
                + "<div style=\"font-size:13px;font-weight:700;letter-spacing:.08em;color:#5c47d8\">G6 TECHSTORE · PANAMÁ</div>"
                + "<h1 style=\"font-size:22px;margin:14px 0 10px\">Tu código de verificación</h1>"
                + "<p style=\"font-size:15px;line-height:1.5\">Hola " + escaparHtml(nombre) + ", usa este código para continuar con tu acceso:</p>"
                + "<div style=\"margin:22px 0;padding:18px;border-radius:12px;background:#5c47d8;color:#fff;text-align:center;font-size:30px;letter-spacing:.32em;font-weight:700\">"
                + codigo + "</div>"
                + "<p style=\"font-size:13px;color:#666477\">Vence el " + escaparHtml(expiraEn) + " (5 minutos). Si no fuiste tú, ignora este correo.</p>"
                + "<hr style=\"border:0;border-top:1px solid #e5e1f2;margin:24px 0 12px\">"
                + "<p style=\"font-size:11px;color:#88869a\">Un futuro un poco más fácil, un dispositivo a la vez.</p>"
                + "</div></body></html>";

        List<String> lineas = new ArrayList<String>();
        lineas.add("From: G6 TechStore <" + remitente + ">");
        lineas.add("To: <" + destinatario + ">");
        lineas.add("Subject: " + asunto);
        lineas.add("Date: " + ahora);
        lineas.add("Message-ID: <g6-" + System.nanoTime() + "@g6techstore.local>");
        lineas.add("MIME-Version: 1.0");
        lineas.add("Content-Type: multipart/alternative; boundary=\"" + LIMITE + "\"");
        lineas.add("");
        lineas.add("--" + LIMITE);
        lineas.add("Content-Type: text/plain; charset=UTF-8");
        lineas.add("Content-Transfer-Encoding: base64");
        lineas.add("");
        lineas.addAll(base64Lineas(texto));
        lineas.add("--" + LIMITE);
        lineas.add("Content-Type: text/html; charset=UTF-8");
        lineas.add("Content-Transfer-Encoding: base64");
        lineas.add("");
        lineas.addAll(base64Lineas(html));
        lineas.add("--" + LIMITE + "--");
        return lineas;
    }

    /** Base64 en líneas de 76 caracteres, como exige MIME. */
    private static List<String> base64Lineas(String texto) {
        String codificado = Base64.getEncoder().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
        List<String> lineas = new ArrayList<String>();
        for (int i = 0; i < codificado.length(); i += 76) {
            lineas.add(codificado.substring(i, Math.min(i + 76, codificado.length())));
        }
        return lineas;
    }

    private static String codificarCabecera(String texto) {
        for (int i = 0; i < texto.length(); i++) {
            if (texto.charAt(i) > 127) {
                return "=?UTF-8?B?" + base64(texto) + "?=";
            }
        }
        return texto;
    }

    private static String escaparHtml(String texto) {
        if (texto == null) return "";
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String base64(String texto) {
        return Base64.getEncoder().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    /** Conexión SMTP: comandos, respuestas multilinea y ascenso a TLS. */
    private static final class Conexion {

        private Socket socket;
        private BufferedReader lector;
        private BufferedWriter escritor;

        Conexion(Socket socket) throws IOException {
            this.socket = socket;
            preparar();
        }

        private void preparar() throws IOException {
            socket.setSoTimeout(TIEMPO_ESPERA_MS);
            lector = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            escritor = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII));
        }

        void ascenderTls(String host, int puerto) throws IOException {
            socket = fabricaSsl().createSocket(socket, host, puerto, true);
            preparar();
        }

        Respuesta enviar(String comando, int esperado) throws IOException {
            escritor.write(comando);
            escritor.write("\r\n");
            escritor.flush();
            return leer(esperado);
        }

        Respuesta leer(int esperado) throws IOException {
            List<String> lineas = new ArrayList<String>();
            String linea;
            while ((linea = lector.readLine()) != null) {
                lineas.add(linea);
                if (linea.length() < 4 || linea.charAt(3) == ' ') break; // última línea "250 ..."
            }
            if (lineas.isEmpty()) throw new IOException("SMTP cerró la conexión sin respuesta");
            String primera = lineas.get(0);
            if (primera.length() < 3) throw new IOException("Respuesta SMTP inesperada");
            int codigo;
            try {
                codigo = Integer.parseInt(primera.substring(0, 3));
            } catch (NumberFormatException e) {
                throw new IOException("Respuesta SMTP inesperada");
            }
            if (esperado > 0 && codigo != esperado) {
                throw new IOException("SMTP respondió " + codigo + " (se esperaba " + esperado + ")");
            }
            return new Respuesta(codigo, lineas);
        }

        /** DATA: las líneas que empiezan con punto se duplican y "." cierra el mensaje. */
        void enviarMensaje(List<String> lineas) throws IOException {
            for (String linea : lineas) {
                escritor.write(linea.startsWith(".") ? "." + linea : linea);
                escritor.write("\r\n");
            }
            escritor.write(".\r\n");
            escritor.flush();
            leer(250);
        }

        void cerrar() {
            try { socket.close(); } catch (IOException ignorado) { /* nada que hacer */ }
        }
    }

    private static final class Respuesta {
        final int codigo;
        final List<String> lineas;

        Respuesta(int codigo, List<String> lineas) {
            this.codigo = codigo;
            this.lineas = lineas;
        }
    }
}
