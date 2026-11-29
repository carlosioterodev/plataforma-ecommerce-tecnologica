"""Verificación extra del storefront G6 (Playwright) + comprobaciones de API.

Comprueba que el alta de clientes es solo admin, que la cancelación del
cliente exige credenciales propias, el login en dos pasos (PIN + OTP) y el
flujo de compra en la web.
"""

import json
import urllib.error
import urllib.request
from playwright.sync_api import sync_playwright

URL = 'http://localhost:8085/'
API = 'http://localhost:8085'
errores = []


def api(metodo, ruta, cuerpo=None, cabeceras=None, con_cabeceras=False):
    datos = json.dumps(cuerpo).encode('utf-8') if cuerpo is not None else None
    cab = {'Content-Type': 'application/json', **(cabeceras or {})}
    peticion = urllib.request.Request(API + ruta, data=datos, headers=cab, method=metodo)
    try:
        with urllib.request.urlopen(peticion, timeout=10) as respuesta:
            estado, cuerpo_respuesta = respuesta.status, json.loads(respuesta.read().decode('utf-8') or '{}')
            cabeceras_respuesta = {k.lower(): v for k, v in respuesta.headers.items()}
    except urllib.error.HTTPError as error:
        estado, cuerpo_respuesta = error.code, json.loads(error.read().decode('utf-8') or '{}')
        cabeceras_respuesta = {k.lower(): v for k, v in error.headers.items()}
    return (estado, cuerpo_respuesta, cabeceras_respuesta) if con_cabeceras else (estado, cuerpo_respuesta)


def comprobar(nombre, obtenido, esperado):
    estado = 'OK' if obtenido == esperado else 'FALLO'
    print(f'{nombre}: {obtenido} (esperado {esperado}) [{estado}]')
    if obtenido != esperado:
        errores.append(nombre)


def ip(n):
    """IP distinta para no consumir el cupo de 5/min compartido con el navegador."""
    return {'X-Forwarded-For': f'203.0.113.{n}'}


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

# Login en dos pasos: el PIN se valida igual que en /login y se emite un OTP.
estado, _ = api('POST', '/api/clientes/otp/enviar',
                {'telefono': '60000001', 'pin': '9999'}, ip(9))
comprobar('3) OTP con PIN incorrecto', estado, 401)

estado, desafio = api('POST', '/api/clientes/otp/enviar',
                      {'telefono': '60000001', 'pin': '1234'}, ip(10))
comprobar('4) OTP enviar', estado, 200)
codigo = desafio.get('codigo')
comprobar('5) código dev de 6 dígitos', isinstance(codigo, str) and len(codigo) == 6 and codigo.isdigit(), True)

estado, _ = api('POST', '/api/clientes/otp/verificar',
                {'telefono': '60000001', 'codigo': '000000' if codigo != '000000' else '111111'}, ip(11))
comprobar('6) OTP incorrecto', estado, 401)

estado, datos, cabeceras = api('POST', '/api/clientes/otp/verificar',
                               {'telefono': '60000001', 'codigo': codigo}, ip(12), con_cabeceras=True)
comprobar('7) OTP correcto', estado, 200)
comprobar('8) respuesta autenticada', datos.get('autenticado'), True)
cookie = cabeceras.get('set-cookie', '').split(';')[0]
comprobar('9) cookie g6_cliente_sesion', cookie.startswith('g6_cliente_sesion='), True)

estado, _ = api('POST', '/api/pedidos/999999/cancelar', {},
                {**ip(13), 'Cookie': cookie})
comprobar('10) cancelar con sesión (pedido inexistente)', estado, 404)

estado, _ = api('POST', '/api/clientes/otp/verificar',
                {'telefono': '60000001', 'codigo': codigo}, ip(14))
comprobar('11) OTP reutilizado', estado, 401)

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page(viewport={'width': 1440, 'height': 900})
    page.on('console', lambda m: errores.append(f'console.{m.type}: {m.text}') if m.type == 'error' else None)
    page.on('pageerror', lambda e: errores.append(f'pageerror: {e}'))
    page.goto(URL, wait_until='networkidle')
    page.evaluate('localStorage.clear()')
    page.reload(wait_until='networkidle')

    # Alta pública eliminada: la cabecera solo ofrece inicio de sesión.
    print('12) cabecera:', page.locator('#estadoCliente').inner_text(),
          '| pestaña crear cuenta:', page.get_by_role('tab', name='Crear cuenta').count())
    page.locator('#btnRegistrar').click()
    page.locator('#campoTelefonoCuenta').fill('60000001')
    page.locator('#campoPin').fill('1234')
    page.locator('#btnEnviarCuenta').click()

    # Paso 2 del login: el modal pide el código y el modo dev lo muestra.
    page.wait_for_selector('#campoOtp')
    page.locator('#campoOtp').fill(page.locator('#codigoDev').inner_text())
    page.locator('#btnEnviarCuenta').click()
    page.wait_for_selector('#estadoCliente:has-text("Ana Perez")')
    print('13) login en dos pasos:', page.locator('#estadoCliente').inner_text(),
          '| storage:', page.evaluate("localStorage.getItem('g6Cliente')"))

    page.locator('.product-card .add-button').first.click()
    page.locator('#btnPagarMonto').click()
    page.wait_for_selector('.pago-card')
    page.wait_for_timeout(600)
    print('14) reservado:', page.locator('.product-card .stock-line').first.inner_text())

    # El PIN no se guardó en el navegador: se pide de nuevo para autorizar la cancelación.
    page.locator('#campoPinCancelar').fill('1234')
    page.get_by_role('button', name='Cancelar cobro').click()
    page.wait_for_selector('.pago-cancelado')
    print('15) cancelado:', page.locator('.pago-estado p').inner_text())
    page.get_by_role('button', name='Cerrar', exact=True).click()
    page.wait_for_timeout(800)
    print('16) stock liberado:', page.locator('.product-card .stock-line').first.inner_text())
    print('17) carrito tras cancelar:', page.evaluate("localStorage.getItem('g6_techstore_carrito')"))
    browser.close()

print('errores:', errores)
if errores:
    raise SystemExit(1)
