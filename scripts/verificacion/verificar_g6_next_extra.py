"""Verificación extra del storefront G6 (Playwright) + comprobaciones de API.

Comprueba que el alta administrativa sigue siendo solo admin (y acepta correo),
que el registro público valida los 4 campos y tiene cupo propio de 5/min, que la
salud informa la URL de PagaYa, que la cancelación del cliente exige credenciales
propias, el login en dos pasos (PIN + OTP), la entrega/fallback del OTP, el flujo
de compra en la web y la UX de la fase 2C-2: toggle del PIN, Mi Cuenta y factura
imprimible.
"""

import json
from decimal import Decimal, ROUND_HALF_UP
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


# El alta administrativa NO es pública: la cuenta de prueba la siembra el script de arranque.
estado, _ = api('POST', '/api/clientes',
                {'telefono': '60000009', 'nombre': 'No autorizado', 'pin': '1234'})
comprobar('0) POST /api/clientes sin sesión admin', estado, 401)

# Alta pública (Fase 2D): los 4 campos son obligatorios y el cupo es propio.
# Los cuerpos están incompletos a propósito: el limitador corre ANTES del controlador,
# así que ninguna de estas peticiones llega a escribir en la base.
incompleto = {'nombre': 'Sin correo', 'telefono': '60000031', 'pin': '1234'}
estado, error = api('POST', '/api/clientes/registro', incompleto, ip(30))
comprobar('0a) registro sin email', estado, 400)
comprobar('0b) error nombra el email', 'email' in json.dumps(error), True)
estado, _ = api('POST', '/api/clientes/registro',
                {'nombre': 'Sin pin', 'telefono': '60000032', 'email': 'sinpin@test.pa'}, ip(31))
comprobar('0c) registro sin pin', estado, 400)
for _ in range(4):  # 0a + 4 = 5 peticiones llenan el cupo de la MISMA IP
    api('POST', '/api/clientes/registro', incompleto, ip(30))
estado, _, cab = api('POST', '/api/clientes/registro', incompleto, ip(30), con_cabeceras=True)
comprobar('0d) registro tras 5 intentos', estado, 429)
comprobar('0e) 429 con Retry-After', bool(cab.get('retry-after')), True)
# Misma IP: el cupo de registro está agotado, pero el de login/OTP está intacto.
estado, _ = api('POST', '/api/clientes/otp/enviar',
                {'telefono': '60000001', 'pin': '1234'}, ip(30))
comprobar('0f) el registro no consume cupo de login', estado, 200)

# La cancelación del cliente exige demostrar la propiedad con teléfono + PIN.
estado, _ = api('POST', '/api/pedidos/999999/cancelar',
                {'telefono': '60000001', 'pin': '9999'})
comprobar('1) cancelar con PIN incorrecto', estado, 401)

