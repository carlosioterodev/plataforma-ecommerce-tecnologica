/* ================================================================
   G6 TechStore · app.js
   Ensambla la página: render del catálogo, carrito, checkout y avisos.
   ================================================================ */
'use strict';

/* ---------------- Avisos flotantes (toasts) ---------------- */
function Aviso(texto) {
  const zona = document.getElementById('zonaAvisos');
  const el = document.createElement('div');
  el.className = 'aviso';
  el.textContent = texto;
  zona.appendChild(el);
  setTimeout(() => { el.classList.add('aviso--fuera'); }, 2400);
  setTimeout(() => el.remove(), 2900);
}

/* ---------------- Catálogo: filtros y tarjetas ---------------- */
let categoriaActual = 'todos';

function filtrar() {
  const texto = (document.getElementById('buscador').value || '').trim().toLowerCase();
  return PRODUCTOS.filter(p => {
    const pasaCategoria = categoriaActual === 'todos' || p.categoria === categoriaActual;
    const pasaTexto = !texto ||
      (p.marca + ' ' + p.nombre).toLowerCase().includes(texto);
    return pasaCategoria && pasaTexto;
  });
}

function estrellas(rating) {
  const llenas = Math.round(rating);
  return '<span class="estrellas">' + '★'.repeat(llenas) +
         '<span class="estrellas--vacias">' + '★'.repeat(5 - llenas) + '</span></span>';
}

function renderCatalogo() {
  const lista = filtrar();
  document.getElementById('rejillaProductos').innerHTML = lista.map(p => `
    <article class="tarjeta ${p.stock === 0 ? 'tarjeta--agotado' : ''}" data-id="${p.id}">
      <div class="tarjeta__marca">${p.marca}</div>
      <div class="tarjeta__figura">${miniaturaDe(p)}</div>
      <div class="tarjeta__info">
        <h3>${p.marca} ${p.nombre}</h3>
        <div class="tarjeta__rating" aria-label="Calificación ${p.rating} de 5">${estrellas(p.rating)} <em>${p.rating}</em></div>
        <div class="tarjeta__pie">
          <strong class="tarjeta__precio">${dinero(p.precio)}</strong>
          <small>${p.stock > 0
            ? (p.stockBajo ? '⚠️ stock bajo: ' + p.stock : '✅ stock: ' + p.stock)
            : '❌ sin stock'}</small>
        </div>
        <button class="boton-agregar" ${p.stock === 0 ? 'disabled' : ''}
                data-id="${p.id}">${p.stock === 0 ? 'Agotado' : '+ Agregar'}</button>
      </div>
    </article>`).join('');

  document.getElementById('mensajeVacio').classList.toggle('oculto', lista.length > 0);
  document.getElementById('conteoProductos').textContent =
    lista.length + (lista.length === 1 ? ' producto' : ' productos');

  // el título de la sección cambia según el filtro
  const cat = CATEGORIAS.find(c => c.id === categoriaActual);
  document.getElementById('tituloCatalogo').textContent = cat ? cat.etiqueta.replace(/^\S+\s/, '') : 'Todos los productos';
}

function renderCategorias() {
  document.getElementById('barraCategorias').innerHTML = CATEGORIAS.map(c =>
    `<button class="chipo-categoria ${c.id === categoriaActual ? 'chipo-categoria--activo' : ''}"
             data-cat="${c.id}">${c.etiqueta}</button>`).join('');
}

/* ---------------- Carrito: panel lateral ---------------- */
let carritoAbierto = false;

