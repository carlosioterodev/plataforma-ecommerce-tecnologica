package pa.ac.unachi.tienda.exception;

/** HTTP 422 Unprocessable Entity. */
public class ReglaNegocioException extends ApiException {
    public ReglaNegocioException(String mensaje) {
        super(422, mensaje, null);
    }
}
