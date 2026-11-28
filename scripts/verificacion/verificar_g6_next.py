from playwright.sync_api import sync_playwright

URL = 'http://localhost:8085/'
with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page(viewport={'width': 1440, 'height': 900})
    errores = []
    page.on('console', lambda m: errores.append(f'console.{m.type}: {m.text}') if m.type == 'error' else None)
    page.on('pageerror', lambda e: errores.append(f'pageerror: {e}'))
    page.on('requestfailed', lambda r: errores.append(f'requestfailed: {r.url} {r.failure}'))
    page.goto(URL, wait_until='networkidle')
    page.screenshot(path='/home/carlosoterodev/.cache/g6-run/g6-next-home.png', full_page=True)
    print('titulo:', page.title())
    print('productos:', page.locator('.product-card').count())
    print('btn cuenta visible:', page.locator('#btnRegistrar').is_visible(), page.locator('#estadoCliente').inner_text())
    print('primer producto:', page.locator('.product-card h3').first.inner_text())
    print('errores:', errores)
    browser.close()
