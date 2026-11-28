package pa.ac.unachi.g6.exception;

/** HTTP 401 Unauthorized: credenciales de cliente incorrectas. */
public class NoAutorizadoException extends ApiException {
    public NoAutorizadoException(String mensaje) {
        super(401, mensaje, null);
    }
}
