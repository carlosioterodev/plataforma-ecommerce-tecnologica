package pa.ac.unachi.tienda.exception;

/** HTTP 404 Not Found. */
public class NoEncontradoException extends ApiException {
    public NoEncontradoException(String mensaje) {
        super(404, mensaje, null);
    }
}
