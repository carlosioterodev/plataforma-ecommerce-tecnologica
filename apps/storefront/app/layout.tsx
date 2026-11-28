import type { Metadata, Viewport } from 'next'
import './globals.css'

export const metadata: Metadata = {
  title: 'G6 TechStore — Tecnología bien elegida en Panamá',
  description: 'Tecnología útil, stock real y pago seguro con PagaYa. Compra en G6 TechStore Panamá.',
  applicationName: 'G6 TechStore',
  openGraph: {
    title: 'G6 TechStore — Tecnología bien elegida en Panamá',
    description: 'Tecnología útil, stock real y pago seguro con PagaYa.',
    type: 'website',
    locale: 'es_PA',
  },
  robots: { index: true, follow: true },
  icons: {
    icon: [
      { url: '/icon-light-32x32.png', media: '(prefers-color-scheme: light)' },
      { url: '/icon-dark-32x32.png', media: '(prefers-color-scheme: dark)' },
      { url: '/icon.svg', type: 'image/svg+xml' },
    ],
    apple: '/apple-icon.png',
  },
}

export const viewport: Viewport = {
  colorScheme: 'light',
  themeColor: '#f5f4fb',
}

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="es-PA">
      <body className="antialiased">{children}</body>
    </html>
  )
}
