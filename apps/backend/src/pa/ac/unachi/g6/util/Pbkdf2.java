package pa.ac.unachi.g6.util;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Hashing de PIN del Grupo 6: PBKDF2-HMAC-SHA256 con sal por credencial.
 *
 * Clientes: los hashes NUEVOS usan 120000 iteraciones. Los guardados con
 * 60000 iteraciones siguen válidos y se actualizan solos al iniciar sesión.
 *
 * Administrador: {@code admin.pin} admite texto plano (compatibilidad) o el
 * formato {@code pbkdf2$iteraciones$saltHex$hashHex}, que es el recomendado.
 * Genera un hash con: {@code java -cp tienda-g6.jar pa.ac.unachi.g6.util.Pbkdf2}
 * (lee el PIN por stdin, sin dejarlo en el historial de la consola).
 */
public final class Pbkdf2 {

    public static final String ALGORITMO = "PBKDF2WithHmacSHA256";
    public static final int ITERACIONES = 120000;
    public static final int ITERACIONES_LEGADAS = 60000;
    private static final int BITS = 256;
    private static final int BYTES_SAL = 16;
    private static final String PREFIJO_ADMIN = "pbkdf2$";

    private static final SecureRandom ALEATORIO = new SecureRandom();

    private Pbkdf2() { }

    /** Sal aleatoria de 16 bytes, en hexadecimal. */
    public static String nuevaSalHex() {
        byte[] sal = new byte[BYTES_SAL];
        ALEATORIO.nextBytes(sal);
        return aHex(sal);
    }

    public static String hash(String secreto, String salHex, int iteraciones) {
        return hash(secreto, deHex(salHex), iteraciones);
    }

    public static String hash(String secreto, byte[] sal, int iteraciones) {
        PBEKeySpec clave = new PBEKeySpec(secreto.toCharArray(), sal, iteraciones, BITS);
        try {
            byte[] bytes = SecretKeyFactory.getInstance(ALGORITMO).generateSecret(clave).getEncoded();
            return aHex(bytes);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo calcular el hash del PIN: " + e.getMessage(), e);
        } finally {
            clave.clearPassword();
        }
    }

    /** Comparación a prueba de tiempo entre un hash calculado y el almacenado. */
    public static boolean coincide(String calculado, String almacenado) {
        if (calculado == null || almacenado == null) return false;
        return MessageDigest.isEqual(calculado.getBytes(StandardCharsets.UTF_8),
                almacenado.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Verifica el PIN del CRM. Acepta hashes pbkdf2$... y, por compatibilidad,
     * el PIN en texto plano que se usaba antes de esta versión.
     */
    public static boolean verificarAdmin(String enviado, String configurado) {
        if (enviado == null || configurado == null || configurado.isEmpty()) return false;
        if (!configurado.startsWith(PREFIJO_ADMIN)) {
            return coincide(enviado, configurado); // compatibilidad: texto plano
        }
        String[] partes = configurado.split("\\$");
        if (partes.length != 4) return false;
        try {
            int iteraciones = Integer.parseInt(partes[1]);
            if (iteraciones < 10000 || iteraciones > 1000000) return false;
            byte[] sal = deHex(partes[2]);
            if (sal.length != BYTES_SAL) return false;
            return coincide(hash(enviado, sal, iteraciones), partes[3]);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Convierte un PIN en el valor listo para {@code admin.pin}. */
    public static String hashParaAdmin(String pin) {
        String sal = nuevaSalHex();
        return PREFIJO_ADMIN + ITERACIONES + "$" + sal + "$" + hash(pin, sal, ITERACIONES);
    }

    private static String aHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    private static byte[] deHex(String hex) {
        if (hex == null || hex.length() % 2 != 0) throw new IllegalArgumentException("Sal hexadecimal inválida");
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    /** Utilidad de consola: imprime el valor a copiar en admin.pin. */
    public static void main(String[] args) throws Exception {
        // El PIN NUNCA se acepta como argumento: quedaría visible en la lista
        // de procesos y en el historial de la consola. Solo se lee por stdin.
        String pin = new java.io.BufferedReader(
                new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        if (pin == null || pin.trim().isEmpty()) {
            System.err.println("Uso: java -cp tienda-g6.jar pa.ac.unachi.g6.util.Pbkdf2   (escribe el PIN por stdin)");
            return;
        }
        System.out.println(hashParaAdmin(pin.trim()));
    }
}
