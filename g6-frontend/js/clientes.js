/* ================================================================
   G6 TechStore · clientes.js
   Registro de clientes de la TIENDA (no de PagaYa). La web solo habla
   con el servidor del grupo; el PIN viaja en el cuerpo del POST y se
   guarda hasheado allí. El navegador recuerda el cliente para autocompletar
   el checkout, pero NUNCA guarda el PIN.
   ================================================================ */
'use strict';

const CLAVE_CLIENTE = 'g6Cliente';

function clienteGuardado() {
  try {
    return JSON.parse(localStorage.getItem(CLAVE_CLIENTE));
  } catch (e) {
    return null;
  }
}

function aplicarClienteGuardado() {
  const c = clienteGuardado();
  if (!c) return;
  const nombre = document.getElementById('campoNombre');
  const telefono = document.getElementById('campoTelefono');
  if (nombre && !nombre.value) nombre.value = c.nombre || '';
  if (telefono && !telefono.value) telefono.value = c.telefono || '';
  const estado = document.getElementById('estadoCliente');
  if (estado) estado.textContent = '✓ Cliente registrado: ' + c.nombre + ' (' + c.telefono + ')';
  const boton = document.getElementById('btnRegistrar');
  if (boton) boton.textContent = '👤 Cambiar de cuenta';
}

function recordarCliente(cliente) {
  // Solo nombre y teléfono: el PIN no se guarda en el navegador.
  localStorage.setItem(CLAVE_CLIENTE, JSON.stringify({
    telefono: cliente.telefono,
    nombre: cliente.nombre,
  }));
  aplicarClienteGuardado();
}

function abrirModalRegistro() {
  document.getElementById('modalRegistro').classList.remove('oculto');
  document.body.style.overflow = 'hidden';
}

function cerrarModalRegistro() {
  document.getElementById('modalRegistro').classList.add('oculto');
  document.body.style.overflow = '';
}

function enviarRegistro(e) {
  e.preventDefault();

  const nombre = document.getElementById('regNombre').value.trim();
  const telefono = document.getElementById('regTelefono').value.replace(/[-\s]/g, '');
  const pin = document.getElementById('regPin').value.trim();

  const errores = {
    regErrorNombre: nombre.length ? (nombre.length <= 80 ? '' : 'Máximo 80 caracteres') : 'Es obligatorio',
    regErrorTelefono: /^6\d{7}$/.test(telefono) ? '' : 'Debe tener 8 dígitos y empezar con 6',
    regErrorPin: /^\d{4}$/.test(pin) ? '' : 'Debe tener exactamente 4 dígitos',
  };
  Object.keys(errores).forEach(id => { document.getElementById(id).textContent = errores[id]; });
  if (Object.keys(errores).some(id => errores[id])) return;

  const boton = document.getElementById('btnGuardarRegistro');
  boton.disabled = true;
  boton.textContent = 'Creando cuenta…';

  fetch(API_BASE + '/api/clientes', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ nombre, telefono, pin }),
  })
    .then(resp => resp.json().then(cuerpo => ({ resp, cuerpo })))
    .then(({ resp, cuerpo }) => {
      if (resp.status === 201) {
        recordarCliente(cuerpo);
        cerrarModalRegistro();
        document.getElementById('formRegistro').reset();
        Aviso('✅ Cuenta creada. Tu checkout ya quedó con tus datos.');
      } else {
        Aviso('⚠️ ' + (cuerpo.mensaje || 'No se pudo registrar el cliente'));
      }
    })
    .catch(error => {
      Aviso('🔌 No se pudo conectar con el servidor: ' + error.message);
    })
    .finally(() => {
      boton.disabled = false;
      boton.textContent = 'Crear cuenta';
    });
}
