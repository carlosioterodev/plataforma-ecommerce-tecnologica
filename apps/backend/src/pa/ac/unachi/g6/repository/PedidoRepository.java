package pa.ac.unachi.g6.repository;

import pa.ac.unachi.g6.exception.NoEncontradoException;
import pa.ac.unachi.g6.exception.ReglaNegocioException;
import pa.ac.unachi.g6.exception.ServicioNoDisponibleException;
import pa.ac.unachi.g6.model.ItemPedido;
import pa.ac.unachi.g6.model.Pedido;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Capa de datos de G6 TechStore sobre PostgreSQL (JDBC con PreparedStatement).
 * Tablas: pedido, producto y linea_pedido (ver sql/01-esquema.sql).
 *
 * La regla propia del negocio (stock reservado mientras espera el pago y
 * devuelto si no se completa) se aplica AQUÍ, en transacciones: el cambio de
 * estado del pedido y el movimiento de inventario ocurren juntos o no ocurren.
 */
public class PedidoRepository {

    private static final String COLUMNAS = "id, telefono, nombre, descripcion, referencia, monto, "
            + "detalle, cobro_id, estado, creado_en, vence_en";

    private final String url;
    private final String usuario;
    private final String clave;

    public PedidoRepository(String url, String usuario, String clave) {
        this.url = url;
        this.usuario = usuario;
        this.clave = clave;
    }

    private Connection conectar() throws SQLException {
        return DriverManager.getConnection(url, usuario, clave);
    }

    /** Compatibilidad con pedidos sin líneas (flujo anterior del taller). */
    public Pedido insertar(Pedido p) {
        return insertar(p, Collections.<ItemPedido>emptyList());
    }

