/* G6 TechStore · capa de API del mismo origen.
   El navegador SOLO habla con el backend Java (:8085). La API Key de PagaYa
   y el PIN hasheado de los clientes viven exclusivamente en el servidor. */

export type G6Producto = {
  id: number
  nombre: string
  marca: string
  precio: number | string
  stock: number
  stockTotal: number
  reservado: number
  stockBajo: boolean
  umbralAlerta: number
  rating: number | string
  categoria: string
  tipo: string
}

/** Marca del catálogo con su cantidad de productos y clave de icono. */
export type G6Marca = {
  marca: string
  cantidad: number
  logo: string
}

export type ClienteSesion = {
  telefono: string
  nombre: string
  email?: string | null
  creadoEn?: string
}

/** Respuesta de GET /api/clientes/sesion; incluye el perfil público si hay cookie. */
export type EstadoSesionCliente = {
  autenticado: boolean
  telefono?: string | null
  nombre?: string | null
  email?: string | null
  creadoEn?: string | null
}

export type DesafioOtp = {
  telefono: string
  nombre: string
  canal: 'email' | 'sms' | string
  /** Cómo se entregó realmente el código: correo SMTP o consola del servidor. */
  entregadoPor?: 'email' | 'log' | string
  expiraEn: string
  dev: boolean
  /** Solo presente cuando el servidor se arranca con otp.dev=true. */
  codigo?: string
  /** Correo enmascarado del destinatario (p. ej. c***@gmail.com) si se entregó por email. */
  destino?: string | null
}

/** El alta pública devuelve el perfil y el desafío OTP ya disparado por el servidor. */
export type RegistroPublico = {
  cliente: ClienteSesion
  desafio: DesafioOtp
}

export type ItemHistorial = {
  productoId: number
  nombre: string
  marca?: string | null
  cantidad: number
  precioUnitario?: number | string
  subtotal: number | string
  [clave: string]: unknown
}

export type PedidoHistorial = {
  id: number
  estado: string
  monto?: number | string
  total?: number | string
  moneda?: string
  referencia?: string
  cobroPagaYa?: number | null
  creadoEn?: string
  nombre?: string
  descripcion?: string
  detalle?: string
  items?: ItemHistorial[]
  numeroFactura?: string
  estadoFactura?: string
  factura?: { numero?: string; estado?: string; emitida?: boolean; [clave: string]: unknown }
  [clave: string]: unknown
}

export type HistorialCliente = {
  telefono: string
  pedidos: PedidoHistorial[]
}

export type FacturaDigital = {
  numero: string
  numeroFactura?: string
  tipo?: string
  pedidoId: number
  estadoPedido?: string
  fechaEmision?: string
  timestamp: string
  moneda: string
  comercio: { nombre: string; pais: string; moneda: string; [clave: string]: unknown }
  cliente: { nombre: string; telefono: string; email?: string | null; [clave: string]: unknown }
  items: ItemHistorial[]
  subtotal: number | string
  impuestos: {
    itbms: {
      nombre: string
      descripcion?: string
      pais?: string
      tasa: number
      base: number | string
      monto: number | string
      [clave: string]: unknown
    }
  }
  totalImpuestos: number | string
  granTotal: number | string
  pago: {
    metodo: string
    transactionId?: number | string | null
    referencia?: string
    estado?: string
    montoCobrado: number | string
    [clave: string]: unknown
  }
  paymentMethod?: string
  transactionId?: number | string | null
  [clave: string]: unknown
}

export type PedidoCreado = {
  id: number
  estado: string
  monto?: number
  referencia?: string
  [clave: string]: unknown
}

export type EstadoPedido = {
  id: number
  estado: 'PENDIENTE' | 'PAGADO' | 'RECHAZADO' | 'ANULADO' | 'VENCIDO' | string
  monto?: number
  [clave: string]: unknown
}

async function leerJson<T>(respuesta: Response): Promise<T> {
  const datos = (await respuesta.json().catch(() => ({}))) as { mensaje?: string; error?: string }
  if (!respuesta.ok) {
    throw new Error(datos.mensaje || datos.error || `Error del servidor (${respuesta.status})`)
  }
  return datos as T
}

/**
 * Toda petición es relativa al mismo origen: el navegador resuelve el host y el
 * esquema actuales, igual en http://localhost que en https://*.ngrok-free.dev.
 * Así no hay mixed content ni CORS: Java sirve la web y /api en el mismo puerto.
 * Una URL absoluta aquí rompería el túnel HTTPS, por eso se rechaza explícitamente.
 */
function urlApi(ruta: string): string {
  if (/^(?:https?:)?\/\//i.test(ruta) || !ruta.startsWith('/api/')) {
    throw new Error('La API G6 debe usar rutas relativas /api/... del mismo origen')
  }
  return ruta
}

export async function obtenerProductos(marca?: string): Promise<G6Producto[]> {
  const ruta = marca ? `/api/productos?marca=${encodeURIComponent(marca)}` : '/api/productos'
  const respuesta = await fetch(urlApi(ruta), { cache: 'no-store' })
  const datos = await leerJson<G6Producto[] | { productos?: G6Producto[] }>(respuesta)
  return Array.isArray(datos) ? datos : datos.productos ?? []
}

