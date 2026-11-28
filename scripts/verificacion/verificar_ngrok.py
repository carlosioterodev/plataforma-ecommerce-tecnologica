"""Verifica la URL pública del túnel y el aviso 'Visit Site' de ngrok."""
from pathlib import Path
from playwright.sync_api import sync_playwright

url = Path.home().joinpath('.cache/g6-run/ngrok-url.txt').read_text(encoding='utf-8').strip() + '/'
with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page()
    page.goto(url, wait_until='domcontentloaded')
    page.wait_for_timeout(2500)
    print('URL:', url)
    print('titulo inicial:', page.title())
    print('texto inicial:', page.locator('body').inner_text()[:300])

    visitar = page.get_by_role('button', name='Visit Site')
    if visitar.count():
        visitar.click()
        page.wait_for_load_state('networkidle')
    else:
        page.wait_for_load_state('networkidle')

    page.wait_for_selector('.product-card', timeout=30000)
    print('titulo final:', page.title())
    print('productos:', page.locator('.product-card').count())
    print('cuenta visible:', page.locator('#btnRegistrar').is_visible())
    browser.close()
