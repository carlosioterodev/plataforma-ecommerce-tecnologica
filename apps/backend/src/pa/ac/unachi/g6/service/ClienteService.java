package pa.ac.unachi.g6.service;

import pa.ac.unachi.g6.exception.NoAutorizadoException;
import pa.ac.unachi.g6.exception.NoEncontradoException;
import pa.ac.unachi.g6.model.Cliente;
import pa.ac.unachi.g6.repository.ClienteRepository;

import pa.ac.unachi.g6.util.Pbkdf2;

import java.util.List;

/**
 * Registro e ingreso de clientes de la tienda.
 *
 * El PIN de 4 dígitos se guarda como hash PBKDF2-HMAC-SHA256 con sal aleatoria
 * de 16 bytes y 120000 iteraciones. Los hashes antiguos de 60000 siguen
 * funcionando y se migran automáticamente al primer ingreso correcto.
 * Nunca se almacena ni se devuelve el PIN en claro. El cliente registrado usa
 * el MISMO teléfono con el que PagaYa identifica al usuario de la billetera.
 */
public class ClienteService {

    private final ClienteRepository repo;

    public ClienteService(ClienteRepository repo) {
        this.repo = repo;
    }

    /** Alta de un cliente. El controlador ya validó nombre, teléfono y PIN. */
    public Cliente registrar(String nombre, String telefono, String pin) {
        return registrar(nombre, telefono, pin, null);
    }

    /** Alta con correo opcional: es el destino del código OTP cuando SMTP está activo. */
    public Cliente registrar(String nombre, String telefono, String pin, String email) {
        String sal = Pbkdf2.nuevaSalHex();
        return repo.insertar(new Cliente(telefono, nombre, email, null, null, null),
                Pbkdf2.hash(pin, sal, Pbkdf2.ITERACIONES), sal);
    }

    /** Ingreso con teléfono + PIN. Credenciales malas => 401. */
    public Cliente ingresar(String telefono, String pin) {
        Cliente c = repo.buscar(telefono);
        if (c == null) {
            throw new NoAutorizadoException("Ese teléfono no está registrado en la tienda");
        }
        String sal = c.getSalt();
        if (!Pbkdf2.coincide(Pbkdf2.hash(pin, sal, Pbkdf2.ITERACIONES), c.getPinHash())) {
            // Compatibilidad: cuentas creadas antes del cambio a 120000 iteraciones.
            if (!Pbkdf2.coincide(Pbkdf2.hash(pin, sal, Pbkdf2.ITERACIONES_LEGADAS), c.getPinHash())) {
                throw new NoAutorizadoException("PIN incorrecto");
            }
            String salNueva = Pbkdf2.nuevaSalHex();
            repo.actualizarHash(c.getTelefono(), Pbkdf2.hash(pin, salNueva, Pbkdf2.ITERACIONES), salNueva);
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

}
