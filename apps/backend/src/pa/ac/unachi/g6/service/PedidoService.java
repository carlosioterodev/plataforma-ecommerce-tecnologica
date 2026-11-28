package pa.ac.unachi.g6.service;

import pa.ac.unachi.g6.exception.ConflictoException;
import pa.ac.unachi.g6.exception.NoEncontradoException;
import pa.ac.unachi.g6.exception.ReglaNegocioException;
import pa.ac.unachi.g6.exception.ServicioNoDisponibleException;
import pa.ac.unachi.g6.http.Validador;
import pa.ac.unachi.g6.integracion.ErrorPagaYa;
import pa.ac.unachi.g6.integracion.PagaYaCliente;
import pa.ac.unachi.g6.model.ItemPedido;
import pa.ac.unachi.g6.model.Pedido;
import pa.ac.unachi.g6.repository.InventarioRepository;
import pa.ac.unachi.g6.repository.PedidoRepository;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Capa de negocio de G6 TechStore: combina las reglas PROPIAS del negocio
 * (inventario con stock reservado) con la integración del pago en PagaYa.
 *
 *  1. Al crear el pedido se reserva el stock de cada producto y se crea el
 *     cobro en PagaYa con Idempotency-Key = "g6-{referencia}".
 *  2. Al consultar un pedido PENDIENTE se pregunta a PagaYa por el cobro
 *     (polling; el frontend consulta cada 3 s).
 *  3. PAGADO descuenta el stock reservado; RECHAZADO / VENCIDO / ANULADO lo
 *     libera; REEMBOLSADO lo devuelve al inventario.
 *  4. Cancelar: si el cobro sigue PENDIENTE se anula; si ya se pagó, se reembolsa.
 *  5. Los errores de PagaYa se TRADUCEN a errores de la tienda: el cliente web
 *     nunca conoce a PagaYa.
 */
public class PedidoService {

    private final PedidoRepository repo;
    private final InventarioRepository inventario;
    private final PagaYaCliente pagaYa;

    public PedidoService(PedidoRepository repo, InventarioRepository inventario, PagaYaCliente pagaYa) {
        this.repo = repo;
        this.inventario = inventario;
        this.pagaYa = pagaYa;
    }

    /** Crea el pedido, reserva stock y crea el cobro en PagaYa. */
    public Pedido crear(String telefono, String nombre, String descripcion, String referencia,
                        BigDecimal monto, String detalle, List<ItemPedido> items) {
        List<ItemPedido> lineas = items == null ? Collections.<ItemPedido>emptyList() : items;
        lineas = inventario.prepararItems(lineas);   // valida stock y fija el precio del SERVIDOR

        BigDecimal total = monto;
        if (!lineas.isEmpty()) {
            total = BigDecimal.ZERO;
            for (ItemPedido item : lineas) total = total.add(item.subtotal());
            total = total.setScale(2);
            if (monto != null && monto.compareTo(total) != 0) {
                System.out.println("Aviso: monto del navegador " + monto + " ajustado a " + total + " (precios del servidor)");
            }
        }
        Validador.validarTopeMonto(total);

        // 1) Pedido + líneas + reserva de stock, en una transacción.
        Pedido pedido = new Pedido(telefono, nombre, descripcion, referencia, total, detalle);
        pedido = repo.insertar(pedido, lineas);

        try {
            // 2) El cobro en PagaYa. La referencia es NUESTRO número de pedido.
            //    Idempotency-Key derivada de la referencia: si la BD local se reinicia
            //    y los ids se repiten, PagaYa no rechaza una clave ya usada con otros datos.
            Map<String, Object> cobro = pagaYa.crearCobro(telefono, total, descripcion,
                    referencia, "g6-" + referencia);
            Number cobroId = (Number) cobro.get("id");
            pedido.setCobroId(cobroId == null ? null : cobroId.longValue());
            pedido.setVenceEn((String) cobro.get("venceEn"));
            repo.asignarCobro(pedido.getId(), pedido.getCobroId(), pedido.getVenceEn());
            return pedido;
        } catch (ErrorPagaYa e) {
            // Sin cobro no hay pedido: se anula y se LIBERA el stock reservado.
            repo.aplicarEstado(pedido.getId(), "ANULADO");
            throw traducir(e);
        }
    }

    public List<Pedido> listar() {
        return repo.listar();
    }

    /** Devuelve el pedido; si espera pago, primero pregunta a PagaYa si ya lo aprobaron. */
    public Pedido obtener(long id) {
        Pedido p = buscar(id);
        if ("PENDIENTE".equals(p.getEstado()) && p.getCobroId() != null) {
            try {
                sincronizar(p);
            } catch (ErrorPagaYa e) {
                // PagaYa no responde: se devuelve el pedido tal como está; el cliente volverá a preguntar.
                System.err.println("No se pudo verificar el pago del pedido " + id + ": " + e.getMessage());
            }
        }
        return p;
    }

    public Pedido cancelar(long id) {
        Pedido p = buscar(id);
        try {
            if ("PENDIENTE".equals(p.getEstado()) && p.getCobroId() != null) {
                sincronizar(p); // puede que lo hayan pagado hace un segundo
            }
            if ("PENDIENTE".equals(p.getEstado()) && p.getCobroId() != null) {
                pagaYa.anularCobro(p.getCobroId());
                repo.aplicarEstado(id, "ANULADO");
                p.setEstado("ANULADO");
            } else if ("PAGADO".equals(p.getEstado()) && p.getCobroId() != null) {
                pagaYa.reembolsar(p.getCobroId());
                repo.aplicarEstado(id, "REEMBOLSADO");
                p.setEstado("REEMBOLSADO");
            } else {
                throw new ConflictoException("El pedido " + id + " ya está " + p.getEstado());
            }
            return p;
        } catch (ErrorPagaYa e) {
            throw traducir(e);
        }
    }

    /** Traduce el estado del cobro en PagaYa al estado del pedido en nuestra base. */
    private void sincronizar(Pedido p) throws ErrorPagaYa {
        String estadoCobro = (String) pagaYa.consultarCobro(p.getCobroId()).get("estado");
        if (estadoCobro != null && !estadoCobro.equals(p.getEstado())
                && repo.aplicarEstado(p.getId(), estadoCobro)) {
            p.setEstado(estadoCobro);
        }
    }

    private Pedido buscar(long id) {
        Pedido p = repo.buscar(id);
        if (p == null) throw new NoEncontradoException("No existe el pedido " + id);
        return p;
    }

    /** Un error de PagaYa se convierte en un error con sentido para el cliente de la tienda. */
    private RuntimeException traducir(ErrorPagaYa e) {
        if (e.sinRespuesta()) {
            return new ServicioNoDisponibleException("El servicio de pagos PagaYa no responde. Intente en unos minutos.", e);
        }
        if (e.getStatus() == 404 && e.getMessage().contains("teléfono")) {
            return new ReglaNegocioException("El teléfono no tiene cuenta PagaYa");
        }
        if (e.getStatus() == 401) {
            return new IllegalStateException("La API Key del comercio G6 es inválida: revise tienda-g6.properties");
        }
        return new ReglaNegocioException("PagaYa no aceptó la operación: " + e.getMessage());
    }
}
