package pa.ac.unachi.tienda;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import pa.ac.unachi.tienda.controller.TiendaController;
import pa.ac.unachi.tienda.integracion.PagaYaCliente;
import pa.ac.unachi.tienda.repository.TiendaRepository;
import pa.ac.unachi.tienda.service.PedidoService;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.concurrent.Executors;
/**
 * TIENDA MODELO: ejemplo de comercio que cobra con PagaYa. Es la plantilla del proyecto de cada grupo.
 *
 *   [Página web de la Tienda] --HTTP--> [Servidor de la Tienda] --HTTP + X-Api-Key--> [PagaYa del docente]
 *        web/index.html                  esta aplicación (Java 8)                     pagaya-api.jar
 *
 * Uso:  java -jar tienda-modelo.jar      (lee tienda.properties)
 */
public class TiendaModelo {

    public static void main(String[] args) throws Exception {
        Properties cfg = new Properties();
        File archivo = new File(args.length > 0 ? args[0] : "tienda.properties");
        if (archivo.exists()) {
            try (InputStreamReader in = new InputStreamReader(new FileInputStream(archivo), StandardCharsets.UTF_8)) {
                cfg.load(in);
            }
        }
        int puerto = Integer.parseInt(cfg.getProperty("puerto", "8081").trim());
        String urlPagaYa = cfg.getProperty("pagaya.url", "http://localhost:8080").trim();
        String apiKey = cfg.getProperty("pagaya.apiKey", "").trim();
        if (apiKey.isEmpty()) {
            System.err.println("Falta pagaya.apiKey en tienda.properties (la entrega el docente).");
            System.exit(1);
        }

        // Capas: datos -> integración -> negocio -> presentación
        TiendaRepository repo = new TiendaRepository();
        PagaYaCliente pagaYa = new PagaYaCliente(urlPagaYa, apiKey);
        PedidoService servicio = new PedidoService(repo, pagaYa);

        HttpServer servidor = HttpServer.create(new InetSocketAddress("0.0.0.0", puerto), 0);
        servidor.createContext("/api/", new TiendaController(servicio, pagaYa));
        servidor.createContext("/", TiendaModelo::paginaWeb);
        servidor.setExecutor(Executors.newFixedThreadPool(8));
        servidor.start();

        System.out.println("==================================================");
        System.out.println(" Tienda Modelo en http://localhost:" + puerto);
        System.out.println(" Cobra con PagaYa en " + urlPagaYa + " (" + (pagaYa.disponible() ? "conectado" : "SIN RESPUESTA") + ")");
        System.out.println(" Ctrl+C para detener");
        System.out.println("==================================================");
    }

    /** Sirve la página web de la Tienda (web/index.html). */
    private static void paginaWeb(HttpExchange ex) throws java.io.IOException {
        File f = new File("web", "index.html");
        boolean raiz = ex.getRequestURI().getPath().equals("/");
        byte[] cuerpo = raiz && f.exists() ? Files.readAllBytes(f.toPath()) : "No encontrado".getBytes("UTF-8");
        ex.getResponseHeaders().set("Content-Type", raiz ? "text/html; charset=UTF-8" : "text/plain; charset=UTF-8");
        ex.sendResponseHeaders(raiz && f.exists() ? 200 : 404, cuerpo.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(cuerpo);
        }
    }
}
