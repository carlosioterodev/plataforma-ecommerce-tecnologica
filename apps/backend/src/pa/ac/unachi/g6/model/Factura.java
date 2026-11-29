package pa.ac.unachi.g6.model;

import pa.ac.unachi.g6.util.Json;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Factura digital de un pedido de G6 TechStore (Panamá).
 *
 * El importe cobrado por PagaYa se trata como PRECIO CON ITBMS INCLUIDO, como
 * ocurre en el comercio panameño: de él se deriva la base imponible y el 7% de
 * ITBMS, de modo que `granTotal` coincide siempre con `pago.montoCobrado`.
 * No se inventa RUC, dirección ni otros datos que la base no guarda.
 */
public final class Factura {

    public static final String PREFIJO = "FAC-2026-";
    /** Tasa del ITBMS panameño. */
    public static final BigDecimal TASA_ITBMS = new BigDecimal("0.07");
    private static final BigDecimal FACTOR = BigDecimal.ONE.add(TASA_ITBMS);

    private Factura() { }

    /** Número estable y legible: pedido 9 -> FAC-2026-0009. */
    public static String numero(Long id) {
        long valor = id == null ? 0L : id.longValue();
        return PREFIJO + String.format("%04d", valor);
    }

    /** Construye la vista JSON de la factura a partir del pedido y el correo del cliente. */
    public static Map<String, Object> de(Pedido pedido, String emailCliente) {
        BigDecimal cobrado = pedido.getMonto() == null
                ? BigDecimal.ZERO.setScale(2) : pedido.getMonto().setScale(2, RoundingMode.HALF_UP);
        BigDecimal subtotal = cobrado.divide(FACTOR, 2, RoundingMode.HALF_UP);
        BigDecimal itbms = cobrado.subtract(subtotal).setScale(2, RoundingMode.HALF_UP);
        BigDecimal granTotal = subtotal.add(itbms).setScale(2, RoundingMode.HALF_UP);

        String numero = numero(pedido.getId());
        String timestamp = LocalDateTime.now(ZoneId.of("America/Panama"))
                .withNano(0).toString();

        List<Map<String, Object>> lineas = new ArrayList<Map<String, Object>>();
        for (ItemPedido item : pedido.getItems()) lineas.add(item.aMapa());

        Map<String, Object> comercio = Json.mapa(
                "nombre", "G6 TechStore",
                "pais", "Panamá",
                "moneda", "PAB");
        Map<String, Object> cliente = Json.mapa(
                "nombre", pedido.getNombre(),
                "telefono", pedido.getTelefono(),
                "email", emailCliente);
        Map<String, Object> impuesto = Json.mapa(
                "nombre", "ITBMS",
                "descripcion", "Impuesto de Transferencia de Bienes Muebles y Servicios",
                "pais", "Panamá",
                "tasa", 7,
                "tasaDecimal", TASA_ITBMS,
                "base", subtotal,
                "monto", itbms);
        Map<String, Object> pago = Json.mapa(
                "metodo", "PagaYa",
                "transactionId", pedido.getCobroId(),
                "referencia", pedido.getReferencia(),
                "estado", pedido.getEstado(),
                "montoCobrado", cobrado);

        return Json.mapa(
                "numero", numero,
                "numeroFactura", numero,
                "tipo", "FACTURA DIGITAL",
                "pedidoId", pedido.getId(),
                "estadoPedido", pedido.getEstado(),
                "fechaEmision", pedido.getCreadoEn(),
                "timestamp", timestamp,
                "generadaEn", timestamp,
                "moneda", "PAB",
                "comercio", comercio,
                "merchant", comercio,
                "cliente", cliente,
                "customer", cliente,
                "items", lineas,
                "subtotal", subtotal,
                "impuestos", Json.mapa("itbms", impuesto),
                "totalImpuestos", itbms,
                "granTotal", granTotal,
                "total", granTotal,
                "pago", pago,
                "paymentMethod", "PagaYa",
                "transactionId", pedido.getCobroId());
    }
}
