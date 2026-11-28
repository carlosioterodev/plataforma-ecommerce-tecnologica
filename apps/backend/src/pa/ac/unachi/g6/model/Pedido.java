package pa.ac.unachi.g6.model;

import pa.ac.unachi.g6.util.Json;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Pedido de la tienda G6. Guarda el id del cobro de PagaYa para poder
 * consultar (polling) si el cliente ya lo aprobó en su billetera.
 *
 * El estado del pedido ESPEJA el estado del cobro en PagaYa (contrato):
 *   PENDIENTE | PAGADO | RECHAZADO | ANULADO | VENCIDO | REEMBOLSADO
 */
public class Pedido {

    private Long id;
    private final String telefono;
    private final String nombre;
    private final String descripcion;
    private final String referencia;
    private BigDecimal monto;
    private final String detalle;
    private String estado;
    private Long cobroId;           // id del cobro en PagaYa
    private String venceEn;         // hora límite para aprobar en la billetera
    private String creadoEn;

    public Pedido(String telefono, String nombre, String descripcion, String referencia,
                  BigDecimal monto, String detalle) {
        this.telefono = telefono;
        this.nombre = nombre;
        this.descripcion = descripcion;
        this.referencia = referencia;
        this.monto = monto;
        this.detalle = detalle;
        this.estado = "PENDIENTE";
    }

    /** Respuesta del POST /api/pedidos (contrato asumido con el frontend). */
    public Map<String, Object> aMapaCreacion() {
        return Json.mapa("id", id, "estado", estado, "monto", monto,
                "cobroPagaYa", cobroId, "venceEn", venceEn, "referencia", referencia);
    }

    /** Respuesta del GET /api/pedidos/{id}: {id, estado, monto} + datos de apoyo. */
    public Map<String, Object> aMapa() {
        return Json.mapa("id", id, "estado", estado, "monto", monto,
                "referencia", referencia, "cobroPagaYa", cobroId, "venceEn", venceEn,
                "creadoEn", creadoEn);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTelefono() { return telefono; }
    public String getNombre() { return nombre; }
    public String getDescripcion() { return descripcion; }
    public String getReferencia() { return referencia; }
    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }
    public String getDetalle() { return detalle; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public Long getCobroId() { return cobroId; }
    public void setCobroId(Long cobroId) { this.cobroId = cobroId; }
    public String getVenceEn() { return venceEn; }
    public void setVenceEn(String venceEn) { this.venceEn = venceEn; }
    public String getCreadoEn() { return creadoEn; }
    public void setCreadoEn(String creadoEn) { this.creadoEn = creadoEn; }
}
