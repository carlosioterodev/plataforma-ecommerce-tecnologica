/* ================================================================
   G6 TechStore · validaciones.js
   Reglas de formulario y del contrato de PagaYa, validadas en vivo.
   ================================================================ */
'use strict';

const Validar = {
  /** Teléfono PagaYa: 8 dígitos que empiezan con 6 (acepta 6000-0001) */
  telefono(valor) {
    const limpio = (valor || '').replace(/[\s-]/g, '');
    const ok = /^6\d{7}$/.test(limpio);
    return { ok, valor: limpio, mensaje: ok ? '' : 'Debe tener 8 dígitos y empezar con 6 (ej.: 60000001)' };
  },

  /** Nombre: al menos 3 letras, sin números raros */
  nombre(valor) {
    const v = (valor || '').trim();
    const ok = /^[A-Za-zÁÉÍÓÚÑáéíóúñü'\.\-\s]{3,60}$/.test(v);
    return { ok, valor: v, mensaje: ok ? '' : 'Escriba su nombre (mínimo 3 caracteres, sin símbolos raros)' };
  },

  /* Regla del contrato PagaYa: monto > 0, máximo 2 decimales, tope 500.00 por cobro */
  monto(n) {
    if (!(n > 0))                       return { ok: false, mensaje: 'El carrito está vacío' };
    if (n > 500.00)                     return { ok: false, mensaje: 'PagaYa permite máximo B/. 500.00 por cobro' };
    if (Math.round(n * 100) !== n * 100) return { ok: false, mensaje: 'Monto inválido (máx. 2 decimales)' };
    return { ok: true, mensaje: '' };
  },

  /* Validación en vivo de un campo: pinta borde y mensaje */
  enVivo(input, errorDiv, funcion) {
    const checar = () => {
      const r = funcion(input.value);
      input.classList.toggle('campo--error', !r.ok && input.value !== '');
      input.classList.toggle('campo--ok',    r.ok);
      errorDiv.textContent = (input.value !== '' && !r.ok) ? r.mensaje : '';
    };
    input.addEventListener('input', checar);
    input.addEventListener('blur', checar);
  },
};
