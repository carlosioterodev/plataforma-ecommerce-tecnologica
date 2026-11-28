package pa.ac.unachi.tienda.exception;

/** HTTP 503 Service Unavailable: un servicio del que dependemos (PagaYa) no responde. */
public class ServicioNoDisponibleException extends ApiException {
    public ServicioNoDisponibleException(String mensaje, Throwable causa) {
        super(503, mensaje, null);
        initCause(causa);
    }
}