estado, salud = api('GET', '/api/salud')
comprobar('2) salud del backend', estado, 200)
comprobar('2b) salud informa pagayaUrl', bool(salud.get('pagayaUrl')), True)
comprobar('2c) salud informa apiKeyConfigurada sin clave',
          isinstance(salud.get('apiKeyConfigurada'), bool) and 'apiKey' not in salud, True)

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
comprobar('13b) destino enmascarado en la API', desafio.get('destino'), 'a***@test.pa')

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

    # El modal ofrece inicio de sesión (por defecto) y alta pública.
    print('18) cabecera:', page.locator('#estadoCliente').inner_text(),
          '| pestaña crear cuenta:', page.get_by_role('tab', name='Crear cuenta').count())
    page.locator('#btnRegistrar').click()
    comprobar('18-tabs) pestañas del modal',
              [t.inner_text() for t in page.get_by_role('tab').all()],
              ['Iniciar sesión', 'Crear cuenta'])
    comprobar('18-tab-defecto) login activo por defecto',
              page.locator('#tabLogin').get_attribute('aria-selected'), 'true')
    page.locator('#tabRegistro').click()
    comprobar('18-tab-registro) campos del alta pública',
              all(page.locator(sel).is_visible() for sel in
                  ('#campoNombreCuenta', '#campoTelefonoCuenta', '#campoCorreo', '#campoPin')), True)
    page.locator('#tabLogin').click()

    # Fase 2C-2: el PIN se puede revelar sin salir del campo.
    comprobar('18a) toggle de PIN visible', page.locator('#btnVerPin').is_visible(), True)
    comprobar('18b) PIN oculto por defecto', page.locator('#campoPin').get_attribute('type'), 'password')
    page.locator('#btnVerPin').click()
    comprobar('18c) PIN visible tras el toggle', page.locator('#campoPin').get_attribute('type'), 'text')
    page.locator('#btnVerPin').click()
    comprobar('18d) PIN oculto tras el segundo toggle', page.locator('#campoPin').get_attribute('type'), 'password')

    page.locator('#campoTelefonoCuenta').fill('60000001')
    page.locator('#campoPin').fill('1234')
    page.locator('#btnEnviarCuenta').click()

    # Paso 2 del login: código y destino enmascarado.
    page.wait_for_selector('#campoOtp')
    destino = page.locator('#otpDestino').inner_text()
    print('18e) destino OTP:', destino)
    comprobar('18f) destino enmascarado', '***@' in destino, True)
    prefijo = ('Código de 6 dígitos enviado a' if desafio.get('entregadoPor') == 'email'
               else 'Correo registrado:')
    comprobar('18g) mensaje coherente con la entrega', destino.startswith(prefijo), True)
    page.locator('#campoOtp').fill(page.locator('#codigoDev').inner_text())
    page.locator('#btnEnviarCuenta').click()
    page.wait_for_selector('#estadoCliente:has-text("Ana Perez")')
    comprobar('19) saludo en la cabecera', page.locator('#estadoCliente').inner_text(), 'Hola, Ana Perez')
    print('19b) login en dos pasos:', page.locator('#estadoCliente').inner_text(),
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

    # Reserva sin pagar: queda PENDIENTE y se puede cancelar desde Mi Cuenta.
    page.locator('.product-card .add-button').first.click()
    page.locator('#btnPagarMonto').click()
    page.wait_for_selector('.pago-card')
    page.reload(wait_until='networkidle')

    # Mi Cuenta vive en /cuenta/ y se abre en una pestaña nueva, fuera de la tienda.
    with page.expect_popup() as popup_info:
        page.locator('#btnRegistrar').click()
    cuenta = popup_info.value
    cuenta.wait_for_load_state('networkidle')
    comprobar('23-route) Mi Cuenta en pestaña propia', cuenta.url.endswith('/cuenta/'), True)
    cuenta.wait_for_selector('.cuenta-title-row')
    cuenta.wait_for_selector('.cuenta-pedido')
    comprobar('23a) portal Mi Cuenta', cuenta.locator('.cuenta-title-row h1').inner_text(), 'Hola, Ana Perez')
    perfil = cuenta.locator('.cuenta-perfil').inner_text()
    comprobar('23b) perfil con nombre', 'Ana Perez' in perfil, True)
    comprobar('23c) perfil con teléfono', '60000001' in perfil, True)
    comprobar('23d) perfil con correo', 'ana.perez@test.pa' in perfil, True)
    badges = cuenta.locator('.cuenta-pedido .admin-badge').all_inner_texts()
    comprobar('23e) estados del historial',
              bool(badges) and all(b in ('PAGADO', 'PENDIENTE', 'ANULADO') for b in badges), True)
    comprobar('23f) cancelar solo en PENDIENTE',
              cuenta.get_by_role('button', name='Cancelar pedido').count(), badges.count('PENDIENTE'))
    comprobar('23g) factura en cada pedido',
              cuenta.get_by_role('button', name='Ver factura del pedido').count(), len(badges))

    cuenta.get_by_role('button', name='Ver factura del pedido').first.click()
    cuenta.wait_for_selector('#numeroFactura')
    comprobar('23h) factura imprimible abierta',
              cuenta.locator('.factura-dialog').evaluate('(d) => d.open'), True)
    comprobar('23i) número FAC-2026', cuenta.locator('#numeroFactura').inner_text().startswith('FAC-2026-'), True)
    totales = cuenta.locator('.factura-totales').inner_text()
    comprobar('23j) desglose ITBMS 7%', 'ITBMS' in totales and '7%' in totales, True)
    comprobar('23k) gran total visible',
              bool(cuenta.locator('[data-testid="factura-gran-total"]').inner_text()), True)
    comprobar('23l) botón Imprimir / Guardar PDF', cuenta.locator('#btnImprimirFactura').is_visible(), True)
    cuenta.get_by_role('button', name='Cerrar factura').click()
    cuenta.wait_for_timeout(300)
    comprobar('23m) el portal sigue visible tras imprimir',
              cuenta.locator('.cuenta-title-row').is_visible(), True)

    pendiente = cuenta.locator('.cuenta-pedido').filter(
        has=cuenta.get_by_role('button', name='Cancelar pedido')).first
    pendiente.get_by_role('button', name='Cancelar pedido').click()
    cuenta.wait_for_timeout(900)
    badges_tras = cuenta.locator('.cuenta-pedido .admin-badge').all_inner_texts()
    comprobar('23n) cancelación desde Mi Cuenta',
              badges_tras.count('ANULADO'), badges.count('ANULADO') + 1)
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

# Fase 2C-2: factura digital con autorización estricta y desglose de ITBMS.
if pedidos:
    pid = pedidos[0]['id']
    ruta_factura = f'/api/pedidos/{pid}/factura'
    estado, _ = api('GET', ruta_factura, None, ip(18))
    comprobar('36) factura sin sesión', estado, 401)

    estado, factura = api('GET', ruta_factura, None, {**ip(19), 'Cookie': cookie})
    comprobar('37) factura del cliente dueño', estado, 200)
    comprobar('38) número FAC-2026', factura.get('numero'), f'FAC-2026-{int(pid):04d}')
    comprobar('39) comercio G6 TechStore', factura.get('comercio', {}).get('nombre'), 'G6 TechStore')
    comprobar('40) comercio Panamá', factura.get('comercio', {}).get('pais'), 'Panamá')
    comprobar('41) cliente de la factura', factura.get('cliente', {}).get('telefono'), '60000001')
    comprobar('42) correo del cliente', factura.get('cliente', {}).get('email'), 'ana.perez@test.pa')
    comprobar('43) productos facturados', isinstance(factura.get('items'), list) and len(factura['items']) > 0, True)
    comprobar('44) método PagaYa', factura.get('paymentMethod'), 'PagaYa')
    comprobar('45) transactionId', factura.get('transactionId') is not None, True)
    comprobar('46) timestamp', bool(factura.get('timestamp')), True)

    cobrado = Decimal(str(factura['pago']['montoCobrado']))
    base = (cobrado / Decimal('1.07')).quantize(Decimal('0.01'), rounding=ROUND_HALF_UP)
    comprobar('47) subtotal con ITBMS incluido', Decimal(str(factura['subtotal'])), base)
    comprobar('48) ITBMS 7%', Decimal(str(factura['totalImpuestos'])), cobrado - base)
    comprobar('49) gran total = importe cobrado', Decimal(str(factura['granTotal'])), cobrado)
    comprobar('50) sin credenciales en la factura', 'pin_hash' not in json.dumps(factura), True)

    if admin:
        estado, _ = api('GET', ruta_factura, None, {**ip(20), 'Cookie': admin})
        comprobar('51) factura con cookie admin', estado, 200)
        estado, reto2 = api('POST', '/api/clientes/otp/enviar',
                            {'telefono': '60000002', 'pin': '4321'}, ip(21))
        comprobar('52) OTP cliente ajeno', estado, 200)
        estado, _, cab2 = api('POST', '/api/clientes/otp/verificar',
                              {'telefono': '60000002', 'codigo': reto2.get('codigo')}, ip(22), True)
        cookie2 = cab2.get('set-cookie', '').split(';')[0]
        comprobar('53) sesión cliente ajeno', estado, 200)
        estado, _ = api('GET', ruta_factura, None, {**ip(23), 'Cookie': cookie2})
        comprobar('54) factura de otro cliente', estado, 403)
else:
    print('36-54) factura omitida: no hay pedidos en el historial')

print('errores:', errores)
if errores:
    raise SystemExit(1)
