package pa.ac.unachi.g6.integracion;

/**
 * Error al hablar con PagaYa. status = código HTTP que respondió PagaYa, o 0 si no respondió.
 * Es una excepción "chequeada": el compilador obliga al servicio a decidir qué hacer con ella.
 */
public class ErrorPagaYa extends Exception {

    /** Mensaje único y sin detalles internos: la tienda no filtra errores de red al navegador. */
    public static final String MENSAJE_SIN_RESPUESTA =
            "El servicio de pagos PagaYa no está disponible. Reintente en unos minutos.";

    private final int status;

    public ErrorPagaYa(int status, String mensaje) {
        super(mensaje);
        this.status = status;
    }

    public ErrorPagaYa(int status, String mensaje, Throwable causa) {
        this(status, mensaje);
        initCause(causa);
    }

    public int getStatus() { return status; }

    public boolean sinRespuesta() { return status == 0; }
}
