"""Verificación extra del storefront G6 (Playwright) + comprobaciones de API.

Comprueba que el alta de clientes es solo admin (y acepta correo), que la
cancelación del cliente exige credenciales propias, el login en dos pasos
(PIN + OTP), la entrega/fallback del OTP y el flujo de compra en la web.
"""

import json
import urllib.error
import urllib.request
from pathlib import Path
from playwright.sync_api import sync_playwright

KIT = Path(__file__).resolve().parents[2]
PROPS = KIT / 'apps' / 'backend' / 'tienda-g6.properties'
URL = 'http://localhost:8085/'
API = 'http://localhost:8085'
errores = []

PIN_ADMIN = ''
for _linea in PROPS.read_text(encoding='utf-8').splitlines():
    if _linea.strip().startswith('admin.pin='):
        PIN_ADMIN = _linea.split('=', 1)[1].strip()
SMTP_HABILITADO = any(
    linea.strip() == 'smtp.habilitado=true'
    for linea in PROPS.read_text(encoding='utf-8').splitlines())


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

estado, _ = api('GET', '/api/clientes/mis-pedidos', None, ip(8))
comprobar('2a) historial sin sesión', estado, 401)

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

# Fase 2B: el desafío declara la entrega real y cae al log sin SMTP.
comprobar('12) entregadoPor presente', desafio.get('entregadoPor') in ('email', 'log'), True)
if SMTP_HABILITADO:
    comprobar('13) entrega con SMTP configurado', desafio.get('entregadoPor') in ('email', 'log'), True)
else:
    comprobar('13) fallback a log sin SMTP', desafio.get('entregadoPor'), 'log')

# El CRM registra clientes con correo y lo devuelve en la consulta admin.
admin = ''
if PIN_ADMIN and not PIN_ADMIN.startswith('pbkdf2$'):
    estado, _, cabeceras = api('POST', '/api/admin/login', {'pin': PIN_ADMIN}, con_cabeceras=True)
    admin = cabeceras.get('set-cookie', '').split(';')[0]
    comprobar('14) login admin para alta', estado, 200)
    estado, cliente = api('POST', '/api/clientes',
                          {'nombre': 'Prueba Correo', 'telefono': '60000002',
                           'pin': '4321', 'email': 'prueba.correo@test.pa'},
                          {'Cookie': admin})
    if estado == 409:
        estado, cliente = api('GET', '/api/clientes/60000002', None, {'Cookie': admin})
    comprobar('15) alta cliente con email', estado in (200, 201), True)
    comprobar('16) email en la respuesta', cliente.get('email'), 'prueba.correo@test.pa')
    estado, lista = api('GET', '/api/clientes', None, {'Cookie': admin})
    visibles = [c for c in lista if c.get('telefono') == '60000002' and c.get('email')]
    comprobar('17) email visible en listado admin', len(visibles), 1)
else:
    print('14-17) alta con correo omitida: admin.pin no es texto plano')

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page(viewport={'width': 1440, 'height': 900})
    page.on('console', lambda m: errores.append(f'console.{m.type}: {m.text}') if m.type == 'error' else None)
    page.on('pageerror', lambda e: errores.append(f'pageerror: {e}'))
    page.goto(URL, wait_until='networkidle')
    page.evaluate('localStorage.clear()')
    page.reload(wait_until='networkidle')

    # Alta pública eliminada: la cabecera solo ofrece inicio de sesión.
    print('18) cabecera:', page.locator('#estadoCliente').inner_text(),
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
    print('19) login en dos pasos:', page.locator('#estadoCliente').inner_text(),
          '| storage:', page.evaluate("localStorage.getItem('g6Cliente')"))

    page.locator('.product-card .add-button').first.click()
    page.locator('#btnPagarMonto').click()
    page.wait_for_selector('.pago-card')
    page.wait_for_timeout(600)
    print('20) reservado:', page.locator('.product-card .stock-line').first.inner_text())

    # El PIN no se guardó en el navegador: se pide de nuevo para autorizar la cancelación.
    page.locator('#campoPinCancelar').fill('1234')
    page.get_by_role('button', name='Cancelar cobro').click()
    page.wait_for_selector('.pago-cancelado')
    print('21) cancelado:', page.locator('.pago-estado p').inner_text())
    page.get_by_role('button', name='Cerrar', exact=True).click()
    page.wait_for_timeout(800)
    print('22) stock liberado:', page.locator('.product-card .stock-line').first.inner_text())
    print('23) carrito tras cancelar:', page.evaluate("localStorage.getItem('g6_techstore_carrito')"))
    browser.close()

# Fase 2C-1: el historial usa SIEMPRE el teléfono de la cookie, nunca la URL.
estado, historial = api('GET', '/api/clientes/mis-pedidos', None,
                        {**ip(15), 'Cookie': cookie})
comprobar('24) historial autenticado', estado, 200)
pedidos = historial.get('pedidos', []) if isinstance(historial, dict) else []
comprobar('25) historial no vacío', len(pedidos) > 0, True)
comprobar('26) solo pedidos propios', all(p.get('telefono') == '60000001' for p in pedidos), True)
if pedidos:
    pedido = pedidos[0]
    comprobar('27) líneas en el historial', isinstance(pedido.get('items'), list), True)
    comprobar('28) total en el historial', pedido.get('total') is not None, True)
    comprobar('29) cobro PagaYa en el historial', 'cobroPagaYa' in pedido, True)
    comprobar('30) metadata de factura', bool(pedido.get('factura', {}).get('numero')), True)

estado, historial_query = api('GET', '/api/clientes/mis-pedidos?telefono=60000002', None,
                              {**ip(16), 'Cookie': cookie})
comprobar('31) historial con query ajena', estado, 200)
comprobar('32) la query no amplía el historial',
          [p.get('id') for p in historial_query.get('pedidos', [])]
          == [p.get('id') for p in pedidos], True)

if admin:
    estado, datos = api('GET', '/api/admin/datos', None, {**ip(17), 'Cookie': admin})
    comprobar('33) CRM con vista de facturación', estado, 200)
    if datos.get('pedidos'):
        primero = datos['pedidos'][0]
        comprobar('34) CRM expone factura', bool(primero.get('factura', {}).get('numero')), True)
        comprobar('35) CRM expone líneas', isinstance(primero.get('items'), list), True)
else:
    print('33-35) CRM facturación omitida: admin.pin no es texto plano')

print('errores:', errores)
if errores:
    raise SystemExit(1)