function renderCarrito() {
  document.getElementById('contadorCarrito').textContent = Carrito.items();

  if (!carritoAbierto) return;
  const panel = document.getElementById('panelCarrito');
  const cabecera = `
    <div class="carrito__cabecera">
      <h3>Tu carrito</h3>
      <button class="carrito-cerrar" id="btnCerrarCarrito" title="Volver al catálogo">✕ Cerrar</button>
    </div>`;

  if (Carrito.items() === 0) {
    panel.innerHTML = `${cabecera}
      <div class="carrito-vacio"><span>🛒</span><p>Tu carrito está vacío</p>
      <button class="link-secundario link-secundario--destacada" id="btnVolverCatalogo">← Volver al catálogo</button></div>`;
    document.getElementById('btnCerrarCarrito').addEventListener('click', cerrarPanelCarrito);
    document.getElementById('btnVolverCatalogo').addEventListener('click', volverAlCatalogo);
    return;
  }
  panel.innerHTML = `
    ${cabecera}
    <ul class="carrito__items">
      ${Carrito.contenido.map(i => `
        <li data-id="${i.id}">
          <div class="carrito__item-info"><strong>${i.marca} ${i.nombre}</strong>
          <small>${i.cantidad} × ${dinero(i.precio)}</small></div>
          <div><strong>${dinero(i.precio * i.cantidad)}</strong>
          <button class="carrito-borrar" aria-label="Quitar ${i.nombre}">✕</button></div>
        </li>`).join('')}
    </ul>
    <div class="carrito__total">
      <span>Subtotal</span><strong>${dinero(Carrito.subtotal())}</strong>
    </div>
    <button class="boton-principal boton-principal--full" id="btnIrAPago">Continuar al pago ⚡</button>
    <button class="link-secundario" id="btnSeguirComprando">← Seguir comprando</button>
    <button class="link-secundario link-secundario--peligro" id="btnVaciarCarrito">Vaciar carrito</button>`;

  panel.querySelectorAll('.carrito-borrar').forEach(b =>
    b.addEventListener('click', e => {
      Carrito.quitar(Number(e.currentTarget.dataset.id || e.target.closest('li').dataset.id));
      renderCarrito();
    }));
  document.getElementById('btnCerrarCarrito').addEventListener('click', cerrarPanelCarrito);
  document.getElementById('btnIrAPago').addEventListener('click', abrirCheckout);
  document.getElementById('btnSeguirComprando').addEventListener('click', volverAlCatalogo);
  document.getElementById('btnVaciarCarrito').addEventListener('click', () => { Carrito.vaciar(); renderCarrito(); });
}

/* Cerrar el carrito y regresar al catálogo */
function volverAlCatalogo() {
  cerrarPanelCarrito();
  document.querySelector('.catalogo').scrollIntoView({ behavior: 'smooth' });
}

/* ---------------- Checkout ---------------- */
function abrirCheckout() {
  if (Carrito.items() === 0) { Aviso('Tu carrito está vacío'); return; }
  cerrarPanelCarrito();

  document.getElementById('listaResumen').innerHTML = Carrito.contenido.map(i =>
    `<li><span>${i.cantidad}× ${i.marca} ${i.nombre}</span><strong>${dinero(i.precio * i.cantidad)}</strong></li>`).join('');

  actualizarMontosCheckout();
  document.getElementById('panelCheckout').classList.remove('oculto');
  document.body.style.overflow = 'hidden';
}

function cerrarCheckout() {
  document.getElementById('panelCheckout').classList.add('oculto');
  document.body.style.overflow = '';
}

function actualizarMontosCheckout() {
  const total = Carrito.subtotal();
  document.getElementById('totalResumen').textContent = dinero(total);
  document.getElementById('btnPagarMonto').textContent = dinero(total);
}

function enviarPago(e) {
  e.preventDefault();

  // Regla G6: hace falta una cuenta activa en la tienda para poder comprar.
  if (!clienteGuardado()) {
    Aviso('⚠️ Necesitas una cuenta activa para comprar. Crea una cuenta o inicia sesión.');
    abrirModalRegistro('login');
    return;
  }

  const total = Carrito.subtotal();
  const rMonto = Validar.monto(total);
  if (!rMonto.ok) { Aviso('⚠️ ' + rMonto.mensaje); return; }

  const campoTel = document.getElementById('campoTelefono');
  const rTel = Validar.telefono(campoTel.value);
  const campoNom = document.getElementById('campoNombre');
  const rNom = Validar.nombre(campoNom.value);

  marcarError(campoTel, document.getElementById('errorTelefono'), rTel.ok ? '' : rTel.mensaje);
  marcarError(campoNom, document.getElementById('errorNombre'),   rNom.ok ? '' : rNom.mensaje);
  if (!rTel.ok || !rNom.ok) { Aviso('⚠️ Revisa los datos del formulario'); return; }

  /* 👉 Aquí es donde el SERVIDOR del grupo creará el cobro en PagaYa.
         La página web NUNCA llama a PagaYa directamente. */
  iniciarPagoPagaYa({
    telefono: rTel.valor,
    nombre:   rNom.valor,
    descripcion: Carrito.descripcionPago() + (document.getElementById('campoNota').value.trim()
      ? ' — ' + document.getElementById('campoNota').value.trim() : ''),
    referencia: Carrito.referenciaPedido(),
    monto: total,
    detalle: Carrito.descripcionPago(),
    // Regla propia del Grupo 6: el servidor conoce los productos y sus precios.
    items: Carrito.contenido.map(i => ({ id: i.id, cantidad: i.cantidad })),
  });
}

function marcarError(input, divError, mensaje) {
  input.classList.toggle('campo--error', !!mensaje);
  input.classList.toggle('campo--ok', !mensaje && input.value !== '');
  divError.textContent = mensaje;
}

