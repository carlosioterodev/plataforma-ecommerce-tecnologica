'use client'

import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { FileText, Printer, X } from 'lucide-react'
import { fecha, money } from '@/lib/g6-admin-api'
import { obtenerFactura, type FacturaDigital } from '@/lib/g6-api'

type FacturaModalProps = {
  pedidoId: number | null
  onClose: () => void
}

/**
 * Factura digital compartida por la tienda (Mi Cuenta) y el CRM (/admin/).
 * Se abre como <dialog> para que quede por encima del panel lateral y para
 * que `window.print()` pueda aislar solo el documento imprimible.
 */
export function FacturaModal({ pedidoId, onClose }: FacturaModalProps) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [factura, setFactura] = useState<FacturaDigital | null>(null)
  const [cargando, setCargando] = useState(false)
  const [error, setError] = useState('')

  // El diálogo solo existe cuando hay pedido: abrirlo debe reaccionar a ese
  // cambio, no al montaje del componente (que ocurre con pedidoId = null).
  useEffect(() => {
    const dialogo = dialogRef.current
    if (!dialogo || pedidoId === null) return
    if (!dialogo.open) dialogo.showModal()
    return () => { if (dialogo.open) dialogo.close() }
  }, [pedidoId])

  useEffect(() => {
    if (pedidoId === null) return
    let activo = true
    setCargando(true)
    setError('')
    setFactura(null)
    obtenerFactura(pedidoId)
      .then((datos) => { if (activo) setFactura(datos) })
      .catch((fallo: unknown) => {
        if (activo) setError(fallo instanceof Error ? fallo.message : 'No se pudo cargar la factura.')
      })
      .finally(() => { if (activo) setCargando(false) })
    return () => { activo = false }
  }, [pedidoId])

  if (pedidoId === null || typeof document === 'undefined') return null

  const itbms = factura?.impuestos.itbms
  const pago = factura?.pago

  // Se monta directamente en <body> para que al imprimir solo quede el
  // documento: la página de fondo no aporta altura ni genera páginas en blanco.
  return createPortal(
    <dialog
      ref={dialogRef}
      className="factura-dialog"
      aria-labelledby="factura-titulo"
      onClose={onClose}
      onClick={(evento) => { if (evento.target === evento.currentTarget) evento.currentTarget.close() }}
    >
      <div className="factura-card">
        <div className="cart-heading factura-barra factura-no-print">
          <div>
            <span className="section-kicker">G6 TECHSTORE · PANAMÁ</span>
            <h2 id="factura-titulo">Factura digital</h2>
          </div>
          <button className="icon-button" aria-label="Cerrar factura" onClick={() => dialogRef.current?.close()}><X size={21} /></button>
        </div>

        {cargando && <div className="factura-estado"><div className="spinner" aria-hidden="true" /><p>Generando factura…</p></div>}

        {!cargando && error && (
          <div className="factura-estado">
            <p className="form-error" role="alert">{error}</p>
            <button className="button-secondary factura-no-print" onClick={() => dialogRef.current?.close()}>Cerrar</button>
          </div>
        )}

        {!cargando && factura && (
          <>
            <article className="factura-documento">
              <header className="factura-cabecera">
                <div className="factura-marca"><span className="brand-mark">G6</span><div><strong>G6 TechStore</strong><span>{factura.comercio.pais} · Moneda {factura.comercio.moneda}</span></div></div>
                <div className="factura-numero">
                  <span className="section-kicker">{factura.tipo || 'FACTURA DIGITAL'}</span>
                  <strong id="numeroFactura" className="admin-mono">{factura.numero}</strong>
                  <span>Pedido #{factura.pedidoId}</span>
                </div>
              </header>

              <div className="factura-meta">
                <span>Emitida: {fecha(factura.fechaEmision)}</span>
                <span>Generada: {fecha(factura.timestamp)}</span>
                <span>Estado: <strong>{factura.estadoPedido || '—'}</strong></span>
              </div>

              <section className="factura-bloques">
                <div>
                  <span className="factura-etiqueta">Comercio</span>
                  <p><strong>{factura.comercio.nombre}</strong><br />{factura.comercio.pais} · {factura.comercio.moneda}</p>
                </div>
                <div>
                  <span className="factura-etiqueta">Facturar a</span>
                  <p><strong>{factura.cliente.nombre}</strong><br />{factura.cliente.telefono}<br />{factura.cliente.email || 'Correo no registrado'}</p>
                </div>
              </section>

              <table className="factura-items">
                <thead><tr><th>#</th><th>Producto</th><th>Cant.</th><th>P. unitario</th><th>Subtotal</th></tr></thead>
                <tbody>
                  {factura.items.length === 0 && <tr><td colSpan={5} className="factura-vacio">Sin líneas registradas.</td></tr>}
                  {factura.items.map((item, indice) => (
                    <tr key={`${item.productoId}-${indice}`}>
                      <td>{String(indice + 1).padStart(2, '0')}</td>
                      <td><strong>{item.nombre || 'Producto'}</strong>{item.marca && <span> · {item.marca}</span>}</td>
                      <td>{item.cantidad}</td>
                      <td>{money(item.precioUnitario)}</td>
                      <td>{money(item.subtotal)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>

              <section className="factura-totales">
                <div><span>Subtotal</span><strong>{money(factura.subtotal)}</strong></div>
                <div><span>{itbms?.nombre || 'ITBMS'} ({itbms?.tasa ?? 7}%)</span><strong>{money(itbms?.base)} → {money(itbms?.monto)}</strong></div>
                <div><span>Total impuestos</span><strong>{money(factura.totalImpuestos)}</strong></div>
                <div className="factura-gran-total"><span>Gran total</span><strong data-testid="factura-gran-total">{money(factura.granTotal)}</strong></div>
              </section>

              <section className="factura-pago">
                <div><span className="factura-etiqueta">Método de pago</span><p><FileText size={13} aria-hidden="true" /> {pago?.metodo || factura.paymentMethod || 'PagaYa'}</p></div>
                <div><span className="factura-etiqueta">Transacción PagaYa</span><p className="admin-mono">{pago?.transactionId ?? factura.transactionId ?? '—'}</p></div>
                <div><span className="factura-etiqueta">Monto cobrado</span><p>{money(pago?.montoCobrado)}</p></div>
                <div><span className="factura-etiqueta">Referencia</span><p className="admin-mono">{pago?.referencia || '—'}</p></div>
              </section>

              <footer className="factura-pie">
                <p>Documento generado electrónicamente por G6 TechStore. El ITBMS se calcula sobre el importe cobrado con impuesto incluido.</p>
                <p>Este documento no constituye un comprobante fiscal oficial.</p>
              </footer>
            </article>

            <div className="factura-acciones factura-no-print">
              <button className="button-secondary" onClick={() => dialogRef.current?.close()}>Cerrar</button>
              <button id="btnImprimirFactura" className="checkout-button" onClick={() => window.print()}>
                <Printer size={16} aria-hidden="true" /> Imprimir / Guardar PDF
              </button>
            </div>
          </>
        )}
      </div>
    </dialog>,
    document.body,
  )
}
