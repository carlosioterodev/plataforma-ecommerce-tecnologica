'use client'

import Snowfall from 'react-snowfall'

/** Nieve ligera sobre el mismo origen, ahora con react-snowfall: canvas fijo, sin eventos. */
export function Nieve() {
  return (
    <Snowfall
      snowflakeCount={90}
      color="rgba(255, 255, 255, 0.85)"
      radius={[0.5, 2.5]}
      speed={[1.0, 2.5]}
      wind={[-0.4, 1.0]}
      rotationSpeed={[-1.0, 1.0]}
      opacity={[0.6, 1]}
      style={{
        position: 'fixed',
        inset: 0,
        pointerEvents: 'none',
        zIndex: 3,
        opacity: 0.62,
      }}
    />
  )
}