/* ---------------- Panel carrito ---------------- */
function abrirPanelCarrito() { carritoAbierto = true; document.getElementById('panelCarrito').classList.remove('oculto'); renderCarrito(); }
function cerrarPanelCarrito() {
  carritoAbierto = false;
  const panel = document.getElementById('panelCarrito');
  if (panel) { panel.classList.add('oculto'); panel.innerHTML = ''; }
}

/* ---------------- Catálogo real (inventario del servidor) ---------------- */
function cargarCatalogoDelServidor() {
  return fetch('/api/productos')
    .then(r => r.ok ? r.json() : Promise.reject(new Error('Sin catálogo del servidor')))
    .then(lista => {
      if (!Array.isArray(lista) || lista.length === 0) return;
      PRODUCTOS.length = 0;
      lista.forEach(p => PRODUCTOS.push({
        id: Number(p.id), nombre: p.nombre, marca: p.marca, precio: Number(p.precio),
        stock: Number(p.stock), rating: Number(p.rating), categoria: p.categoria,
        tipo: p.tipo, stockBajo: !!p.stockBajo
      }));
      Carrito.cargar();                 // revalida el carrito contra el stock real
      renderCategorias(); renderCatalogo(); renderCarrito();
    })
    .catch(() => { /* sin backend: se mantiene el catálogo estático de catalogo.js */ });
}

/* ---------------- Arranque ---------------- */
document.addEventListener('DOMContentLoaded', () => {
  renderCategorias();
  renderCatalogo();
  Carrito.cargar();
  renderCarrito();
  cargarCatalogoDelServidor();   // reemplaza el catálogo estático por el inventario real

  document.getElementById('barraCategorias').addEventListener('click', e => {
    const b = e.target.closest('[data-cat]');
    if (!b) return;
    categoriaActual = b.dataset.cat;
    renderCategorias(); renderCatalogo();
  });

  document.getElementById('buscador').addEventListener('input', renderCatalogo);

  document.getElementById('rejillaProductos').addEventListener('click', e => {
    const b = e.target.closest('.boton-agregar');
    if (!b) return;
    if (Carrito.agregar(Number(b.dataset.id))) {
      b.classList.add('boton-agregar--ok');
      setTimeout(() => b.classList.remove('boton-agregar--ok'), 700);
      renderCarrito();
    }
  });

  // el icono del carrito ahora alterna: abre si está cerrado, cierra si está abierto
  document.getElementById('btnCarrito').addEventListener('click', () => {
    if (carritoAbierto) cerrarPanelCarrito(); else abrirPanelCarrito();
  });

  // tecla Esc cierra el carrito (si el checkout no está visible)
  document.addEventListener('keydown', e => {
    if (e.key !== 'Escape') return;
    const checkout = document.getElementById('panelCheckout');
    if (checkout && !checkout.classList.contains('oculto')) return; // en checkout no interfiere
    cerrarPanelCarrito();
  });
  document.getElementById('logo').addEventListener('click', e => {
    e.preventDefault(); categoriaActual = 'todos';
    document.getElementById('buscador').value = '';
    renderCategorias(); renderCatalogo();
    document.querySelector('.catalogo').scrollIntoView({ behavior: 'smooth' });
  });

  document.getElementById('btnCerrarCheckout').addEventListener('click', cerrarCheckout);
  document.getElementById('formCheckout').addEventListener('submit', enviarPago);

  // Cuenta de la tienda: siempre accesible desde la cabecera.
  aplicarClienteGuardado();
  document.getElementById('btnRegistrar').addEventListener('click', () => abrirModalRegistro());
  document.getElementById('btnCerrarRegistro').addEventListener('click', cerrarModalRegistro);
  document.getElementById('formRegistro').addEventListener('submit', enviarRegistro);
  document.getElementById('formLogin').addEventListener('submit', enviarLogin);
  document.getElementById('tabCrearCuenta').addEventListener('click', () => seleccionarModoCuenta('registro'));
  document.getElementById('tabIniciarSesion').addEventListener('click', () => seleccionarModoCuenta('login'));

  document.getElementById('btnCerrarModal').addEventListener('click', () => {
    cerrarModalPago();
    Carrito.vaciar(); renderCarrito();
    Aviso('✅ Pedido registrado. ¡Gracias por tu compra!');
  });

  // validación en vivo de nombre y teléfono
  Validar.enVivo(document.getElementById('campoNombre'),   document.getElementById('errorNombre'),   Validar.nombre);
  Validar.enVivo(document.getElementById('campoTelefono'), document.getElementById('errorTelefono'), Validar.telefono);

  // overlay del modal: clic fuera NO cierra porque el pago está en curso (alivio para el demo)
});
