package pa.ac.unachi.g6.model;

import pa.ac.unachi.g6.util.Json;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Línea de un pedido de G6 TechStore. El precio SIEMPRE se toma de la base de datos
 * del comercio, nunca del navegador: es parte de la regla propia del negocio.
 */
public class ItemPedido {

    private final long productoId;
    private int cantidad;
    private String nombre;
    private String marca;
    private BigDecimal precioUnitario;

    public ItemPedido(long productoId, int cantidad) {
        this.productoId = productoId;
        this.cantidad = cantidad;
    }

    public long getProductoId() { return productoId; }
    public int getCantidad() { return cantidad; }
    public String getNombre() { return nombre; }
    public String getMarca() { return marca; }
    public BigDecimal getPrecioUnitario() { return precioUnitario; }

    public void setCantidad(int cantidad) { this.cantidad = cantidad; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public void setMarca(String marca) { this.marca = marca; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }

    /** Subtotal con el precio del servidor, escalado a 2 decimales (dinero). */
    public BigDecimal subtotal() {
        if (precioUnitario == null) return BigDecimal.ZERO;
        return precioUnitario.multiply(BigDecimal.valueOf(cantidad)).setScale(2);
    }

    public Map<String, Object> aMapa() {
        return Json.mapa("productoId", productoId, "nombre", nombre, "marca", marca,
                "cantidad", cantidad, "precioUnitario", precioUnitario, "subtotal", subtotal());
    }
}
