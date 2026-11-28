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
  creadoEn?: string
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

export async function obtenerProductos(): Promise<G6Producto[]> {
  const respuesta = await fetch('/api/productos', { cache: 'no-store' })
  const datos = await leerJson<G6Producto[] | { productos?: G6Producto[] }>(respuesta)
  return Array.isArray(datos) ? datos : datos.productos ?? []
}

export async function registrarCliente(datos: { nombre: string; telefono: string; pin: string }): Promise<ClienteSesion> {
  const respuesta = await fetch('/api/clientes', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  })
  return leerJson<ClienteSesion>(respuesta)
}

export async function iniciarSesion(datos: { telefono: string; pin: string }): Promise<ClienteSesion> {
  const respuesta = await fetch('/api/clientes/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  })
  return leerJson<ClienteSesion>(respuesta)
}

export async function crearPedido(datos: {
  telefono: string
  nombre: string
  descripcion: string
  referencia: string
  monto: number
  detalle: string
  items: Array<{ id: number; cantidad: number }>
}): Promise<PedidoCreado> {
  const respuesta = await fetch('/api/pedidos', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  })
  return leerJson<PedidoCreado>(respuesta)
}

export async function consultarPedido(id: number): Promise<EstadoPedido> {
  const respuesta = await fetch(`/api/pedidos/${encodeURIComponent(String(id))}`, { cache: 'no-store' })
  return leerJson<EstadoPedido>(respuesta)
}

export async function cancelarPedido(id: number): Promise<void> {
  const respuesta = await fetch(`/api/pedidos/${encodeURIComponent(String(id))}/cancelar`, { method: 'POST' })
  await leerJson<unknown>(respuesta)
}
