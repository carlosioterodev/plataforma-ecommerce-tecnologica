package pa.ac.unachi.g6.service;

import pa.ac.unachi.g6.exception.NoAutorizadoException;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.model.OtpCodigo;
import pa.ac.unachi.g6.repository.OtpRepository;
import pa.ac.unachi.g6.util.EnviadorCorreoSmtp;
import pa.ac.unachi.g6.util.Json;
import pa.ac.unachi.g6.util.Pbkdf2;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Verificación en dos pasos del cliente: PIN + código OTP.
 *
 * Primer paso: el cliente envía teléfono y PIN; se comprueba exactamente igual
 * que en el login (PBKDF2 con 120000 iteraciones) y se emite un código de 6
 * dígitos. Nunca se guarda en claro: solo su hash con sal aleatoria.
 *
 * Segundo paso: el cliente envía teléfono y código; se compara el hash, se
 * consume el código de forma atómica y el controlador emite una cookie opaca.
 *
 * Entrega (Fase 2B): si SMTP está habilitado y el cliente tiene correo, se envía
 * un email HTML/texto de marca. Si SMTP está apagado, el cliente no tiene correo
 * o el envío falla, el código se imprime en la consola del servidor para que la
 * demo nunca se bloquee. El modo dev (otp.dev=true) además lo añade a la
 * respuesta. La respuesta indica siempre entregadoPor = "email" o "log" y un
 * `destino` enmascarado del correo registrado para la interfaz.
 */
public class OtpService {

    public static final int DIGITOS = 6;
    public static final int MAX_INTENTOS = 5;
    private static final int VIGENCIA_MINUTOS = 5;
    private static final SecureRandom ALEATORIO = new SecureRandom();

    private final ClienteService clientes;
    private final OtpRepository repo;
    private final boolean dev;
    private final EnviadorCorreoSmtp correo;

    public OtpService(ClienteService clientes, OtpRepository repo, boolean dev) {
        this(clientes, repo, dev, null);
    }

    public OtpService(ClienteService clientes, OtpRepository repo, boolean dev,
                      EnviadorCorreoSmtp correo) {
        this.clientes = clientes;
        this.repo = repo;
        this.dev = dev;
        this.correo = correo;
    }

    /** Valida el PIN, emite el OTP y devuelve el estado del desafío. */
    public Map<String, Object> enviar(String telefono, String pin, String canal) {
        Cliente cliente = clientes.ingresar(telefono, pin); // 401 si el PIN es incorrecto

        String codigo = String.format("%0" + DIGITOS + "d", ALEATORIO.nextInt(1_000_000));
        String sal = Pbkdf2.nuevaSalHex();
        LocalDateTime expira = LocalDateTime.now().plusMinutes(VIGENCIA_MINUTOS);
        repo.insertar(cliente.getTelefono(), canal,
                Pbkdf2.hash(codigo, sal, Pbkdf2.ITERACIONES), sal, expira);

        String expiraTexto = expira.withNano(0).toString();
        String entregadoPor = entregar(cliente, canal, codigo, expiraTexto);

        Map<String, Object> respuesta = Json.mapa(
                "telefono", cliente.getTelefono(),
                "nombre", cliente.getNombre(),
                "canal", canal,
                "entregadoPor", entregadoPor,
                "expiraEn", expiraTexto,
                "dev", dev);
        // El navegador solo necesita el DESTINO ENMASCARADO para el pasante 2.
        // Se envía aunque SMTP esté apagado: la UI distingue `entregadoPor`
        // entre "email" y "log" y nunca afirma un envío que no ocurrió.
        String destino = mascararCorreo(cliente.getEmail());
        if (destino != null) respuesta.put("destino", destino);
        if (dev) respuesta.put("codigo", codigo);
        return respuesta;
    }

    /** a***@dominio.com: suficiente para confirmar el envío sin filtrar el correo. */
    private static String mascararCorreo(String email) {
        if (email == null) return null;
        int arroba = email.indexOf('@');
        if (arroba < 1 || arroba >= email.length() - 1) return null;
        return email.charAt(0) + "***" + email.substring(arroba);
    }

    /** Email cuando hay SMTP y correo; consola en cualquier otro caso o fallo. */
    private String entregar(Cliente cliente, String canal, String codigo, String expiraTexto) {
        String email = cliente.getEmail();
        boolean porEmail = correo != null && correo.estaHabilitado()
                && "email".equalsIgnoreCase(canal)
                && email != null && !email.trim().isEmpty();
        if (porEmail) {
            try {
                correo.enviarCodigo(email, cliente.getNombre(), codigo, expiraTexto);
                System.out.printf("[OTP] cliente %s · código entregado por correo a %s%n",
                        cliente.getTelefono(), email);
                return "email";
            } catch (Exception error) {
                // Nunca imprimimos la clave SMTP; solo el tipo de fallo.
                System.err.printf("[OTP] SMTP no disponible (%s): %s · usando consola%n",
                        error.getClass().getSimpleName(), EnviadorCorreoSmtp.detalleSeguro(error));
            }
        }
        System.out.printf("[OTP] cliente %s · canal %s · expira %s · código %s%n",
                cliente.getTelefono(), canal, expiraTexto, codigo);
        return "log";
    }

    /** Verifica el código. Éxito: devuelve el cliente. Fallo: 401. */
    public Cliente verificar(String telefono, String codigo) {
        OtpCodigo otp = repo.buscarValido(telefono);
        if (otp == null) {
            throw new NoAutorizadoException("No hay un código vigente. Solicita uno nuevo.");
        }
        if (otp.intentosAgotados(MAX_INTENTOS)) {
            repo.marcarUsado(otp.getId());
            throw new NoAutorizadoException("Código agotado. Solicita uno nuevo.");
        }
        if (!Pbkdf2.coincide(Pbkdf2.hash(codigo, otp.getSalt(), Pbkdf2.ITERACIONES),
                otp.getCodigoHash())) {
            int intentos = repo.incrementarIntentos(otp.getId());
            if (intentos >= MAX_INTENTOS) repo.marcarUsado(otp.getId());
            throw new NoAutorizadoException("Código incorrecto. Solicita uno nuevo si se agota.");
        }
        if (!repo.consumir(otp.getId())) {
            throw new NoAutorizadoException("El código ya fue usado. Solicita uno nuevo.");
        }
        return clientes.obtener(telefono);
    }
}
