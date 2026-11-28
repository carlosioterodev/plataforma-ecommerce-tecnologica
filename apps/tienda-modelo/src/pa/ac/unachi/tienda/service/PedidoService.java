package pa.ac.unachi.tienda.service;

import pa.ac.unachi.tienda.exception.ConflictoException;
import pa.ac.unachi.tienda.exception.NoEncontradoException;
import pa.ac.unachi.tienda.exception.ReglaNegocioException;
import pa.ac.unachi.tienda.exception.ServicioNoDisponibleException;
import pa.ac.unachi.tienda.integracion.ErrorPagaYa;
import pa.ac.unachi.tienda.integracion.PagaYaCliente;
import pa.ac.unachi.tienda.model.EstadoPedido;
import pa.ac.unachi.tienda.model.Pedido;
import pa.ac.unachi.tienda.model.Producto;
import pa.ac.unachi.tienda.repository.TiendaRepository;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Capa de negocio de la Tienda. Combina reglas PROPIAS del negocio con el pago en PagaYa.
 *
 * Reglas propias (cada grupo cambia estas por las de su negocio):
 *  1. Cada producto pedido debe existir y la cantidad va de 1 a 10.
 *  2. Hay que tener stock: se RESERVA al crear el pedido y se devuelve si el pago no se completa.
 *
 * Integración con PagaYa:
 *  3. Al crear el pedido se crea un cobro con Idempotency-Key = "tienda-pedido-{id}".
 *  4. Al consultar un pedido ESPERANDO_PAGO se pregunta a PagaYa por el cobro (consulta periódica).
 *  5. Cancelar: si aún no se pagó se anula el cobro; si ya se pagó se pide el reembolso.
 *  6. Los errores de PagaYa se TRADUCEN a errores de la Tienda (el cliente web no conoce a PagaYa).
 */
public class PedidoService {

    private static final ZoneId ZONA = ZoneId.of("America/Panama");

    private final TiendaRepository repo;
    private final PagaYaCliente pagaYa;

    public PedidoService(TiendaRepository repo, PagaYaCliente pagaYa) {
        this.repo = repo;
        this.pagaYa = pagaYa;
    }

    public List<Producto> productos() {
        return repo.productos();
    }

    /** cantidades: lista de pares {productoId, cantidad}. */
    public Pedido crear(String telefono, List<long[]> cantidades) {
        Pedido pedido;
        synchronized (repo) { // reservar stock de forma atómica entre pedidos simultáneos
            List<Pedido.Linea> lineas = new ArrayList<Pedido.Linea>();
            for (long[] par : cantidades) {
                Producto p = repo.producto(par[0]);
                if (p == null) throw new NoEncontradoException("No existe el producto " + par[0]);
                int cantidad = (int) par[1];
                if (cantidad > p.getStock()) {
                    throw new ReglaNegocioException("Solo quedan " + p.getStock() + " unidades de " + p.getNombre());
                }
                lineas.add(new Pedido.Linea(p.getId(), p.getNombre(), cantidad, p.getPrecio()));
            }
            for (Pedido.Linea l : lineas) {
                Producto p = repo.producto(l.productoId);
                p.setStock(p.getStock() - l.cantidad);
            }
            pedido = repo.guardar(new Pedido(telefono, lineas, LocalDateTime.now(ZONA).withNano(0)));
        }

        try {
            Map<String, Object> cobro = pagaYa.crearCobro(telefono, pedido.total(), pedido.descripcion(),
                    "PED-" + pedido.getId(), "tienda-pedido-" + pedido.getId());
            pedido.setCobroId(((Number) cobro.get("id")).longValue());
            pedido.setPagoVenceEn((String) cobro.get("venceEn"));
            return repo.guardar(pedido);
        } catch (ErrorPagaYa e) {
            cerrar(pedido, EstadoPedido.CANCELADO); // sin cobro no hay pedido: se devuelve el stock
            throw traducir(e);
        }
    }

    public List<Pedido> listar() {
        return repo.pedidos();
    }

    /** Devuelve el pedido; si espera pago, primero pregunta a PagaYa si ya lo pagaron. */
    public Pedido obtener(long id) {
        Pedido p = buscar(id);
        if (p.getEstado() == EstadoPedido.ESPERANDO_PAGO) {
            try {
                sincronizar(p);
            } catch (ErrorPagaYa e) {
                // PagaYa no responde: se devuelve el pedido tal como está; el cliente volverá a preguntar
                System.err.println("No se pudo verificar el pago del pedido " + id + ": " + e.getMessage());
            }
        }
        return p;
    }

    public Pedido cancelar(long id) {
        Pedido p = buscar(id);
        try {
            if (p.getEstado() == EstadoPedido.ESPERANDO_PAGO) {
                sincronizar(p); // puede que lo hayan pagado hace un segundo
            }
            if (p.getEstado() == EstadoPedido.ESPERANDO_PAGO) {
                pagaYa.anularCobro(p.getCobroId());
                cerrar(p, EstadoPedido.CANCELADO);
            } else if (p.getEstado() == EstadoPedido.PAGADO) {
                pagaYa.reembolsar(p.getCobroId());
                cerrar(p, EstadoPedido.REEMBOLSADO);
            } else {
                throw new ConflictoException("El pedido " + id + " ya está " + p.getEstado());
            }
            return p;
        } catch (ErrorPagaYa e) {
            throw traducir(e);
        }
    }

    /** Traduce el estado del cobro en PagaYa al estado del pedido en la Tienda. */
    private void sincronizar(Pedido p) throws ErrorPagaYa {
        String estadoCobro = (String) pagaYa.consultarCobro(p.getCobroId()).get("estado");
        if ("PAGADO".equals(estadoCobro)) {
            p.setEstado(EstadoPedido.PAGADO);
            repo.guardar(p);
        } else if ("RECHAZADO".equals(estadoCobro) || "VENCIDO".equals(estadoCobro) || "ANULADO".equals(estadoCobro)) {
            cerrar(p, EstadoPedido.CANCELADO);
        }
    }

    /** Cierra el pedido y devuelve el stock reservado. */
    private void cerrar(Pedido p, EstadoPedido estado) {
        synchronized (repo) {
            for (Pedido.Linea l : p.getLineas()) {
                Producto prod = repo.producto(l.productoId);
                prod.setStock(prod.getStock() + l.cantidad);
            }
            p.setEstado(estado);
            repo.guardar(p);
        }
    }

    private Pedido buscar(long id) {
        Pedido p = repo.pedido(id);
        if (p == null) throw new NoEncontradoException("No existe el pedido " + id);
        return p;
    }

    /** Un error de PagaYa se convierte en un error con sentido para el cliente de la Tienda. */
    private RuntimeException traducir(ErrorPagaYa e) {
        if (e.sinRespuesta()) {
            return new ServicioNoDisponibleException("El servicio de pagos PagaYa no responde. Intente en unos minutos.", e);
        }
        if (e.getStatus() == 404 && e.getMessage().contains("teléfono")) {
            return new ReglaNegocioException("El teléfono no tiene cuenta PagaYa");
        }
        if (e.getStatus() == 401) {
            return new IllegalStateException("La API Key de la Tienda es inválida: revise tienda.properties");
        }
        return new ReglaNegocioException("PagaYa no aceptó la operación: " + e.getMessage());
    }
}
