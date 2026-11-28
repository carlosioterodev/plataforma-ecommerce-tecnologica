package pa.ac.unachi.tienda.repository;

import pa.ac.unachi.tienda.model.Pedido;
import pa.ac.unachi.tienda.model.Producto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Capa de datos de la Tienda, EN MEMORIA para que el modelo sea fácil de ejecutar.
 * En el proyecto (y en el eje 4) cada grupo la reemplaza por tablas propias en MySQL/MariaDB,
 * con la misma estructura de repositorio JDBC que usa PagaYa.
 */
public class TiendaRepository {

    private final Map<Long, Producto> productos = new TreeMap<Long, Producto>();
    private final Map<Long, Pedido> pedidos = new TreeMap<Long, Pedido>();
    private long siguientePedido = 1;

    public TiendaRepository() {
        agregar(new Producto(1, "Mouse inalámbrico", new BigDecimal("12.50"), 10));
        agregar(new Producto(2, "Teclado USB", new BigDecimal("18.00"), 5));
        agregar(new Producto(3, "Memoria USB 64 GB", new BigDecimal("9.75"), 20));
        agregar(new Producto(4, "Audífonos con micrófono", new BigDecimal("24.90"), 3));
        agregar(new Producto(5, "Cable HDMI 2 m", new BigDecimal("6.25"), 15));
    }

    private void agregar(Producto p) {
        productos.put(p.getId(), p);
    }

    public synchronized List<Producto> productos() {
        return new ArrayList<Producto>(productos.values());
    }

    public synchronized Producto producto(long id) {
        return productos.get(id);
    }

    public synchronized Pedido guardar(Pedido pedido) {
        if (pedido.getId() == null) pedido.setId(siguientePedido++);
        pedidos.put(pedido.getId(), pedido);
        return pedido;
    }

    public synchronized Pedido pedido(long id) {
        return pedidos.get(id);
    }

    public synchronized List<Pedido> pedidos() {
        List<Pedido> lista = new ArrayList<Pedido>(pedidos.values());
        java.util.Collections.reverse(lista); // más reciente primero
        return lista;
    }
}
