package pa.ac.unachi.g6;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import pa.ac.unachi.g6.controller.AdminController;
import pa.ac.unachi.g6.controller.ClienteController;
import pa.ac.unachi.g6.controller.PedidoController;
import pa.ac.unachi.g6.http.AdminSesion;
import pa.ac.unachi.g6.http.SesionCliente;
import pa.ac.unachi.g6.integracion.PagaYaCliente;
import pa.ac.unachi.g6.repository.ClienteRepository;
import pa.ac.unachi.g6.repository.InventarioRepository;
import pa.ac.unachi.g6.repository.OtpRepository;
import pa.ac.unachi.g6.repository.PedidoRepository;
import pa.ac.unachi.g6.service.ClienteService;
import pa.ac.unachi.g6.service.OtpService;
import pa.ac.unachi.g6.service.PedidoService;
import pa.ac.unachi.g6.util.EnviadorCorreoSmtp;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.Executors;

/**
 * G6 TECHSTORE (Grupo 6 · Tienda de Tecnología): servidor del comercio que cobra con PagaYa.
 *
 *   [Página web G6] --HTTP--> [Este servidor, puerto 8081] --HTTP + X-Api-Key--> [PagaYa]
 *    web/index.html            esta aplicación (Java)              pagaya-api.jar del docente
 *
 * La página web NUNCA habla con PagaYa: solo con este servidor. La API Key
 * vive únicamente aquí, en tienda-g6.properties.
 *
 * Uso:  java -jar tienda-g6.jar      (lee tienda-g6.properties)
 */
public class TiendaG6 {

    public static void main(String[] args) throws Exception {
        Properties cfg = new Properties();
        File archivo = new File(args.length > 0 ? args[0] : "tienda-g6.properties");
        if (archivo.exists()) {
            try (InputStreamReader in = new InputStreamReader(new FileInputStream(archivo), StandardCharsets.UTF_8)) {
                cfg.load(in);
            }
        }
        int puerto = Integer.parseInt(cfg.getProperty("puerto", "8081").trim());
        String urlPagaYa = cfg.getProperty("pagaya.url", "http://localhost:8080").trim();
        // Clave canónica con guion bajo; se mantiene pagaya.apiKey para no romper
        // el properties ya desplegado en la máquina de la demo.
        String apiKey = cfg.getProperty("pagaya.api_key", "").trim();
        if (apiKey.isEmpty()) apiKey = cfg.getProperty("pagaya.apiKey", "").trim();
        String dbUrl = cfg.getProperty("db.url", "jdbc:postgresql://localhost:5433/tienda_g6").trim();
        String dbUsuario = cfg.getProperty("db.usuario", "pagaya").trim();
        String dbClave = cfg.getProperty("db.clave", "pagaya2026").trim();
        // Orígenes CORS (separados por coma). Si está vacío, ManejadorBase usa
        // http://localhost:8085 y además acepta siempre el mismo origen de la petición.
        List<String> origenesPermitidos = new ArrayList<String>();
        String origenesCfg = cfg.getProperty("cors.origenes", "").trim();
        if (!origenesCfg.isEmpty()) {
            for (String origen : origenesCfg.split(",")) {
                if (!origen.trim().isEmpty()) origenesPermitidos.add(origen.trim());
            }
        }
        // PIN del CRM: SOLO servidor. Acepta texto plano (compatibilidad) o
        // pbkdf2$iteraciones$salt$hash generado por util.Pbkdf2.
        String pinAdmin = cfg.getProperty("admin.pin", "").trim();
        // Modo dev del OTP: devuelve el código en la respuesta para poder probar
        // el login en dos pasos sin proveedor de email/SMS. Nunca activar en entrega.
        boolean otpDev = Boolean.parseBoolean(cfg.getProperty("otp.dev", "false").trim());
        // Correo del código OTP (Fase 2B). SMTP deshabilitado => el código sigue
        // imprimiéndose en la consola, así que la demo nunca depende de la red.
        boolean smtpHabilitado = Boolean.parseBoolean(cfg.getProperty("smtp.habilitado", "false").trim());
        String smtpHost = cfg.getProperty("smtp.host", "").trim();
        int smtpPuerto;
        try {
            smtpPuerto = Integer.parseInt(cfg.getProperty("smtp.puerto", "587").trim());
        } catch (NumberFormatException e) {
            smtpPuerto = 587;
        }
        String smtpUsuario = cfg.getProperty("smtp.usuario", "").trim();
        String smtpClave = cfg.getProperty("smtp.clave", "").trim();
        String smtpRemitente = cfg.getProperty("smtp.remitente", "").trim();
        if (smtpHabilitado && (smtpHost.isEmpty() || smtpRemitente.isEmpty())) {
            System.err.println("SMTP habilitado sin smtp.host o smtp.remitente: el OTP caerá al log del servidor.");
            smtpHabilitado = false;
        }
        if (apiKey.isEmpty()) {
            System.err.println("Falta pagaya.api_key en tienda-g6.properties (alias compatible: pagaya.apiKey).");
            System.exit(1);
        }

        // Capas: datos -> integración -> negocio -> presentación
        PedidoRepository repo = new PedidoRepository(dbUrl, dbUsuario, dbClave);
        InventarioRepository inventario = new InventarioRepository(dbUrl, dbUsuario, dbClave);
        PagaYaCliente pagaYa = new PagaYaCliente(urlPagaYa, apiKey);
        PedidoService servicio = new PedidoService(repo, inventario, pagaYa);

        // Capas del registro de clientes (tabla cliente, PIN hasheado).
        ClienteRepository repoClientes = new ClienteRepository(dbUrl, dbUsuario, dbClave);
        ClienteService clientes = new ClienteService(repoClientes);

        // Login en dos pasos del cliente: PIN + OTP -> cookie g6_cliente_sesion.
        OtpRepository repoOtp = new OtpRepository(dbUrl, dbUsuario, dbClave);
        EnviadorCorreoSmtp correo = new EnviadorCorreoSmtp(
                smtpHabilitado, smtpHost, smtpPuerto, smtpUsuario, smtpClave, smtpRemitente);
        OtpService otp = new OtpService(clientes, repoOtp, otpDev, correo);
        SesionCliente sesionesCliente = new SesionCliente();

        // Sesiones opacas del panel de administración (/admin/).
        AdminSesion sesiones = new AdminSesion();

        // La web se sirve SIEMPRE desde disco (carpeta web/ del directorio de trabajo),
        // nunca se empaqueta en el jar. Dejamos constancia de la ruta exacta para
        // diagnosticar rápido si el navegador muestra una versión antigua.
        System.out.println("Web servida desde: " + new File("web").getCanonicalFile());

        HttpServer servidor = HttpServer.create(new InetSocketAddress("0.0.0.0", puerto), 0);
        // El prefijo más largo gana: /api/admin y /api/clientes no los absorbe el /api/ de pedidos.
        // /api/clientes/mis-pedidos pertenece a PedidoController (historial), no al
        // registro/login de ClienteController; se registra como contexto más específico.
        PedidoController pedidosApi = new PedidoController(servicio, inventario, pagaYa, sesiones,
                clientes, sesionesCliente, origenesPermitidos);
        servidor.createContext("/api/admin", new AdminController(repo, repoClientes, inventario, pinAdmin, sesiones, origenesPermitidos));
        servidor.createContext("/api/clientes", new ClienteController(clientes, sesiones, otp, sesionesCliente, origenesPermitidos));
        servidor.createContext("/api/clientes/mis-pedidos", pedidosApi);
        servidor.createContext("/api/", pedidosApi);
        servidor.createContext("/", TiendaG6::paginaWeb);
        servidor.setExecutor(Executors.newFixedThreadPool(8));
        servidor.start();

        System.out.println("=====================================================");
        System.out.println(" G6 TechStore en http://localhost:" + puerto);
        System.out.println(" Cobra con PagaYa en " + pagaYa.urlBase() + " (" + (pagaYa.disponible() ? "conectado" : "SIN RESPUESTA") + ")");
        System.out.println(" Base de datos: " + dbUrl);
        System.out.println(" OTP: " + (smtpHabilitado
                ? "correo SMTP " + smtpHost + ":" + smtpPuerto + " (consola si falla)"
                : "log del servidor (SMTP deshabilitado)"));
        System.out.println(" Ctrl+C para detener");
        System.out.println("=====================================================");
    }

