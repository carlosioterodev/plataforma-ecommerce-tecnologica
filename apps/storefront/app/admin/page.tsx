import { AdminPanel } from '@/components/admin-panel'

// Panel de solo lectura. Todo se consulta en el navegador contra el backend Java;
// la sesión admin vive en una cookie HttpOnly que el servidor fija tras el PIN.
export default function AdminPage() {
  return <AdminPanel />
}
