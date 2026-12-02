'use client'

import { useState } from 'react'
import { Building2, Clock, Mail, MapPin, Navigation, Phone } from 'lucide-react'
import { cn } from '@/lib/utils'

type Sucursal = {
  id: string
  ciudad: string
  provincia: string
  rol: string
  principal?: boolean
  direccion: string
  horario: string
  telefono: string
  correo: string
  lat: number
  lon: number
  /** Posición del marcador sobre el mapa, en porcentaje del ancho/alto. */
  x: number
  y: number
  /** Dónde colocar la etiqueta del marcador. */
  etiqueta: 'right' | 'left' | 'top' | 'bottom'
}

const SUCURSALES: Sucursal[] = [
  {
    id: 'david',
    ciudad: 'David',
    provincia: 'Chiriquí',
    rol: 'Casa matriz',
    principal: true,
    direccion: 'Av. 5 de Septiembre, Plaza Terrenal, local 12, David, Chiriquí.',
    horario: 'Lun – Vie · 9:00 a.m. – 6:00 p.m. · Sáb · 9:00 a.m. – 1:00 p.m.',
    telefono: '+507 6000-0101',
    correo: 'david@g6techstore.pa',
    lat: 8.4333,
    lon: -82.4333,
    x: 13.66,
    y: 49.37,
    etiqueta: 'right',
  },
  {
    id: 'santiago',
    ciudad: 'Santiago',
    provincia: 'Veraguas',
    rol: 'Sucursal',
    direccion: 'Av. Central, Plaza Santiago, local 4, Santiago, Veraguas.',
    horario: 'Lun – Vie · 9:00 a.m. – 6:00 p.m. · Sáb · 9:00 a.m. – 1:00 p.m.',
    telefono: '+507 6000-0102',
    correo: 'santiago@g6techstore.pa',
    lat: 8.1,
    lon: -80.9833,
    x: 36.29,
    y: 61.63,
    etiqueta: 'left',
  },
  {
    id: 'chitre',
    ciudad: 'Chitré',
    provincia: 'Herrera',
    rol: 'Sucursal',
    direccion: 'Av. Herrera, Plaza El Paseo, local 7, Chitré, Herrera.',
    horario: 'Lun – Vie · 9:00 a.m. – 6:00 p.m. · Sáb · 9:00 a.m. – 1:00 p.m.',
    telefono: '+507 6000-0103',
    correo: 'chitre@g6techstore.pa',
    lat: 7.9667,
    lon: -80.4333,
    x: 44.87,
    y: 66.53,
    etiqueta: 'bottom',
  },
  {
    id: 'panama',
    ciudad: 'Ciudad de Panamá',
    provincia: 'Panamá',
    rol: 'Sucursal',
    direccion: 'Calle 50, Torre Global Plaza, piso 3, Ciudad de Panamá.',
    horario: 'Lun – Vie · 8:30 a.m. – 6:30 p.m. · Sáb · 9:00 a.m. – 1:00 p.m.',
    telefono: '+507 6000-0104',
    correo: 'panama@g6techstore.pa',
    lat: 8.9833,
    lon: -79.5167,
    x: 59.17,
    y: 29.13,
    etiqueta: 'right',
  },
  {
    id: 'colon',
    ciudad: 'Colón',
    provincia: 'Colón',
    rol: 'Sucursal',
    direccion: 'Av. Central, Plaza Colón 2000, local 15, Colón.',
    horario: 'Lun – Vie · 9:00 a.m. – 6:00 p.m. · Sáb · 9:00 a.m. – 1:00 p.m.',
    telefono: '+507 6000-0105',
    correo: 'colon@g6techstore.pa',
    lat: 9.3592,
    lon: -79.9,
    x: 53.19,
    y: 15.3,
    etiqueta: 'top',
  },
]

const DAVID = SUCURSALES[0]

