/* ================================================================
   G6 TechStore · catálogo.js
   Catálogo de productos con marcas y generador de ilustraciones SVG
   (todo inline: cero dependencias de internet, cero imágenes rotas)
   ================================================================ */

/* ----------------------------------------------------------------
   1. Base de productos
   categoria: celulares | laptops | audio | accesorios | almacenamiento | gaming
   stock: unidades disponibles · rating: promedio (0-5)
   ---------------------------------------------------------------- */
const CATEGORIAS = [
  { id: 'todos',          etiqueta: 'Todos'               },
  { id: 'celulares',      etiqueta: '📱 Celulares y tablets' },
  { id: 'laptops',        etiqueta: '💻 Laptops'          },
  { id: 'audio',          etiqueta: '🎧 Audio'            },
  { id: 'accesorios',     etiqueta: '🖱️ Accesorios'        },
  { id: 'almacenamiento', etiqueta: '💾 Almacenamiento'   },
  { id: 'gaming',         etiqueta: '🎮 Gaming'           },
];

const PRODUCTOS = [
  // ---------- Celulares y tablets ----------
  { id: 1,  nombre: 'Galaxy A54 5G',      marca: 'Samsung',  precio: 219.00, stock: 8,  rating: 4.6, categoria: 'celulares', tipo: 'celular'   },
  { id: 2,  nombre: 'Redmi Note 13',      marca: 'Xiaomi',   precio: 145.00, stock: 12, rating: 4.4, categoria: 'celulares', tipo: 'celular'   },
  { id: 3,  nombre: 'iPad 9.ª gen (10.2")', marca: 'Apple',  precio: 299.00, stock: 5,  rating: 4.8, categoria: 'celulares', tipo: 'tablet'    },
  { id: 4,  nombre: 'Motorola Edge 40',   marca: 'Motorola', precio: 189.00, stock: 4,  rating: 4.3, categoria: 'celulares', tipo: 'celular'   },

  // ---------- Laptops ----------
  { id: 5,  nombre: 'Pavilion 15',        marca: 'HP',       precio: 449.00, stock: 6,  rating: 4.5, categoria: 'laptops', tipo: 'laptop' },
  { id: 6,  nombre: 'IdeaPad 3',          marca: 'Lenovo',   precio: 385.00, stock: 7,  rating: 4.2, categoria: 'laptops', tipo: 'laptop' },
  { id: 7,  nombre: 'Inspiron 15',        marca: 'Dell',     precio: 425.00, stock: 5,  rating: 4.4, categoria: 'laptops', tipo: 'laptop' },
  { id: 8,  nombre: 'VivoBook 15',        marca: 'ASUS',     precio: 410.00, stock: 4,  rating: 4.3, categoria: 'laptops', tipo: 'laptop' },

  // ---------- Audio ----------
  { id: 9,  nombre: 'Audífonos WH-CH520', marca: 'Sony',     precio: 59.00,  stock: 15, rating: 4.5, categoria: 'audio', tipo: 'diadema' },
  { id: 10, nombre: 'Tune 510BT',         marca: 'JBL',      precio: 45.00,  stock: 18, rating: 4.4, categoria: 'audio', tipo: 'diadema' },
  { id: 11, nombre: 'Earbuds 2',          marca: 'Apple',    precio: 119.00, stock: 9,  rating: 4.7, categoria: 'audio', tipo: 'earbuds' },

  // ---------- Accesorios ----------
  { id: 12, nombre: 'MX Master 3S',       marca: 'Logitech', precio: 95.00,  stock: 10, rating: 4.8, categoria: 'accesorios', tipo: 'mouse'   },
  { id: 13, nombre: 'Webcam C920 HD',     marca: 'Logitech', precio: 68.00,  stock: 8,  rating: 4.6, categoria: 'accesorios', tipo: 'webcam'  },
  { id: 14, nombre: 'Monitor 24" FHD',    marca: 'Samsung',  precio: 139.00, stock: 6,  rating: 4.5, categoria: 'accesorios', tipo: 'monitor' },

  // ---------- Almacenamiento ----------
  { id: 15, nombre: 'SSD NVMe 1TB',       marca: 'Kingston', precio: 92.00,  stock: 14, rating: 4.7, categoria: 'almacenamiento', tipo: 'ssd' },
  { id: 16, nombre: 'USB 3.0 64GB',       marca: 'Kingston', precio: 12.00,  stock: 40, rating: 4.3, categoria: 'almacenamiento', tipo: 'usb' },

  // ---------- Gaming ----------
  { id: 17, nombre: 'Mouse G203 RGB',     marca: 'Logitech', precio: 35.00,  stock: 25, rating: 4.6, categoria: 'gaming', tipo: 'mouse'   },
  { id: 18, nombre: 'Teclado K552 RGB',   marca: 'Redragon', precio: 42.00,  stock: 20, rating: 4.5, categoria: 'gaming', tipo: 'teclado' },
];

