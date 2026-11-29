'use client'

import { Fragment, useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import {
  AlertTriangle, ArrowLeft, Ban, CheckCircle2, ChevronDown, ChevronUp, Clock3,
  FileText, LockKeyhole, LogOut, Package, RefreshCw, Search, ShieldCheck, ShoppingBag,
  TrendingUp, UserPlus, Users,
} from 'lucide-react'
import { FacturaModal } from './factura-modal'
import {
  crearClienteAdmin, fecha, loginAdmin, logoutAdmin, money, obtenerDatosAdmin,
  obtenerSesionAdmin, type AdminDatos, type AdminPedido,
} from '@/lib/g6-admin-api'

type Pestaña = 'pedidos' | 'facturas' | 'clientes' | 'inventario'

export function AdminPanel() {
  const [verificando, setVerificando] = useState(true)
  const [autenticado, setAutenticado] = useState(false)
  const [pin, setPin] = useState('')
  const [errorPin, setErrorPin] = useState('')
  const [enviandoPin, setEnviandoPin] = useState(false)
  const [datos, setDatos] = useState<AdminDatos | null>(null)
  const [errorDatos, setErrorDatos] = useState('')
  const [cargandoDatos, setCargandoDatos] = useState(false)
  const [pestaña, setPestaña] = useState<Pestaña>('pedidos')
  const [busqueda, setBusqueda] = useState('')
  const [filtroEstado, setFiltroEstado] = useState('TODOS')
  const [soloStockBajo, setSoloStockBajo] = useState(false)
  const [pedidoAbierto, setPedidoAbierto] = useState<number | null>(null)
  const [facturaId, setFacturaId] = useState<number | null>(null)
  const [nuevoNombre, setNuevoNombre] = useState('')
  const [nuevoTelefono, setNuevoTelefono] = useState('')
  const [nuevoPin, setNuevoPin] = useState('')
  const [nuevoEmail, setNuevoEmail] = useState('')
  const [creandoCliente, setCreandoCliente] = useState(false)
  const [errorCliente, setErrorCliente] = useState('')
  const [avisoCliente, setAvisoCliente] = useState('')

  const cargarDatos = useCallback(async () => {
    setCargandoDatos(true)
    setErrorDatos('')
    try {
      setDatos(await obtenerDatosAdmin())
    } catch (error) {
      const mensaje = error instanceof Error ? error.message : 'No se pudieron cargar los datos.'
      setErrorDatos(mensaje)
      if (/sesión|autenticad|401/i.test(mensaje)) setAutenticado(false)
    } finally {
      setCargandoDatos(false)
    }
  }, [])

  useEffect(() => {
    let activo = true
    obtenerSesionAdmin()
      .then((ok) => {
        if (!activo) return
        setAutenticado(ok)
        if (ok) void cargarDatos()
      })
      .catch((error: unknown) => {
        if (activo) setErrorDatos(error instanceof Error ? error.message : 'No se pudo verificar la sesión.')
      })
      .finally(() => { if (activo) setVerificando(false) })
    return () => { activo = false }
  }, [cargarDatos])

  async function enviarLogin(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    setEnviandoPin(true)
    setErrorPin('')
    try {
      await loginAdmin(pin)
      setPin('')                       // el PIN no se conserva en el navegador
      setAutenticado(true)
      await cargarDatos()
    } catch (error) {
      setErrorPin(error instanceof Error ? error.message : 'No se pudo iniciar sesión.')
    } finally {
      setEnviandoPin(false)
    }
  }

  async function salir() {
    try { await logoutAdmin() } catch { /* cerramos la vista de todas formas */ }
    setAutenticado(false)
    setDatos(null)
    setPin('')
    setBusqueda('')
    setErrorDatos('')
  }

  async function crearCliente(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    setCreandoCliente(true)
    setErrorCliente('')
    setAvisoCliente('')
    try {
      const cliente = await crearClienteAdmin({
        nombre: nuevoNombre, telefono: nuevoTelefono, pin: nuevoPin, email: nuevoEmail,
      })
      setNuevoNombre('')
      setNuevoTelefono('')
      setNuevoPin('')
      setNuevoEmail('')
      setBusqueda('')
      setAvisoCliente(`Cliente ${cliente.nombre} (${cliente.telefono}) registrado.`)
      await cargarDatos()
    } catch (error) {
      setErrorCliente(error instanceof Error ? error.message : 'No se pudo registrar el cliente.')
    } finally {
      setCreandoCliente(false)
    }
  }

  const pedidos = useMemo(() => {
    const q = busqueda.trim().toLowerCase()
    return (datos?.pedidos ?? []).filter((pedido) => {
      if (filtroEstado !== 'TODOS' && pedido.estado !== filtroEstado) return false
      if (!q) return true
      return [pedido.id, pedido.nombre, pedido.telefono, pedido.referencia, pedido.descripcion]
        .some((valor) => String(valor ?? '').toLowerCase().includes(q))
    })
  }, [datos, busqueda, filtroEstado])

  const clientes = useMemo(() => {
    const q = busqueda.trim().toLowerCase()
    return (datos?.clientes ?? []).filter((cliente) =>
      !q || `${cliente.nombre} ${cliente.telefono} ${cliente.email ?? ''}`.toLowerCase().includes(q))
  }, [datos, busqueda])

  const productos = useMemo(() => {
    const q = busqueda.trim().toLowerCase()
    return (datos?.productos ?? []).filter((producto) => {
      if (soloStockBajo && !producto.stockBajo) return false
      if (!q) return true
      return `${producto.nombre} ${producto.marca ?? ''} ${producto.categoria ?? ''}`
        .toLowerCase().includes(q)
    })
  }, [datos, busqueda, soloStockBajo])

  function numeroFactura(pedido: AdminPedido): string {
    // La vista histórica del backend usa G6-F...; el comprobante imprimible
    // usa FAC-2026-.... Mostramos EL MISMO número que verá el usuario al abrirlo.
    const factura = pedido.factura
    if (factura && typeof factura === 'object' && 'numero' in factura
        && typeof factura.numero === 'string' && factura.numero.startsWith('FAC-')) {
      return factura.numero
    }
    return `FAC-2026-${String(pedido.id).padStart(4, '0')}`
  }

  function cambiarPestaña(siguiente: Pestaña) {
    setPestaña(siguiente)
    setBusqueda('')
    setFiltroEstado('TODOS')
    setPedidoAbierto(null)
  }

  if (verificando) {
    return <div className="admin-shell"><div className="admin-estado"><RefreshCw className="spin" size={22} /><p>Verificando sesión…</p></div></div>
  }

  if (!autenticado) {
    return (
      <div className="admin-shell">
        <div className="admin-login-card">
          <a className="admin-brand" href="/" aria-label="Volver a G6 TechStore"><span className="brand-mark">G6</span><span>G6 <span className="brand-dot">TechStore</span></span></a>
          <div className="admin-login-icon"><LockKeyhole size={24} aria-hidden="true" /></div>
          <span className="section-kicker">ÁREA INTERNA</span>
          <h1>Panel de administración</h1>
          <p>Consulta pedidos e inventario y <strong>registra clientes</strong> con su correo para el código OTP.</p>
          <form onSubmit={(evento) => void enviarLogin(evento)} className="admin-login-form">
            <label htmlFor="pinAdmin">PIN de administrador</label>
            <input
              id="pinAdmin" type="password" inputMode="numeric" autoComplete="current-password"
              value={pin} onChange={(evento) => setPin(evento.target.value)} placeholder="••••••••"
              required autoFocus
            />
            {errorPin && <p className="admin-error" role="alert">{errorPin}</p>}
            <button id="btnLoginAdmin" className="button-primary" type="submit" disabled={enviandoPin}>
              {enviandoPin ? 'Verificando…' : 'Entrar al panel'}
            </button>
          </form>
          <p className="admin-login-notice"><ShieldCheck size={14} aria-hidden="true" /> El PIN se comprueba en el servidor y nunca se guarda en este navegador.</p>
          <a className="admin-back" href="/"><ArrowLeft size={14} aria-hidden="true" /> Volver a la tienda</a>
        </div>
      </div>
    )
  }

  const resumen = datos?.resumen
  const kpis = [
    { etiqueta: 'Ingresos cobrados', valor: money(resumen?.ingresos), icono: TrendingUp, tono: 'verde' },
    { etiqueta: 'Pedidos', valor: String(resumen?.pedidos ?? 0), icono: ShoppingBag, tono: 'morado' },
    { etiqueta: 'Pedidos pagados', valor: String(resumen?.pagados ?? 0), icono: CheckCircle2, tono: 'verde' },
    { etiqueta: 'Pendientes de pago', valor: String(resumen?.pendientes ?? 0), icono: Clock3, tono: 'ambar' },
    { etiqueta: 'Clientes', valor: String(resumen?.clientes ?? 0), icono: Users, tono: 'morado' },
    { etiqueta: 'Productos', valor: String(resumen?.productos ?? 0), icono: Package, tono: 'morado' },
    { etiqueta: 'Stock bajo', valor: String(resumen?.stockBajo ?? 0), icono: AlertTriangle, tono: 'rojo' },
    { etiqueta: 'Unidades reservadas', valor: String(resumen?.reservado ?? 0), icono: Ban, tono: 'ambar' },
  ]

  const placeholder = pestaña === 'pedidos' ? 'Buscar pedido, cliente o referencia'
    : pestaña === 'facturas' ? 'Buscar factura, cliente o referencia'
      : pestaña === 'clientes' ? 'Buscar cliente, teléfono o correo'
        : 'Buscar producto, marca o categoría'

  return (
    <div className="admin-shell">
      <header className="admin-header">
        <div className="admin-header-inner">
          <a className="admin-brand" href="/" aria-label="Volver a G6 TechStore"><span className="brand-mark">G6</span><span>G6 <span className="brand-dot">TechStore</span></span></a>
          <div className="admin-header-right">
            <span className="admin-readonly"><ShieldCheck size={13} aria-hidden="true" /> CRM interno</span>
            <a className="admin-back-inline" href="/"><ArrowLeft size={14} aria-hidden="true" /> Tienda</a>
            <button className="admin-logout" onClick={() => void salir()}><LogOut size={15} aria-hidden="true" /> Salir</button>
          </div>
        </div>
      </header>

      <main className="admin-main">
        <div className="admin-title-row">
          <div><span className="section-kicker">CRM G6 · PANAMÁ</span><h1>Control de la tienda</h1><p>Compras, clientes e inventario en un solo lugar.</p></div>
          <button className="admin-refresh" onClick={() => void cargarDatos()} disabled={cargandoDatos}>
            <RefreshCw className={cargandoDatos ? 'spin' : ''} size={15} aria-hidden="true" />
            {cargandoDatos ? 'Actualizando…' : 'Actualizar'}
          </button>
        </div>

        {errorDatos && <div className="admin-error" role="alert">{errorDatos}</div>}

        <section className="admin-kpis" aria-label="Resumen de la tienda">
          {kpis.map(({ etiqueta, valor, icono: Icono, tono }) => (
            <article className={`admin-kpi tono-${tono}`} key={etiqueta}>
              <span className="admin-kpi-icon"><Icono size={17} aria-hidden="true" /></span>
              <span className="admin-kpi-valor">{valor}</span>
              <span className="admin-kpi-etiqueta">{etiqueta}</span>
            </article>
          ))}
        </section>

        <section className="admin-card">
          <div className="admin-tabs" role="tablist" aria-label="Secciones del CRM">
            <button role="tab" aria-selected={pestaña === 'pedidos'} className={pestaña === 'pedidos' ? 'admin-tab active' : 'admin-tab'} onClick={() => cambiarPestaña('pedidos')}>
              Pedidos <span>{resumen?.pedidos ?? 0}</span>
            </button>
            <button role="tab" aria-selected={pestaña === 'facturas'} className={pestaña === 'facturas' ? 'admin-tab active' : 'admin-tab'} onClick={() => cambiarPestaña('facturas')}>
              Facturas <span>{resumen?.pedidos ?? 0}</span>
            </button>
            <button role="tab" aria-selected={pestaña === 'clientes'} className={pestaña === 'clientes' ? 'admin-tab active' : 'admin-tab'} onClick={() => cambiarPestaña('clientes')}>
              Clientes <span>{resumen?.clientes ?? 0}</span>
            </button>
            <button role="tab" aria-selected={pestaña === 'inventario'} className={pestaña === 'inventario' ? 'admin-tab active' : 'admin-tab'} onClick={() => cambiarPestaña('inventario')}>
              Inventario <span>{resumen?.productos ?? 0}</span>
            </button>
          </div>

          <div className="admin-filtros">
            <label className="admin-search"><Search size={16} aria-hidden="true" /><span className="sr-only">Buscar</span><input value={busqueda} onChange={(evento) => setBusqueda(evento.target.value)} placeholder={placeholder} /></label>
            {(pestaña === 'pedidos' || pestaña === 'facturas') && (
              <label className="admin-select">Estado
                <select value={filtroEstado} onChange={(evento) => setFiltroEstado(evento.target.value)}>
                  {['TODOS', 'PAGADO', 'PENDIENTE', 'RECHAZADO', 'ANULADO', 'VENCIDO', 'REEMBOLSADO'].map((estado) => <option key={estado} value={estado}>{estado}</option>)}
                </select>
              </label>
            )}
            {pestaña === 'inventario' && (
              <label className="admin-check"><input type="checkbox" checked={soloStockBajo} onChange={(evento) => setSoloStockBajo(evento.target.checked)} /> Solo stock bajo</label>
            )}
            <span className="admin-contador">
              {pestaña === 'pedidos' || pestaña === 'facturas' ? pedidos.length : pestaña === 'clientes' ? clientes.length : productos.length} resultados
            </span>
          </div>

          {pestaña === 'clientes' && (
            <form className="admin-alta" onSubmit={(evento) => void crearCliente(evento)}>
              <div className="admin-alta-titulo"><UserPlus size={15} aria-hidden="true" /><strong>Registrar nuevo cliente</strong><span>El correo es opcional; se usa para enviar el código OTP.</span></div>
              <div className="admin-alta-campos">
                <label>Nombre<input id="adminNuevoNombre" value={nuevoNombre} onChange={(evento) => setNuevoNombre(evento.target.value)} maxLength={80} required placeholder="Ana Perez" /></label>
                <label>Teléfono<input id="adminNuevoTelefono" value={nuevoTelefono} onChange={(evento) => setNuevoTelefono(evento.target.value)} inputMode="tel" pattern="[0-9-]{8,9}" required placeholder="60000001" /></label>
                <label>PIN<input id="adminNuevoPin" type="password" value={nuevoPin} onChange={(evento) => setNuevoPin(evento.target.value)} inputMode="numeric" pattern="[0-9]{4}" autoComplete="new-password" required placeholder="4 dígitos" /></label>
                <label>Correo electrónico<input id="adminNuevoEmail" type="email" value={nuevoEmail} onChange={(evento) => setNuevoEmail(evento.target.value)} maxLength={100} placeholder="ana@ejemplo.com" /></label>
                <button id="btnCrearCliente" className="button-primary" type="submit" disabled={creandoCliente}>
                  {creandoCliente ? 'Registrando…' : 'Registrar cliente'}
                </button>
              </div>
              {errorCliente && <p className="admin-error" role="alert">{errorCliente}</p>}
              {avisoCliente && <p className="admin-alta-aviso" role="status">{avisoCliente}</p>}
            </form>
          )}

          <div className="admin-table-wrap">
            {pestaña === 'pedidos' && (
              <table className="admin-table">
                <thead><tr><th>ID</th><th>Fecha</th><th>Cliente</th><th>Teléfono</th><th>Referencia</th><th>Estado</th><th>Monto</th><th><span className="sr-only">Detalle</span></th></tr></thead>
                <tbody>
                  {pedidos.length === 0 && <tr><td colSpan={8} className="admin-vacio">No hay pedidos que coincidan.</td></tr>}
                  {pedidos.map((pedido: AdminPedido) => (
                    <Fragment key={pedido.id}>
                      <tr>
                        <td className="admin-id">#{pedido.id}</td>
                        <td>{fecha(pedido.creadoEn)}</td>
                        <td>{pedido.nombre || '—'}</td>
                        <td>{pedido.telefono || '—'}</td>
                        <td className="admin-mono">{pedido.referencia || '—'}</td>
                        <td><span className={`admin-badge estado-${String(pedido.estado).toLowerCase()}`}>{pedido.estado}</span></td>
                        <td className="admin-monto">{money(pedido.monto)}</td>
                        <td><button className="admin-detalle-btn" aria-label={`Ver detalle del pedido ${pedido.id}`} onClick={() => setPedidoAbierto(pedidoAbierto === pedido.id ? null : pedido.id)}>
                          {pedidoAbierto === pedido.id ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
                        </button></td>
                      </tr>
                      {pedidoAbierto === pedido.id && (
                        <tr className="admin-detalle-row">
                          <td colSpan={8}>
                            <div className="admin-detalle-grid">
                              <div><span>Descripción</span><p>{pedido.descripcion || '—'}</p></div>
                              <div><span>Detalle del carrito</span><p>{pedido.detalle || '—'}</p></div>
                              <div><span>Cobro PagaYa</span><p>{pedido.cobroPagaYa ?? '—'}</p></div>
                              <div><span>Vence</span><p>{fecha(pedido.venceEn)}</p></div>
                            </div>
                            <div className="admin-detalle-actions">
                              <button className="admin-factura-btn" aria-label={`Ver factura del pedido ${pedido.id}`} onClick={() => setFacturaId(pedido.id)}>
                                <FileText size={14} aria-hidden="true" /> Ver factura
                              </button>
                            </div>
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  ))}
                </tbody>
              </table>
            )}

            {pestaña === 'facturas' && (
              <table className="admin-table">
                <thead><tr><th>Factura</th><th>Pedido</th><th>Cliente</th><th>Teléfono</th><th>Fecha</th><th>Estado</th><th>Total</th><th><span className="sr-only">Acción</span></th></tr></thead>
                <tbody>
                  {pedidos.length === 0 && <tr><td colSpan={8} className="admin-vacio">No hay facturas que coincidan.</td></tr>}
                  {pedidos.map((pedido: AdminPedido) => (
                    <tr key={pedido.id}>
                      <td className="admin-mono">{numeroFactura(pedido)}</td>
                      <td className="admin-id">#{pedido.id}</td>
                      <td>{pedido.nombre || '—'}</td>
                      <td className="admin-mono">{pedido.telefono || '—'}</td>
                      <td>{fecha(pedido.creadoEn)}</td>
                      <td><span className={`admin-badge estado-${String(pedido.estado).toLowerCase()}`}>{pedido.estado}</span></td>
                      <td className="admin-monto">{money(pedido.monto)}</td>
                      <td><button className="admin-factura-btn" aria-label={`Ver factura del pedido ${pedido.id}`} onClick={() => setFacturaId(pedido.id)}><FileText size={14} aria-hidden="true" /> Ver factura</button></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}

            {pestaña === 'clientes' && (
              <table className="admin-table">
                <thead><tr><th>Nombre</th><th>Teléfono</th><th>Correo</th><th>Registro</th><th>Estado</th></tr></thead>
                <tbody>
                  {clientes.length === 0 && <tr><td colSpan={5} className="admin-vacio">No hay clientes que coincidan.</td></tr>}
                  {clientes.map((cliente) => (
                    <tr key={cliente.telefono}>
                      <td>{cliente.nombre}</td>
                      <td className="admin-mono">{cliente.telefono}</td>
                      <td className="admin-mono">{cliente.email || '—'}</td>
                      <td>{fecha(cliente.creadoEn)}</td>
                      <td><span className="admin-badge estado-activo">Registrado</span></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}

            {pestaña === 'inventario' && (
              <table className="admin-table">
                <thead><tr><th>Producto</th><th>Marca</th><th>Categoría</th><th>Precio</th><th>Disponible</th><th>Reservado</th><th>Total</th><th>Estado</th></tr></thead>
                <tbody>
                  {productos.length === 0 && <tr><td colSpan={8} className="admin-vacio">No hay productos que coincidan.</td></tr>}
                  {productos.map((producto) => (
                    <tr key={producto.id}>
                      <td>{producto.nombre}</td>
                      <td>{producto.marca || '—'}</td>
                      <td>{producto.categoria || '—'}</td>
                      <td className="admin-monto">{money(producto.precio)}</td>
                      <td>{producto.stock}</td>
                      <td>{producto.reservado}</td>
                      <td>{producto.stockTotal}</td>
                      <td><span className={`admin-badge ${producto.stockBajo ? 'estado-pendiente' : 'estado-pagado'}`}>{producto.stockBajo ? 'Stock bajo' : 'Disponible'}</span></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        </section>

        <p className="admin-footnote"><ShieldCheck size={14} aria-hidden="true" /> El CRM puede registrar clientes; pedidos y productos son de solo lectura. Reembolsos solo desde la API con sesión admin.</p>
      </main>
      <FacturaModal pedidoId={facturaId} onClose={() => setFacturaId(null)} />
    </div>
  )
}
