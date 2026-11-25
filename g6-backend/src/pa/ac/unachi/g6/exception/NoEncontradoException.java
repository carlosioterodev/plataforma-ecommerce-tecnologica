package pa.ac.unachi.g6.exception;

/** HTTP 404 Not Found. */
public class NoEncontradoException extends ApiException {
    public NoEncontradoException(String mensaje) {
        super(404, mensaje, null);
    }
}