// Silueta simplificada de Panamá (700 × 300), suficiente para ubicar las sucursales.
const CONTORNO_PANAMA =
  'M 592.7,281.6 L 556.3,249.8 L 532.9,190.2 L 559.9,160.7 L 532.2,153.1 L 511.9,116.7 L 457.4,86.0 L 409.7,93.0 L 387.5,131.4 L 343.4,159.1 L 319.6,163.0 L 308.9,186.0 L 361.0,245.9 L 331.2,260.0 L 315.4,276.4 L 264.6,282.0 L 245.7,216.0 L 231.5,234.8 L 195.4,228.3 L 173.4,183.9 L 128.6,176.6 L 100.3,163.7 L 53.4,163.8 L 50.0,187.8 L 37.5,171.1 L 43.2,149.2 L 52.3,126.8 L 48.1,106.8 L 64.4,93.7 L 41.7,77.3 L 41.1,32.9 L 83.3,23.0 L 122.5,62.6 L 120.3,86.0 L 163.9,91.0 L 174.2,82.0 L 204.2,109.1 L 257.9,101.2 L 304.4,73.3 L 370.7,51.0 L 408.0,18.0 L 468.3,24.5 L 464.2,35.3 L 525.1,39.1 L 573.7,58.2 L 609.3,91.4 L 650.4,121.9 L 637.2,138.1 L 662.5,203.1 L 641.9,235.9 L 606.7,228.0 L 592.7,281.6 Z'

function coordenadas(sucursal: Sucursal) {
  const latitud = `${sucursal.lat.toFixed(4)}° ${sucursal.lat >= 0 ? 'N' : 'S'}`
  const longitud = `${Math.abs(sucursal.lon).toFixed(4)}° ${sucursal.lon >= 0 ? 'E' : 'O'}`
  return `${latitud} · ${longitud}`
}

function enlaceMapa(sucursal: Sucursal) {
  const consulta = encodeURIComponent(`${sucursal.ciudad}, ${sucursal.provincia}, Panamá`)
  return `https://www.google.com/maps/search/?api=1&query=${consulta}`
}

function telefonoEnlace(telefono: string) {
  return `tel:${telefono.replace(/[^+\d]/g, '')}`
}

