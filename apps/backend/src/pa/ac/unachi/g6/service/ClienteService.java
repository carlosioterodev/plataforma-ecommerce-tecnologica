package pa.ac.unachi.g6.service;

import pa.ac.unachi.g6.exception.NoAutorizadoException;
import pa.ac.unachi.g6.exception.NoEncontradoException;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.repository.ClienteRepository;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.List;

/**
 * Registro e ingreso de clientes de la tienda.
 *
 * El PIN de 4 dígitos se guarda como hash PBKDF2 con sal aleatoria de 16 bytes.
 * Nunca se almacena ni se devuelve el PIN en claro. El cliente registrado usa
 * el MISMO teléfono con el que PagaYa identifica al usuario de la billetera.
 */
public class ClienteService {

    private static final String ALGORITMO = "PBKDF2WithHmacSHA256";
    private static final int ITERACIONES = 60000;
    private static final int BITS_HASH = 256;

    private final ClienteRepository repo;
    private final SecureRandom aleatorio = new SecureRandom();

    public ClienteService(ClienteRepository repo) {
        this.repo = repo;
    }

    /** Alta de un cliente. El controlador ya validó nombre, teléfono y PIN. */
    public Cliente registrar(String nombre, String telefono, String pin) {
        byte[] sal = new byte[16];
        aleatorio.nextBytes(sal);
        return repo.insertar(new Cliente(telefono, nombre, null), hash(pin, sal), aHex(sal));
    }

    /** Ingreso con teléfono + PIN. Credenciales malas => 401. */
    public Cliente ingresar(String telefono, String pin) {
        Cliente c = repo.buscar(telefono);
        if (c == null) {
            throw new NoAutorizadoException("Ese teléfono no está registrado en la tienda");
        }
        String esperado = hash(pin, deHex(c.getSalt()));
        if (!MessageDigest.isEqual(esperado.getBytes(StandardCharsets.UTF_8),
                c.getPinHash().getBytes(StandardCharsets.UTF_8))) {
            throw new NoAutorizadoException("PIN incorrecto");
        }
        return c;
    }

    public Cliente obtener(String telefono) {
        Cliente c = repo.buscar(telefono);
        if (c == null) throw new NoEncontradoException("No existe el cliente " + telefono);
        return c;
    }

    public List<Cliente> listar() {
        return repo.listar();
    }

    // ------------------------------------------------------------ criptografía

    private static String hash(String pin, byte[] sal) {
        try {
            PBEKeySpec clave = new PBEKeySpec(pin.toCharArray(), sal, ITERACIONES, BITS_HASH);
            try {
                byte[] bytes = SecretKeyFactory.getInstance(ALGORITMO).generateSecret(clave).getEncoded();
                return aHex(bytes);
            } finally {
                clave.clearPassword();
            }
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo calcular el hash del PIN: " + e.getMessage(), e);
        }
    }

    private static String aHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    private static byte[] deHex(String hex) {
        byte[] sal = new byte[hex.length() / 2];
        for (int i = 0; i < sal.length; i++) {
            sal[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return sal;
    }
}
