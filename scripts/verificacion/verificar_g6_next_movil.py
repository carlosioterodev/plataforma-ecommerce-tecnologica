from playwright.sync_api import sync_playwright

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page(viewport={'width': 390, 'height': 844}, is_mobile=True, has_touch=True)
    errores = []
    page.on('pageerror', lambda e: errores.append(str(e)))
    page.goto('http://localhost:8085/', wait_until='networkidle')
    print('productos:', page.locator('.product-card').count())
    print('btn cuenta visible:', page.locator('#btnRegistrar').is_visible())
    print('ancho documento:', page.evaluate('document.documentElement.scrollWidth'), '| viewport:', page.evaluate('innerWidth'))
    print('errores:', errores)
    browser.close()
