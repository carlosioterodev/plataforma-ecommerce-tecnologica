package pa.ac.unachi.tienda.exception;

import java.util.ArrayList;
import java.util.List;

/**
 * Error que se convierte en una respuesta HTTP de la Tienda. Cada subclase fija su código:
 *   DatosInvalidosException       400  JSON mal formado o campo con formato incorrecto
 *   NoEncontradoException         404  el producto o pedido no existe
 *   ConflictoException            409  el pedido no admite esa acción en su estado actual
 *   ReglaNegocioException         422  rompe una regla (stock, teléfono sin cuenta PagaYa)
 *   ServicioNoDisponibleException 503  PagaYa no responde
 */
public class ApiException extends RuntimeException {

    private final int status;
    private final List<String> detalles;

    public ApiException(int status, String mensaje, List<String> detalles) {
        super(mensaje);
        this.status = status;
        this.detalles = detalles == null ? new ArrayList<String>() : detalles;
    }

    public int getStatus() { return status; }

    public List<String> getDetalles() { return detalles; }
}
