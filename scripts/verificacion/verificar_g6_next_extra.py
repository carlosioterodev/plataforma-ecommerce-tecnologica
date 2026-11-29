"""Verificación extra del storefront G6 (Playwright) + comprobaciones de API.

Comprueba que el alta de clientes es solo admin y que la cancelación del
cliente exige credenciales propias, además del flujo de compra en la web.
"""

import json
import urllib.error
import urllib.request
from playwright.sync_api import sync_playwright

URL = 'http://localhost:8085/'
API = 'http://localhost:8085'
errores = []


def api(metodo, ruta, cuerpo=None, cabeceras=None):
    datos = json.dumps(cuerpo).encode('utf-8') if cuerpo is not None else None
    cab = {'Content-Type': 'application/json', **(cabeceras or {})}
    peticion = urllib.request.Request(API + ruta, data=datos, headers=cab, method=metodo)
    try:
        with urllib.request.urlopen(peticion, timeout=10) as respuesta:
            return respuesta.status, json.loads(respuesta.read().decode('utf-8') or '{}')
    except urllib.error.HTTPError as error:
        return error.code, json.loads(error.read().decode('utf-8') or '{}')


def comprobar(nombre, obtenido, esperado):
    estado = 'OK' if obtenido == esperado else 'FALLO'
    print(f'{nombre}: {obtenido} (esperado {esperado}) [{estado}]')
    if obtenido != esperado:
        errores.append(nombre)


# El alta de clientes ya NO es pública: la cuenta de prueba la siembra el script de arranque.
estado, _ = api('POST', '/api/clientes',
                {'telefono': '60000009', 'nombre': 'No autorizado', 'pin': '1234'})
comprobar('0) POST /api/clientes sin sesión admin', estado, 401)

# La cancelación del cliente exige demostrar la propiedad con teléfono + PIN.
estado, _ = api('POST', '/api/pedidos/999999/cancelar',
                {'telefono': '60000001', 'pin': '9999'})
comprobar('1) cancelar con PIN incorrecto', estado, 401)

estado, _ = api('GET', '/api/salud')
comprobar('2) salud del backend', estado, 200)

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page(viewport={'width': 1440, 'height': 900})
    page.on('console', lambda m: errores.append(f'console.{m.type}: {m.text}') if m.type == 'error' else None)
    page.on('pageerror', lambda e: errores.append(f'pageerror: {e}'))
    page.goto(URL, wait_until='networkidle')
    page.evaluate('localStorage.clear()')
    page.reload(wait_until='networkidle')

    # Alta pública eliminada: la cabecera solo ofrece inicio de sesión.
    print('3) cabecera:', page.locator('#estadoCliente').inner_text(),
          '| pestaña crear cuenta:', page.get_by_role('tab', name='Crear cuenta').count())
    page.locator('#btnRegistrar').click()
    page.locator('#campoTelefonoCuenta').fill('60000001')
    page.locator('#campoPin').fill('1234')
    page.locator('#btnEnviarCuenta').click()
    page.wait_for_selector('#estadoCliente:has-text("Ana Perez")')
    print('4) login:', page.locator('#estadoCliente').inner_text(),
          '| storage:', page.evaluate("localStorage.getItem('g6Cliente')"))

    page.locator('.product-card .add-button').first.click()
    page.locator('#btnPagarMonto').click()
    page.wait_for_selector('.pago-card')
    page.wait_for_timeout(600)
    print('5) reservado:', page.locator('.product-card .stock-line').first.inner_text())

    # El PIN no se guardó en el navegador: se pide de nuevo para autorizar la cancelación.
    page.locator('#campoPinCancelar').fill('1234')
    page.get_by_role('button', name='Cancelar cobro').click()
    page.wait_for_selector('.pago-cancelado')
    print('6) cancelado:', page.locator('.pago-estado p').inner_text())
    page.get_by_role('button', name='Cerrar', exact=True).click()
    page.wait_for_timeout(800)
    print('7) stock liberado:', page.locator('.product-card .stock-line').first.inner_text())
    print('8) carrito tras cancelar:', page.evaluate("localStorage.getItem('g6_techstore_carrito')"))
    browser.close()

print('errores:', errores)
if errores:
    raise SystemExit(1)
