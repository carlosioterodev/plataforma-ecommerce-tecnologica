package pa.ac.unachi.g6.exception;

/** HTTP 422 Unprocessable Entity. */
public class ReglaNegocioException extends ApiException {
    public ReglaNegocioException(String mensaje) {
        super(422, mensaje, null);
    }
}
