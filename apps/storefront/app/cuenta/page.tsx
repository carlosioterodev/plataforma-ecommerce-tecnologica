import type { Metadata } from 'next'
import { CuentaDashboard } from '@/components/cuenta-dashboard'

// El portal del cliente vive fuera de la tienda para abrirse en su propia pestaña.
export const metadata: Metadata = {
  title: 'Mi cuenta · G6 TechStore',
  description: 'Consulta tus pedidos, facturas digitales y perfil G6 TechStore.',
  robots: { index: false, follow: false },
}

export default function CuentaPage() {
  return <CuentaDashboard />
}
