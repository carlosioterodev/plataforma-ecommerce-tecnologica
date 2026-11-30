'use client'

import Image from 'next/image'
import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { ArrowDownRight, ArrowRight, ArrowUpRight, Check, Eye, EyeOff, FileText, Headphones, RefreshCw, Search, ShieldCheck, ShoppingBag, Snowflake, Truck, UserRound, X } from 'lucide-react'
import { Nieve } from './nieve'
import { FacturaModal } from './factura-modal'
import { cn } from '@/lib/utils'
import {
  cancelarPedido,
  cerrarSesionCliente,
  consultarPedido,
  crearPedido,
  enviarCodigo,
  misPedidos,
  obtenerProductos,
  registrarCliente,
  verificarCodigo,
  type ClienteSesion,
  type G6Producto,
  type PedidoHistorial,
} from '@/lib/g6-api'

type CartLine = { product: G6Producto; quantity: number }
type FasePago = 'esperando' | 'pagado' | 'fallo' | 'cancelado'

const CLAVE_CLIENTE = 'g6Cliente'
const CLAVE_CARRITO = 'g6_techstore_carrito'
const INTERVALO_POLLING_MS = 3000

const formatoDinero = new Intl.NumberFormat('es-PA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const formatPrice = (amount: number | string | undefined) => `B/. ${formatoDinero.format(Number(amount) || 0)}`
const formatFecha = (valor?: string) => {
  if (!valor) return '—'
  const fecha = new Date(valor)
  return Number.isNaN(fecha.getTime()) ? valor
    : fecha.toLocaleString('es-PA', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' })
}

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
    return datos.telefono && datos.nombre
      ? { telefono: datos.telefono, nombre: datos.nombre, email: datos.email ?? null, creadoEn: datos.creadoEn }
      : null
  } catch {
    return null
  }
}