/** Marcas presentes en el inventario con su cantidad de productos. */
export async function obtenerMarcas(): Promise<G6Marca[]> {
  const respuesta = await fetch(urlApi('/api/productos/marcas'), { cache: 'no-store' })
  const datos = await leerJson<G6Marca[] | { marcas?: G6Marca[] }>(respuesta)
  return Array.isArray(datos) ? datos : (datos.marcas ?? [])
}

/**
 * Alta pública de clientes. El PIN se envía una sola vez: el servidor lo guarda
 * con PBKDF2 y dispara el código OTP al correo (o al log si no hay SMTP).
 */
export async function registrarCliente(datos: {
  nombre: string
  telefono: string
  email: string
  pin: string
}): Promise<RegistroPublico> {
  const respuesta = await fetch(urlApi('/api/clientes/registro'), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  })
  return leerJson<RegistroPublico>(respuesta)
}

export async function iniciarSesion(datos: { telefono: string; pin: string }): Promise<ClienteSesion> {
  const respuesta = await fetch(urlApi('/api/clientes/login'), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  })
  return leerJson<ClienteSesion>(respuesta)
}

/**
 * Login en dos pasos. El PIN se comprueba en el servidor y nunca se guarda en el
 * navegador; el código OTP se entrega por el canal indicado (o por el log del
 * servidor cuando no hay proveedor de email/SMS configurado).
 */
export async function enviarCodigo(datos: { telefono: string; pin: string; canal?: 'email' | 'sms' }): Promise<DesafioOtp> {
  const respuesta = await fetch(urlApi('/api/clientes/otp/enviar'), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  })
  return leerJson<DesafioOtp>(respuesta)
}

export async function verificarCodigo(datos: { telefono: string; codigo: string }): Promise<ClienteSesion> {
  const respuesta = await fetch(urlApi('/api/clientes/otp/verificar'), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    credentials: 'same-origin',
    body: JSON.stringify(datos),
  })
  return leerJson<ClienteSesion>(respuesta)
}

/** Comprueba la cookie opaca y devuelve el perfil público del cliente. */
export async function obtenerSesionCliente(): Promise<EstadoSesionCliente> {
  const respuesta = await fetch(urlApi('/api/clientes/sesion'), {
    cache: 'no-store',
    credentials: 'same-origin',
  })
  return leerJson<EstadoSesionCliente>(respuesta)
}

/** La cookie HttpOnly se invalida en el servidor; el navegador borra la suya. */
export async function cerrarSesionCliente(): Promise<void> {
  const respuesta = await fetch(urlApi('/api/clientes/logout'), {
    method: 'POST',
    credentials: 'same-origin',
  })
  await leerJson<unknown>(respuesta)
}

export async function crearPedido(
  datos: {
    telefono: string
    nombre: string
    descripcion: string
    referencia: string
    monto: number
    detalle: string
    items: Array<{ id: number; cantidad: number }>
  },
  idempotencyKey?: string,
): Promise<PedidoCreado> {
  const respuesta = await fetch(urlApi('/api/pedidos'), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}),
    },
    body: JSON.stringify(datos),
  })
  return leerJson<PedidoCreado>(respuesta)
}

export async function consultarPedido(id: number): Promise<EstadoPedido> {
  const respuesta = await fetch(urlApi(`/api/pedidos/${encodeURIComponent(String(id))}`), { cache: 'no-store' })
  return leerJson<EstadoPedido>(respuesta)
}

/** Historial del cliente autenticado. El teléfono lo toma la cookie HttpOnly. */
export async function misPedidos(): Promise<HistorialCliente> {
  const respuesta = await fetch(urlApi('/api/clientes/mis-pedidos'), {
    cache: 'no-store',
    credentials: 'same-origin',
  })
  return leerJson<HistorialCliente>(respuesta)
}

/** Factura digital: la cookie admite al administrador o al dueño del pedido. */
export async function obtenerFactura(id: number): Promise<FacturaDigital> {
  const respuesta = await fetch(urlApi(`/api/pedidos/${encodeURIComponent(String(id))}/factura`), {
    cache: 'no-store',
    credentials: 'same-origin',
  })
  return leerJson<FacturaDigital>(respuesta)
}

/**
 * El cliente solo puede anular SUS pedidos PENDIENTES. Con la cookie de sesión
 * basta el id; en el cobro se puede pasar además teléfono + PIN para demostrar
 * la propiedad. El PIN nunca se guarda en el navegador. Los reembolsos de
 * pedidos ya pagados son exclusivos del panel de administración.
 */
export async function cancelarPedido(
  id: number,
  credenciales?: { telefono: string; pin: string },
): Promise<void> {
  const respuesta = await fetch(urlApi(`/api/pedidos/${encodeURIComponent(String(id))}/cancelar`), {
    method: 'POST',
    credentials: 'same-origin',
    ...(credenciales ? {
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(credenciales),
    } : {}),
  })
  await leerJson<unknown>(respuesta)
}
