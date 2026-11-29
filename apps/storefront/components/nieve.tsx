'use client'

import { useEffect, useRef } from 'react'

type Copo = {
  x: number
  y: number
  radio: number
  velocidad: number
  deriva: number
  fase: number
  opacidad: number
}

const CANTIDAD_COPOS = 60

/** Nieve ligera sobre el mismo origen: canvas fijo, sin eventos y sin librerías. */
export function Nieve() {
  const lienzoRef = useRef<HTMLCanvasElement>(null)

  useEffect(() => {
    const elemento = lienzoRef.current
    const contexto = elemento?.getContext('2d')
    if (!elemento || !contexto) return
    const canvas = elemento
    const ctx = contexto

    let ancho = 0
    let alto = 0
    const copos: Copo[] = Array.from({ length: CANTIDAD_COPOS }, () => ({
      x: Math.random() * window.innerWidth,
      y: Math.random() * window.innerHeight,
      radio: 1.2 + Math.random() * 2.2,
      velocidad: 18 + Math.random() * 26,
      deriva: 6 + Math.random() * 10,
      fase: Math.random() * Math.PI * 2,
      opacidad: 0.25 + Math.random() * 0.35,
    }))

    function ajustar() {
      const escala = Math.min(window.devicePixelRatio || 1, 1.5)
      ancho = window.innerWidth
      alto = window.innerHeight
      canvas.width = Math.round(ancho * escala)
      canvas.height = Math.round(alto * escala)
      canvas.style.width = `${ancho}px`
      canvas.style.height = `${alto}px`
      ctx.setTransform(escala, 0, 0, escala, 0, 0)
      for (const copo of copos) {
        if (copo.x > ancho) copo.x = Math.random() * ancho
        if (copo.y > alto) copo.y = Math.random() * alto
      }
    }

    let cuadro = 0
    let ultimo = performance.now()
    let pausado = document.hidden

    function dibujar(tiempo: number) {
      cuadro = requestAnimationFrame(dibujar)
      const delta = Math.min((tiempo - ultimo) / 1000, 0.05)
      ultimo = tiempo
      if (pausado) return

      ctx.clearRect(0, 0, ancho, alto)
      for (const copo of copos) {
        copo.y += copo.velocidad * delta
        copo.x += Math.sin(tiempo / 1400 + copo.fase) * copo.deriva * delta
        if (copo.y > alto + 4) {
          copo.y = -4
          copo.x = Math.random() * ancho
        }
        if (copo.x < -4) copo.x = ancho + 4
        if (copo.x > ancho + 4) copo.x = -4
        ctx.beginPath()
        ctx.arc(copo.x, copo.y, copo.radio, 0, Math.PI * 2)
        ctx.fillStyle = `rgba(104, 96, 150, ${copo.opacidad})`
        ctx.fill()
      }
    }

    function alCambiarVisibilidad() {
      pausado = document.hidden
      ultimo = performance.now()
    }

    ajustar()
    cuadro = requestAnimationFrame(dibujar)
    window.addEventListener('resize', ajustar)
    document.addEventListener('visibilitychange', alCambiarVisibilidad)

    return () => {
      cancelAnimationFrame(cuadro)
      window.removeEventListener('resize', ajustar)
      document.removeEventListener('visibilitychange', alCambiarVisibilidad)
      ctx.clearRect(0, 0, ancho, alto)
    }
  }, [])

  return <canvas ref={lienzoRef} className="nieve-canvas" aria-hidden="true" />
}
