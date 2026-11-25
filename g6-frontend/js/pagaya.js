/* ================================================================
   G6 TechStore · pagaya.js
   Única parte que "habla" con el servidor del grupo (NUNCA con
   PagaYa directamente — regla del taller: la página web se comunica
   SOLO con el servidor del grupo en el puerto 8081).

   CONTRATO asumido con la API de [compañero]:
     POST  ${API_BASE}/api/pedidos                → 201 { id, estado: "PENDIENTE" }
           cuerpo: { telefono, nombre, descripcion, referencia, monto, detalle,
                     items: [{ id, cantidad }] }
     GET   ${API_BASE}/api/pedidos/{id}           → 200 { id, estado, monto }
           estado ∈ PENDIENTE | PAGADO | RECHAZADO | ANULADO | VENCIDO

   Si el servidor aún no existe, DEMO_SIN_BACKEND simula el flujo
   completo en el navegador para poder ver y grabar la interfaz.
   ================================================================ */
'use strict';

/* ---------------- Configuración (una sola línea) ---------------- */
const API_BASE = 'http://localhost:8085';   // servidor Java del grupo (8081 en la entrega; 8085 en pruebas locales)
const DEMO_SIN_BACKEND = false;              // ⬅️ cámbialo a false cuando el API esté listo
const INTERVALO_POLLING_MS = 3000;          // consultar estado cada 3 segundos (contrato PagaYa)
const TIEMPO_DEMO_MS = 8000;                // en demo: el cobro se "aprueba" a los ~8 s

/* ----------------------------------------------------------------
   Iniciar el flujo de pago desde el checkout
   ---------------------------------------------------------------- */
function iniciarPagoPagaYa({ telefono, nombre, descripcion, referencia, monto, detalle, items }) {
  const modal = document.getElementById('modalPago');

  prenderModal({ monto, detalle, cobroId: null });
  modalPaso('esperandoCliente');

  if (DEMO_SIN_BACKEND) return pagoDemo({ monto, detalle });

  /* ---------- Flujo real: 1) el SERVIDOR crea el cobro en PagaYa ---------- */
  fetch(API_BASE + '/api/pedidos', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ telefono, nombre, descripcion, referencia, monto, detalle, items }),
  })
  .then(resp => {
    if (resp.status === 201) return resp.json();
    return resp.json().then(err => { throw new Error(err.mensaje || ('Error del servidor: ' + resp.status)); });
  })
  .then(pedido => {
    prenderModal({ monto, detalle, cobroId: pedido.id });
    return sondearEstado(pedido.id);        // 2) poll del estado hasta que deje de ser PENDIENTE
  })
  .catch(error => {
    if (error.name === 'TypeError') {
      cerrarModalPago();
      Aviso('🔌 No se pudo conectar con el servidor (' + API_BASE + '). ¿Está corriendo java -jar tienda-g6.jar?');
    } else {
      modalFallo(error.message);
    }
  });
}

/* Polling: cada 3 s pregunta si el cliente ya aprobó (o rechazó/venció) */
function sondearEstado(idPedido) {
  return fetch(`${API_BASE}/api/pedidos/${idPedido}`)
    .then(r => r.ok ? r.json() : Promise.reject(new Error('No se pudo consultar el pedido ' + idPedido)))
    .then(pedido => {
      switch (pedido.estado) {
        case 'PAGADO':     modalExito(); return pedido;
        case 'RECHAZADO':  modalFallo('El cliente rechazó el cobro en su billetera.'); return pedido;
        case 'ANULADO':    modalFallo('El cobro fue anulado.'); return pedido;
        case 'VENCIDO':    modalFallo('El cobro venció (pasaron los 10 minutos). Intenta de nuevo.'); return pedido;
        default:           // sigue PENDIENTE → volver a consultar
          return new Promise(res => setTimeout(() => res(sondearEstado(idPedido)), INTERVALO_POLLING_MS));
      }
    })
    .catch(error => { modalFallo('Falló la consulta: ' + error.message); });
}

/* ----------------------------------------------------------------
   Modo DEMO (sin backend): simula el ciclo completo en el navegador
   ---------------------------------------------------------------- */
function pagoDemo({ monto, detalle }) {
  const cobroFalso = Math.floor(Math.random() * 900 + 100);
  prenderModal({ monto, detalle, cobroId: cobroFalso });
  setTimeout(() => modalExito(), TIEMPO_DEMO_MS);
}

/* ----------------------------------------------------------------
   Estados visuales del modal
   ---------------------------------------------------------------- */
function modalPaso(fase) {
  const spinner = document.querySelector('#modalEstado .spinner');
  const msg = document.getElementById('modalMensaje');

  // El spinner deja de existir cuando el estado se reemplaza por el check/la X
  if (spinner) spinner.style.display = fase === 'aprobado' ? 'none' : 'block';

  const pasos = { esperandoCliente: 'pasoAprobar', pagado: 'pasoPagado' };
  ['pasoAprobar', 'pasoPagado'].forEach(id =>
    document.getElementById(id).classList.remove('paso--hecho'));

  if (fase === 'esperandoCliente') {
    document.getElementById('pasoAprobar').classList.add('paso--activo');
    msg.textContent = 'Esperando la aprobación del cliente en su billetera…';
  } else if (fase === 'aprobado') {
    ['pasoAprobar', 'pasoPagado'].forEach(id => {
      document.getElementById(id).classList.remove('paso--activo');
      document.getElementById(id).classList.add('paso--hecho');
    });
    msg.textContent = '¡Pago aprobado!';
  }
}

function prenderModal({ monto, detalle, cobroId }) {
  document.getElementById('modalMonto').textContent   = dinero(monto);
  document.getElementById('modalDetalle').textContent =
    (cobroId ? `Cobro #${cobroId} · ` : 'Creando cobro en PagaYa… · ') + detalle;
  // Reconstruye el estado interno del modal (vista de espera con spinner):
  // necesario si el intento anterior terminó en fallo (rechazo, vencimiento…).
  document.getElementById('modalEstado').innerHTML =
    `<div class="spinner" aria-hidden="true"></div>
     <p id="modalMensaje"></p>`;
  document.getElementById('btnCerrarModal').classList.add('oculto');
  modalPaso('esperandoCliente');
  document.getElementById('modalPago').classList.remove('oculto');
  document.body.style.overflow = 'hidden'; // congela el scroll detrás
}

function modalExito() {
  document.getElementById('modalEstado').innerHTML =
    `<div class="check-exito" aria-hidden="true"><svg viewBox="0 0 52 52"><circle cx="26" cy="26" r="24"/><path d="M14 27l8 8 16-16"/></svg></div>
     <p id="modalMensaje">Pago aprobado. ¡Tu pedido está confirmado! 🎉</p>`;
  document.getElementById('modalMensaje').classList.remove('oculto');
  modalPaso('aprobado');
  document.getElementById('btnCerrarModal').classList.remove('oculto');
}

function modalFallo(mensaje) {
  document.getElementById('modalEstado').innerHTML =
    `<div class="pluck-fallo" aria-hidden="true">✕</div><p id="modalMensaje">${mensaje}</p>`;
  document.getElementById('btnCerrarModal').classList.remove('oculto');
}

function cerrarModalPago() {
  document.getElementById('modalPago').classList.add('oculto');
  document.body.style.overflow = '';
}
