package pa.ac.unachi.tienda.model;

import pa.ac.unachi.tienda.util.Json;

import java.math.BigDecimal;
import java.util.Map;

/** Producto del catálogo. Cada grupo reemplaza esta clase por la de su negocio (menú, boleto, membresía...). */
public class Producto {

    private final long id;
    private final String nombre;
    private final BigDecimal precio;
    private int stock;

    public Producto(long id, String nombre, BigDecimal precio, int stock) {
        this.id = id;
        this.nombre = nombre;
        this.precio = precio;
        this.stock = stock;
    }

    public Map<String, Object> aMapa() {
        return Json.mapa("id", id, "nombre", nombre, "precio", precio, "stock", stock);
    }

    public long getId() { return id; }
    public String getNombre() { return nombre; }
    public BigDecimal getPrecio() { return precio; }
    public int getStock() { return stock; }
    public void setStock(int stock) { this.stock = stock; }
}