export function Ubicaciones({ revealed = false }: { revealed?: boolean }) {
  const [activaId, setActivaId] = useState(DAVID.id)
  const activa = SUCURSALES.find((sucursal) => sucursal.id === activaId) ?? DAVID

  return (
    <section
      className={cn('ubicaciones-section', 'reveal-scroll', revealed ? 'revealed' : '')}
      id="ubicaciones"
      aria-labelledby="ubicaciones-title"
    >
      <div className="section-heading">
        <div>
          <span className="section-kicker">04 — CINCO PUNTOS EN PANAMÁ</span>
          <h2 id="ubicaciones-title">
            Nuestra casa matriz está en <em>David.</em>
          </h2>
        </div>
        <p>
          Desde Chiriquí hasta Colón: elige una sucursal en el mapa para ver su dirección,
          horario y contacto. La casa matriz coordina inventario, envíos y soporte.
        </p>
      </div>

      <div className="ubicaciones-grid">
        <div className="mapa-card">
          <div className="mapa-marco">
            <span className="mapa-chip">PANAMÁ · 05 SUCURSALES</span>

            <svg
              viewBox="0 0 700 300"
              role="img"
              aria-label="Mapa estilizado de Panamá con la casa matriz en David y sucursales en Santiago, Chitré, Ciudad de Panamá y Colón"
            >
              <defs>
                <linearGradient id="mapa-tierra" x1="0" y1="0" x2="1" y2="1">
                  <stop offset="0" stopColor="#f3f1fd" />
                  <stop offset="1" stopColor="#dcd7f5" />
                </linearGradient>
                <linearGradient id="mapa-borde" x1="0" y1="0" x2="1" y2="0">
                  <stop offset="0" stopColor="#b1a9df" />
                  <stop offset="1" stopColor="#7c71c4" />
                </linearGradient>
              </defs>

              <g stroke="#cfcbe6" strokeWidth="1" strokeDasharray="2 7" opacity=".55">
                {[100, 200, 300, 400, 500, 600].map((x) => (
                  <line key={`v-${x}`} x1={x} y1="0" x2={x} y2="300" />
                ))}
                {[60, 120, 180, 240].map((y) => (
                  <line key={`h-${y}`} x1="0" y1={y} x2="700" y2={y} />
                ))}
              </g>

              <text x="300" y="27" fill="#b3aecd" fontSize="8" letterSpacing="3.5" textAnchor="middle">
                MAR CARIBE
              </text>
              <text x="58" y="286" fill="#b3aecd" fontSize="8" letterSpacing="3.5">
                OCÉANO PACÍFICO
              </text>

              <path
                d={CONTORNO_PANAMA}
                fill="url(#mapa-tierra)"
                stroke="url(#mapa-borde)"
                strokeWidth="2"
                strokeLinejoin="round"
              />

              <g fill="none" stroke="#6f63bd" strokeWidth="1.2" strokeDasharray="3 5" opacity=".32">
                {SUCURSALES.filter((sucursal) => !sucursal.principal).map((sucursal) => (
                  <line
                    key={`ruta-${sucursal.id}`}
                    x1={(DAVID.x / 100) * 700}
                    y1={(DAVID.y / 100) * 300}
                    x2={(sucursal.x / 100) * 700}
                    y2={(sucursal.y / 100) * 300}
                  />
                ))}
              </g>

              <text x="662" y="292" fill="#a9a3c7" fontSize="7" letterSpacing="2" textAnchor="end">
                G6 · PA
              </text>
            </svg>

            {SUCURSALES.map((sucursal, indice) => (
              <button
                key={sucursal.id}
                type="button"
                className={cn(
                  'mapa-pin',
                  sucursal.principal && 'principal',
                  sucursal.id === activa.id && 'activo',
                )}
                style={{ left: `${sucursal.x}%`, top: `${sucursal.y}%` }}
                data-label={sucursal.etiqueta}
                aria-label={`${sucursal.ciudad}, ${sucursal.provincia} — ${sucursal.rol}. Ver dirección y horario`}
                aria-pressed={sucursal.id === activa.id}
                aria-controls="sucursal-detalle"
                onClick={() => setActivaId(sucursal.id)}
              >
                <span className="mapa-pin-dot">{indice + 1}</span>
                <span className="mapa-pin-label">{sucursal.ciudad}</span>
              </button>
            ))}

            <div className="mapa-leyenda" aria-hidden="true">
              <span><i className="principal" /> Casa matriz</span>
              <span><i /> Sucursal</span>
            </div>
          </div>

          <div className="mapa-pie">
            <span>Mapa referencial · las rutas no son trayectos reales.</span>
            <span>Haz clic en un punto para ver el detalle.</span>
          </div>
        </div>

        <div className="sucursales-panel">
          <div className="sucursal-tabs" role="group" aria-label="Seleccionar sucursal">
            {SUCURSALES.map((sucursal, indice) => (
              <button
                key={sucursal.id}
                type="button"
                className="sucursal-tab"
                aria-pressed={sucursal.id === activa.id}
                aria-controls="sucursal-detalle"
                onClick={() => setActivaId(sucursal.id)}
              >
                <i aria-hidden="true">{String(indice + 1).padStart(2, '0')}</i>
                {sucursal.ciudad}
              </button>
            ))}
          </div>

          <article
            className="sucursal-detalle"
            id="sucursal-detalle"
            aria-live="polite"
            aria-atomic="true"
          >
            <div key={activa.id} className="sucursal-contenido">
              <div className="sucursal-cabecera">
                <span className={cn('sucursal-rol', activa.principal && 'principal')}>
                  {activa.principal ? <Building2 size={11} aria-hidden="true" /> : <MapPin size={11} aria-hidden="true" />}
                  {activa.rol}
                </span>
                <span className="sucursal-coords">{coordenadas(activa)}</span>
              </div>

              <h3>{activa.ciudad}</h3>
              <p className="sucursal-provincia">{activa.provincia} · Panamá</p>

              <div className="sucursal-datos">
                <div className="sucursal-dato">
                  <MapPin size={15} aria-hidden="true" />
                  <div>
                    <strong>Dirección</strong>
                    <span>{activa.direccion}</span>
                  </div>
                </div>
                <div className="sucursal-dato">
                  <Clock size={15} aria-hidden="true" />
                  <div>
                    <strong>Horario</strong>
                    <span>{activa.horario}</span>
                  </div>
                </div>
                <div className="sucursal-dato">
                  <Phone size={15} aria-hidden="true" />
                  <div>
                    <strong>Teléfono</strong>
                    <a href={telefonoEnlace(activa.telefono)}>{activa.telefono}</a>
                  </div>
                </div>
                <div className="sucursal-dato">
                  <Mail size={15} aria-hidden="true" />
                  <div>
                    <strong>Correo</strong>
                    <a href={`mailto:${activa.correo}`}>{activa.correo}</a>
                  </div>
                </div>
              </div>

              <div className="sucursal-acciones">
                <a className="sucursal-cta solida" href={enlaceMapa(activa)} target="_blank" rel="noreferrer">
                  <Navigation size={12} aria-hidden="true" /> Cómo llegar
                </a>
                <a className="sucursal-cta" href={telefonoEnlace(activa.telefono)}>
                  <Phone size={12} aria-hidden="true" /> Llamar
                </a>
              </div>
            </div>
          </article>
        </div>
      </div>
    </section>
  )
}
