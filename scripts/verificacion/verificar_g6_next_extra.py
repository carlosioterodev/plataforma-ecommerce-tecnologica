import time
from playwright.sync_api import sync_playwright

URL = 'http://localhost:8085/'
Telefono = '6001' + str(int(time.time()) % 10000).zfill(4)
errores = []
with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page(viewport={'width': 1440, 'height': 900})
    page.on('console', lambda m: errores.append(f'console.{m.type}: {m.text}') if m.type == 'error' else None)
    page.on('pageerror', lambda e: errores.append(f'pageerror: {e}'))
    page.goto(URL, wait_until='networkidle')
    page.evaluate('localStorage.clear()')
    page.reload(wait_until='networkidle')

    # Registro de cuenta nueva
    page.locator('#btnRegistrar').click()
    page.get_by_role('tab', name='Crear cuenta').click()
    page.locator('#campoNombreCuenta').fill('Carlos Prueba')
    page.locator('#campoTelefonoCuenta').fill(Telefono)
    page.locator('#campoPin').fill('5678')
    page.locator('#btnEnviarCuenta').click()
    page.wait_for_selector('#estadoCliente:has-text("Carlos Prueba")')
    print('1) registro:', page.locator('#estadoCliente').inner_text(), '| storage:', page.evaluate("localStorage.getItem('g6Cliente')"))

    # Volver a cuenta de PagaYa para el cobro
    page.locator('#btnRegistrar').click()
    page.get_by_role('tab', name='Iniciar sesión').click()
    page.locator('#campoTelefonoCuenta').fill('60000001')
    page.locator('#campoPin').fill('1234')
    page.locator('#btnEnviarCuenta').click()
    page.wait_for_selector('#estadoCliente:has-text("Ana Perez")')

    page.locator('.product-card .add-button').first.click()
    page.locator('#btnPagarMonto').click()
    page.wait_for_selector('.pago-card')
    page.wait_for_timeout(600)
    print('2) reservado:', page.locator('.product-card .stock-line').first.inner_text())
    page.get_by_role('button', name='Cancelar cobro').click()
    page.wait_for_selector('.pago-cancelado')
    print('3) cancelado:', page.locator('.pago-estado p').inner_text())
    page.get_by_role('button', name='Cerrar', exact=True).click()
    page.wait_for_timeout(800)
    print('4) stock liberado:', page.locator('.product-card .stock-line').first.inner_text())
    print('5) carrito tras cancelar:', page.evaluate("localStorage.getItem('g6_techstore_carrito')"))
    print('errores:', errores)
    browser.close()
