package pa.ac.unachi.g6.repository;

import pa.ac.unachi.g6.exception.ReglaNegocioException;
import pa.ac.unachi.g6.exception.ServicioNoDisponibleException;
import pa.ac.unachi.g6.model.ItemPedido;
import pa.ac.unachi.g6.util.Json;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Capa de datos del INVENTARIO de G6 TechStore (regla propia del negocio).
 *
 * stock       = unidades físicas en el local.
 * reservado   = unidades apartadas mientras el cobro está PENDIENTE.
 * disponible  = stock - reservado (lo que ve el cliente).
 *
 * Nunca se copian saldos ni datos de cuentas de PagaYa: solo nuestro inventario.
 */
public class InventarioRepository {

    private final String url;
    private final String usuario;
    private final String clave;

    public InventarioRepository(String url, String usuario, String clave) {
        this.url = url;
        this.usuario = usuario;
        this.clave = clave;
    }

    private Connection conectar() throws SQLException {
        return DriverManager.getConnection(url, usuario, clave);
    }

    /** Catálogo que consume la página: incluye disponible y la alerta de stock bajo. */
    public List<Map<String, Object>> listarProductos() {
        return listarProductos(null);
    }

    /**
     * Catálogo filtrado por marca (búsqueda insensible a mayúsculas). Cuando
     * {@code marca} es {@code null} o vacía devuelve todos los productos.
     */
    public List<Map<String, Object>> listarProductos(String marca) {
        boolean filtro = marca != null && !marca.trim().isEmpty();
        String sql = "SELECT id, nombre, marca, precio, (stock - reservado) AS disponible, "
                + "stock, reservado, umbral_alerta, rating, categoria, tipo "
                + "FROM producto"
                + (filtro ? " WHERE marca ILIKE ?" : "")
                + " ORDER BY id";
        List<Map<String, Object>> lista = new ArrayList<Map<String, Object>>();
        try (Connection con = conectar();
             PreparedStatement ps = con.prepareStatement(sql)) {
            if (filtro) ps.setString(1, "%" + marca.trim() + "%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int disponible = rs.getInt("disponible");
                    int umbral = rs.getInt("umbral_alerta");
                    lista.add(Json.mapa(
                            "id", rs.getLong("id"),
                            "nombre", rs.getString("nombre"),
                            "marca", rs.getString("marca"),
                            "precio", rs.getBigDecimal("precio").setScale(2),
                            "stock", disponible,
                            "stockTotal", rs.getInt("stock"),
                            "reservado", rs.getInt("reservado"),
                            "stockBajo", disponible <= umbral,
                            "umbralAlerta", umbral,
                            "rating", rs.getBigDecimal("rating"),
                            "categoria", rs.getString("categoria"),
                            "tipo", rs.getString("tipo")));
                }
            }
            return lista;
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /** Marcas presentes en el inventario con su cantidad de productos. */
    public List<Map<String, Object>> listarMarcas() {
        String sql = "SELECT marca, COUNT(*) AS cantidad FROM producto GROUP BY marca ORDER BY marca";
        List<Map<String, Object>> lista = new ArrayList<Map<String, Object>>();
        try (Connection con = conectar();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String m = rs.getString("marca");
                lista.add(Json.mapa(
                        "marca", m,
                        "cantidad", rs.getInt("cantidad"),
                        "logo", m.toLowerCase().replaceAll("[^a-z0-9]", "")));
            }
            return lista;
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /**
     * Valida los items del carrito y les asigna el precio REAL de nuestra base.
     * Une productos repetidos y devuelve una lista lista para reservar.
     */
    public List<ItemPedido> prepararItems(List<ItemPedido> solicitados) {
        String sql = "SELECT nombre, marca, precio, (stock - reservado) AS disponible FROM producto WHERE id = ?";
        Map<Long, ItemPedido> unidos = new LinkedHashMap<Long, ItemPedido>();
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            for (ItemPedido item : solicitados) {
                if (item.getProductoId() <= 0 || item.getCantidad() <= 0) {
                    throw new ReglaNegocioException("Cada producto debe tener un id y una cantidad mayor que 0");
                }
                ps.setLong(1, item.getProductoId());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new ReglaNegocioException("El producto " + item.getProductoId() + " ya no está disponible");
                    }
                    String nombre = rs.getString("nombre");
                    String marca = rs.getString("marca");
                    BigDecimal precio = rs.getBigDecimal("precio").setScale(2);
                    int disponible = rs.getInt("disponible");

                    ItemPedido previo = unidos.get(item.getProductoId());
                    int cantidadTotal = item.getCantidad() + (previo == null ? 0 : previo.getCantidad());
                    if (cantidadTotal > disponible) {
                        throw new ReglaNegocioException("Stock insuficiente para " + marca + " " + nombre
                                + " (quedan " + disponible + " unidades)");
                    }
                    ItemPedido finalItem = new ItemPedido(item.getProductoId(), cantidadTotal);
                    finalItem.setNombre(nombre);
                    finalItem.setMarca(marca);
                    finalItem.setPrecioUnitario(precio);
                    unidos.put(item.getProductoId(), finalItem);
                }
            }
            return new ArrayList<ItemPedido>(unidos.values());
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    private static ServicioNoDisponibleException noDisponible(SQLException e) {
        System.err.println("Error de inventario: " + e.getMessage());
        return new ServicioNoDisponibleException("El inventario de la tienda no responde. Intente en unos minutos.", e);
    }
}
