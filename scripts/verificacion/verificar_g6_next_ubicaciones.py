"""Verificación de la sección «Sucursales» y del asistente virtual (Playwright).

Comprueba el mapa SVG con cinco sedes, la casa matriz en David, el cambio de
sucursal desde el mapa y desde las pestañas, el chat de demostración con sus
respuestas guionizadas y el cierre con Escape. También revisa el layout móvil.

Requiere el backend en http://localhost:8085/ con el export estático actualizado.
"""

from playwright.sync_api import sync_playwright

URL = 'http://localhost:8085/'
fallos = 0


def comprobar(nombre, obtenido, esperado):
    global fallos
    ok = obtenido == esperado
    if not ok:
        fallos += 1
    print(f"{'PASS' if ok else 'FAIL'} {nombre}: {obtenido!r}"
          + ('' if ok else f' (esperado {esperado!r})'))


with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page(viewport={'width': 1440, 'height': 1000})
    errores = []
    page.on('pageerror', lambda e: errores.append(str(e)))
    page.goto(URL, wait_until='networkidle')
    page.locator('#ubicaciones').scroll_into_view_if_needed()
    page.wait_for_timeout(900)

    comprobar('1) enlace Sucursales en la navegación',
              page.locator('.main-nav a', has_text='Sucursales').count(), 1)
    comprobar('2) sección visible', page.locator('#ubicaciones').is_visible(), True)
    comprobar('3) cinco marcadores en el mapa', page.locator('.mapa-pin').count(), 5)
    comprobar('4) cinco pestañas de sucursal', page.locator('.sucursal-tab').count(), 5)
    comprobar('5) casa matriz por defecto',
              page.locator('#sucursal-detalle h3').inner_text(), 'David')

    page.locator('.sucursal-tab', has_text='Colón').click()
    page.wait_for_timeout(300)
    comprobar('6) detalle de Colón', page.locator('#sucursal-detalle h3').inner_text(), 'Colón')
    comprobar('7) dirección de Colón',
              'Plaza Colón 2000' in page.locator('#sucursal-detalle').inner_text(), True)

    page.locator('.mapa-pin').nth(1).click()
    page.wait_for_timeout(300)
    comprobar('8) marcador de Santiago', page.locator('#sucursal-detalle h3').inner_text(), 'Santiago')
    comprobar('9) marcador activo',
              page.locator('.mapa-pin').nth(1).get_attribute('aria-pressed'), 'true')

    page.locator('.asistente-trigger').click()
    page.wait_for_timeout(300)
    comprobar('10) panel del asistente visible', page.locator('.asistente-panel').is_visible(), True)
    comprobar('11) etiqueta DEMO', page.locator('.asistente-demo').inner_text(), 'DEMO')
    page.locator('.asistente-atajo', has_text='Sucursales').click()
    page.wait_for_timeout(1100)
    respuesta = page.locator('.asistente-mensaje.bot').last.inner_text()
    comprobar('12) respuesta con la casa matriz', 'David' in respuesta, True)
    comprobar('13) aviso de demostración',
              'no consulta pedidos ni datos reales' in page.locator('.asistente-pie').inner_text(), True)
    page.keyboard.press('Escape')
    page.wait_for_timeout(250)
    comprobar('14) Escape cierra el asistente', page.locator('.asistente-panel').count(), 0)
    comprobar('15) el foco vuelve al botón',
              page.evaluate("document.activeElement?.className"), 'asistente-trigger')

    mobil = browser.new_page(viewport={'width': 390, 'height': 844}, is_mobile=True, has_touch=True)
    mobil.goto(URL, wait_until='networkidle')
    mobil.locator('#ubicaciones').scroll_into_view_if_needed()
    mobil.wait_for_timeout(900)
    comprobar('16) sin scroll horizontal',
              mobil.evaluate('document.documentElement.scrollWidth > document.documentElement.clientWidth'), False)
    comprobar('17) mapa usable en móvil', mobil.locator('.mapa-pin').count(), 5)
    mobil.locator('.mapa-pin').nth(3).click()
    mobil.wait_for_timeout(300)
    comprobar('18) detalle móvil de Ciudad de Panamá',
              mobil.locator('#sucursal-detalle h3').inner_text(), 'Ciudad de Panamá')
    mobil.locator('.asistente-trigger').click()
    mobil.wait_for_timeout(300)
    comprobar('19) asistente visible en móvil', mobil.locator('.asistente-panel').is_visible(), True)

    comprobar('20) sin errores de página', errores, [])
    browser.close()

print(f"\n{'OK' if fallos == 0 else 'FALLOS'}: {fallos} comprobación(es) fallida(s)")
raise SystemExit(1 if fallos else 0)
