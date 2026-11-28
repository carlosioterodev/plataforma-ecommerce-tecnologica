package pa.ac.unachi.tienda.model;

import pa.ac.unachi.tienda.util.Json;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Pedido de un cliente. Guarda el id del cobro de PagaYa para poder consultar si ya se pagó. */
public class Pedido {

    /** Una línea del pedido: producto, cantidad y precio en el momento de comprar. */
    public static class Linea {
        public final long productoId;
        public final String nombre;
        public final int cantidad;
        public final BigDecimal precioUnitario;

        public Linea(long productoId, String nombre, int cantidad, BigDecimal precioUnitario) {
            this.productoId = productoId;
            this.nombre = nombre;
            this.cantidad = cantidad;
            this.precioUnitario = precioUnitario;
        }

        public BigDecimal subtotal() {
            return precioUnitario.multiply(BigDecimal.valueOf(cantidad));
        }
    }

    private Long id;
    private final String telefonoCliente;
    private final List<Linea> lineas;
    private final LocalDateTime creadoEn;
    private EstadoPedido estado = EstadoPedido.ESPERANDO_PAGO;
    private Long cobroId;           // id del cobro en PagaYa
    private String pagoVenceEn;     // hora límite para aprobar en la billetera

    public Pedido(String telefonoCliente, List<Linea> lineas, LocalDateTime creadoEn) {
        this.telefonoCliente = telefonoCliente;
        this.lineas = new ArrayList<Linea>(lineas);
        this.creadoEn = creadoEn;
    }

    public BigDecimal total() {
        BigDecimal t = BigDecimal.ZERO;
        for (Linea l : lineas) t = t.add(l.subtotal());
        return t.setScale(2);
    }

    /** Texto corto para el cobro en PagaYa, ej. "2 x Mouse, 1 x Teclado". */
    public String descripcion() {
        StringBuilder sb = new StringBuilder();
        for (Linea l : lineas) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(l.cantidad).append(" x ").append(l.nombre);
        }
        return sb.length() > 120 ? sb.substring(0, 117) + "..." : sb.toString();
    }

    public Map<String, Object> aMapa() {
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        for (Linea l : lineas) {
            items.add(Json.mapa("productoId", l.productoId, "nombre", l.nombre, "cantidad", l.cantidad,
                    "precioUnitario", l.precioUnitario, "subtotal", l.subtotal()));
        }
        return Json.mapa("id", id, "telefonoCliente", telefonoCliente, "items", items, "total", total(),
                "estado", estado.name(), "cobroPagaYa", cobroId, "pagoVenceEn", pagoVenceEn,
                "creadoEn", creadoEn.toString());
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTelefonoCliente() { return telefonoCliente; }
    public List<Linea> getLineas() { return Collections.unmodifiableList(lineas); }
    public EstadoPedido getEstado() { return estado; }
    public void setEstado(EstadoPedido estado) { this.estado = estado; }
    public Long getCobroId() { return cobroId; }
    public void setCobroId(Long cobroId) { this.cobroId = cobroId; }
    public void setPagoVenceEn(String pagoVenceEn) { this.pagoVenceEn = pagoVenceEn; }
}
