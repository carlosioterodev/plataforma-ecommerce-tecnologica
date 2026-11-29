package pa.ac.unachi.g6.util;

import pa.ac.unachi.g6.exception.ConflictoException;
import pa.ac.unachi.g6.model.Pedido;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Caché en memoria de claves {@code Idempotency-Key} del checkout.
 *
 * Un doble clic con la MISMA clave devuelve el pedido ya creado en vez de
 * reservar stock y crear un segundo cobro. La entrada se guarda 10 minutos y
 * se libera si el primer intento falla, para que el cliente pueda reintentar.
 *
 * No sustituye a la idempotencia de PagaYa (que sigue usando la referencia):
 * evita que lleguen dos peticiones nuevas al servicio mientras la primera está
 * creando el cobro.
 */
public final class IdempotenciaPedidos {

    private static final long TTL_MS = 10 * 60 * 1000L;
    private static final long ESPERA_MS = 15 * 1000L;
    private static final int ENTRADAS_MAXIMAS = 512;

    private final ConcurrentHashMap<String, Entrada> entradas = new ConcurrentHashMap<String, Entrada>();

    /**
     * Devuelve el pedido de una clave ya completada, lanza el error del intento
     * anterior, espera a una petición concurrente o devuelve null si es nueva.
     */
    public Pedido reutilizar(String clave) {
        Entrada entrada = entradas.get(clave);
        if (entrada == null) return null;
        if (entrada.expirada()) {
            entradas.remove(clave, entrada);
            return null;
        }
        if (entrada.pedido != null) return entrada.pedido;
        if (entrada.error != null) throw entrada.error;

        try {
            entrada.listo.await(ESPERA_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Entrada actual = entradas.get(clave);
        if (actual == entrada) {
            if (entrada.pedido != null) return entrada.pedido;
            if (entrada.error != null) throw entrada.error;
        }
        throw new ConflictoException("Ya hay otro pedido en curso con esa Idempotency-Key; reintente en unos segundos");
    }

    /** Reserva la clave. Devuelve false si otra petición ya la tenía. */
    public boolean iniciar(String clave) {
        limpiarVencidas();
        return entradas.putIfAbsent(clave, new Entrada()) == null;
    }

    public void completar(String clave, Pedido pedido) {
        Entrada entrada = entradas.get(clave);
        if (entrada == null) return;
        entrada.pedido = pedido;
        entrada.listo.countDown();
    }

    /** Quita la clave para permitir un reintento limpio tras un error. */
    public void fallar(String clave, RuntimeException error) {
        Entrada entrada = entradas.remove(clave);
        if (entrada == null) return;
        entrada.error = error;
        entrada.listo.countDown();
    }

    private void limpiarVencidas() {
        if (entradas.size() < ENTRADAS_MAXIMAS) return;
        long ahora = System.currentTimeMillis();
        Iterator<Map.Entry<String, Entrada>> it = entradas.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Entrada> e = it.next();
            if (e.getValue().expirada(ahora)) it.remove();
        }
    }

    private static final class Entrada {
        private final long creadoEn = System.currentTimeMillis();
        private final CountDownLatch listo = new CountDownLatch(1);
        private volatile Pedido pedido;
        private volatile RuntimeException error;

        private boolean expirada() {
            return expirada(System.currentTimeMillis());
        }

        private boolean expirada(long ahora) {
            return ahora - creadoEn > TTL_MS;
        }
    }
}
