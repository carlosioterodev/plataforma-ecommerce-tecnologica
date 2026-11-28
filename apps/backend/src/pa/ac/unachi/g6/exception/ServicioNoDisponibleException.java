package pa.ac.unachi.g6.exception;

/** HTTP 503 Service Unavailable: un servicio del que dependemos (PagaYa, la BD) no responde. */
public class ServicioNoDisponibleException extends ApiException {
    public ServicioNoDisponibleException(String mensaje, Throwable causa) {
        super(503, mensaje, null);
        initCause(causa);
    }
}
