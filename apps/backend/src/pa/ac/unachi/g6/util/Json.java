package pa.ac.unachi.g6.util;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Conversor JSON mínimo, sin librerías externas.
 *
 *   Json.escribir(objeto)  -> convierte Map, List, String, Number, Boolean o null en texto JSON.
 *   Json.leer(texto)       -> convierte texto JSON en Map (objeto), List (arreglo), String, Long, BigDecimal, Boolean o null.
 *
 * En un proyecto profesional se usaría una librería (Jackson o Gson); aquí se incluye
 * para que el proyecto compile solo con el JDK, sin internet ni Maven.
 */
public final class Json {

    /** Máximo de contenedores anidados ({@code {}} y {@code []}) permitidos. */
    private static final int PROFUNDIDAD_MAXIMA = 20;

    private final String texto;
    private int pos;
    private int profundidad;

    private Json(String texto) {
        this.texto = texto;
    }

    // ------------------------------------------------------------ escribir

    public static String escribir(Object valor) {
        StringBuilder sb = new StringBuilder();
        escribirValor(valor, sb);
        return sb.toString();
    }

    private static void escribirValor(Object v, StringBuilder sb) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String) {
            escribirTexto((String) v, sb);
        } else if (v instanceof BigDecimal) {
            sb.append(((BigDecimal) v).toPlainString());
        } else if (v instanceof Number || v instanceof Boolean) {
            sb.append(v.toString());
        } else if (v instanceof Map) {
            sb.append('{');
            Iterator<? extends Map.Entry<?, ?>> it = ((Map<?, ?>) v).entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<?, ?> e = it.next();
                escribirTexto(String.valueOf(e.getKey()), sb);
                sb.append(':');
                escribirValor(e.getValue(), sb);
                if (it.hasNext()) sb.append(',');
            }
            sb.append('}');
        } else if (v instanceof Collection) {
            sb.append('[');
            Iterator<?> it = ((Collection<?>) v).iterator();
            while (it.hasNext()) {
                escribirValor(it.next(), sb);
                if (it.hasNext()) sb.append(',');
            }
            sb.append(']');
        } else {
            escribirTexto(v.toString(), sb); // fechas, horas, enums...
        }
    }

    private static void escribirTexto(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------ leer

    public static Object leer(String texto) {
        if (texto == null || texto.trim().isEmpty()) {
            throw new IllegalArgumentException("El cuerpo está vacío");
        }
        Json p = new Json(texto);
        p.espacios();
        Object v = p.valor();
        p.espacios();
        if (p.pos != texto.length()) {
            throw p.error("Contenido extra después del JSON");
        }
        return v;
    }

    private Object valor() {
        espacios();
        if (pos >= texto.length()) throw error("JSON incompleto");
        char c = texto.charAt(pos);
        if (c == '{') return objeto();
        if (c == '[') return arreglo();
        if (c == '"') return cadena();
        if (c == 't' || c == 'f') return booleano();
        if (c == 'n') { literal("null"); return null; }
        if (c == '-' || Character.isDigit(c)) return numero();
        throw error("Carácter inesperado '" + c + "'");
    }

    private Map<String, Object> objeto() {
        if (++profundidad > PROFUNDIDAD_MAXIMA) {
            throw error("Profundidad JSON máxima excedida (" + PROFUNDIDAD_MAXIMA + ")");
        }
        try {
            Map<String, Object> mapa = new LinkedHashMap<String, Object>();
            pos++; // {
            espacios();
            if (siguiente('}')) return mapa;
            while (true) {
                espacios();
                if (pos >= texto.length() || texto.charAt(pos) != '"') throw error("Se esperaba el nombre de un campo entre comillas");
                String clave = cadena();
                espacios();
                if (!siguiente(':')) throw error("Se esperaba ':' después de \"" + clave + "\"");
                mapa.put(clave, valor());
                espacios();
                if (siguiente('}')) return mapa;
                if (!siguiente(',')) throw error("Se esperaba ',' o '}'");
            }
        } finally {
            profundidad--;
        }
    }

    private List<Object> arreglo() {
        if (++profundidad > PROFUNDIDAD_MAXIMA) {
            throw error("Profundidad JSON máxima excedida (" + PROFUNDIDAD_MAXIMA + ")");
        }
        try {
            List<Object> lista = new ArrayList<Object>();
            pos++; // [
            espacios();
            if (siguiente(']')) return lista;
            while (true) {
                lista.add(valor());
                espacios();
                if (siguiente(']')) return lista;
                if (!siguiente(',')) throw error("Se esperaba ',' o ']'");
            }
        } finally {
            profundidad--;
        }
    }

    private String cadena() {
        StringBuilder sb = new StringBuilder();
        pos++; // comilla inicial
        while (pos < texto.length()) {
            char c = texto.charAt(pos++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (pos >= texto.length()) break;
                char e = texto.charAt(pos++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (pos + 4 > texto.length()) throw error("Escape \\u incompleto");
                        sb.append((char) Integer.parseInt(texto.substring(pos, pos + 4), 16));
                        pos += 4;
                        break;
                    default: throw error("Escape inválido \\" + e);
                }
            } else {
                sb.append(c);
            }
        }
        throw error("Texto sin comilla de cierre");
    }

    private Object numero() {
        int inicio = pos;
        if (texto.charAt(pos) == '-') pos++;
        while (pos < texto.length() && "0123456789.eE+-".indexOf(texto.charAt(pos)) >= 0) pos++;
        String n = texto.substring(inicio, pos);
        try {
            if (n.contains(".") || n.contains("e") || n.contains("E")) return new BigDecimal(n); // exacto: dinero
            return Long.valueOf(n);
        } catch (NumberFormatException ex) {
            throw error("Número inválido: " + n);
        }
    }

    private Boolean booleano() {
        if (texto.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
        if (texto.startsWith("false", pos)) { pos += 5; return Boolean.FALSE; }
        throw error("Se esperaba true o false");
    }

    private void literal(String palabra) {
        if (!texto.startsWith(palabra, pos)) throw error("Se esperaba " + palabra);
        pos += palabra.length();
    }

    private boolean siguiente(char c) {
        if (pos < texto.length() && texto.charAt(pos) == c) { pos++; return true; }
        return false;
    }

    private void espacios() {
        while (pos < texto.length() && Character.isWhitespace(texto.charAt(pos))) pos++;
    }

    private IllegalArgumentException error(String mensaje) {
        return new IllegalArgumentException(mensaje + " (posición " + pos + ")");
    }

    // ------------------------------------------------------------ ayuda

    /** Crea un mapa ordenado a partir de pares clave, valor: Json.mapa("estado", "OK", "version", 1). */
    public static Map<String, Object> mapa(Object... pares) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < pares.length; i += 2) {
            m.put(String.valueOf(pares[i]), pares[i + 1]);
        }
        return m;
    }
}
