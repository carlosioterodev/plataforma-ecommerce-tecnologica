'use client'

import { useCallback, useEffect, useState } from 'react'
import { ArrowLeft, FileText, LogOut, RefreshCw, ShieldCheck, ShoppingBag } from 'lucide-react'
import { FacturaModal } from './factura-modal'
import { CLAVE_CLIENTE, guardarCliente, leerCliente } from '@/lib/cliente-local'
import {
  cancelarPedido,
  cerrarSesionCliente,
  misPedidos,
  obtenerSesionCliente,
  type ClienteSesion,
  type PedidoHistorial,
} from '@/lib/g6-api'

const formatoDinero = new Intl.NumberFormat('es-PA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const formatPrice = (amount: number | string | undefined) => `B/. ${formatoDinero.format(Number(amount) || 0)}`
const formatFecha = (valor?: string) => {
  if (!valor) return '—'
  const fecha = new Date(valor)
  return Number.isNaN(fecha.getTime()) ? valor
    : fecha.toLocaleString('es-PA', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' })
}

/**
 * Portal del cliente en una página independiente (/cuenta/).
 * Se abre en otra pestaña desde la cabecera de la tienda y se apoya en la cookie
 * HttpOnly del backend; el navegador solo guarda el perfil público.
 */
export function CuentaDashboard() {
  const [verificando, setVerificando] = useState(true)
  const [autenticado, setAutenticado] = useState(false)
  const [cliente, setCliente] = useState<ClienteSesion | null>(null)
  const [historial, setHistorial] = useState<PedidoHistorial[]>([])
  const [cargando, setCargando] = useState(false)
  const [error, setError] = useState('')
  const [cancelandoId, setCancelandoId] = useState<number | null>(null)
  const [facturaId, setFacturaId] = useState<number | null>(null)

  const cargarHistorial = useCallback(async () => {
    setCargando(true)
    setError('')
    try {
      const datos = await misPedidos()
      setHistorial(datos.pedidos ?? [])
    } catch (fallo) {
      const mensaje = fallo instanceof Error ? fallo.message : 'No pudimos cargar tus pedidos.'
      if (/sesión|autenticad|401/i.test(mensaje)) {
        setAutenticado(false)
        setHistorial([])
        guardarCliente(null)
      } else {
        setError(mensaje)
      }
    } finally {
      setCargando(false)
    }
  }, [])

  useEffect(() => {
    let activo = true
    async function iniciar() {
      try {
        const sesion = await obtenerSesionCliente()
        if (!activo) return
        if (!sesion.autenticado || !sesion.telefono) {
          setAutenticado(false)
          return
        }
        const local = leerCliente()
        const perfil: ClienteSesion = {
          telefono: sesion.telefono,
          nombre: sesion.nombre || local?.nombre || sesion.telefono,
          email: sesion.email ?? local?.email ?? null,
          creadoEn: sesion.creadoEn ?? local?.creadoEn,
        }
        setCliente(perfil)
        guardarCliente(perfil)
        setAutenticado(true)
        await cargarHistorial()
      } catch {
        if (activo) setAutenticado(false)
      } finally {
        if (activo) setVerificando(false)
      }
    }
    void iniciar()
    return () => { activo = false }
  }, [cargarHistorial])

  async function cancelarDelHistorial(id: number) {
    setCancelandoId(id)
    setError('')
    try {
      await cancelarPedido(id) // la cookie opaca identifica al dueño
      await cargarHistorial()
    } catch (fallo) {
      setError(fallo instanceof Error ? fallo.message : 'No se pudo cancelar el pedido.')
    } finally {
      setCancelandoId(null)
    }
  }

  async function salir() {
    try { await cerrarSesionCliente() } catch { /* la cookie puede haber vencido */ }
    guardarCliente(null)
    try { window.localStorage.removeItem(CLAVE_CLIENTE) } catch { /* ignorar */ }
    window.location.assign('/')
  }

  return (
    <div className="cuenta-shell">
      <header className="cuenta-shell-header">
        <div className="cuenta-shell-inner">
          <a className="brand" href="/" aria-label="Volver a G6 TechStore"><span className="brand-mark">G6</span><span>G6 <span className="brand-dot">TechStore</span></span></a>
          <div className="cuenta-shell-actions">
            {autenticado && (
              <button className="cuenta-logout" onClick={() => void salir()}>
                <LogOut size={15} aria-hidden="true" /> <span>Cerrar sesión</span>
              </button>
            )}
            <a className="cuenta-back" href="/"><ArrowLeft size={14} aria-hidden="true" /> Tienda</a>
          </div>
        </div>
      </header>

      <main className="cuenta-main">
        {verificando ? (
          <div className="cuenta-acceso">
            <div className="spinner" aria-hidden="true" />
            <p>Comprobando tu sesión G6…</p>
          </div>
        ) : !autenticado ? (
          <div className="cuenta-acceso">
            <span className="cuenta-acceso-icon"><ShieldCheck size={26} aria-hidden="true" /></span>
            <span className="section-kicker">MI CUENTA</span>
            <h1>Tu sesión no está activa</h1>
            <p>Inicia sesión desde la tienda para ver tus pedidos, tus facturas y cancelar compras pendientes.</p>
            <a className="button-primary" href="/">Ir a iniciar sesión</a>
          </div>
        ) : (
          <>
            <div className="cuenta-title-row">
              <div>
                <span className="section-kicker">MI CUENTA · G6 TECHSTORE</span>
                <h1>Hola, {cliente?.nombre}</h1>
                <p>Revisa tu perfil, tus pedidos y tus facturas digitales.</p>
              </div>
              <button className="cuenta-refrescar" aria-label="Actualizar pedidos" onClick={() => void cargarHistorial()} disabled={cargando}>
                <RefreshCw className={cargando ? 'spin' : ''} size={16} />
              </button>
            </div>

            <section className="cuenta-perfil" aria-label="Resumen del perfil">
              <div><span className="factura-etiqueta">Nombre</span><strong>{cliente?.nombre}</strong></div>
              <div><span className="factura-etiqueta">Teléfono</span><strong className="admin-mono">{cliente?.telefono}</strong></div>
              <div><span className="factura-etiqueta">Correo registrado</span><strong>{cliente?.email || 'No registrado'}</strong></div>
            </section>

            <div className="cuenta-historial-titulo">
              <h2>Pedidos y facturas</h2>
              <span className="cuenta-historial-cuenta">{historial.length} {historial.length === 1 ? 'pedido' : 'pedidos'}</span>
            </div>

            {error && <p className="checkout-error" role="alert">{error}</p>}
            {cargando && <div className="cuenta-estado"><div className="spinner" aria-hidden="true" /><p>Cargando tus pedidos…</p></div>}
            {!cargando && !historial.length && !error && (
              <div className="cuenta-estado"><ShoppingBag size={30} aria-hidden="true" /><p>Aún no tienes pedidos. Cuando compres, aparecerán aquí.</p></div>
            )}

            <div className="cuenta-pedidos">
              {!cargando && historial.map((pedido) => (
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
                    <button className="button-secondary cuenta-factura-btn" aria-label={`Ver factura del pedido ${pedido.id}`} onClick={() => setFacturaId(pedido.id)}><FileText size={14} aria-hidden="true" /> Ver factura</button>
                    {pedido.estado === 'PENDIENTE' && (
                      <button className="button-secondary cuenta-cancelar" disabled={cancelandoId === pedido.id} onClick={() => void cancelarDelHistorial(pedido.id)}>
                        {cancelandoId === pedido.id ? 'Cancelando…' : 'Cancelar pedido'}
                      </button>
                    )}
                  </div>
                </article>
              ))}
            </div>
          </>
        )}
      </main>

      <FacturaModal pedidoId={facturaId} onClose={() => setFacturaId(null)} />
    </div>
  )
}
