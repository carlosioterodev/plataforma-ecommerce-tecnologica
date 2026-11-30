package pa.ac.unachi.g6.http;

import pa.ac.unachi.g6.exception.DatosInvalidosException;
import pa.ac.unachi.g6.exception.ReglaNegocioException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Valida el FORMATO y las REGLAS del contrato de PagaYa para los campos de un JSON de entrada.
 * Acumula los errores de formato para responder un solo 400 con la lista completa.
 *
 * Reglas del contrato (CONTRATO-PAGAYA.md §3):
 *   - telefonoCliente: 8 dígitos que empiezan con 6 (acepta 6000-0001).
 *   - monto: > 0, máximo 2 decimales, tope B/. 500.00 por cobro.
 *   - descripcion: obligatoria, máx. 120 caracteres (lo que ve el cliente en su billetera).
 *   - referencia: obligatoria, máx. 40 caracteres (número de pedido en NUESTRO sistema).
 */
public class Validador {

    /** Tope por cobro definido en el contrato de PagaYa. */
    public static final BigDecimal MONTO_MAXIMO = new BigDecimal("500.00");

    private final Map<String, Object> json;
    private final List<String> errores = new ArrayList<String>();

    public Validador(Map<String, Object> json) {
        this.json = json;
    }

    /** Texto obligatorio con un máximo de caracteres (los espacios de los extremos se recortan). */
    public String texto(String campo, int maximo) {
        Object v = json.get(campo);
        if (!(v instanceof String) || ((String) v).trim().isEmpty()) {
            errores.add(campo + ": es obligatorio y debe ser texto");
            return null;
        }
        String s = ((String) v).trim();
        if (s.length() > maximo) {
            errores.add(campo + ": admite como máximo " + maximo + " caracteres");
        }
        return s;
    }

    /** Monto en balboas: número mayor que 0 con máximo 2 decimales (ej. 12.50). */
    public BigDecimal monto(String campo) {
        Object v = json.get(campo);
        BigDecimal m = null;
        if (v instanceof Long) m = BigDecimal.valueOf((Long) v);
        else if (v instanceof BigDecimal) m = (BigDecimal) v;
        if (m == null) {
            errores.add(campo + ": es obligatorio y debe ser un número (ej. 12.50)");
            return null;
        }
        if (m.signum() <= 0) {
            errores.add(campo + ": debe ser mayor que 0");
            return null;
        }
        if (m.stripTrailingZeros().scale() > 2) {
            errores.add(campo + ": admite como máximo 2 decimales");
            return null;
        }
        return m.setScale(2);
    }

    /** Teléfono celular de Panamá: 8 dígitos que empiezan con 6. Acepta "6000-0001" y lo deja como "60000001". */
    public String telefono(String campo) {
        Object v = json.get(campo);
        String t = v instanceof String ? ((String) v).replace("-", "").replace(" ", "") : null;
        if (t == null || !t.matches("6\\d{7}")) {
            errores.add(campo + ": debe ser un celular de 8 dígitos que empiece con 6 (ej. 60000001)");
            return null;
        }
        return t;
    }

    /** PIN de 4 dígitos, exactamente (lo usa el registro de clientes de la tienda). */
    public String pin(String campo) {
        Object v = json.get(campo);
        String p = v instanceof String ? ((String) v).trim() : null;
        if (p == null || !p.matches("\\d{4}")) {
            errores.add(campo + ": debe tener exactamente 4 dígitos (ej. 1234)");
            return null;
        }
        return p;
    }

    /** Código OTP de N dígitos. Acepta texto o número para facilitar las pruebas. */
    public String codigo(String campo, int digitos) {
        Object v = json.get(campo);
        String c = v instanceof String ? ((String) v).trim()
                : (v instanceof Number ? String.valueOf(v) : null);
        if (c == null || !c.matches("\\d{" + digitos + "}")) {
            errores.add(campo + ": debe tener exactamente " + digitos + " dígitos");
            return null;
        }
        return c;
    }

    /** Texto opcional: null si no viene; error si viene vacío o muy largo. */
    public String textoOpcional(String campo, int maximo) {
        if (!json.containsKey(campo) || json.get(campo) == null) return null;
        return texto(campo, maximo);
    }

    /** Correo opcional del cliente (destino del OTP). Vacío equivale a no tenerlo. */
    public String correo(String campo) {
        return correo(campo, false);
    }

    /** Correo obligatorio del registro público: es el destino del código OTP. */
    public String correoObligatorio(String campo) {
        return correo(campo, true);
    }

    private String correo(String campo, boolean obligatorio) {
        Object v = json.get(campo);
        String c = v instanceof String ? ((String) v).trim() : null;
        if (c == null || c.isEmpty()) {
            if (obligatorio) {
                errores.add(campo + ": es obligatorio y debe ser un correo válido (ej. ana@ejemplo.com)");
            }
            return null;
        }
        if (c.length() > 100 || !c.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")) {
            errores.add(campo + ": debe ser un correo válido (ej. ana@ejemplo.com)");
            return null;
        }
        return c;
    }

    /** Lanza 400 con todos los errores de formato acumulados, si los hay. */
    public void terminar() {
        if (!errores.isEmpty()) {
            throw new DatosInvalidosException("Hay datos inválidos en la petición", errores);
        }
    }

    /** Regla del contrato: el tope por cobro es B/. 500.00 (PagaYa responde 422). */
    public static void validarTopeMonto(BigDecimal monto) {
        if (monto != null && monto.compareTo(MONTO_MAXIMO) > 0) {
            throw new ReglaNegocioException("El monto excede el tope de B/. " + MONTO_MAXIMO + " por cobro");
        }
    }
}