/** Solo perfil público se guarda en el navegador. Nunca el PIN ni la API Key. */
function guardarCliente(cliente: ClienteSesion | null) {
  try {
    if (cliente) localStorage.setItem(CLAVE_CLIENTE, JSON.stringify({
      telefono: cliente.telefono, nombre: cliente.nombre, email: cliente.email ?? null, creadoEn: cliente.creadoEn,
    }))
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
  const [modoCuenta, setModoCuenta] = useState<'login' | 'registro'>('login')
  const [nombreCuenta, setNombreCuenta] = useState('')
  const [telefono, setTelefono] = useState('')
  const [correoCuenta, setCorreoCuenta] = useState('')
  const [pin, setPin] = useState('')
  const [verPin, setVerPin] = useState(false)
  const [cuentaError, setCuentaError] = useState('')
  const [cuentaAviso, setCuentaAviso] = useState('')
  const [destinoOtp, setDestinoOtp] = useState('')
  const [otpPorEmail, setOtpPorEmail] = useState(false)
  const [cuentaEnviando, setCuentaEnviando] = useState(false)
  const [otpPendiente, setOtpPendiente] = useState(false)
  const [codigoOtp, setCodigoOtp] = useState('')
  const [codigoDev, setCodigoDev] = useState('')
  const [aviso, setAviso] = useState('')

  const [cuentaPanelOpen, setCuentaPanelOpen] = useState(false)
  const cuentaPanelRef = useRef<HTMLDialogElement>(null)
  const [historial, setHistorial] = useState<PedidoHistorial[]>([])
  const [historialCargando, setHistorialCargando] = useState(false)
  const [historialError, setHistorialError] = useState('')
  const [cancelandoId, setCancelandoId] = useState<number | null>(null)
  const [facturaId, setFacturaId] = useState<number | null>(null)

  // Scroll reveal: qué secciones ya entraron al viewport para animarlas.
  const [revealedSections, setRevealedSections] = useState<Set<string>>(new Set())
  const sectionObserverRef = useRef<IntersectionObserver | null>(null)
  const heroRef = useRef<HTMLDivElement>(null)
  const heroImageRef = useRef<HTMLImageElement>(null)
  const heroCTARef = useRef<HTMLAnchorElement>(null)

  // La preferencia se lee tras montar; la nieve está ENCENDIDA por defecto en la primera visita.
  const [nieveActiva, setNieveActiva] = useState(true)
  const [nieveLista, setNieveLista] = useState(false)
  useEffect(() => {
    const guardada = window.localStorage.getItem('g6_nieve')
    const sinMovimiento = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    if (guardada === null) {
      setNieveActiva(!sinMovimiento)
    } else {
      setNieveActiva(guardada === '1')
    }
    setNieveLista(true)
  }, [])
  useEffect(() => {
    if (nieveLista) window.localStorage.setItem('g6_nieve', nieveActiva ? '1' : '0')
  }, [nieveActiva, nieveLista])

  // Scroll reveal: anima las secciones al entrar al viewport.
  useEffect(() => {
    if (typeof window === 'undefined' || !window.IntersectionObserver) return
    const opciones = { threshold: 0.12, rootMargin: '0% 0% -10% 0%' }
    const observer = new IntersectionObserver((entradas) => {
      for (const entrada of entradas) {
        if (entrada.isIntersecting && entrada.target.id) {
          setRevealedSections((prev) => new Set(prev).add(entrada.target.id!))
        }
      }
    }, opciones)
    sectionObserverRef.current = observer

    document.querySelectorAll('section[id]').forEach((el) => observer.observe(el))

    return () => observer.disconnect()
  }, [])

  const [nota, setNota] = useState('')
  const [checkoutError, setCheckoutError] = useState('')
  const [checkingOut, setCheckingOut] = useState(false)

  // Reseñas de clientes (datos de demostración del MVP)
  const reviews = [
    {
      id: 1,
      name: 'Carlos Méndez',
      city: 'Panamá',
      product: 'MacBook Air M2',
      rating: 5,
      text: 'Increíble velocidad de entrega y el producto llegó en perfectas condiciones. La atención de G6 TechStore es de primera.',
    },
    {
      id: 2,
      name: 'Laura Castillo',
      city: 'San Miguelito',
      product: 'iPhone 15',
      rating: 5,
      text: 'Compré mi iPhone con PagaYa sin complicaciones. El stock estaba disponible y el pago se confirmó al instante.',
    },
    {
      id: 3,
      name: 'Roberth Díaz',
      city: 'David',
      product: 'Samsung Galaxy S24',
      rating: 5,
      text: 'Excelente servicio técnico y garantía real. Recomendado al 100 % para comprar tecnología en Panamá.',
    },
  ]

  // Estado del formulario de contacto
  const [contactName, setContactName] = useState('')
  const [contactEmail, setContactEmail] = useState('')
  const [contactMessage, setContactMessage] = useState('')
  const [contactSubmitting, setContactSubmitting] = useState(false)
  const [contactConfirmed, setContactConfirmed] = useState(false)

  const [pago, setPago] = useState<{ id: number; monto: number; detalle: string; fase: FasePago; mensaje: string } | null>(null)
  const sondeoRef = useRef(0)
  const [pinCancelar, setPinCancelar] = useState('')
  const idempotenciaRef = useRef<string | null>(null)

  function detenerSondeo() {
    sondeoRef.current += 1
  }

  // Fetch con timeout y reintentos para que el catálogo nunca quede colgado (Ngrok, red lenta, etc.)
  async function fetchConTimeout(ruta: string, ms = 8000, intentos = 3): Promise<Response> {
    let ultimoError: unknown = null
    for (let i = 0; i < intentos; i++) {
      const controlador = new AbortController()
      const temporizador = setTimeout(() => controlador.abort(), ms)
      try {
        const respuesta = await fetch(ruta, { signal: controlador.signal, cache: 'no-store' })
        clearTimeout(temporizador)
        return respuesta
      } catch (error) {
        clearTimeout(temporizador)
        ultimoError = error
        if (i < intentos - 1) await new Promise((r) => setTimeout(r, 600 * (i + 1)))
      }
    }
    throw ultimoError
  }

  async function cargarProductos() {
    try {
      const respuesta = await fetchConTimeout('/api/productos')
      const datos = await respuesta.json().catch(() => ({}))
      const lista = Array.isArray(datos) ? datos : (datos.productos ?? [])
      setProductos(lista)
      setErrorCatalogo('')
    } catch (error) {
      setErrorCatalogo(error instanceof Error ? error.message : 'No pudimos cargar el catálogo. Revisa tu conexión.')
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

  useEffect(() => {
    if (cuentaPanelOpen && cuentaPanelRef.current && !cuentaPanelRef.current.open) cuentaPanelRef.current.showModal()
  }, [cuentaPanelOpen])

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

  // Dos pestañas: inicio de sesión (por defecto) y registro público.
  function abrirCuenta(mensaje = '', modo: 'login' | 'registro' = 'login') {
    setCuentaError(mensaje)
    setCuentaAviso('')
    setDestinoOtp('')
    setOtpPorEmail(false)
    setPin('')
    setVerPin(false)
    setCodigoOtp('')
    setCodigoDev('')
    setOtpPendiente(false)
    setModoCuenta(modo)
    setNombreCuenta('')
    setCorreoCuenta('')
    setCuentaAbierta(true)
  }

  function cambiarModoCuenta(modo: 'login' | 'registro') {
    setModoCuenta(modo)
    setCuentaError('')
    setCuentaAviso('')
    setDestinoOtp('')
    setOtpPorEmail(false)
    setPin('')
    setVerPin(false)
    setCodigoOtp('')
    setCodigoDev('')
    setOtpPendiente(false)
  }

  function cerrarSesion() {
    void cerrarSesionCliente().catch(() => undefined)
    setCliente(null)
    guardarCliente(null)
    setCuentaAbierta(false)
    setCuentaPanelOpen(false)
    setHistorial([])
    setFacturaId(null)
    setAviso('Cerraste sesión. Necesitas una cuenta activa para comprar.')
  }

  async function cargarHistorial() {
    setHistorialCargando(true)
    setHistorialError('')
    try {
      const datos = await misPedidos()
      setHistorial(datos.pedidos ?? [])
    } catch (error) {
      const mensaje = error instanceof Error ? error.message : 'No pudimos cargar tus pedidos.'
      if (/sesión|autenticad|401/i.test(mensaje)) {
        setCuentaPanelOpen(false)
        guardarCliente(null)
        setCliente(null)
        abrirCuenta('Tu sesión venció. Inicia sesión de nuevo para ver tus pedidos.')
        return
      }
      setHistorialError(mensaje)
    } finally {
      setHistorialCargando(false)
    }
  }

  function abrirMiCuenta() {
    if (!cliente) {
      abrirCuenta('Inicia sesión para ver tu cuenta, tus pedidos y tus facturas.')
      return
    }
    setCuentaPanelOpen(true)
    void cargarHistorial()
  }

  async function cancelarDelHistorial(id: number) {
    setCancelandoId(id)
    setHistorialError('')
    try {
      await cancelarPedido(id) // la cookie opaca identifica al dueño
      await cargarHistorial()
      setAviso(`Pedido #${id} cancelado. El stock fue liberado.`)
    } catch (error) {
      setHistorialError(error instanceof Error ? error.message : 'No se pudo cancelar el pedido.')
    } finally {
      setCancelandoId(null)
    }
  }

  /** Paso 1: PIN -> código OTP. Paso 2: código -> cookie HttpOnly de cliente. */
  async function enviarCuenta(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    setCuentaEnviando(true)
    setCuentaError('')
    try {
      if (!otpPendiente) {
        // En registro el servidor ya guardó el cliente y disparó el OTP: no
        // hacemos una segunda llamada a /otp/enviar (ahorra cupo y es atómico).
        const desafio = modoCuenta === 'registro'
          ? (await registrarCliente({
              nombre: nombreCuenta.trim(),
              telefono: telefono.trim(),
              email: correoCuenta.trim(),
              pin,
            })).desafio
          : await enviarCodigo({ telefono: telefono.trim(), pin })
        setPin('') // el PIN no permanece en el navegador
        setVerPin(false)
        setOtpPendiente(true)
        setCodigoDev(desafio.codigo ?? '')
        setDestinoOtp(desafio.destino ?? '')
        setOtpPorEmail(desafio.entregadoPor === 'email')
        setCuentaAviso(desafio.entregadoPor === 'log'
          ? 'Modo demostración: el código quedó en la consola del servidor.'
          : desafio.entregadoPor === 'email' && !desafio.destino
            ? 'Código enviado a tu correo G6. Revisa también la carpeta de spam.'
            : '')
        return
      }
      const datos = await verificarCodigo({ telefono: telefono.trim(), codigo: codigoOtp })
      setCliente(datos)
      guardarCliente(datos)
      setCuentaAbierta(false)
      setPin('')
      setVerPin(false)
      setCodigoOtp('')
      setCodigoDev('')
      setDestinoOtp('')
      setOtpPorEmail(false)
      setOtpPendiente(false)
      setCuentaAviso('')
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
    // Una clave por intento de checkout: un doble clic reutiliza el pedido
    // creado en vez de generar un segundo cobro y reservar stock dos veces.
    if (!idempotenciaRef.current) {
      idempotenciaRef.current = typeof crypto !== 'undefined' && 'randomUUID' in crypto
        ? crypto.randomUUID()
        : `g6-${Date.now()}-${Math.random().toString(36).slice(2)}`
    }
    const claveIdem = idempotenciaRef.current
    try {
      const pedido = await crearPedido({
        telefono: cliente.telefono,
        nombre: cliente.nombre,
        descripcion: nota.trim() ? `${detalle} — ${nota.trim()}`.slice(0, 120) : detalle,
        referencia: `G6-${Date.now().toString(36).toUpperCase()}`,
        monto: Number(subtotal.toFixed(2)),
        detalle,
        items: cart.map(({ product, quantity }) => ({ id: product.id, cantidad: quantity })),
      }, claveIdem)
      idempotenciaRef.current = null
      cartDialogRef.current?.close()
      setCartOpen(false)
      const token = sondeoRef.current + 1
      sondeoRef.current = token
      setPago({ id: pedido.id, monto: subtotal, detalle, fase: 'esperando', mensaje: 'Esperando la aprobación en tu billetera PagaYa…' })
      setPinCancelar('')
      // El servidor ya apartó el stock: refrescamos el catálogo para mostrarlo.
      void cargarProductos()
      void sondearPedido(pedido.id, token)
    } catch (error) {
      idempotenciaRef.current = null
      setCheckoutError(error instanceof Error ? error.message : 'No pudimos crear el cobro. Intenta de nuevo.')
    } finally {
      setCheckingOut(false)
    }
  }

  async function cancelarCobro() {
    if (!pago || !cliente) return
    if (!/^[0-9]{4,8}$/.test(pinCancelar)) {
      setPago((actual) => actual ? { ...actual, mensaje: 'Escribe tu PIN G6 para confirmar la cancelación.' } : actual)
      return
    }
    const id = pago.id
    detenerSondeo()
    try {
      await cancelarPedido(id, { telefono: cliente.telefono, pin: pinCancelar })
      setPinCancelar('')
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

  async function enviarContacto(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    setContactSubmitting(true)
    // Simulación de envío al backend (frontend-only confirmation)
    await new Promise((resolver) => setTimeout(resolver, 1200))
    setContactSubmitting(false)
    setContactConfirmed(true)
    setContactName('')
    setContactEmail('')
    setContactMessage('')
    setTimeout(() => setContactConfirmed(false), 5000)
  }

  return (
    <main>
      {nieveActiva && <Nieve />}
      {aviso && <div className="aviso" role="status"><span>{aviso}</span><button aria-label="Cerrar aviso" onClick={() => setAviso('')}><X size={15} /></button></div>}

      <div className="announcement"><span>🎄 Felices Fiestas · Regala tecnología esta Navidad — Envíos a todo Panamá</span><span className="announcement-note">G6 TechStore <ArrowUpRight size={13} aria-hidden="true" /></span></div>
      <header className="site-header">
        <a className="brand" href="#inicio" aria-label="G6 TechStore, inicio"><span className="brand-mark">G6</span><span>G6 <span className="brand-dot">TechStore</span></span></a>
        <nav className="main-nav" aria-label="Navegación principal"><a href="#productos">Productos</a><a href="#seleccion">Selección</a><a href="#nosotros">Nosotros</a><a href="#reseñas">Reseñas</a><a href="#contacto">Contacto</a></nav>
        <div className="header-actions">
          <a className="admin-link" href="/admin/" aria-label="Panel de administración G6 (solo lectura)">Admin</a>
          <label className="search-box"><Search size={16} aria-hidden="true" /><span className="sr-only">Buscar productos</span><input value={search} onChange={(evento) => setSearch(evento.target.value)} placeholder="Buscar tecnología" /></label>
          <button id="btnRegistrar" className="account-trigger" onClick={() => cliente ? abrirMiCuenta() : abrirCuenta()} aria-label={cliente ? `Mi cuenta de ${cliente.nombre}` : 'Iniciar sesión'}>
            <UserRound size={18} aria-hidden="true" />
            <span id="estadoCliente">{cliente ? `Hola, ${cliente.nombre}` : 'Iniciar sesión'}</span>
          </button>
          <button className="cart-trigger" onClick={() => setCartOpen(true)} aria-label={`Abrir carrito, ${itemCount} productos`}><ShoppingBag size={19} aria-hidden="true" /><span>Bolsa</span><span className={cn('cart-count', badgePop && 'cart-count--pop')}>{itemCount}</span></button>
        </div>
      </header>

      <section className="hero" id="inicio" aria-labelledby="hero-title" ref={heroRef}>
        <div className={cn('hero-copy', 'reveal-on-load')}>
          <div className="eyebrow"><span className="eyebrow-line" /> Tecnología bien elegida <span className="eyebrow-line" /></div>
          <h1 id="hero-title" className="reveal-on-load">Lo que viene,<br /><span>ya está aquí.</span></h1>
          <p>Tecnología útil, diseño inteligente y productos seleccionados para hacer más simple cada día. Con stock real y pago seguro.</p>
          <a className={cn('button-primary', 'reveal-on-load')} ref={heroCTARef} href="#productos">Descubrir selección <ArrowDownRight size={17} aria-hidden="true" /></a>
          <div className="hero-index"><span>01 / 03</span><div className="hero-index-line"><i /></div><span>G6 TECHSTORE · PANAMÁ</span></div>
        </div>
        <div className="hero-visual"><Image className={cn('hero-image', 'reveal-on-load')} ref={heroImageRef} src="/tech-hero.png" alt="Laptop y audífonos sobre una base de estudio" fill priority sizes="(max-width: 760px) 100vw, 58vw" /><div className="hero-sticker floating-badge"><span>felices<br />fiestas</span><ArrowUpRight size={16} aria-hidden="true" /></div><div className="hero-caption"><span>TECNOLOGÍA CON INTENCIÓN</span><span>PA · 2026</span></div></div>
        <div className="hero-side-note"><span>01</span><span>Diseñado para<br />tu día a día</span></div>
      </section>

      <section className="benefit-strip" aria-label="Beneficios de compra"><div><Truck size={19} aria-hidden="true" /><span>Envíos a todo Panamá</span></div><div><ShieldCheck size={19} aria-hidden="true" /><span>Paga con PagaYa</span></div><div><UserRound size={19} aria-hidden="true" /><span>Cuenta activa para comprar</span></div><div><Check size={19} aria-hidden="true" /><span>Stock reservado al pagar</span></div></section>

      <section className={cn('catalog-section', 'reveal-scroll', revealedSections.has('productos') ? 'revealed' : '')} id="productos" aria-labelledby="catalog-title">
        <div className="section-heading"><div><span className="section-kicker">01 — ELIGE TU PRÓXIMO FAVORITO</span><h2 id="catalog-title">Tecnología, <em>bien elegida.</em></h2></div><p>Menos ruido. Más cosas que realmente te hacen la vida mejor.</p></div>
        <div className="catalog-toolbar"><div className="category-list" aria-label="Filtrar por categoría">{categories.map((category) => <button key={category} className={activeCategory === category ? 'category-chip active' : 'category-chip'} onClick={() => setActiveCategory(category)} aria-pressed={activeCategory === category}>{category}</button>)}</div><span className="product-total">{productos.length.toString().padStart(2, '0')} PRODUCTOS</span></div>
        {cargando ? <div className="catalog-empty"><div className="empty-mark">G6</div><h3>Cargando catálogo…</h3><p>Conectando con el inventario de G6 TechStore.</p></div>
          : errorCatalogo ? <div className="catalog-empty"><div className="empty-mark">G6</div><h3>Sin conexión con el inventario.</h3><p>{errorCatalogo}</p><button className="text-link" onClick={() => { setCargando(true); void cargarProductos() }}>Reintentar <ArrowRight size={15} aria-hidden="true" /></button></div>
          : visibleProducts.length ? <div className="product-grid">{visibleProducts.map((producto, indice) => (
            <article className="product-card" key={producto.id}>
              <div className="product-image-wrap">
                <span className="product-label">{producto.stockBajo ? 'Stock bajo' : producto.categoria || 'Nuevo'}</span>
                <ProductoImagen producto={producto} indice={indice} />
                <div className="shine-overlay" aria-hidden="true" />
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

      <section className={cn('editorial', 'reveal-scroll', revealedSections.has('seleccion') ? 'revealed' : '')} id="seleccion"><div className="editorial-index">02 <span>/</span> MANIFIESTO</div><div className="editorial-content"><span className="section-kicker">MENOS, PERO MEJOR</span><h2>La tecnología<br />debería sentirse<br /><em>así de simple.</em></h2><a className="text-link" href="#nosotros">Conoce nuestro punto de vista <ArrowUpRight size={16} aria-hidden="true" /></a></div><div className="editorial-orbit"><span>BUEN DISEÑO</span><span>IDEAS ÚTILES</span><span>FUTURO CERCANO</span><div className="orbit-core">G6</div></div></section>

      <section className={cn('reviews-section', 'reveal-scroll', revealedSections.has('reseñas') ? 'revealed' : '')} id="reseñas" aria-labelledby="reviews-title">
        <div className="section-heading">
          <div>
            <span className="section-kicker">03 — OPINIONES REALES</span>
            <h2 id="reviews-title">Reseñas de nuestros clientes</h2>
          </div>
          <p>Más de 200 reseñas verificadas con calificación promedio de 5 estrellas.</p>
        </div>
        <div className="reviews-grid">
          {reviews.map((review) => (
            <article key={review.id} className="review-card">
              <div className="review-header">
                <div className="review-stars" aria-label={`Calificación de ${review.rating} estrellas`}>
                  {Array.from({ length: review.rating }, () => '★')}
                </div>
                <span className="review-badge">Compra verificada</span>
              </div>
              <p className="review-text">{review.text}</p>
              <div className="review-author">
                <strong>{review.name}</strong>
                <span>{review.city} · {review.product}</span>
              </div>
            </article>
          ))}
        </div>
      </section>

      <section className={cn('contact-section', 'reveal-scroll', revealedSections.has('contacto') ? 'revealed' : '')} id="contacto" aria-labelledby="contact-title">
        <div className="contact-wrapper">
          <div className="contact-info">
            <div className="contact-item">
              <Truck size={16} aria-hidden="true" />
              <div>
                <strong>Envíos a todo Panamá</strong>
                <span>Entrega en 2 a 5 días hábiles, stock reservado al pagar.</span>
              </div>
            </div>
            <div className="contact-item">
              <ShieldCheck size={16} aria-hidden="true" />
              <div>
                <strong>Pago seguro con PagaYa</strong>
                <span>Cobros gestionados desde nuestro servidor, sin tarjetas en el navegador.</span>
              </div>
            </div>
            <div className="contact-item">
              <Headphones size={16} aria-hidden="true" />
              <div>
                <strong>Soporte al cliente</strong>
                <span>Lunes a viernes, 9:00 a.m. – 6:00 p.m. (hora de Panamá).</span>
              </div>
            </div>
          </div>

          <div className="contact-form-card">
            <h3 id="contact-title">Contáctanos</h3>
            {contactConfirmed ? (
              <div className="contact-confirm">
                <Check size={20} />
                <p>¡Mensaje enviado! Te responderemos a la brevedad.</p>
              </div>
            ) : (
              <form className="contact-form" onSubmit={(evento) => void enviarContacto(evento)}>
                <label className="form-field">
                  <span>Nombre</span>
                  <input value={contactName} onChange={(evento) => setContactName(evento.target.value)} required placeholder="Carlos Méndez" />
                </label>
                <label className="form-field">
                  <span>Correo electrónico</span>
                  <input value={contactEmail} onChange={(evento) => setContactEmail(evento.target.value)} required type="email" placeholder="carlos@email.com" />
                </label>
                <label className="form-field">
                  <span>Mensaje</span>
                  <textarea value={contactMessage} onChange={(evento) => setContactMessage(evento.target.value)} required rows={4} placeholder="¿En qué podemos ayudarte?" />
                </label>
                <button className="checkout-button" disabled={contactSubmitting}>
                  {contactSubmitting ? 'Enviando…' : 'Enviar mensaje'}
                </button>
              </form>
            )}
          </div>
        </div>
      </section>

      {/* Toggle flotante de nieve (esquina inferior derecha) */}
      <button className="snow-toggle" aria-pressed={nieveActiva} onClick={() => setNieveActiva((activa) => !activa)} aria-label={nieveActiva ? 'Ocultar nieve' : 'Ver nieve'}>
        <Snowflake size={14} aria-hidden="true" />
        <span>{nieveActiva ? 'Nieve: ON' : 'Nieve: OFF'}</span>
      </button>

      <footer className="site-footer" id="nosotros"><a className="brand footer-brand" href="#inicio"><span className="brand-mark">G6</span><span>G6 <span className="brand-dot">TechStore</span></span></a><nav className="footer-nav" aria-label="Enlaces rápidos"><a href="#reseñas">Reseñas</a><a href="#contacto">Contacto</a><a href="#productos">Productos</a></nav><p>Un futuro un poco más fácil,<br />un dispositivo a la vez.</p><div className="footer-end"><span className="footer-copy">© 2026 G6 TECHSTORE · PANAMÁ</span></div></footer>

      {cartOpen && <dialog ref={cartDialogRef} className="cart-panel" aria-labelledby="cart-title" onClose={() => setCartOpen(false)} onClick={(evento) => { if (evento.target === evento.currentTarget) evento.currentTarget.close() }}>
        <div className="cart-heading"><div><span className="section-kicker">TU SELECCIÓN</span><h2 id="cart-title">La bolsa <span>({itemCount})</span></h2></div><button className="icon-button" aria-label="Cerrar carrito" onClick={() => cartDialogRef.current?.close()}><X size={21} /></button></div>
        {cart.length ? <>
          <div className="cart-lines">{cart.map(({ product, quantity }) => <article className="cart-line" key={product.id}><img src={imagenProducto(product)} alt={`${product.marca} ${product.nombre}`} /><div className="cart-line-details"><h3>{product.nombre}</h3><span>{formatPrice(product.precio)}</span><div className="quantity-controls"><button onClick={() => updateQuantity(product.id, quantity - 1)} aria-label={`Quitar una unidad de ${product.nombre}`}>−</button><span>{quantity}</span><button onClick={() => updateQuantity(product.id, quantity + 1)} aria-label={`Agregar una unidad de ${product.nombre}`} disabled={quantity >= product.stock}>+</button></div></div><button className="remove-line" aria-label={`Eliminar ${product.nombre}`} onClick={() => updateQuantity(product.id, 0)}><X size={16} /></button></article>)}</div>
          <div className="cart-summary"><p><span>Subtotal</span><strong>{formatPrice(subtotal)}</strong></p><label className="nota-label">Nota (opcional)<input value={nota} onChange={(evento) => setNota(evento.target.value)} maxLength={60} placeholder="Ej. entrega en hora" /></label><span className="cart-shipping-note">El cobro se crea en PagaYa desde nuestro servidor; el stock se reserva al iniciarlo.</span>{checkoutError && <p className="checkout-error" role="alert">{checkoutError}</p>}<button id="btnPagarMonto" className="checkout-button" onClick={() => void iniciarPago()} disabled={checkingOut}>{checkingOut ? 'Creando cobro…' : `Pagar ${formatPrice(subtotal)} con PagaYa`} <ArrowUpRight size={17} aria-hidden="true" /></button></div>
        </> : <div className="cart-empty"><ShoppingBag size={28} aria-hidden="true" /><h3>Tu bolsa está vacía.</h3><p>Agrega productos del catálogo para comenzar.</p><button className="button-primary" onClick={() => cartDialogRef.current?.close()}>Seguir explorando</button></div>}
      </dialog>}

      {cuentaAbierta && <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="cuenta-title" onClick={(evento) => { if (evento.target === evento.currentTarget) setCuentaAbierta(false) }}>
        <div className="modal-card"><div className="cart-heading"><div><span className="section-kicker">CUENTA G6</span><h2 id="cuenta-title">{otpPendiente ? 'Verifica tu cuenta' : modoCuenta === 'registro' ? 'Crear cuenta' : 'Iniciar sesión'}</h2></div><button className="icon-button" aria-label="Cerrar ventana de cuenta" onClick={() => setCuentaAbierta(false)}><X size={21} /></button></div>
          {!otpPendiente && <div className="modal-tabs" role="tablist" aria-label="Acceso a tu cuenta G6">
            <button id="tabLogin" type="button" role="tab" aria-selected={modoCuenta === 'login'} aria-controls="panelCuenta" className={modoCuenta === 'login' ? 'modal-tab active' : 'modal-tab'} onClick={() => cambiarModoCuenta('login')}>Iniciar sesión</button>
            <button id="tabRegistro" type="button" role="tab" aria-selected={modoCuenta === 'registro'} aria-controls="panelCuenta" className={modoCuenta === 'registro' ? 'modal-tab active' : 'modal-tab'} onClick={() => cambiarModoCuenta('registro')}>Crear cuenta</button>
          </div>}
          <form id="panelCuenta" role="tabpanel" aria-labelledby={modoCuenta === 'registro' ? 'tabRegistro' : 'tabLogin'} className="modal-form" onSubmit={(evento) => void enviarCuenta(evento)}>
            {modoCuenta === 'registro' && !otpPendiente && <label className="form-field"><span>Nombre completo</span><input id="campoNombreCuenta" value={nombreCuenta} onChange={(evento) => setNombreCuenta(evento.target.value)} required minLength={3} maxLength={80} autoComplete="name" placeholder="Ana Pérez" /></label>}
            <label className="form-field"><span>Teléfono</span><input id="campoTelefonoCuenta" value={telefono} onChange={(evento) => setTelefono(evento.target.value)} required inputMode="tel" pattern="[0-9+ ]{7,15}" autoComplete="tel" placeholder="60000001" /></label>
            {modoCuenta === 'registro' && !otpPendiente && <label className="form-field"><span>Correo electrónico</span><input id="campoCorreo" value={correoCuenta} onChange={(evento) => setCorreoCuenta(evento.target.value)} required type="email" maxLength={100} autoComplete="email" placeholder="ana@ejemplo.com" /></label>}
            {!otpPendiente && (
              <label className="form-field"><span>PIN</span>
                <span className="pin-field">
                  <input id="campoPin" value={pin} onChange={(evento) => setPin(evento.target.value)} required type={verPin ? 'text' : 'password'} inputMode="numeric" pattern="[0-9]{4}" autoComplete={modoCuenta === 'registro' ? 'new-password' : 'current-password'} placeholder="4 dígitos" />
                  <button id="btnVerPin" type="button" className="pin-toggle" aria-label={verPin ? 'Ocultar PIN' : 'Mostrar PIN'} aria-pressed={verPin} onClick={() => setVerPin((actual) => !actual)}>
                    {verPin ? <EyeOff size={16} aria-hidden="true" /> : <Eye size={16} aria-hidden="true" />}
                    <span>{verPin ? 'Ocultar PIN' : 'Mostrar PIN'}</span>
                  </button>
                </span>
              </label>
            )}
            {otpPendiente && <label className="form-field"><span>Código de verificación</span><input id="campoOtp" value={codigoOtp} onChange={(evento) => setCodigoOtp(evento.target.value)} required inputMode="numeric" pattern="[0-9]{6}" autoComplete="one-time-code" placeholder="6 dígitos" /></label>}
            {otpPendiente && destinoOtp && <p id="otpDestino" className="modal-note otp-destino" role="status">
              {otpPorEmail ? `Código de 6 dígitos enviado a ${destinoOtp}` : `Correo registrado: ${destinoOtp}`}
            </p>}
            {otpPendiente && cuentaAviso && <p className="modal-note" role="status">{cuentaAviso}</p>}
            {otpPendiente && codigoDev && <p className="modal-note" role="status">Modo dev: <span id="codigoDev">{codigoDev}</span></p>}
            {cuentaError && <p className="form-error" role="alert">{cuentaError}</p>}
            <button id="btnEnviarCuenta" className="checkout-button" disabled={cuentaEnviando}>{cuentaEnviando ? 'Un momento…' : otpPendiente ? 'Verificar código' : modoCuenta === 'registro' ? 'Crear cuenta y enviar código' : 'Enviar código'}</button>
          </form>
          <p className="modal-note">Las cuentas G6 también pueden crearlas el administrador en el CRM. Tu PIN y tu código nunca se guardan en el navegador.</p>
        </div>
      </div>}

      {cuentaPanelOpen && <dialog ref={cuentaPanelRef} className="cart-panel cuenta-panel" aria-labelledby="mi-cuenta-title" onClose={() => { setCuentaPanelOpen(false); setFacturaId(null) }} onClick={(evento) => { if (evento.target === evento.currentTarget) evento.currentTarget.close() }}>
        <div className="cart-heading"><div><span className="section-kicker">MI CUENTA</span><h2 id="mi-cuenta-title">Hola, {cliente?.nombre}</h2></div><button className="icon-button" aria-label="Cerrar Mi Cuenta" onClick={() => cuentaPanelRef.current?.close()}><X size={21} /></button></div>

        <section className="cuenta-perfil" aria-label="Resumen del perfil">
          <div><span className="factura-etiqueta">Nombre</span><strong>{cliente?.nombre}</strong></div>
          <div><span className="factura-etiqueta">Teléfono</span><strong className="admin-mono">{cliente?.telefono}</strong></div>
          <div><span className="factura-etiqueta">Correo registrado</span><strong>{cliente?.email || 'No registrado'}</strong></div>
        </section>

        <div className="cuenta-historial-titulo"><h3>Pedidos y facturas</h3><button className="cuenta-refrescar" aria-label="Actualizar pedidos" onClick={() => void cargarHistorial()} disabled={historialCargando}><RefreshCw className={historialCargando ? 'spin' : ''} size={15} /></button></div>
        {historialError && <p className="checkout-error" role="alert">{historialError}</p>}
        {historialCargando && <div className="cuenta-estado"><div className="spinner" aria-hidden="true" /><p>Cargando tus pedidos…</p></div>}
        {!historialCargando && !historial.length && !historialError && (
          <div className="cuenta-estado"><ShoppingBag size={28} aria-hidden="true" /><p>Aún no tienes pedidos. Cuando compres, aparecerán aquí.</p></div>
        )}
        <div className="cuenta-pedidos">
          {!historialCargando && historial.map((pedido) => (
            <article className="cuenta-pedido" key={pedido.id} data-testid={`pedido-${pedido.id}`}>
              <div className="cuenta-pedido-top">
                <div><strong>#{pedido.id}</strong><span>{formatPrice(pedido.total ?? pedido.monto)}</span></div>
                <span className={`admin-badge estado-${String(pedido.estado).toLowerCase()}`}>{pedido.estado}</span>
              </div>
              <p className="cuenta-pedido-ref">{pedido.referencia || '—'} · {formatFecha(pedido.creadoEn)}</p>
              {(pedido.items?.length ?? 0) > 0 && (
                <ul className="cuenta-items">
                  {pedido.items!.map((item, indice) => (
                    <li key={`${item.productoId}-${indice}`}>{item.cantidad}× {item.marca ? `${item.marca} ` : ''}{item.nombre} — {formatPrice(item.subtotal)}</li>
                  ))}
                </ul>
              )}
              <div className="cuenta-pedido-actions">
                <button className="button-secondary cuenta-factura-btn" aria-label={`Ver factura del pedido ${pedido.id}`} onClick={() => setFacturaId(pedido.id)}><FileText size={14} aria-hidden="true" /> Ver Factura</button>
                {pedido.estado === 'PENDIENTE' && (
                  <button className="button-secondary cuenta-cancelar" disabled={cancelandoId === pedido.id} onClick={() => void cancelarDelHistorial(pedido.id)}>
                    {cancelandoId === pedido.id ? 'Cancelando…' : 'Cancelar pedido'}
                  </button>
                )}
              </div>
            </article>
          ))}
        </div>

        <button id="btnCerrarSesion" className="text-link cuenta-salir" onClick={cerrarSesion}>Cerrar sesión</button>
      </dialog>}

      <FacturaModal pedidoId={facturaId} onClose={() => setFacturaId(null)} />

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
            {pago.fase === 'esperando' && <>
              <label className="form-field pago-pin"><span>PIN G6 para cancelar</span>
                <input id="campoPinCancelar" value={pinCancelar} onChange={(evento) => setPinCancelar(evento.target.value)}
                  type="password" inputMode="numeric" pattern="[0-9]{4,8}" autoComplete="current-password" placeholder="Tu PIN" />
              </label>
              <button className="button-secondary" onClick={() => void cancelarCobro()}>Cancelar cobro</button>
            </>}
            {pago.fase !== 'esperando' && <button className="checkout-button" onClick={cerrarPago}>Cerrar</button>}
          </div>
        </div>
      </div>}
    </main>
  )
}
