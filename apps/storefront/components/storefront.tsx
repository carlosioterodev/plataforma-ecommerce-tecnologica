'use client'

import Image from 'next/image'
import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { ArrowDownRight, ArrowRight, ArrowUpRight, Check, Headphones, Search, ShieldCheck, ShoppingBag, Snowflake, Truck, UserRound, X } from 'lucide-react'
import { Nieve } from './nieve'
import { cn } from '@/lib/utils'
import {
  cancelarPedido,
  consultarPedido,
  crearPedido,
  iniciarSesion,
  obtenerProductos,
  type ClienteSesion,
  type G6Producto,
} from '@/lib/g6-api'

type CartLine = { product: G6Producto; quantity: number }
type FasePago = 'esperando' | 'pagado' | 'fallo' | 'cancelado'

const CLAVE_CLIENTE = 'g6Cliente'
const CLAVE_CARRITO = 'g6_techstore_carrito'
const INTERVALO_POLLING_MS = 3000

const formatoDinero = new Intl.NumberFormat('es-PA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const formatPrice = (amount: number | string) => `B/. ${formatoDinero.format(Number(amount) || 0)}`

/** Las fotos del catálogo G6 viven en public/img; el id coincide con pN. */
const extensionesImagen: Record<number, string> = { 1: 'png', 14: 'png' }
function imagenProducto(producto: G6Producto) {
  return `/img/p${producto.id}.${extensionesImagen[producto.id] ?? 'jpg'}`
}

function leerCliente(): ClienteSesion | null {
  try {
    const crudo = localStorage.getItem(CLAVE_CLIENTE)
    if (!crudo) return null
    const datos = JSON.parse(crudo) as Partial<ClienteSesion>
    return datos.telefono && datos.nombre ? { telefono: datos.telefono, nombre: datos.nombre } : null
  } catch {
    return null
  }
}

/** Solo nombre y teléfono se guardan en el navegador. Nunca el PIN ni la API Key. */
function guardarCliente(cliente: ClienteSesion | null) {
  try {
    if (cliente) localStorage.setItem(CLAVE_CLIENTE, JSON.stringify({ telefono: cliente.telefono, nombre: cliente.nombre }))
    else localStorage.removeItem(CLAVE_CLIENTE)
  } catch {
    /* almacenamiento bloqueado: la sesión sigue viva en memoria */
  }
}

function descripcionPago(cart: CartLine[]) {
  const texto = cart.map(({ product, quantity }) => `${quantity}x ${product.marca} ${product.nombre}`).join(', ')
  return texto.length > 120 ? `${texto.slice(0, 117)}…` : texto
}

function ProductoImagen({ producto, indice }: { producto: G6Producto; indice: number }) {
  const [fallo, setFallo] = useState(false)
  if (fallo) return <div className={`product-image-fallback tone-${indice % 4}`}><span>G6</span></div>
  return (
    <img
      className="product-image"
      src={imagenProducto(producto)}
      alt={`${producto.marca} ${producto.nombre}`}
      loading="lazy"
      onError={() => setFallo(true)}
    />
  )
}

export function Storefront() {
  const [productos, setProductos] = useState<G6Producto[]>([])
  const [cargando, setCargando] = useState(true)
  const [errorCatalogo, setErrorCatalogo] = useState('')
  const [activeCategory, setActiveCategory] = useState('Todo')
  const [search, setSearch] = useState('')
  const [cart, setCart] = useState<CartLine[]>([])
  const [cartOpen, setCartOpen] = useState(false)
  const cartDialogRef = useRef<HTMLDialogElement>(null)

  const [addedProductIds, setAddedProductIds] = useState<number[]>([])
  const addedTimersRef = useRef<Map<number, ReturnType<typeof setTimeout>>>(new Map())
  const [badgePop, setBadgePop] = useState(false)
  const badgeTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null)

  const [cliente, setCliente] = useState<ClienteSesion | null>(null)
  const [cuentaAbierta, setCuentaAbierta] = useState(false)
  const [telefono, setTelefono] = useState('')
  const [pin, setPin] = useState('')
  const [cuentaError, setCuentaError] = useState('')
  const [cuentaEnviando, setCuentaEnviando] = useState(false)
  const [aviso, setAviso] = useState('')

  // La preferencia se lee tras montar para que el HTML exportado y el cliente
  // coincidan; si el sistema pide menos movimiento, la nieve empieza apagada.
  const [nieveActiva, setNieveActiva] = useState(false)
  const [nieveLista, setNieveLista] = useState(false)
  useEffect(() => {
    const guardada = window.localStorage.getItem('g6_nieve')
    const sinMovimiento = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    setNieveActiva(guardada === null ? !sinMovimiento : guardada === '1')
    setNieveLista(true)
  }, [])
  useEffect(() => {
    if (nieveLista) window.localStorage.setItem('g6_nieve', nieveActiva ? '1' : '0')
  }, [nieveActiva, nieveLista])

  const [nota, setNota] = useState('')
  const [checkoutError, setCheckoutError] = useState('')
  const [checkingOut, setCheckingOut] = useState(false)

  const [pago, setPago] = useState<{ id: number; monto: number; detalle: string; fase: FasePago; mensaje: string } | null>(null)
  const sondeoRef = useRef(0)

  function detenerSondeo() {
    sondeoRef.current += 1
  }

  async function cargarProductos() {
    try {
      const lista = await obtenerProductos()
      setProductos(lista)
      setErrorCatalogo('')
    } catch (error) {
      setErrorCatalogo(error instanceof Error ? error.message : 'No pudimos cargar el catálogo.')
    } finally {
      setCargando(false)
    }
  }

  useEffect(() => {
    setCliente(leerCliente())
    try {
      const crudo = localStorage.getItem(CLAVE_CARRITO)
      const datos = crudo ? (JSON.parse(crudo) as Array<{ id: number; quantity: number }>) : []
      if (Array.isArray(datos)) {
        setCart(datos.filter((linea) => linea.id && linea.quantity > 0).map((linea) => ({ product: { id: linea.id } as G6Producto, quantity: linea.quantity })))
      }
    } catch {
      /* carrito corrupto: se descarta */
    }
    void cargarProductos()
    return detenerSondeo
  }, [])

  // Al llegar el catálogo, descartamos productos inexistentes y ajustamos al stock disponible.
  useEffect(() => {
    if (!productos.length || cargando) return
    setCart((actual) => {
      const saneado = actual.flatMap((linea) => {
        const producto = productos.find((item) => item.id === linea.product.id)
        if (!producto || producto.stock <= 0) return []
        return [{ product: producto, quantity: Math.min(linea.quantity, producto.stock) }]
      })
      try {
        localStorage.setItem(CLAVE_CARRITO, JSON.stringify(saneado.map(({ product, quantity }) => ({ id: product.id, quantity }))))
      } catch { /* ignorar */ }
      return saneado
    })
  }, [productos, cargando])

  useEffect(() => {
    if (cartOpen && cartDialogRef.current && !cartDialogRef.current.open) cartDialogRef.current.showModal()
  }, [cartOpen])

  const categories = useMemo(
    () => ['Todo', ...Array.from(new Set(productos.map((producto) => producto.categoria || producto.tipo).filter(Boolean)))],
    [productos],
  )
  const visibleProducts = productos.filter((producto) => {
    const categoria = producto.categoria || producto.tipo
    const matchesCategory = activeCategory === 'Todo' || categoria === activeCategory
    const texto = `${producto.nombre} ${producto.marca} ${producto.tipo} ${producto.categoria}`.toLowerCase()
    return matchesCategory && texto.includes(search.toLowerCase().trim())
  })

  const itemCount = cart.reduce((total, linea) => total + linea.quantity, 0)
  const subtotal = cart.reduce((total, linea) => total + Number(linea.product.precio) * linea.quantity, 0)

  function guardarCarrito(siguiente: CartLine[]) {
    setCart(siguiente)
    try {
      localStorage.setItem(CLAVE_CARRITO, JSON.stringify(siguiente.map(({ product, quantity }) => ({ id: product.id, quantity }))))
    } catch { /* ignorar */ }
  }

  function addToCart(producto: G6Producto) {
    if (producto.stock <= 0) return
    const actual = cart.find((linea) => linea.product.id === producto.id)
    const cantidad = (actual?.quantity ?? 0) + 1
    if (cantidad > producto.stock) {
      setAviso(`Solo quedan ${producto.stock} unidades de ${producto.nombre}.`)
      return
    }
    guardarCarrito(actual
      ? cart.map((linea) => linea.product.id === producto.id ? { ...linea, quantity: cantidad } : linea)
      : [...cart, { product: producto, quantity: 1 }])
    setCartOpen(true)
    setCheckoutError('')

    // Microinteracción: estado "Added" del botón (1.5s) y pop del contador de carrito.
    const existingTimer = addedTimersRef.current.get(producto.id)
    if (existingTimer) clearTimeout(existingTimer)
    setAddedProductIds((prev) => (prev.includes(producto.id) ? prev : [...prev, producto.id]))
    const timer = setTimeout(() => {
      setAddedProductIds((curr) => curr.filter((id) => id !== producto.id))
      addedTimersRef.current.delete(producto.id)
    }, 1500)
    addedTimersRef.current.set(producto.id, timer)

    if (badgeTimerRef.current) clearTimeout(badgeTimerRef.current)
    setBadgePop(true)
    badgeTimerRef.current = setTimeout(() => setBadgePop(false), 200)
  }

  function updateQuantity(id: number, quantity: number) {
    const producto = productos.find((item) => item.id === id)
    const tope = producto?.stock ?? 10
    guardarCarrito(quantity < 1
      ? cart.filter((linea) => linea.product.id !== id)
      : cart.map((linea) => linea.product.id === id ? { ...linea, quantity: Math.min(quantity, tope) } : linea))
  }

  // Las cuentas G6 las crea el administrador; la tienda solo permite iniciar sesión.
  function abrirCuenta(mensaje = '') {
    setCuentaError(mensaje)
    setPin('')
    setCuentaAbierta(true)
  }

  function cerrarSesion() {
    setCliente(null)
    guardarCliente(null)
    setCuentaAbierta(false)
    setAviso('Cerraste sesión. Necesitas una cuenta activa para comprar.')
  }

  async function enviarCuenta(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    setCuentaEnviando(true)
    setCuentaError('')
    try {
      const datos = await iniciarSesion({ telefono: telefono.trim(), pin })
      setCliente(datos)
      guardarCliente(datos)
      setCuentaAbierta(false)
      setPin('')
      setAviso(`¡Listo, ${datos.nombre}! Tu cuenta G6 está activa.`)
    } catch (error) {
      setCuentaError(error instanceof Error ? error.message : 'No pudimos completar la operación.')
    } finally {
      setCuentaEnviando(false)
    }
  }

  async function sondearPedido(id: number, token: number) {
    while (token === sondeoRef.current) {
      await new Promise((resolver) => setTimeout(resolver, INTERVALO_POLLING_MS))
      if (token !== sondeoRef.current) return
      try {
        const pedido = await consultarPedido(id)
        if (token !== sondeoRef.current) return
        if (pedido.estado === 'PAGADO') {
          guardarCarrito([])
          setPago((actual) => actual ? { ...actual, fase: 'pagado', mensaje: 'Pago aprobado. ¡Tu pedido está confirmado!' } : actual)
          void cargarProductos()
          return
        }
        if (['RECHAZADO', 'ANULADO', 'VENCIDO'].includes(pedido.estado)) {
          const mensaje = pedido.estado === 'RECHAZADO'
            ? 'El cliente rechazó el cobro en su billetera.'
            : pedido.estado === 'VENCIDO' ? 'El cobro venció. Intenta de nuevo.' : 'El cobro fue anulado.'
          setPago((actual) => actual ? { ...actual, fase: 'fallo', mensaje } : actual)
          void cargarProductos()
          return
        }
      } catch (error) {
        if (token !== sondeoRef.current) return
        setPago((actual) => actual ? {
          ...actual,
          fase: 'fallo',
          mensaje: `No pudimos consultar el pedido: ${error instanceof Error ? error.message : 'intenta de nuevo'}`,
        } : actual)
        void cargarProductos()
        return
      }
    }
  }

  async function iniciarPago() {
    setCheckoutError('')
    // Regla G6: hace falta una cuenta activa para comprar.
    if (!cliente) {
      cartDialogRef.current?.close()
      setCartOpen(false)
      abrirCuenta('Necesitas una cuenta activa para comprar. Inicia sesión con tus credenciales G6.')
      return
    }
    if (!cart.length) return
    const sinStock = cart.find((linea) => linea.product.stock < linea.quantity)
    if (sinStock) {
      setCheckoutError(`Solo quedan ${sinStock.product.stock} unidades de ${sinStock.product.nombre}. Ajusta la cantidad.`)
      return
    }

    setCheckingOut(true)
    const detalle = descripcionPago(cart)
    try {
      const pedido = await crearPedido({
        telefono: cliente.telefono,
        nombre: cliente.nombre,
        descripcion: nota.trim() ? `${detalle} — ${nota.trim()}`.slice(0, 120) : detalle,
        referencia: `G6-${Date.now().toString(36).toUpperCase()}`,
        monto: Number(subtotal.toFixed(2)),
        detalle,
        items: cart.map(({ product, quantity }) => ({ id: product.id, cantidad: quantity })),
      })
      cartDialogRef.current?.close()
      setCartOpen(false)
      const token = sondeoRef.current + 1
      sondeoRef.current = token
      setPago({ id: pedido.id, monto: subtotal, detalle, fase: 'esperando', mensaje: 'Esperando la aprobación en tu billetera PagaYa…' })
      // El servidor ya apartó el stock: refrescamos el catálogo para mostrarlo.
      void cargarProductos()
      void sondearPedido(pedido.id, token)
    } catch (error) {
      setCheckoutError(error instanceof Error ? error.message : 'No pudimos crear el cobro. Intenta de nuevo.')
    } finally {
      setCheckingOut(false)
    }
  }

  async function cancelarCobro() {
    if (!pago) return
    const id = pago.id
    detenerSondeo()
    try {
      await cancelarPedido(id)
      setPago((actual) => actual ? { ...actual, fase: 'cancelado', mensaje: 'Cobro cancelado. El stock fue liberado.' } : actual)
      void cargarProductos()
    } catch (error) {
      setPago((actual) => actual ? { ...actual, fase: 'fallo', mensaje: error instanceof Error ? error.message : 'No se pudo cancelar el cobro.' } : actual)
    }
  }

  function cerrarPago() {
    if (pago?.fase === 'esperando') return
    detenerSondeo()
    setPago(null)
  }

  return (
    <main>
      {nieveActiva && <Nieve />}
      {aviso && <div className="aviso" role="status"><span>{aviso}</span><button aria-label="Cerrar aviso" onClick={() => setAviso('')}><X size={15} /></button></div>}

      <div className="announcement"><span>🎄 Felices Fiestas · Regala tecnología esta Navidad — Envíos a todo Panamá</span><span className="announcement-note">G6 TechStore <ArrowUpRight size={13} aria-hidden="true" /></span></div>
      <header className="site-header">
        <a className="brand" href="#inicio" aria-label="G6 TechStore, inicio"><span className="brand-mark">G6</span><span>G6 <span className="brand-dot">TechStore</span></span></a>
        <nav className="main-nav" aria-label="Navegación principal"><a href="#productos">Productos</a><a href="#seleccion">Selección</a><a href="#nosotros">Nosotros</a></nav>
        <div className="header-actions">
          <a className="admin-link" href="/admin/" aria-label="Panel de administración G6 (solo lectura)">Admin</a>
          <label className="search-box"><Search size={16} aria-hidden="true" /><span className="sr-only">Buscar productos</span><input value={search} onChange={(evento) => setSearch(evento.target.value)} placeholder="Buscar tecnología" /></label>
          <button id="btnRegistrar" className="account-trigger" onClick={() => abrirCuenta()} aria-label={cliente ? `Cuenta de ${cliente.nombre}` : 'Iniciar sesión'}>
            <UserRound size={18} aria-hidden="true" />
            <span id="estadoCliente">{cliente ? cliente.nombre : 'Iniciar sesión'}</span>
          </button>
          <button className="cart-trigger" onClick={() => setCartOpen(true)} aria-label={`Abrir carrito, ${itemCount} productos`}><ShoppingBag size={19} aria-hidden="true" /><span>Bolsa</span><span className={cn('cart-count', badgePop && 'cart-count--pop')}>{itemCount}</span></button>
        </div>
      </header>

      <section className="hero" id="inicio" aria-labelledby="hero-title">
        <div className="hero-copy"><div className="eyebrow"><span className="eyebrow-line" /> Tecnología bien elegida <span className="eyebrow-line" /></div><h1 id="hero-title">Lo que viene,<br /><span>ya está aquí.</span></h1><p>Tecnología útil, diseño inteligente y productos seleccionados para hacer más simple cada día. Con stock real y pago seguro.</p><a className="button-primary" href="#productos">Descubrir selección <ArrowDownRight size={17} aria-hidden="true" /></a><div className="hero-index"><span>01 / 03</span><div className="hero-index-line"><i /></div><span>G6 TECHSTORE · PANAMÁ</span></div></div>
        <div className="hero-visual"><Image className="hero-image" src="/tech-hero.png" alt="Laptop y audífonos sobre una base de estudio" fill priority sizes="(max-width: 760px) 100vw, 58vw" /><div className="hero-sticker"><span>felices<br />fiestas</span><ArrowUpRight size={16} aria-hidden="true" /></div><div className="hero-caption"><span>TECNOLOGÍA CON INTENCIÓN</span><span>PA · 2026</span></div></div>
        <div className="hero-side-note"><span>01</span><span>Diseñado para<br />tu día a día</span></div>
      </section>

      <section className="benefit-strip" aria-label="Beneficios de compra"><div><Truck size={19} aria-hidden="true" /><span>Envíos a todo Panamá</span></div><div><ShieldCheck size={19} aria-hidden="true" /><span>Paga con PagaYa</span></div><div><UserRound size={19} aria-hidden="true" /><span>Cuenta activa para comprar</span></div><div><Check size={19} aria-hidden="true" /><span>Stock reservado al pagar</span></div></section>

      <section className="catalog-section" id="productos" aria-labelledby="catalog-title">
        <div className="section-heading"><div><span className="section-kicker">01 — ELIGE TU PRÓXIMO FAVORITO</span><h2 id="catalog-title">Tecnología, <em>bien elegida.</em></h2></div><p>Menos ruido. Más cosas que realmente te hacen la vida mejor.</p></div>
        <div className="catalog-toolbar"><div className="category-list" aria-label="Filtrar por categoría">{categories.map((category) => <button key={category} className={activeCategory === category ? 'category-chip active' : 'category-chip'} onClick={() => setActiveCategory(category)} aria-pressed={activeCategory === category}>{category}</button>)}</div><span className="product-total">{productos.length.toString().padStart(2, '0')} PRODUCTOS</span></div>
        {cargando ? <div className="catalog-empty"><div className="empty-mark">G6</div><h3>Cargando catálogo…</h3><p>Conectando con el inventario de G6 TechStore.</p></div>
          : errorCatalogo ? <div className="catalog-empty"><div className="empty-mark">G6</div><h3>Sin conexión con el inventario.</h3><p>{errorCatalogo}</p><button className="text-link" onClick={() => { setCargando(true); void cargarProductos() }}>Reintentar <ArrowRight size={15} aria-hidden="true" /></button></div>
          : visibleProducts.length ? <div className="product-grid">{visibleProducts.map((producto, indice) => (
            <article className="product-card" key={producto.id}>
              <div className="product-image-wrap">
                <span className="product-label">{producto.stockBajo ? 'Stock bajo' : producto.categoria || 'Nuevo'}</span>
                <ProductoImagen producto={producto} indice={indice} />
              </div>
              <div className="product-meta"><div><h3>{producto.nombre}</h3><p>{producto.marca} · ★ {Number(producto.rating).toFixed(1)}</p></div><strong>{formatPrice(producto.precio)}</strong></div>
              <div className="stock-line">{producto.stock > 0 ? <span className={producto.stockBajo ? 'stock-bajo' : ''}>{producto.stock} disponibles{producto.reservado > 0 ? ` · ${producto.reservado} reservados` : ''}</span> : <span className="stock-bajo">Agotado</span>}</div>
              <button className={cn('add-button', addedProductIds.includes(producto.id) && 'add-button--added')} onClick={() => addToCart(producto)} disabled={producto.stock <= 0}>
                {addedProductIds.includes(producto.id) ? (
                  <>
                    <Check size={14} />
                    ✓ Added
                  </>
                ) : (
                  <>
                    Add <span>+</span>
                  </>
                )}
              </button>
            </article>
          ))}</div>
          : <div className="catalog-empty"><div className="empty-mark">G6</div><span className="section-kicker">{search ? 'NINGÚN RESULTADO' : 'ESTAMOS PREPARANDO ALGO BUENO'}</span><h3>{search ? 'No encontramos eso.' : 'Muy pronto, novedades.'}</h3><p>{search ? 'Prueba con otra búsqueda o revisa todas las categorías.' : 'La selección de productos se sincroniza directamente con nuestro inventario.'}</p>{search && <button className="text-link" onClick={() => { setSearch(''); setActiveCategory('Todo') }}>Ver todos los productos <ArrowRight size={15} aria-hidden="true" /></button>}</div>}
      </section>

      <section className="editorial" id="seleccion"><div className="editorial-index">02 <span>/</span> MANIFIESTO</div><div className="editorial-content"><span className="section-kicker">MENOS, PERO MEJOR</span><h2>La tecnología<br />debería sentirse<br /><em>así de simple.</em></h2><a className="text-link" href="#nosotros">Conoce nuestro punto de vista <ArrowUpRight size={16} aria-hidden="true" /></a></div><div className="editorial-orbit"><span>BUEN DISEÑO</span><span>IDEAS ÚTILES</span><span>FUTURO CERCANO</span><div className="orbit-core">G6</div></div></section>

      <footer className="site-footer" id="nosotros"><a className="brand footer-brand" href="#inicio"><span className="brand-mark">G6</span><span>G6 <span className="brand-dot">TechStore</span></span></a><p>Un futuro un poco más fácil,<br />un dispositivo a la vez.</p><div className="footer-end"><button id="btnNieve" className="nieve-toggle" aria-pressed={nieveActiva} onClick={() => setNieveActiva((activa) => !activa)}><Snowflake size={13} aria-hidden="true" /><span>{nieveActiva ? 'Ocultar nieve' : 'Ver nieve'}</span></button><span className="footer-copy">© 2026 G6 TECHSTORE · PANAMÁ</span></div></footer>

      {cartOpen && <dialog ref={cartDialogRef} className="cart-panel" aria-labelledby="cart-title" onClose={() => setCartOpen(false)} onClick={(evento) => { if (evento.target === evento.currentTarget) evento.currentTarget.close() }}>
        <div className="cart-heading"><div><span className="section-kicker">TU SELECCIÓN</span><h2 id="cart-title">La bolsa <span>({itemCount})</span></h2></div><button className="icon-button" aria-label="Cerrar carrito" onClick={() => cartDialogRef.current?.close()}><X size={21} /></button></div>
        {cart.length ? <>
          <div className="cart-lines">{cart.map(({ product, quantity }) => <article className="cart-line" key={product.id}><img src={imagenProducto(product)} alt={`${product.marca} ${product.nombre}`} /><div className="cart-line-details"><h3>{product.nombre}</h3><span>{formatPrice(product.precio)}</span><div className="quantity-controls"><button onClick={() => updateQuantity(product.id, quantity - 1)} aria-label={`Quitar una unidad de ${product.nombre}`}>−</button><span>{quantity}</span><button onClick={() => updateQuantity(product.id, quantity + 1)} aria-label={`Agregar una unidad de ${product.nombre}`} disabled={quantity >= product.stock}>+</button></div></div><button className="remove-line" aria-label={`Eliminar ${product.nombre}`} onClick={() => updateQuantity(product.id, 0)}><X size={16} /></button></article>)}</div>
          <div className="cart-summary"><p><span>Subtotal</span><strong>{formatPrice(subtotal)}</strong></p><label className="nota-label">Nota (opcional)<input value={nota} onChange={(evento) => setNota(evento.target.value)} maxLength={60} placeholder="Ej. entrega en hora" /></label><span className="cart-shipping-note">El cobro se crea en PagaYa desde nuestro servidor; el stock se reserva al iniciarlo.</span>{checkoutError && <p className="checkout-error" role="alert">{checkoutError}</p>}<button id="btnPagarMonto" className="checkout-button" onClick={() => void iniciarPago()} disabled={checkingOut}>{checkingOut ? 'Creando cobro…' : `Pagar ${formatPrice(subtotal)} con PagaYa`} <ArrowUpRight size={17} aria-hidden="true" /></button></div>
        </> : <div className="cart-empty"><ShoppingBag size={28} aria-hidden="true" /><h3>Tu bolsa está vacía.</h3><p>Agrega productos del catálogo para comenzar.</p><button className="button-primary" onClick={() => cartDialogRef.current?.close()}>Seguir explorando</button></div>}
      </dialog>}

      {cuentaAbierta && <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="cuenta-title" onClick={(evento) => { if (evento.target === evento.currentTarget) setCuentaAbierta(false) }}>
        <div className="modal-card"><div className="cart-heading"><div><span className="section-kicker">CUENTA G6</span><h2 id="cuenta-title">Tu cuenta</h2></div><button className="icon-button" aria-label="Cerrar ventana de cuenta" onClick={() => setCuentaAbierta(false)}><X size={21} /></button></div>
          {cliente && <p className="cuenta-activa">Sesión activa: <strong>{cliente.nombre}</strong> · {cliente.telefono}</p>}
          <form className="modal-form" onSubmit={(evento) => void enviarCuenta(evento)}>
            <label className="form-field"><span>Teléfono</span><input id="campoTelefonoCuenta" value={telefono} onChange={(evento) => setTelefono(evento.target.value)} required inputMode="tel" pattern="[0-9+ ]{7,15}" autoComplete="tel" placeholder="60000001" /></label>
            <label className="form-field"><span>PIN</span><input id="campoPin" value={pin} onChange={(evento) => setPin(evento.target.value)} required type="password" inputMode="numeric" pattern="[0-9]{4,8}" autoComplete="current-password" placeholder="4 a 8 dígitos" /></label>
            {cuentaError && <p className="form-error" role="alert">{cuentaError}</p>}
            <button id="btnEnviarCuenta" className="checkout-button" disabled={cuentaEnviando}>{cuentaEnviando ? 'Un momento…' : 'Iniciar sesión'}</button>
          </form>
          {cliente && <button id="btnCerrarSesion" className="text-link cuenta-salir" onClick={cerrarSesion}>Cerrar sesión</button>}
          <p className="modal-note">Las cuentas G6 las crea el administrador. Tu PIN se valida en el servidor; el navegador solo recuerda nombre y teléfono.</p>
        </div>
      </div>}

      {pago && <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="pago-title">
        <div className="modal-card pago-card"><span className="section-kicker">PAGAYA · G6 TECHSTORE</span><h2 id="pago-title">Cobro #{pago.id}</h2>
          <p className="pago-monto">{formatPrice(pago.monto)}</p><p className="pago-detalle">{pago.detalle}</p>
          <div className={`pago-estado pago-${pago.fase}`} role="status">
            {pago.fase === 'esperando' && <div className="spinner" aria-hidden="true" />}
            {pago.fase === 'pagado' && <div className="pago-check" aria-hidden="true"><Check size={30} /></div>}
            {pago.fase === 'fallo' && <div className="pago-error" aria-hidden="true"><X size={26} /></div>}
            <p>{pago.mensaje}</p>
          </div>
          <div className="payment-actions">
            {pago.fase === 'esperando' && <button className="button-secondary" onClick={() => void cancelarCobro()}>Cancelar cobro</button>}
            {pago.fase !== 'esperando' && <button className="checkout-button" onClick={cerrarPago}>Cerrar</button>}
          </div>
        </div>
      </div>}
    </main>
  )
}
