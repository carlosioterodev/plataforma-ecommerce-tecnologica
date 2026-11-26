package pa.ac.unachi.g6.controller;

import pa.ac.unachi.g6.http.ManejadorBase;
import pa.ac.unachi.g6.http.Peticion;
import pa.ac.unachi.g6.http.Respuesta;
import pa.ac.unachi.g6.http.Validador;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.service.ClienteService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Registro de clientes de G6 TechStore: la página web da de alta al cliente
 * con nombre, teléfono y PIN. El PIN viaja al SERVIDOR y se guarda hasheado;
 * la respuesta NUNCA lo devuelve.
 *
 * Contrato:
 *   POST /api/clientes            {nombre, telefono, pin} -> 201 {telefono, nombre, creadoEn}
 *   POST /api/clientes/login      {telefono, pin}         -> 200 {telefono, nombre, creadoEn}
 *   GET  /api/clientes/{telefono} -> 200 cliente sin credenciales
 *   GET  /api/clientes            -> 200 últimos 100 clientes
 *
 * Errores: 400 formato, 401 PIN/teléfono incorrectos, 409 teléfono repetido,
 * 404 cliente inexistente, 503 base de datos no disponible.
 */
public class ClienteController extends ManejadorBase {

    private final ClienteService servicio;

    public ClienteController(ClienteService servicio) {
        this.servicio = servicio;
    }

    @Override
    protected Respuesta atender(Peticion p) {
        List<String> s = p.getSegmentos();
        String m = p.getMetodo();
        if (s.size() < 2) return rutaNoEncontrada(p);

        if (s.size() == 2 && m.equals("POST")) return registrar(p);
        if (s.size() == 2 && m.equals("GET")) {
            List<Map<String, Object>> lista = new ArrayList<Map<String, Object>>();
            for (Cliente c : servicio.listar()) lista.add(c.aMapa());
            return Respuesta.ok(lista);
        }
        if (s.size() == 3 && s.get(2).equals("login") && m.equals("POST")) return login(p);
        if (s.size() == 3 && m.equals("GET")) {
            return Respuesta.ok(servicio.obtener(s.get(2)).aMapa());
        }
        return s.size() <= 3 ? metodoNoPermitido(p) : rutaNoEncontrada(p);
    }

    private Respuesta registrar(Peticion p) {
        Validador v = new Validador(p.cuerpoJson());
        String nombre = v.texto("nombre", 80);
        String telefono = v.telefono("telefono");
        String pin = v.pin("pin");
        v.terminar();                       // 400 con todos los errores de formato

        Cliente c = servicio.registrar(nombre, telefono, pin);
        return Respuesta.creado(c.aMapa(), p.urlBase() + "/api/clientes/" + c.getTelefono());
    }

    private Respuesta login(Peticion p) {
        Validador v = new Validador(p.cuerpoJson());
        String telefono = v.telefono("telefono");
        String pin = v.pin("pin");
        v.terminar();

        return Respuesta.ok(servicio.ingresar(telefono, pin).aMapa());
    }
}
