package pa.ac.unachi.tienda.http;

import pa.ac.unachi.tienda.exception.DatosInvalidosException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Valida el FORMATO de los campos de un JSON de entrada y acumula todos los problemas,
 * para responder un solo 400 con la lista completa (el cliente corrige todo de una vez).
 *
 * Uso:
 *   Validador v = new Validador(json);
 *   String nombre = v.texto("nombre", 60);
 *   BigDecimal monto = v.monto("monto");
 *   v.terminar();   // lanza 400 si hubo errores
 */
public class Validador {

    private final Map<String, Object> json;
    private final List<String> errores = new ArrayList<String>();

    public Validador(Map<String, Object> json) {
        this.json = json;
    }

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

    public Integer entero(String campo, int minimo, int maximo) {
        Object v = json.get(campo);
        if (!(v instanceof Long)) {
            errores.add(campo + ": es obligatorio y debe ser un número entero");
            return null;
        }
        long n = (Long) v;
        if (n < minimo || n > maximo) {
            errores.add(campo + ": debe estar entre " + minimo + " y " + maximo);
            return null;
        }
        return (int) n;
    }

    public Long id(String campo) {
        Object v = json.get(campo);
        if (!(v instanceof Long) || (Long) v < 1) {
            errores.add(campo + ": es obligatorio y debe ser un id numérico");
            return null;
        }
        return (Long) v;
    }

    public Boolean booleano(String campo) {
        Object v = json.get(campo);
        if (!(v instanceof Boolean)) {
            errores.add(campo + ": es obligatorio y debe ser true o false");
            return null;
        }
        return (Boolean) v;
    }

    public LocalDate fecha(String campo) {
        Object v = json.get(campo);
        try {
            if (v instanceof String && ((String) v).matches("\\d{4}-\\d{2}-\\d{2}")) {
                return LocalDate.parse((String) v);
            }
        } catch (DateTimeParseException ignorada) {
            // cae al mensaje de error
        }
        errores.add(campo + ": es obligatoria con formato AAAA-MM-DD (ej. 2026-11-12)");
        return null;
    }

    public LocalTime hora(String campo) {
        Object v = json.get(campo);
        try {
            if (v instanceof String && ((String) v).matches("\\d{2}:\\d{2}")) {
                return LocalTime.parse((String) v);
            }
        } catch (DateTimeParseException ignorada) {
            // cae al mensaje de error
        }
        errores.add(campo + ": es obligatoria con formato HH:mm de 24 horas (ej. 07:00)");
        return null;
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

    /** PIN de 4 dígitos. */
    public String pin(String campo) {
        Object v = json.get(campo);
        if (!(v instanceof String) || !((String) v).matches("\\d{4}")) {
            errores.add(campo + ": debe ser texto con 4 dígitos (ej. \"1234\")");
            return null;
        }
        return (String) v;
    }

    /** Texto opcional: null si no viene; error si viene vacío o muy largo. */
    public String textoOpcional(String campo, int maximo) {
        if (!json.containsKey(campo) || json.get(campo) == null) return null;
        return texto(campo, maximo);
    }

    /** Lanza 400 con todos los errores acumulados, si los hay. */
    public void terminar() {
        if (!errores.isEmpty()) {
            throw new DatosInvalidosException("Hay datos inválidos en la petición", errores);
        }
    }
}
