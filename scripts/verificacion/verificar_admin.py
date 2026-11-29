"""Verificación del CRM en /admin/ (clientes, pedidos y facturas).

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
errores_checks = []


def comprobar(nombre, obtenido, esperado):
    estado = 'OK' if obtenido == esperado else 'FALLO'
    print(f'{nombre}: {obtenido} (esperado {esperado}) [{estado}]')
    if obtenido != esperado:
        errores_checks.append(nombre)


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
    comprobar('alta con "Registrar nuevo cliente"',
              pagina.locator('.admin-alta-titulo strong').inner_text(), 'Registrar nuevo cliente')

    # Fase 2C-2: el CRM lista e imprime todas las facturas del sistema.
    pagina.locator('.admin-tab', has_text='Facturas').click()
    pagina.wait_for_timeout(300)
    filas = pagina.locator('.admin-table tbody tr').count()
    comprobar('facturas: pestaña con filas', filas > 0, True)
    comprobar('facturas: acción por pedido',
              pagina.get_by_role('button', name='Ver factura del pedido').count(), filas)
    numeros = pagina.locator('.admin-table tbody tr td:first-child').all_inner_texts()
    comprobar('facturas: numeración FAC-2026',
              bool(numeros) and all(n.startswith('FAC-2026-') for n in numeros), True)
    pagina.get_by_role('button', name='Ver factura del pedido').first.click()
    pagina.wait_for_selector('#numeroFactura')
    comprobar('facturas: modal abierto', pagina.locator('.factura-dialog').evaluate('(d) => d.open'), True)
    comprobar('facturas: número coincide con la tabla',
              pagina.locator('#numeroFactura').inner_text(), numeros[0])
    comprobar('facturas: ITBMS en el comprobante',
              'ITBMS' in pagina.locator('.factura-totales').inner_text(), True)
    comprobar('facturas: botón imprimir', pagina.locator('#btnImprimirFactura').is_visible(), True)
    pagina.get_by_role('button', name='Cerrar factura').click()
    pagina.wait_for_timeout(300)
    comprobar('facturas: modal cerrado', pagina.locator('.factura-dialog').count(), 0)

    pagina.locator('.admin-tab', has_text='Inventario').click()
    pagina.locator('.admin-search input').fill('')
    print('productos en tabla:', pagina.locator('.admin-table tbody tr').count())

    pagina.locator('.admin-tab', has_text='Pedidos').click()
    pagina.locator('.admin-search input').fill('')
    if pagina.locator('.admin-detalle-btn').count():
        pagina.locator('.admin-detalle-btn').first.click()
        print('detalle de pedido visible:', pagina.locator('.admin-detalle-grid').is_visible())
        comprobar('pedidos: factura en el detalle',
                  pagina.locator('.admin-detalle-actions .admin-factura-btn').is_visible(), True)
        pagina.locator('.admin-detalle-actions .admin-factura-btn').click()
        pagina.wait_for_selector('#numeroFactura')
        comprobar('pedidos: factura desde el detalle',
                  pagina.locator('#numeroFactura').inner_text().startswith('FAC-2026-'), True)
        pagina.get_by_role('button', name='Cerrar factura').click()
        pagina.wait_for_timeout(300)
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
    print('errores de comprobación:', errores_checks)
    contexto.close()
    browser.close()

if errores_checks:
    raise SystemExit(1)
