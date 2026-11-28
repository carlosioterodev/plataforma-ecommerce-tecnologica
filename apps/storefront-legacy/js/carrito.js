/* ================================================================
   G6 TechStore · carrito.js
   Carrito en memoria + persistencia en localStorage.
   No llama a ningún servidor: solo maneja el estado del lado cliente.
   ================================================================ */
'use strict';

const Carrito = {
  /** contenido: [{id, nombre, marca, precio, cantidad}] */
  contenido: [],
  CLAVE: 'g6_techstore_carrito',

  cargar() {
    try {
      const crudo = localStorage.getItem(this.CLAVE);
      this.contenido = crudo ? JSON.parse(crudo) : [];
      // Si el catálogo cambió, descartamos ítems que ya no existen
      this.contenido = this.contenido.filter(i =>
        PRODUCTOS.some(p => p.id === i.id && i.cantidad > 0));
    } catch (e) {
      this.contenido = []; // localStorage corrupto o bloqueado
    }
    this.guardar();
  },

  guardar() {
    try { localStorage.setItem(this.CLAVE, JSON.stringify(this.contenido)); } catch (e) { /* ignorar */ }
  },

  agregar(idProducto) {
    const p = PRODUCTOS.find(x => x.id === idProducto);
    if (!p) return false;
    if (p.stock <= 0) { Aviso('❌ Sin stock disponible para ' + p.nombre); return false; }

    const linea = this.contenido.find(i => i.id === idProducto);
    if (linea) {
      if (linea.cantidad + 1 > p.stock) { Aviso('⚠️ Solo hay ' + p.stock + ' unidades de ' + p.nombre); return false; }
      linea.cantidad++;
    } else {
      this.contenido.push({ id: p.id, nombre: p.nombre, marca: p.marca, precio: p.precio, cantidad: 1 });
    }
    this.guardar();
    Aviso('🛒 ' + p.marca + ' ' + p.nombre + ' agregado');
    return true;
  },

  quitar(idProducto) {
    this.contenido = this.contenido.filter(i => i.id !== idProducto);
    this.guardar();
  },

  vaciar() {
    this.contenido = [];
    this.guardar();
  },

  items()    { return this.contenido.length; },
  subtotal() { return this.contenido.reduce((t, i) => t + i.precio * i.cantidad, 0); },

  /** Texto de descripción para el cobro de PagaYa (máx. 120 caracteres, regla del contrato) */
  descripcionPago() {
    const nombres = this.contenido.map(i => i.cantidad + 'x ' + i.marca + ' ' + i.nombre).join(', ');
    return nombres.length > 120 ? nombres.slice(0, 117) + '…' : nombres;
  },

  referenciaPedido() {
    // Referencia única y legible para rastrear el pedido en PagaYa (máx. 40 chars)
    return 'G6-' + Date.now().toString(36).toUpperCase();
  },
};
