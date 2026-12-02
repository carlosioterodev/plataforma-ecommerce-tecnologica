'use client'

import { useEffect, useRef, useState, type FormEvent } from 'react'
import { MessageCircle, Send, Sparkles, X } from 'lucide-react'
import { cn } from '@/lib/utils'

type Mensaje = {
  id: number
  autor: 'bot' | 'cliente'
  texto: string
}

const SALUDO =
  '¡Hola! Soy el asistente virtual de G6 TechStore. Esta es una demostración: puedo orientarte con envíos, PagaYa, sucursales, horarios, garantías y tu cuenta.'

const ATAJOS = ['Envíos', 'Pago con PagaYa', 'Sucursales', 'Horarios', 'Mi pedido'] as const

const RESPALDO =
  'Todavía estoy aprendiendo. Puedo ayudarte con envíos, PagaYa, sucursales, horarios, garantías y tu cuenta. Para un pedido real, abre «Mi Cuenta» o escríbenos desde la sección «Contacto».'

function respuestaPara(texto: string) {
  const consulta = texto.toLowerCase()

  if (/(env[ií]o|entrega|domicilio|llega|demora|paquete)/.test(consulta)) {
    return 'Hacemos envíos a todo Panamá en 2 a 5 días hábiles. El stock se reserva al iniciar el pago y el cobro se gestiona con PagaYa. En esta demo no puedo rastrear un pedido real.'
  }
  if (/(paga|pagaya|tarjeta|cuota|cobro)/.test(consulta)) {
    return 'El cobro se crea desde nuestro servidor con PagaYa: no ingresas datos de tarjeta en la tienda. Cuando PagaYa confirma el pago, el pedido queda pagado y el stock reservado.'
  }
  if (/(sucursal|tienda|ubicaci|david|santiago|chitr|panam[aá]|col[oó]n|d[oó]nde)/.test(consulta)) {
    return 'La casa matriz está en David, Chiriquí, y tenemos sucursales en Santiago, Chitré, Ciudad de Panamá y Colón. En la sección «Sucursales» puedes ver la dirección, el horario y el contacto de cada una.'
  }
  if (/(horario|hora|abren|cierran|atienden|abierto)/.test(consulta)) {
    return 'Atendemos de lunes a viernes, 9:00 a.m. – 6:00 p.m., y sábados de 9:00 a.m. a 1:00 p.m. (hora de Panamá). La sucursal de Ciudad de Panamá abre a las 8:30 a.m.'
  }
  if (/(pedido|orden|rastre|estado|compr[eé]|compra)/.test(consulta)) {
    return 'Para revisar un pedido real, abre «Mi Cuenta» e inicia sesión con tu teléfono y PIN. Como asistente de demostración no tengo acceso a tus pedidos ni a tus datos.'
  }
  if (/(garant|devoluci|reembolso|cambio)/.test(consulta)) {
    return 'Los productos nuevos tienen garantía de 12 meses por defectos de fábrica. Para cambios o devoluciones, escríbenos desde la sección «Contacto» con tu número de factura.'
  }
  if (/(cuenta|registro|pin|contrase|clave|c[oó]digo)/.test(consulta)) {
    return 'Crea tu cuenta con nombre, teléfono, correo y un PIN de 4 dígitos. Recibirás un código de 6 dígitos para verificar el correo y después podrás entrar a «Mi Cuenta» cuando quieras.'
  }
  if (/(hola|buenas|hey|saludos|qu[eé] tal)/.test(consulta)) {
    return '¡Hola! Puedo orientarte con envíos, pagos, sucursales, horarios, garantías y tu cuenta. ¿Qué necesitas?'
  }
  if (/(gracias|genial|perfecto|listo|buen[ií]simo)/.test(consulta)) {
    return '¡Con gusto! Si necesitas algo más, aquí sigo. También puedes escribirnos desde la sección «Contacto».'
  }

  return RESPALDO
}

