package pa.ac.unachi.tienda.integracion;

/**
 * Error al hablar con PagaYa. status = código HTTP que respondió PagaYa, o 0 si no respondió.
 * Es una excepción "chequeada": el compilador obliga al servicio a decidir qué hacer con ella.
 */
public class ErrorPagaYa extends Exception {

    private final int status;

    public ErrorPagaYa(int status, String mensaje) {
        super(mensaje);
        this.status = status;
    }

    public int getStatus() { return status; }

    public boolean sinRespuesta() { return status == 0; }
}
