package pa.ac.unachi.g6.model;

import java.time.LocalDateTime;

/**
 * Código de un solo uso (OTP) para verificación de identidad del cliente.
 *
 * Nunca se almacena el código en claro: solo su hash PBKDF2-HMAC-SHA256 con sal
 * aleatoria. El campo {@code usado} se marca true tras la primera verificación
 * exitosa, impidiendo reutilización.
 */
public class OtpCodigo {

    private final Long id;
    private final String telefono;
    private final String canal;      // "email" o "sms"
    private final String codigoHash; // hash PBKDF2 del código de 6 dígitos
    private final String salt;       // sal aleatoria usada para el hash
    private final int intentos;
    private final LocalDateTime expiraEn;
    private final boolean usado;
    private final LocalDateTime creadoEn;

    public OtpCodigo(Long id, String telefono, String canal, String codigoHash,
                     String salt, int intentos, LocalDateTime expiraEn,
                     boolean usado, LocalDateTime creadoEn) {
        this.id = id;
        this.telefono = telefono;
        this.canal = canal;
        this.codigoHash = codigoHash;
        this.salt = salt;
        this.intentos = intentos;
        this.expiraEn = expiraEn;
        this.usado = usado;
        this.creadoEn = creadoEn;
    }

    public Long getId() { return id; }
    public String getTelefono() { return telefono; }
    public String getCanal() { return canal; }
    public String getCodigoHash() { return codigoHash; }
    public String getSalt() { return salt; }
    public int getIntentos() { return intentos; }
    public LocalDateTime getExpiraEn() { return expiraEn; }
    public boolean isUsado() { return usado; }
    public LocalDateTime getCreadoEn() { return creadoEn; }

    /** Verdadero si el código ya expiró o fue usado. */
    public boolean estaValido() {
        return !usado && LocalDateTime.now().isBefore(expiraEn);
    }

    /** Verdadero si se superó el máximo de intentos permitidos. */
    public boolean intentosAgotados(int maximo) {
        return intentos >= maximo;
    }
}