export function AsistenteG6() {
  const [abierto, setAbierto] = useState(false)
  const [mensajes, setMensajes] = useState<Mensaje[]>([
    { id: 1, autor: 'bot', texto: SALUDO },
  ])
  const [borrador, setBorrador] = useState('')
  const [escribiendo, setEscribiendo] = useState(false)

  const triggerRef = useRef<HTMLButtonElement>(null)
  const entradaRef = useRef<HTMLInputElement>(null)
  const mensajesRef = useRef<HTMLDivElement>(null)
  const temporizadorRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  const siguienteIdRef = useRef(2)

  // Cierra con Escape y devuelve el foco al botón flotante.
  useEffect(() => {
    if (!abierto) return
    const alPresionar = (evento: KeyboardEvent) => {
      if (evento.key === 'Escape') {
        evento.preventDefault()
        setAbierto(false)
        triggerRef.current?.focus()
      }
    }
    window.addEventListener('keydown', alPresionar)
    return () => window.removeEventListener('keydown', alPresionar)
  }, [abierto])

  // Al abrir, el foco entra directo al campo de escritura.
  useEffect(() => {
    if (!abierto) return
    const foco = requestAnimationFrame(() => entradaRef.current?.focus())
    return () => cancelAnimationFrame(foco)
  }, [abierto])

  // Mantiene visible la última respuesta.
  useEffect(() => {
    const caja = mensajesRef.current
    if (caja) caja.scrollTop = caja.scrollHeight
  }, [mensajes, escribiendo, abierto])

  useEffect(() => {
    return () => {
      if (temporizadorRef.current) clearTimeout(temporizadorRef.current)
    }
  }, [])

  function enviar(texto: string) {
    const limpio = texto.trim()
    if (!limpio || escribiendo) return

    const mensajeCliente: Mensaje = {
      id: siguienteIdRef.current++,
      autor: 'cliente',
      texto: limpio,
    }
    setMensajes((actuales) => [...actuales, mensajeCliente])
    setBorrador('')
    setEscribiendo(true)

    if (temporizadorRef.current) clearTimeout(temporizadorRef.current)
    temporizadorRef.current = setTimeout(() => {
      setMensajes((actuales) => [
        ...actuales,
        { id: siguienteIdRef.current++, autor: 'bot', texto: respuestaPara(limpio) },
      ])
      setEscribiendo(false)
    }, 700)
  }

  function enviarFormulario(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    enviar(borrador)
  }

  return (
    <>
      <button
        ref={triggerRef}
        type="button"
        className="asistente-trigger"
        aria-expanded={abierto}
        aria-controls="asistente-g6"
        aria-label={abierto ? 'Cerrar el asistente virtual' : 'Abrir el asistente virtual de G6 TechStore'}
        onClick={() => setAbierto((valor) => !valor)}
      >
        {abierto ? <X size={17} aria-hidden="true" /> : <MessageCircle size={17} aria-hidden="true" />}
        <span>{abierto ? 'Cerrar' : 'Asistente G6'}</span>
      </button>

      {abierto && (
        <section
          className="asistente-panel"
          id="asistente-g6"
          role="dialog"
          aria-modal="false"
          aria-labelledby="asistente-titulo"
        >
          <header className="asistente-cabecera">
            <span className="asistente-avatar" aria-hidden="true">
              <Sparkles size={17} />
            </span>
            <div>
              <strong id="asistente-titulo">Asistente G6</strong>
              <span>Respuestas simuladas</span>
            </div>
            <span className="asistente-demo">DEMO</span>
            <button
              type="button"
              className="asistente-cerrar"
              aria-label="Cerrar el asistente"
              onClick={() => {
                setAbierto(false)
                triggerRef.current?.focus()
              }}
            >
              <X size={16} aria-hidden="true" />
            </button>
          </header>

          <div className="asistente-mensajes" ref={mensajesRef} aria-live="polite">
            {mensajes.map((mensaje) => (
              <p key={mensaje.id} className={cn('asistente-mensaje', mensaje.autor)}>
                {mensaje.texto}
              </p>
            ))}
            {escribiendo && (
              <p className="asistente-mensaje bot" aria-label="El asistente está escribiendo">
                <span className="asistente-escribiendo" aria-hidden="true">
                  <i /><i /><i />
                </span>
              </p>
            )}
          </div>

          <div className="asistente-atajos" role="group" aria-label="Consultas rápidas">
            {ATAJOS.map((atajo) => (
              <button
                key={atajo}
                type="button"
                className="asistente-atajo"
                onClick={() => enviar(atajo)}
                disabled={escribiendo}
              >
                {atajo}
              </button>
            ))}
          </div>

          <form className="asistente-form" onSubmit={enviarFormulario}>
            <label className="sr-only" htmlFor="asistente-entrada">Escribe tu consulta</label>
            <input
              id="asistente-entrada"
              ref={entradaRef}
              value={borrador}
              onChange={(evento) => setBorrador(evento.target.value)}
              placeholder="Escribe tu consulta…"
              autoComplete="off"
              maxLength={180}
            />
            <button
              type="submit"
              className="asistente-enviar"
              aria-label="Enviar consulta"
              disabled={escribiendo || !borrador.trim()}
            >
              <Send size={16} aria-hidden="true" />
            </button>
          </form>

          <p className="asistente-pie">
            Asistente de demostración · no consulta pedidos ni datos reales.
          </p>
        </section>
      )}
    </>
  )
}