    /** Sirve la página web del grupo (carpeta web/): index.html, css/, js/, img/. */
    private static void paginaWeb(HttpExchange ex) throws IOException {
        String ruta = ex.getRequestURI().getPath();
        // El export de Next.js con trailingSlash guarda /admin/ como web/admin/index.html.
        if (ruta.equals("/")) ruta = "/index.html";
        else if (ruta.endsWith("/")) ruta = ruta + "index.html";

        byte[] cuerpo;
        boolean ok = false;
        try {
            // toRealPath() resuelve symlinks y normalize() colapsa "../": la
            // comparación debe hacerse entre Path reales, nunca como prefijo de texto.
            Path webRoot = Paths.get("web").toRealPath();
            Path candidato = webRoot.resolve(ruta.substring(1)).normalize();
            Path real = candidato.toRealPath();
            ok = real.startsWith(webRoot) && Files.isRegularFile(real);
            cuerpo = ok ? Files.readAllBytes(real) : "No encontrado".getBytes("UTF-8");
        } catch (IOException | InvalidPathException e) {
            cuerpo = "No encontrado".getBytes("UTF-8");
        }

        ex.getResponseHeaders().set("Content-Type", tipoDeContenido(ruta));
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
        // Sin caché: el móvil debe ver siempre el HTML/JS más reciente del servidor
        // (el plan gratuito de ngrok cambia de URL y los navegadores pueden guardar copias).
        ex.getResponseHeaders().set("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
        ex.sendResponseHeaders(ok ? 200 : 404, cuerpo.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(cuerpo);
        }
    }

    private static String tipoDeContenido(String ruta) {
        String r = ruta.toLowerCase();
        if (r.endsWith(".html")) return "text/html; charset=UTF-8";
        if (r.endsWith(".css")) return "text/css; charset=UTF-8";
        if (r.endsWith(".js")) return "application/javascript; charset=UTF-8";
        if (r.endsWith(".json")) return "application/json; charset=UTF-8";
        if (r.endsWith(".png")) return "image/png";
        if (r.endsWith(".jpg") || r.endsWith(".jpeg")) return "image/jpeg";
        if (r.endsWith(".svg")) return "image/svg+xml";
        if (r.endsWith(".ico")) return "image/x-icon";
        if (r.endsWith(".mp3")) return "audio/mpeg";
        if (r.endsWith(".wav")) return "audio/wav";
        if (r.endsWith(".ogg")) return "audio/ogg";
        if (r.endsWith(".m4a")) return "audio/mp4";
        return "text/plain; charset=UTF-8";
    }
}
