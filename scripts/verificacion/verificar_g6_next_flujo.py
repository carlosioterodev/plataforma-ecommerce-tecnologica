from playwright.sync_api import sync_playwright

TIENDA = 'http://localhost:8085/'
BILLETERA = 'http://localhost:8090/billetera'

con_errores = []
with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    ctx = browser.new_context(viewport={'width': 1440, 'height': 900})
    page = ctx.new_page()
    page.on('console', lambda m: con_errores.append(f'{page.url} console.{m.type}: {m.text}') if m.type == 'error' else None)
    page.on('pageerror', lambda e: con_errores.append(f'{page.url} pageerror: {e}'))
    page.on('requestfailed', lambda r: con_errores.append(f'{page.url} requestfailed: {r.url} {r.failure}'))

    page.goto(TIENDA, wait_until='networkidle')
    page.evaluate('localStorage.clear()')
    page.reload(wait_until='networkidle')
    print('1) productos:', page.locator('.product-card').count(), '| cuenta:', page.locator('#estadoCliente').inner_text())

    page.locator('.product-card .add-button').first.click()
    page.locator('#btnPagarMonto').click()
    print('2) sin cuenta -> modal:', page.locator('#cuenta-title').is_visible(), '|', page.locator('.form-error').inner_text())

    page.get_by_role('tab', name='Iniciar sesión').click()
    page.locator('#campoTelefonoCuenta').fill('60000001')
    page.locator('#campoPin').fill('1234')
    page.locator('#btnEnviarCuenta').click()
    page.wait_for_selector('#campoOtp', timeout=10000)
    page.locator('#campoOtp').fill(page.locator('#codigoDev').inner_text())
    page.locator('#btnEnviarCuenta').click()
    page.wait_for_selector('#estadoCliente:has-text("Ana Perez")', timeout=10000)
    print('3) cuenta activa:', page.locator('#estadoCliente').inner_text())

    page.locator('.product-card .add-button').first.click()
    page.locator('#btnPagarMonto').click()
    page.wait_for_selector('.pago-card', timeout=10000)
    print('4) cobro:', page.locator('.pago-card h2').inner_text(), '|', page.locator('.pago-monto').inner_text())

    wallet = ctx.new_page()
    wallet.on('dialog', lambda d: d.accept())
    wallet.on('console', lambda m: con_errores.append(f'billetera console.{m.type}: {m.text}') if m.type == 'error' else None)
    wallet.goto(BILLETERA, wait_until='networkidle')
    wallet.locator('#telefono').fill('60000001')
    wallet.locator('#pin').fill('1234')
    wallet.get_by_role('button', name='Entrar').click()
    wallet.wait_for_timeout(1200)
    print('5) cobros en billetera:', [b.get_attribute('id') for b in wallet.locator('button').all()])
    print('   texto:', wallet.locator('body').inner_text()[:700])

    aprobables = wallet.locator('button[data-aprobar]')
    if aprobables.count():
        aprobables.first.click()
        wallet.wait_for_timeout(800)
        print('6) aprobado desde billetera')
    else:
        print('6) NO apareció botón de aprobación')

    page.wait_for_selector('.pago-pagado', timeout=45000)
    print('7) estado tienda:', page.locator('.pago-estado p').inner_text())
    print('   stock:', page.locator('.product-card .stock-line').first.inner_text())
    print('   localStorage cliente:', page.evaluate("localStorage.getItem('g6Cliente')"))
    print('   localStorage carrito:', page.evaluate("localStorage.getItem('g6_techstore_carrito')"))
    print('errores:', con_errores)
    browser.close()
