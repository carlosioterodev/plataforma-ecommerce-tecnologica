'use client'

import { useEffect, useId, useRef, useState } from 'react'
import { Pause, Play, VolumeX } from 'lucide-react'
import { cn } from '@/lib/utils'

type Variante = 'hero' | 'tarjeta' | 'pie'

type Props = {
  src: string
  titulo: string
  descripcion?: string
  segundos: number
  variante?: Variante
  className?: string
}

/** Un solo audio suena a la vez en toda la página. */
const EVENTO_REPRODUCCION = 'g6:audio-reproduciendo'

function tiempo(segundos: number) {
  const total = Math.max(0, Math.round(segundos))
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`
}

/**
 * Reproductor pequeño para los mensajes de voz de G6.
 * No usa autoplay: el usuario decide cuándo escuchar cada mensaje.
 */
export function AudioMensaje({ src, titulo, descripcion, segundos, variante = 'tarjeta', className }: Props) {
  const id = useId()
  const audioRef = useRef<HTMLAudioElement>(null)
  const [reproduciendo, setReproduciendo] = useState(false)
  const [progreso, setProgreso] = useState(0)
  const [duracion, setDuracion] = useState(segundos)
  const [error, setError] = useState(false)

  useEffect(() => {
    function alReproducirOtro(evento: Event) {
      const otro = (evento as CustomEvent<string>).detail
      if (otro !== id) audioRef.current?.pause()
    }
    window.addEventListener(EVENTO_REPRODUCCION, alReproducirOtro)
    return () => window.removeEventListener(EVENTO_REPRODUCCION, alReproducirOtro)
  }, [id])

  async function alternar() {
    const audio = audioRef.current
    if (!audio || error) return
    if (audio.paused) {
      try {
        await audio.play()
      } catch {
        setError(true)
      }
    } else {
      audio.pause()
    }
  }

  const porcentaje = duracion > 0 ? Math.min(100, (progreso / duracion) * 100) : 0
  const etiquetaTiempo = variante === 'tarjeta' || reproduciendo || progreso > 0
    ? `${tiempo(progreso)} / ${tiempo(duracion)}`
    : tiempo(duracion)

  return (
    <div className={cn('audio-mensaje', `audio-mensaje--${variante}`, className)}>
      <button
        type="button"
        className="audio-mensaje-play"
        onClick={() => void alternar()}
        aria-pressed={reproduciendo}
        aria-label={`${reproduciendo ? 'Pausar' : 'Reproducir'} ${titulo}${error ? ': audio no disponible' : ''}`}
        disabled={error}
      >
        {error
          ? <VolumeX size={15} aria-hidden="true" />
          : reproduciendo
            ? <Pause size={15} aria-hidden="true" />
            : <Play size={15} aria-hidden="true" />}
      </button>

      <div className="audio-mensaje-cuerpo">
        <div className="audio-mensaje-fila">
          <strong>{titulo}</strong>
          <span className="audio-mensaje-tiempo">{etiquetaTiempo}</span>
        </div>
        {descripcion && <p className={variante === 'tarjeta' ? undefined : 'sr-only'}>{descripcion}</p>}
        {variante === 'tarjeta' && (
          <span className="audio-mensaje-barra" aria-hidden="true">
            <i style={{ width: `${porcentaje}%` }} />
          </span>
        )}
      </div>

      <audio
        ref={audioRef}
        src={src}
        preload="metadata"
        onPlay={() => {
          setReproduciendo(true)
          window.dispatchEvent(new CustomEvent(EVENTO_REPRODUCCION, { detail: id }))
        }}
        onPause={() => setReproduciendo(false)}
        onTimeUpdate={(evento) => setProgreso(evento.currentTarget.currentTime)}
        onLoadedMetadata={(evento) => {
          const total = evento.currentTarget.duration
          if (Number.isFinite(total) && total > 0) setDuracion(total)
        }}
        onEnded={(evento) => {
          evento.currentTarget.currentTime = 0
          setReproduciendo(false)
          setProgreso(0)
        }}
        onError={() => {
          setError(true)
          setReproduciendo(false)
        }}
      />
    </div>
  )
}
