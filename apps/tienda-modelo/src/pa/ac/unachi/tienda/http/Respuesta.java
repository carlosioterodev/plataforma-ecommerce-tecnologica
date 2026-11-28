package pa.ac.unachi.tienda.http;

import java.util.LinkedHashMap;
import java.util.Map;

/** Lo que el controlador devuelve: código HTTP, cuerpo (se convertirá a JSON) y cabeceras opcionales. */
public class Respuesta {

    final int status;
    final Object cuerpo;
    final Map<String, String> cabeceras = new LinkedHashMap<String, String>();

    private Respuesta(int status, Object cuerpo) {
        this.status = status;
        this.cuerpo = cuerpo;
    }

    /** 200 OK con cuerpo. */
    public static Respuesta ok(Object cuerpo) {
        return new Respuesta(200, cuerpo);
    }

    /** 201 Created: el recurso nuevo y la URL donde se puede consultar. */
    public static Respuesta creado(Object cuerpo, String location) {
        return new Respuesta(201, cuerpo).conCabecera("Location", location);
    }

    /** Cualquier código con cuerpo (lo usa ManejadorBase para los errores). */
    static Respuesta conStatus(int status, Object cuerpo) {
        return new Respuesta(status, cuerpo);
    }

    /** Agrega una cabecera a la respuesta. */
    public Respuesta conCabecera(String nombre, String valor) {
        cabeceras.put(nombre, valor);
        return this;
    }
}
