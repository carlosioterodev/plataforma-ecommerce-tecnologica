package pa.ac.unachi.g6.exception;

/** HTTP 409 Conflict. */
public class ConflictoException extends ApiException {
    public ConflictoException(String mensaje) {
        super(409, mensaje, null);
    }
}
