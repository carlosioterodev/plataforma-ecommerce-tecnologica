import type { Metadata } from 'next'
import { AdminPanel } from '@/components/admin-panel'

// El CRM es interno: no se enlaza desde la tienda ni debe indexarse.
export const metadata: Metadata = {
  title: 'CRM interno · G6 TechStore',
  robots: { index: false, follow: false },
}

// Panel de solo lectura. Todo se consulta en el navegador contra el backend Java;
// la sesión admin vive en una cookie HttpOnly que el servidor fija tras el PIN.
export default function AdminPage() {
  return <AdminPanel />
}
