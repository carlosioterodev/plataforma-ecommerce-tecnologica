package pa.ac.unachi.g6.service;

import pa.ac.unachi.g6.exception.NoAutorizadoException;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.model.OtpCodigo;
import pa.ac.unachi.g6.repository.OtpRepository;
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
 * El modo dev (otp.dev=true) añade el código a la respuesta y lo imprime en la
 * consola para poder probar el flujo sin proveedor de email/SMS. Con el flag
 * apagado el código SOLO se imprime en la consola del servidor.
 */
public class OtpService {

    public static final int DIGITOS = 6;
    public static final int MAX_INTENTOS = 5;
    private static final int VIGENCIA_MINUTOS = 5;
    private static final SecureRandom ALEATORIO = new SecureRandom();

    private final ClienteService clientes;
    private final OtpRepository repo;
    private final boolean dev;

    public OtpService(ClienteService clientes, OtpRepository repo, boolean dev) {
        this.clientes = clientes;
        this.repo = repo;
        this.dev = dev;
    }

    /** Valida el PIN, emite el OTP y devuelve el estado del desafío. */
    public Map<String, Object> enviar(String telefono, String pin, String canal) {
        Cliente cliente = clientes.ingresar(telefono, pin); // 401 si el PIN es incorrecto

        String codigo = String.format("%0" + DIGITOS + "d", ALEATORIO.nextInt(1_000_000));
        String sal = Pbkdf2.nuevaSalHex();
        LocalDateTime expira = LocalDateTime.now().plusMinutes(VIGENCIA_MINUTOS);
        repo.insertar(cliente.getTelefono(), canal,
                Pbkdf2.hash(codigo, sal, Pbkdf2.ITERACIONES), sal, expira);

        System.out.printf("[OTP] cliente %s · canal %s · expira %s · código %s%n",
                cliente.getTelefono(), canal, expira.withNano(0), codigo);

        Map<String, Object> respuesta = Json.mapa(
                "telefono", cliente.getTelefono(),
                "nombre", cliente.getNombre(),
                "canal", canal,
                "expiraEn", expira.withNano(0).toString(),
                "dev", dev);
        if (dev) respuesta.put("codigo", codigo);
        return respuesta;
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
