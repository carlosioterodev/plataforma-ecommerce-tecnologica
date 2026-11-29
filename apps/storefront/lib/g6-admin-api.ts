/* G6 TechStore · capa de API del CRM (/admin/).
   El PIN se envía una sola vez al servidor; la respuesta fija una cookie
   HttpOnly opaca. El navegador NO guarda el PIN ni el token: solo usa la
   cookie en peticiones same-origin. */

export type AdminResumen = {
  pedidos: number
  pagados: number
  pendientes: number
  cancelados: number
  clientes: number
  productos: number
  ingresos: number | string
  stockBajo: number
  reservado: number
}

export type AdminPedido = {
  id: number
  estado: string
  monto?: number | string
  referencia?: string
  cobroPagaYa?: number
  venceEn?: string
  creadoEn?: string
  telefono?: string
  nombre?: string
  descripcion?: string
  detalle?: string
  [clave: string]: unknown
}

export type AdminCliente = {
  telefono: string
  nombre: string
  email?: string | null
  creadoEn?: string
  [clave: string]: unknown
}

export type AdminProducto = {
  id: number
  nombre: string
  marca?: string
  precio: number | string
  stock: number
  stockTotal: number
  reservado: number
  stockBajo: boolean
  umbralAlerta?: number
  categoria?: string
  tipo?: string
  rating?: number | string
  [clave: string]: unknown
}

export type AdminDatos = {
  resumen: AdminResumen
  pedidos: AdminPedido[]
  clientes: AdminCliente[]
  productos: AdminProducto[]
}

async function leerJson<T>(respuesta: Response): Promise<T> {
  const datos = (await respuesta.json().catch(() => ({}))) as { mensaje?: string; error?: string }
  if (!respuesta.ok) {
    throw new Error(datos.mensaje || datos.error || `Error del servidor (${respuesta.status})`)
  }
  return datos as T
}

function opciones(method: 'GET' | 'POST', pin?: string): RequestInit {
  return {
    method,
    credentials: 'same-origin',
    ...(pin === undefined ? {} : {
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pin }),
    }),
  }
}

/** Igual que la capa pública: mismo origen, sin esquema ni host (ngrok seguro). */
function urlApi(ruta: string): string {
  if (/^(?:https?:)?\/\//i.test(ruta) || !ruta.startsWith('/api/')) {
    throw new Error('El CRM G6 debe usar rutas relativas /api/... del mismo origen')
  }
  return ruta
}

export async function obtenerSesionAdmin(): Promise<boolean> {
  const respuesta = await fetch(urlApi('/api/admin/sesion'), opciones('GET'))
  const datos = await leerJson<{ autenticado: boolean }>(respuesta)
  return Boolean(datos.autenticado)
}

export async function loginAdmin(pin: string): Promise<void> {
  const respuesta = await fetch(urlApi('/api/admin/login'), opciones('POST', pin))
  await leerJson<{ autenticado: boolean }>(respuesta)
}

export async function logoutAdmin(): Promise<void> {
  const respuesta = await fetch(urlApi('/api/admin/logout'), opciones('POST'))
  await leerJson<{ autenticado: boolean }>(respuesta)
}

export async function obtenerDatosAdmin(): Promise<AdminDatos> {
  const respuesta = await fetch(urlApi('/api/admin/datos'), opciones('GET'))
  return leerJson<AdminDatos>(respuesta)
}

/** Alta de clientes del CRM: el correo es opcional y es el destino del OTP. */
export async function crearClienteAdmin(datos: {
  nombre: string
  telefono: string
  pin: string
  email?: string
}): Promise<AdminCliente> {
  const respuesta = await fetch(urlApi('/api/clientes'), {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      ...datos,
      ...(datos.email?.trim() ? { email: datos.email.trim() } : {}),
    }),
  })
  return leerJson<AdminCliente>(respuesta)
}

export function money(valor: number | string | undefined): string {
  const numero = Number(valor ?? 0)
  return `B/. ${(Number.isFinite(numero) ? numero : 0).toFixed(2)}`
}

export function fecha(valor: string | undefined): string {
  if (!valor) return '—'
  const f = new Date(valor)
  if (Number.isNaN(f.getTime())) return valor
  return f.toLocaleString('es-PA', {
    day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  })
}
