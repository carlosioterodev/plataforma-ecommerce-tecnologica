package pa.ac.unachi.g6.repository;

import pa.ac.unachi.g6.exception.ConflictoException;
import pa.ac.unachi.g6.exception.ServicioNoDisponibleException;
import pa.ac.unachi.g6.model.Cliente;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/**
 * Capa de datos del registro de clientes (tabla cliente, ver sql/01-esquema.sql).
 * JDBC con PreparedStatement, igual que el resto del backend del Grupo 6.
 *
 * Guarda SOLAMENTE el hash del PIN y su sal: sin credenciales en claro en la BD.
 */
public class ClienteRepository {

    private final String url;
    private final String usuario;
    private final String clave;

    public ClienteRepository(String url, String usuario, String clave) {
        this.url = url;
        this.usuario = usuario;
        this.clave = clave;
    }

    private Connection conectar() throws SQLException {
        return DriverManager.getConnection(url, usuario, clave);
    }

    /** Alta del cliente. Un teléfono repetido es conflicto (409), no error 500. */
    public Cliente insertar(Cliente c, String pinHash, String salt) {
        String sql = "INSERT INTO cliente (telefono, nombre, email, pin_hash, salt) "
                + "VALUES (?, ?, ?, ?, ?) RETURNING creado_en";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, c.getTelefono());
            ps.setString(2, c.getNombre());
            ps.setString(3, c.getEmail());
            ps.setString(4, pinHash);
            ps.setString(5, salt);
            try (ResultSet rs = ps.executeQuery()) {
                String creado = rs.next() ? fecha(rs.getTimestamp("creado_en")) : null;
                return new Cliente(c.getTelefono(), c.getNombre(), c.getEmail(), creado, null, null);
            }
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                String detalle = e.getMessage() == null ? "" : e.getMessage();
                if (detalle.contains("email")) {
                    throw new ConflictoException("Ya existe un cliente registrado con ese correo");
                }
                throw new ConflictoException("Ya existe un cliente registrado con el teléfono " + c.getTelefono());
            }
            throw new ServicioNoDisponibleException("No se pudo registrar el cliente", e);
        }
    }

    /** Migración transparente de un hash legado (60000) al actual (120000). */
    public void actualizarHash(String telefono, String pinHash, String salt) {
        String sql = "UPDATE cliente SET pin_hash = ?, salt = ? WHERE telefono = ?";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, pinHash);
            ps.setString(2, salt);
            ps.setString(3, telefono);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo actualizar el hash del PIN", e);
        }
    }

    /** Devuelve el cliente con hash y sal para verificar el PIN, o null si no existe. */
    public Cliente buscar(String telefono) {
        String sql = "SELECT telefono, nombre, email, pin_hash, salt, creado_en FROM cliente WHERE telefono = ?";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, telefono);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new Cliente(rs.getString("telefono"), rs.getString("nombre"),
                        rs.getString("email"), fecha(rs.getTimestamp("creado_en")),
                        rs.getString("pin_hash"), rs.getString("salt"));
            }
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo consultar el cliente", e);
        }
    }

    public List<Cliente> listar() {
        List<Cliente> lista = new ArrayList<Cliente>();
        String sql = "SELECT telefono, nombre, email, creado_en FROM cliente ORDER BY creado_en DESC LIMIT 100";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lista.add(new Cliente(rs.getString("telefono"), rs.getString("nombre"),
                        rs.getString("email"), fecha(rs.getTimestamp("creado_en")), null, null));
            }
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo listar los clientes", e);
        }
        return lista;
    }

    private static String fecha(Timestamp t) {
        return t == null ? null : t.toLocalDateTime().withNano(0).toString();
    }
}
