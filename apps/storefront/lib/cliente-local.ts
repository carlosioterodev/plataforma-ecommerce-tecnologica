import type { ClienteSesion } from './g6-api'

/** Solo el perfil público se guarda en el navegador. Nunca el PIN ni la API Key. */
export const CLAVE_CLIENTE = 'g6Cliente'

export function leerCliente(): ClienteSesion | null {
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

export function guardarCliente(cliente: ClienteSesion | null) {
  try {
    if (cliente) localStorage.setItem(CLAVE_CLIENTE, JSON.stringify({
      telefono: cliente.telefono, nombre: cliente.nombre, email: cliente.email ?? null, creadoEn: cliente.creadoEn,
    }))
    else localStorage.removeItem(CLAVE_CLIENTE)
  } catch {
    /* almacenamiento bloqueado: la sesión sigue viva en memoria */
  }
}