/* ----------------------------------------------------------------
   2. Ilustraciones SVG por tipo de dispositivo
   Cada figura usa un degradado propio + sombra suave + brillo.
   ---------------------------------------------------------------- */
/* Sombra común a todas las ilustraciones */
const SOMBRA = `<ellipse cx="100" cy="124" rx="52" ry="7" fill="rgba(0,0,0,.35)"/>`;

function recibidorSVG(tipo, c1, c2) {
  const id = 'g-' + tipo + '-' + c1.replace('#', '');
  const defs = `<defs><linearGradient id="${id}" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0" stop-color="${c1}"/><stop offset="1" stop-color="${c2}"/>
    </linearGradient></defs>`;
  const cuerpo = `url(#${id})`;

  switch (tipo) {
    case 'celular':
      return { defs, cuerpo: `<rect x="78" y="22" width="44" height="88" rx="9" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="83" y="30" width="34" height="66" rx="4" fill="rgba(0,0,0,.45)"/>
        <rect x="93" y="24" width="14" height="3" rx="1.5" fill="rgba(0,0,0,.5)"/>
        <circle cx="92" cy="101" r="2.5" fill="rgba(255,255,255,.7)"/>
        <circle cx="100" cy="101" r="2.5" fill="rgba(255,255,255,.3)"/><circle cx="108" cy="101" r="2.5" fill="rgba(255,255,255,.3)"/>` };

    case 'tablet':
      return { defs, cuerpo: `<rect x="52" y="30" width="96" height="74" rx="9" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="60" y="38" width="80" height="56" rx="3" fill="rgba(0,0,0,.45)"/>
        <circle cx="100" cy="99" r="2.6" fill="rgba(255,255,255,.7)"/>` };

    case 'laptop':
      return { defs, cuerpo: `<rect x="50" y="38" width="100" height="60" rx="5" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="56" y="44" width="88" height="48" rx="2" fill="rgba(0,0,0,.5)"/>
        <rect x="38" y="100" width="124" height="8" rx="4" fill="${cuerpo}" stroke="rgba(255,255,255,.2)"/>
        <rect x="90" y="100" width="20" height="3" rx="1.5" fill="rgba(0,0,0,.4)"/>` };

    case 'diadema':
      return { defs, cuerpo: `<path d="M56 84 a44 46 0 0 1 88 0" fill="none" stroke="${cuerpo}" stroke-width="13" stroke-linecap="round"/>
        <rect x="44" y="76" width="24" height="40" rx="10" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="132" y="76" width="24" height="40" rx="10" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="50" y="84" width="12" height="24" rx="6" fill="rgba(0,0,0,.4)"/>
        <rect x="138" y="84" width="12" height="24" rx="6" fill="rgba(0,0,0,.4)"/>` };

    case 'earbuds':
      return { defs, cuerpo: `<rect x="58" y="70" width="42" height="40" rx="12" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="58" y="70" width="42" height="16" rx="8" fill="rgba(0,0,0,.35)"/>
        <path d="M40 34 a12 12 0 0 1 24 0 v22 a12 10 0 0 1 -24 0 z" fill="${cuerpo}" stroke="rgba(255,255,255,.3)"/>
        <path d="M136 34 a12 12 0 0 1 -24 0 v22 a12 10 0 0 0 24 0 z" fill="${cuerpo}" stroke="rgba(255,255,255,.3)"/>
        <circle cx="52" cy="44" r="6" fill="rgba(0,0,0,.45)"/><circle cx="148" cy="44" r="6" fill="rgba(0,0,0,.45)"/>` };

    case 'mouse':
      return { defs, cuerpo: `<rect x="72" y="40" width="56" height="76" rx="26" fill="${cuerpo}" stroke="rgba(255,255,255,.3)"/>
        <line x1="100" y1="48" x2="100" y2="84" stroke="rgba(0,0,0,.4)" stroke-width="3"/>
        <rect x="76" y="48" width="48" height="16" rx="8" fill="rgba(0,0,0,.45)"/>
        <rect x="94" y="52" width="12" height="9" rx="4" fill="rgba(255,255,255,.65)"/>
        <ellipse cx="100" cy="96" rx="10" ry="7" fill="rgba(0,0,0,.25)"/>` };

    case 'teclado':
      return { defs, cuerpo: `<rect x="40" y="58" width="120" height="56" rx="8" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="48" y="66" width="104" height="18" rx="3" fill="rgba(0,0,0,.45)"/>
        <g fill="rgba(0,0,0,.4)"><rect x="48" y="90" width="18" height="16" rx="2"/><rect x="70" y="90" width="18" height="16" rx="2"/>
        <rect x="92" y="90" width="18" height="16" rx="2"/><rect x="114" y="90" width="38" height="16" rx="2"/></g>
        <rect x="48" y="66" width="18" height="18" rx="2" fill="rgba(120,220,255,.9)"/>` };

    case 'monitor':
      return { defs, cuerpo: `<rect x="38" y="34" width="124" height="74" rx="7" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="45" y="41" width="110" height="60" rx="2" fill="rgba(0,0,0,.5)"/>
        <rect x="92" y="108" width="16" height="10" fill="${cuerpo}"/>
        <rect x="72" y="118" width="56" height="6" rx="3" fill="${cuerpo}" stroke="rgba(255,255,255,.2)"/>` };

    case 'webcam':
      return { defs, cuerpo: `<circle cx="100" cy="64" r="36" fill="${cuerpo}" stroke="rgba(255,255,255,.3)"/>
        <circle cx="100" cy="64" r="24" fill="rgba(0,0,0,.5)"/>
        <circle cx="100" cy="64" r="12" fill="rgba(90,200,250,.9)"/>
        <circle cx="94" cy="58" r="4" fill="rgba(255,255,255,.8)"/>
        <rect x="70" y="102" width="60" height="10" rx="5" fill="${cuerpo}" stroke="rgba(255,255,255,.2)"/>
        <circle cx="134" cy="40" r="4" fill="rgba(80,255,150,.9)"/>` };

    case 'ssd':
      return { defs, cuerpo: `<rect x="56" y="58" width="88" height="38" rx="6" fill="${cuerpo}" stroke="rgba(255,255,255,.3)"/>
        <rect x="64" y="66" width="72" height="22" rx="3" fill="rgba(0,0,0,.5)"/>
        <text x="76" y="82" font-family="Arial" font-size="13" font-weight="bold" fill="rgba(120,220,255,.95)">1TB</text>
        <rect x="140" y="70" width="12" height="14" fill="rgba(255,255,255,.35)"/>` };

    case 'usb':
      return { defs, cuerpo: `<rect x="104" y="56" width="26" height="52" rx="6" fill="${cuerpo}" stroke="rgba(255,255,255,.3)"/>
        <rect x="70" y="76" width="34" height="12" rx="3" fill="${cuerpo}" stroke="rgba(255,255,255,.25)"/>
        <rect x="74" y="78" width="10" height="8" fill="rgba(255,255,255,.6)"/><rect x="88" y="78" width="10" height="8" fill="rgba(255,255,255,.6)"/>
        <circle cx="117" cy="70" r="3" fill="rgba(255,255,255,.7)"/>` };

    default:
      return { defs, cuerpo: `<rect x="70" y="50" width="60" height="60" rx="10" fill="${cuerpo}"/>` };
  }
}

