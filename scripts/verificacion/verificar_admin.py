"""Verificación del CRM en /admin/ (consulta + alta de clientes).

Uso (con el stack arrancado):
    python scripts/verificacion/verificar_admin.py

El PIN se lee del properties real (ignorado por Git) y nunca se imprime.
"""
from pathlib import Path

from playwright.sync_api import sync_playwright

KIT = Path(__file__).resolve().parents[2]
PROPS = KIT / 'apps' / 'backend' / 'tienda-g6.properties'
URL = 'http://localhost:8085/admin/'
CAPTURAS = Path.home() / '.cache' / 'g6-run'

PIN = ''
for linea in PROPS.read_text(encoding='utf-8').splitlines():
    if linea.strip().startswith('admin.pin='):
        PIN = linea.split('=', 1)[1].strip()
if not PIN:
    raise SystemExit('Falta admin.pin en apps/backend/tienda-g6.properties')

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    contexto = browser.new_context(viewport={'width': 1440, 'height': 900})
    pagina = contexto.new_page()
    errores = []
    # El 401 del login con PIN incorrecto es esperado; no cuenta como error.
    pagina.on('console', lambda m: errores.append(f'console.{m.type}: {m.text}')
              if m.type == 'error' and '401' not in m.text else None)
    pagina.on('pageerror', lambda e: errores.append(f'pageerror: {e}'))
    pagina.on('requestfailed', lambda r: errores.append(f'requestfailed: {r.url} {r.failure}'))

    pagina.goto(URL, wait_until='networkidle')
    print('titulo:', pagina.title())
    print('login visible:', pagina.locator('#pinAdmin').is_visible())
    print('sin datos antes del login:', pagina.locator('.admin-table').count() == 0)
    pagina.screenshot(path=str(CAPTURAS / 'g6-admin-login.png'), full_page=True)

    pagina.locator('#pinAdmin').fill('pin-incorrecto')
    pagina.locator('#btnLoginAdmin').click()
    pagina.locator('.admin-error').first.wait_for(state='visible')
    print('PIN incorrecto rechazado:', pagina.locator('.admin-error').first.inner_text())

    pagina.locator('#pinAdmin').fill(PIN)
    pagina.locator('#btnLoginAdmin').click()
    pagina.locator('.admin-kpi').first.wait_for(state='visible')
    print('KPIs:', pagina.locator('.admin-kpi').count())
    print('pedidos en tabla:', pagina.locator('.admin-table tbody tr').count())

    pagina.locator('.admin-tab', has_text='Clientes').click()
    print('clientes en tabla:', pagina.locator('.admin-table tbody tr').count())
    print('formulario de alta visible:', pagina.locator('#btnCrearCliente').is_visible())
    print('campo correo en alta visible:', pagina.locator('#adminNuevoEmail').is_visible())
    print('columna correo visible:', pagina.locator('.admin-table th', has_text='Correo').count() == 1)
    pagina.locator('.admin-search input').fill('60000001')
    print('clientes tras buscar 60000001:', pagina.locator('.admin-table tbody tr').count())
    print('correo del cliente de prueba visible:',
          pagina.get_by_text('ana.perez@test.pa', exact=True).count() > 0)

    pagina.locator('.admin-tab', has_text='Inventario').click()
    pagina.locator('.admin-search input').fill('')
    print('productos en tabla:', pagina.locator('.admin-table tbody tr').count())

    pagina.locator('.admin-tab', has_text='Pedidos').click()
    pagina.locator('.admin-search input').fill('')
    if pagina.locator('.admin-detalle-btn').count():
        pagina.locator('.admin-detalle-btn').first.click()
        print('detalle de pedido visible:', pagina.locator('.admin-detalle-grid').is_visible())
    respuesta = pagina.request.get('http://localhost:8085/api/admin/datos')
    if respuesta.ok:
        pedidos_api = respuesta.json().get('pedidos', [])
        print('pedidos con vista de facturación en API:',
              len(pedidos_api) > 0
              and all('factura' in p and isinstance(p.get('items'), list) for p in pedidos_api))
    pagina.screenshot(path=str(CAPTURAS / 'g6-admin-panel.png'), full_page=True)

    pagina.set_viewport_size({'width': 390, 'height': 844})
    pagina.wait_for_timeout(250)
    desborde = pagina.evaluate('document.documentElement.scrollWidth > window.innerWidth + 1')
    print('desborde horizontal móvil:', desborde)
    pagina.screenshot(path=str(CAPTURAS / 'g6-admin-movil.png'), full_page=True)

    pagina.locator('.admin-logout').click()
    pagina.locator('#pinAdmin').wait_for(state='visible')
    print('logout vuelve al login:', pagina.locator('#pinAdmin').is_visible())
    print('errores:', errores)
    contexto.close()
    browser.close()
