import { Storefront } from '@/components/storefront'

// Todo el catálogo se consulta en el navegador contra el backend Java (:8085).
// No hay fetch en build: esta página se exporta como HTML estático.
export default function Page() {
  return <Storefront />
}
