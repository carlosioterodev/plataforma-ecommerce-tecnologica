package pa.ac.unachi.tienda.exception;

import java.util.List;

/** HTTP 400 Bad Request. */
public class DatosInvalidosException extends ApiException {
    public DatosInvalidosException(String mensaje, List<String> detalles) {
        super(400, mensaje, detalles);
    }
}
