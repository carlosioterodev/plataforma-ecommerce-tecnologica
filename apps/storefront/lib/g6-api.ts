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

export type ClienteSesion = {
  telefono: string
  nombre: string
  email?: string | null
  creadoEn?: string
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

export async function obtenerProductos(): Promise<G6Producto[]> {
  const respuesta = await fetch(urlApi('/api/productos'), { cache: 'no-store' })
  const datos = await leerJson<G6Producto[] | { productos?: G6Producto[] }>(respuesta)
  return Array.isArray(datos) ? datos : datos.productos ?? []
}

// No hay alta pública de clientes: las cuentas G6 las crea el administrador.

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

/**
 * El cliente solo puede anular SUS pedidos PENDIENTES. El PIN se envía una sola
 * vez para demostrar la propiedad: nunca se guarda en el navegador. Los
 * reembolsos de pedidos ya pagados son exclusivos del panel de administración.
 */
export async function cancelarPedido(
  id: number,
  credenciales: { telefono: string; pin: string },
): Promise<void> {
  const respuesta = await fetch(urlApi(`/api/pedidos/${encodeURIComponent(String(id))}/cancelar`), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(credenciales),
  })
  await leerJson<unknown>(respuesta)
}
