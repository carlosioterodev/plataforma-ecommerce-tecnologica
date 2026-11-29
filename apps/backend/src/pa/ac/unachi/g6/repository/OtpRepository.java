package pa.ac.unachi.g6.repository;

import pa.ac.unachi.g6.exception.ServicioNoDisponibleException;
import pa.ac.unachi.g6.model.OtpCodigo;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * Capa de datos de códigos OTP (tabla otp_codigo, ver sql/01-esquema.sql).
 * JDBC con PreparedStatement, igual que el resto del backend del Grupo 6.
 *
 * Guarda SOLO el hash PBKDF2 del código y su sal: nunca el código en claro.
 */
public class OtpRepository {

    private final String url;
    private final String usuario;
    private final String clave;

    public OtpRepository(String url, String usuario, String clave) {
        this.url = url;
        this.usuario = usuario;
        this.clave = clave;
    }

    private Connection conectar() throws SQLException {
        return DriverManager.getConnection(url, usuario, clave);
    }

    /**
     * Invalida los códigos anteriores del mismo canal y guarda uno nuevo.
     * Ambas sentencias van en una sola transacción para que nunca queden dos
     * códigos vigentes a la vez.
     */
    public OtpCodigo insertar(String telefono, String canal, String codigoHash,
                              String salt, LocalDateTime expiraEn) {
        try (Connection con = conectar()) {
            boolean autoCommit = con.getAutoCommit();
            try {
                con.setAutoCommit(false);
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE otp_codigo SET usado = TRUE "
                        + "WHERE telefono = ? AND canal = ? AND usado = FALSE")) {
                    ps.setString(1, telefono);
                    ps.setString(2, canal);
                    ps.executeUpdate();
                }
                OtpCodigo creado;
                String sql = "INSERT INTO otp_codigo (telefono, canal, codigo_hash, salt, expira_en) "
                        + "VALUES (?, ?, ?, ?, ?) RETURNING id, creado_en";
                try (PreparedStatement ps = con.prepareStatement(sql)) {
                    ps.setString(1, telefono);
                    ps.setString(2, canal);
                    ps.setString(3, codigoHash);
                    ps.setString(4, salt);
                    ps.setObject(5, expiraEn);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ServicioNoDisponibleException("No se pudo crear el código OTP", null);
                        }
                        creado = new OtpCodigo(rs.getLong("id"), telefono, canal, codigoHash, salt,
                                0, expiraEn, false,
                                rs.getTimestamp("creado_en").toLocalDateTime());
                    }
                }
                con.commit();
                return creado;
            } catch (SQLException | ServicioNoDisponibleException e) {
                con.rollback();
                if (e instanceof SQLException) {
                    throw new ServicioNoDisponibleException("No se pudo guardar el código OTP", e);
                }
                throw (ServicioNoDisponibleException) e;
            } finally {
                con.setAutoCommit(autoCommit);
            }
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo conectar para guardar el OTP", e);
        }
    }

    /** Busca el código OTP más reciente no usado y no expirado para un teléfono (cualquier canal). */
    public OtpCodigo buscarValido(String telefono) {
        String sql = "SELECT id, telefono, canal, codigo_hash, salt, intentos, expira_en, usado, creado_en "
                + "FROM otp_codigo "
                + "WHERE telefono = ? AND usado = FALSE AND expira_en > now() "
                + "ORDER BY creado_en DESC LIMIT 1";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, telefono);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo consultar el código OTP", e);
        }
    }

    /** Busca el código OTP vigente de un canal concreto (email o sms). */
    public OtpCodigo buscarValido(String telefono, String canal) {
        String sql = "SELECT id, telefono, canal, codigo_hash, salt, intentos, expira_en, usado, creado_en "
                + "FROM otp_codigo "
                + "WHERE telefono = ? AND canal = ? AND usado = FALSE AND expira_en > now() "
                + "ORDER BY creado_en DESC LIMIT 1";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, telefono);
            ps.setString(2, canal);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo consultar el código OTP", e);
        }
    }

    /** Incrementa el contador de intentos y devuelve el valor nuevo. */
    public int incrementarIntentos(Long id) {
        String sql = "UPDATE otp_codigo SET intentos = intentos + 1 WHERE id = ? RETURNING intentos";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt("intentos") : Integer.MAX_VALUE;
            }
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo actualizar intentos del OTP", e);
        }
    }

    /** Marca el código como usado (también al agotar los intentos). */
    public void marcarUsado(Long id) {
        String sql = "UPDATE otp_codigo SET usado = TRUE WHERE id = ?";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo marcar el OTP como usado", e);
        }
    }

    /**
     * Consume el código de forma atómica: solo una petición puede ganar la carrera.
     * Devuelve false si ya estaba usado o expiró mientras se verificaba.
     */
    public boolean consumir(Long id) {
        String sql = "UPDATE otp_codigo SET usado = TRUE "
                + "WHERE id = ? AND usado = FALSE AND expira_en > now()";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, id);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo consumir el OTP", e);
        }
    }

    /** Elimina códigos expirados (mantenimiento). */
    public int limpiarExpirados() {
        String sql = "DELETE FROM otp_codigo WHERE expira_en < now()";
        try (Connection con = conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new ServicioNoDisponibleException("No se pudo limpiar OTPs expirados", e);
        }
    }

    private static OtpCodigo mapear(ResultSet rs) throws SQLException {
        return new OtpCodigo(
                rs.getLong("id"), rs.getString("telefono"), rs.getString("canal"),
                rs.getString("codigo_hash"), rs.getString("salt"),
                rs.getInt("intentos"),
                rs.getTimestamp("expira_en").toLocalDateTime(),
                rs.getBoolean("usado"),
                rs.getTimestamp("creado_en").toLocalDateTime());
    }
}
