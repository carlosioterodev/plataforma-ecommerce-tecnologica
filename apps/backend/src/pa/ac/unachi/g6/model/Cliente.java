package pa.ac.unachi.g6.model;

import pa.ac.unachi.g6.util.Json;

import java.util.Map;

/**
 * Cliente registrado en G6 TechStore.
 *
 * El PIN NO es un campo de este objeto que se envía al navegador: pinHash y salt
 * solo se usan en la capa de negocio para verificar el ingreso. aMapa() nunca
 * los incluye, así que la API jamás devuelve credenciales.
 */
public class Cliente {

    private final String telefono;
    private final String nombre;
    private final String email;
    private final String creadoEn;
    private final String pinHash;
    private final String salt;

    public Cliente(String telefono, String nombre, String creadoEn) {
        this(telefono, nombre, null, creadoEn, null, null);
    }

    public Cliente(String telefono, String nombre, String creadoEn, String pinHash, String salt) {
        this(telefono, nombre, null, creadoEn, pinHash, salt);
    }

    public Cliente(String telefono, String nombre, String email, String creadoEn,
                   String pinHash, String salt) {
        this.telefono = telefono;
        this.nombre = nombre;
        this.email = email;
        this.creadoEn = creadoEn;
        this.pinHash = pinHash;
        this.salt = salt;
    }

    /** Vista pública del cliente: sin hash, sin sal y, por supuesto, sin PIN. */
    public Map<String, Object> aMapa() {
        return Json.mapa("telefono", telefono, "nombre", nombre, "email", email, "creadoEn", creadoEn);
    }

    public String getTelefono() { return telefono; }
    public String getNombre() { return nombre; }
    public String getEmail() { return email; }
    public String getCreadoEn() { return creadoEn; }
    public String getPinHash() { return pinHash; }
    public String getSalt() { return salt; }
}
