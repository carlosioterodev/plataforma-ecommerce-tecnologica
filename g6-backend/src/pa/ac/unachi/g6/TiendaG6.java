package pa.ac.unachi.g6;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import pa.ac.unachi.g6.controller.AdminController;
import pa.ac.unachi.g6.controller.ClienteController;
import pa.ac.unachi.g6.controller.PedidoController;
import pa.ac.unachi.g6.http.AdminSesion;
import pa.ac.unachi.g6.integracion.PagaYaCliente;
import pa.ac.unachi.g6.repository.ClienteRepository;
import pa.ac.unachi.g6.repository.InventarioRepository;
import pa.ac.unachi.g6.repository.PedidoRepository;
import pa.ac.unachi.g6.service.ClienteService;
import pa.ac.unachi.g6.service.PedidoService;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
        String apiKey = cfg.getProperty("pagaya.apiKey", "").trim();
        String dbUrl = cfg.getProperty("db.url", "jdbc:postgresql://localhost:5433/tienda_g6").trim();
        String dbUsuario = cfg.getProperty("db.usuario", "pagaya").trim();
        String dbClave = cfg.getProperty("db.clave", "pagaya2026").trim();
        // PIN del CRM: SOLO servidor. Nunca se envía al navegador ni se versiona.
        String pinAdmin = cfg.getProperty("admin.pin", "").trim();
        if (apiKey.isEmpty()) {
            System.err.println("Falta pagaya.apiKey en tienda-g6.properties (la entrega el docente).");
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

        // Sesiones opacas del panel de administración (/admin/).
        AdminSesion sesiones = new AdminSesion();

        // La web se sirve SIEMPRE desde disco (carpeta web/ del directorio de trabajo),
        // nunca se empaqueta en el jar. Dejamos constancia de la ruta exacta para
        // diagnosticar rápido si el navegador muestra una versión antigua.
        System.out.println("Web servida desde: " + new File("web").getCanonicalFile());

        HttpServer servidor = HttpServer.create(new InetSocketAddress("0.0.0.0", puerto), 0);
        // El prefijo más largo gana: /api/admin y /api/clientes no los absorbe el /api/ de pedidos.
        servidor.createContext("/api/admin", new AdminController(repo, repoClientes, inventario, pinAdmin, sesiones));
        servidor.createContext("/api/clientes", new ClienteController(clientes, sesiones));
        servidor.createContext("/api/", new PedidoController(servicio, inventario, pagaYa, sesiones));
        servidor.createContext("/", TiendaG6::paginaWeb);
        servidor.setExecutor(Executors.newFixedThreadPool(8));
        servidor.start();

        System.out.println("=====================================================");
        System.out.println(" G6 TechStore en http://localhost:" + puerto);
        System.out.println(" Cobra con PagaYa en " + urlPagaYa + " (" + (pagaYa.disponible() ? "conectado" : "SIN RESPUESTA") + ")");
        System.out.println(" Base de datos: " + dbUrl);
        System.out.println(" Ctrl+C para detener");
        System.out.println("=====================================================");
    }

    /** Sirve la página web del grupo (carpeta web/): index.html, css/, js/, img/. */
    private static void paginaWeb(HttpExchange ex) throws IOException {
        String ruta = ex.getRequestURI().getPath();
        // El export de Next.js con trailingSlash guarda /admin/ como web/admin/index.html.
        if (ruta.equals("/")) ruta = "/index.html";
        else if (ruta.endsWith("/")) ruta = ruta + "index.html";

        // Nunca salir de la carpeta web/ (protección básica contra "../")
        File archivo = new File("web", ruta.substring(1)).getCanonicalFile();
        File carpetaWeb = new File("web").getCanonicalFile();
        boolean ok = archivo.getPath().startsWith(carpetaWeb.getPath()) && archivo.isFile();

        byte[] cuerpo;
        if (ok) {
            cuerpo = Files.readAllBytes(archivo.toPath());
        } else {
            cuerpo = "No encontrado".getBytes("UTF-8");
        }
        ex.getResponseHeaders().set("Content-Type", tipoDeContenido(ruta));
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
        return "text/plain; charset=UTF-8";
    }
}