/* Colores por categoría (degradados) */
const PALETA = {
  celulares:      ['#38bdf8', '#0ea5e9'],
  laptops:        ['#a78bfa', '#7c3aed'],
  audio:          ['#4ade80', '#16a34a'],
  accesorios:     ['#fbbf24', '#f59e0b'],
  almacenamiento: ['#f472b6', '#db2777'],
  gaming:         ['#fb7185', '#e11d48'],
};

/* ----------------------------------------------------------------
   3. Fotos reales del catálogo (Wikimedia Commons · ver CREDITOS.md)
   Si una foto no carga, la tarjeta cae a su ilustración SVG.
   ---------------------------------------------------------------- */
const FOTOS = {
  1: 'img/p1.png',   2: 'img/p2.jpg',  3: 'img/p3.jpg',  4: 'img/p4.jpg',
  5: 'img/p5.jpg',   6: 'img/p6.jpg',  7: 'img/p7.jpg',  8: 'img/p8.jpg',
  9: 'img/p9.jpg',  10: 'img/p10.jpg', 11: 'img/p11.jpg', 12: 'img/p12.jpg',
  13: 'img/p13.jpg', 14: 'img/p14.png', 15: 'img/p15.jpg', 16: 'img/p16.jpg',
  17: 'img/p17.jpg', 18: 'img/p18.jpg',
};

/* Ilustración SVG (fallback o miniatura por defecto) */
function figuraSVGProducto(producto) {
  const [c1, c2] = PALETA[producto.categoria] || ['#94a3b8', '#475569'];
  const p = recibidorSVG(producto.tipo, c1, c2);
  return `<svg viewBox="0 0 200 140" role="img" aria-label="${producto.marca} ${producto.nombre}">
    ${p.defs}${SOMBRA}${p.cuerpo}</svg>`;
}

/* Miniatura: foto real si hay una y SVG si no (o si la foto falla) */
function miniaturaDe(producto) {
  const foto = FOTOS[producto.id];
  if (!foto) return figuraSVGProducto(producto);
  return `<img class="tarjeta__foto" src="${foto}"
      alt="${producto.marca} ${producto.nombre}"
      data-fallback="${producto.id}" loading="lazy"
      onerror="miniaturaSVG(this)">`;
}

/* Fallback global para <img> rota (la llama el atributo onerror) */
function miniaturaSVG(img) {
  const prod = PRODUCTOS.find(p => String(p.id) === String(img.dataset.fallback));
  if (prod) img.outerHTML = figuraSVGProducto(prod);
  else img.style.display = 'none';
}

/* util: formateo de balboas */
const dinero = n => 'B/. ' + n.toFixed(2);