    /**
     * Inserta el pedido, sus líneas y RESERVA el stock en una sola transacción.
     * Si no hay unidades disponibles, hace rollback y el pedido no se crea.
     */
    public Pedido insertar(Pedido p, List<ItemPedido> items) {
        String sql = "INSERT INTO pedido (telefono, nombre, descripcion, referencia, monto, detalle, estado) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'PENDIENTE') RETURNING id, creado_en";
        Connection con = null;
        try {
            con = conectar();
            con.setAutoCommit(false);
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, p.getTelefono());
                ps.setString(2, p.getNombre());
                ps.setString(3, p.getDescripcion());
                ps.setString(4, p.getReferencia());
                ps.setBigDecimal(5, p.getMonto());
                ps.setString(6, p.getDetalle());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        p.setId(rs.getLong("id"));
                        Timestamp t = rs.getTimestamp("creado_en");
                        p.setCreadoEn(t == null ? null : t.toLocalDateTime().withNano(0).toString());
                    }
                }
            }
            for (ItemPedido item : items) {
                String reserva = "UPDATE producto SET reservado = reservado + ? "
                        + "WHERE id = ? AND (stock - reservado) >= ?";
                try (PreparedStatement ps = con.prepareStatement(reserva)) {
                    ps.setInt(1, item.getCantidad());
                    ps.setLong(2, item.getProductoId());
                    ps.setInt(3, item.getCantidad());
                    if (ps.executeUpdate() != 1) {
                        throw new ReglaNegocioException("Stock insuficiente para el producto "
                                + item.getProductoId() + " al reservar el pedido");
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO linea_pedido (pedido_id, producto_id, cantidad, precio_unitario) "
                                + "VALUES (?, ?, ?, ?)")) {
                    ps.setLong(1, p.getId());
                    ps.setLong(2, item.getProductoId());
                    ps.setInt(3, item.getCantidad());
                    ps.setBigDecimal(4, item.getPrecioUnitario());
                    ps.executeUpdate();
                }
            }
            con.commit();
            return p;
        } catch (SQLException e) {
            rollback(con);
            throw noDisponible(e);
        } catch (RuntimeException e) {
            rollback(con);
            throw e;
        } finally {
            cerrar(con);
        }
    }

    public void asignarCobro(long pedidoId, Long cobroId, String venceEn) {
        String sql = "UPDATE pedido SET cobro_id = ?, vence_en = ? WHERE id = ?";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            if (cobroId == null) ps.setNull(1, java.sql.Types.BIGINT); else ps.setLong(1, cobroId);
            ps.setString(2, venceEn);
            ps.setLong(3, pedidoId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    public void cambiarEstado(long pedidoId, String estado) {
        String sql = "UPDATE pedido SET estado = ? WHERE id = ?";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, estado);
            ps.setLong(2, pedidoId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /**
     * Cambia el estado del pedido y ajusta el inventario en la MISMA transacción.
     * Devuelve true si aplicó la transición; false si el pedido ya estaba en ese
     * estado o si la transición no corresponde (evita doble cobro de stock).
     *
     *   PENDIENTE -> PAGADO                 libera la reserva Y descuenta stock
     *   PENDIENTE -> RECHAZADO/VENCIDO/ANULADO   libera la reserva
     *   PAGADO    -> REEMBOLSADO            devuelve stock al inventario
     */
    public boolean aplicarEstado(long pedidoId, String estadoNuevo) {
        Connection con = null;
        try {
            con = conectar();
            con.setAutoCommit(false);
            boolean aplicado = aplicarEstado(con, pedidoId, estadoNuevo);
            if (aplicado) con.commit(); else con.rollback();
            return aplicado;
        } catch (SQLException e) {
            rollback(con);
            throw noDisponible(e);
        } catch (RuntimeException e) {
            rollback(con);
            throw e;
        } finally {
            cerrar(con);
        }
    }

    /**
     * Abre una transacción y BLOQUEA la fila del pedido con SELECT ... FOR UPDATE.
     * La transacción sigue abierta mientras el servicio llama a PagaYa: así un
     * segundo intento de anular/reembolsar espera y ve el estado ya cambiado,
     * en vez de disparar un segundo reembolso.
     */
    public BloqueoPedido bloquear(long pedidoId) {
        Connection con = null;
        try {
            con = conectar();
            con.setAutoCommit(false);
            Pedido pedido;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT " + COLUMNAS + " FROM pedido WHERE id = ? FOR UPDATE")) {
                ps.setLong(1, pedidoId);
                try (ResultSet rs = ps.executeQuery()) {
                    pedido = rs.next() ? mapear(rs) : null;
                }
            }
            if (pedido == null) throw new NoEncontradoException("No existe el pedido " + pedidoId);
            return new BloqueoPedido(con, pedido);
        } catch (SQLException e) {
            rollback(con);
            cerrar(con);
            throw noDisponible(e);
        } catch (RuntimeException e) {
            rollback(con);
            cerrar(con);
            throw e;
        }
    }

    /** Transacción con la fila del pedido bloqueada. Cerrar SIEMPRE en finally. */
    public final class BloqueoPedido implements AutoCloseable {

        private final Connection con;
        private final Pedido pedido;
        private boolean cerrado;

        private BloqueoPedido(Connection con, Pedido pedido) {
            this.con = con;
            this.pedido = pedido;
        }

        public Pedido pedido() {
            return pedido;
        }

        /** Cambia el estado y ajusta el stock con LA MISMA conexión bloqueada. */
        public boolean aplicarEstado(String estadoNuevo) {
            boolean aplicado;
            try {
                aplicado = PedidoRepository.aplicarEstado(con, pedido.getId(), estadoNuevo);
            } catch (SQLException e) {
                throw noDisponible(e);
            }
            if (aplicado) pedido.setEstado(estadoNuevo);
            return aplicado;
        }

        /** Confirma la transacción; el cierre posterior solo libera la conexión. */
        public void confirmar() {
            try {
                con.commit();
            } catch (SQLException e) {
                throw noDisponible(e);
            }
        }

        @Override
        public void close() {
            if (cerrado) return;
            cerrado = true;
            rollback(con);
            cerrar(con);
        }
    }

    /** Sin commit: los llama quien ya tiene la fila bloqueada en su conexión. */
    private static boolean aplicarEstado(Connection con, long pedidoId, String estadoNuevo) throws SQLException {
        String actual;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT estado FROM pedido WHERE id = ? FOR UPDATE")) {
            ps.setLong(1, pedidoId);
            try (ResultSet rs = ps.executeQuery()) {
                actual = rs.next() ? rs.getString("estado") : null;
            }
        }
        if (actual == null) throw new NoEncontradoException("No existe el pedido " + pedidoId);
        if (actual.equals(estadoNuevo) || !transicionValida(actual, estadoNuevo)) return false;

        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE pedido SET estado = ? WHERE id = ?")) {
            ps.setString(1, estadoNuevo);
            ps.setLong(2, pedidoId);
            ps.executeUpdate();
        }

        for (ItemPedido item : lineas(con, pedidoId)) {
            moverStock(con, item, estadoNuevo);
        }
        return true;
    }

    private static boolean transicionValida(String actual, String nuevo) {
        if ("PENDIENTE".equals(actual)) {
            return "PAGADO".equals(nuevo) || "RECHAZADO".equals(nuevo)
                    || "VENCIDO".equals(nuevo) || "ANULADO".equals(nuevo);
        }
        return "PAGADO".equals(actual) && "REEMBOLSADO".equals(nuevo);
    }

    private static List<ItemPedido> lineas(Connection con, long pedidoId) throws SQLException {
        List<ItemPedido> lista = new ArrayList<ItemPedido>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT producto_id, cantidad FROM linea_pedido WHERE pedido_id = ?")) {
            ps.setLong(1, pedidoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ItemPedido(rs.getLong("producto_id"), rs.getInt("cantidad")));
                }
            }
        }
        return lista;
    }

    private static void moverStock(Connection con, ItemPedido item, String estado) throws SQLException {
        String sql;
        int changes;
        if ("PAGADO".equals(estado)) {
            sql = "UPDATE producto SET stock = stock - ?, reservado = reservado - ? "
                    + "WHERE id = ? AND stock >= ? AND reservado >= ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, item.getCantidad());
                ps.setInt(2, item.getCantidad());
                ps.setLong(3, item.getProductoId());
                ps.setInt(4, item.getCantidad());
                ps.setInt(5, item.getCantidad());
                changes = ps.executeUpdate();
            }
        } else if ("REEMBOLSADO".equals(estado)) {
            sql = "UPDATE producto SET stock = stock + ? WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, item.getCantidad());
                ps.setLong(2, item.getProductoId());
                changes = ps.executeUpdate();
            }
        } else {
            sql = "UPDATE producto SET reservado = reservado - ? WHERE id = ? AND reservado >= ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, item.getCantidad());
                ps.setLong(2, item.getProductoId());
                ps.setInt(3, item.getCantidad());
                changes = ps.executeUpdate();
            }
        }
        if (changes != 1) {
            throw new ReglaNegocioException("No se pudo ajustar el inventario del producto "
                    + item.getProductoId() + " al pasar a " + estado);
        }
    }

    public Pedido buscar(long id) {
        String sql = "SELECT " + COLUMNAS + " FROM pedido WHERE id = ?";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /** Pedidos más recientes primero (para el panel de ventas del grupo). */
    public List<Pedido> listar() {
        String sql = "SELECT " + COLUMNAS + " FROM pedido ORDER BY id DESC LIMIT 100";
        List<Pedido> lista = new ArrayList<Pedido>();
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) lista.add(mapear(rs));
            return lista;
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /** Listado del CRM con líneas y metadata de factura ya cargadas. */
    public List<Pedido> listarDetallado() {
        String sql = "SELECT " + COLUMNAS + " FROM pedido ORDER BY id DESC LIMIT 100";
        try (Connection con = conectar()) {
            List<Pedido> lista = new ArrayList<Pedido>();
            try (PreparedStatement ps = con.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(mapear(rs));
            }
            for (Pedido pedido : lista) pedido.setItems(lineasDetalle(con, pedido.getId()));
            return lista;
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /**
     * Historial del cliente autenticado. El teléfono SIEMPRE viene de la sesión;
     * la comparación se hace en SQL con PreparedStatement, nunca desde la URL.
     */
    public List<Pedido> listarPorTelefono(String telefono) {
        if (telefono == null || telefono.trim().isEmpty()) return Collections.<Pedido>emptyList();
        String sql = "SELECT " + COLUMNAS + " FROM pedido WHERE telefono = ? ORDER BY id DESC";
        try (Connection con = conectar()) {
            List<Pedido> lista = new ArrayList<Pedido>();
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, telefono.trim());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) lista.add(mapear(rs));
                }
            }
            for (Pedido pedido : lista) pedido.setItems(lineasDetalle(con, pedido.getId()));
            return lista;
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /** Líneas de un pedido concreto (para la factura digital). */
    public List<ItemPedido> listarItems(long pedidoId) {
        try (Connection con = conectar()) {
            return lineasDetalle(con, pedidoId);
        } catch (SQLException e) {
            throw noDisponible(e);
        }
    }

    /** Líneas con nombre/marca del catálogo y PRECIO guardado en el pedido. */
    private static List<ItemPedido> lineasDetalle(Connection con, long pedidoId) throws SQLException {
        String sql = "SELECT lp.producto_id, lp.cantidad, lp.precio_unitario, p.nombre, p.marca "
                + "FROM linea_pedido lp LEFT JOIN producto p ON p.id = lp.producto_id "
                + "WHERE lp.pedido_id = ? ORDER BY lp.producto_id";
        List<ItemPedido> lista = new ArrayList<ItemPedido>();
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, pedidoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ItemPedido item = new ItemPedido(rs.getLong("producto_id"), rs.getInt("cantidad"));
                    item.setNombre(rs.getString("nombre"));
                    item.setMarca(rs.getString("marca"));
                    item.setPrecioUnitario(rs.getBigDecimal("precio_unitario"));
                    lista.add(item);
                }
            }
        }
        return lista;
    }

    private static Pedido mapear(ResultSet rs) throws SQLException {
        Pedido p = new Pedido(
                rs.getString("telefono"),
                rs.getString("nombre"),
                rs.getString("descripcion"),
                rs.getString("referencia"),
                rs.getBigDecimal("monto"),
                rs.getString("detalle"));
        p.setId(rs.getLong("id"));
        p.setEstado(rs.getString("estado"));
        long cobro = rs.getLong("cobro_id");
        p.setCobroId(rs.wasNull() ? null : cobro);
        p.setVenceEn(rs.getString("vence_en"));
        Timestamp t = rs.getTimestamp("creado_en");
        p.setCreadoEn(t == null ? null : t.toLocalDateTime().withNano(0).toString());
        return p;
    }

    private static void rollback(Connection con) {
        if (con == null) return;
        try { con.rollback(); } catch (SQLException ignorado) { /* nada que revertir */ }
    }

    private static void cerrar(Connection con) {
        if (con == null) return;
        try { con.close(); } catch (SQLException ignorado) { /* se cierra solo */ }
    }

    private static ServicioNoDisponibleException noDisponible(SQLException e) {
        System.err.println("Error de base de datos: " + e.getMessage());
        return new ServicioNoDisponibleException("La base de datos de la tienda no responde. Intente en unos minutos.", e);
    }
}
