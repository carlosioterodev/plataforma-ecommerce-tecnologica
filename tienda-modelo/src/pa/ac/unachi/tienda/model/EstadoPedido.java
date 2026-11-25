package pa.ac.unachi.tienda.model;

/**
 * Estados del pedido EN LA TIENDA (no son los del cobro en PagaYa, aunque dependen de él):
 *
 *   ESPERANDO_PAGO --cobro PAGADO--> PAGADO --cliente cancela--> REEMBOLSADO
 *        |-- cobro RECHAZADO, VENCIDO o ANULADO --> CANCELADO
 *
 * Traducir los estados de otro sistema a los propios es parte del diseño de una integración.
 */
public enum EstadoPedido {
    ESPERANDO_PAGO,
    PAGADO,
    CANCELADO,
    REEMBOLSADO
}
