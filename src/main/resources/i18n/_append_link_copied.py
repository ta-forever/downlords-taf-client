"""Adds clipboard.linkCopied, shown after clicking a URL in a game card or the game detail pane."""
import os

KEY = 'clipboard.linkCopied'
TRANSLATIONS = {
    '': 'Link copied',
    'ca': 'Enllaç copiat',
    'cs': 'Odkaz zkopírován',
    'de': 'Link kopiert',
    'es': 'Enlace copiado',
    'fr': 'Lien copié',
    'he': 'הקישור הועתק',
    'it': 'Link copiato',
    'ko': '링크가 복사되었습니다',
    'nl': 'Link gekopieerd',
    'pl': 'Link skopiowany',
    'pt': 'Ligação copiada',
    'ru': 'Ссылка скопирована',
    'tr': 'Bağlantı kopyalandı',
    'uk': 'Посилання скопійовано',
    'zh': '链接已复制',
}

here = os.path.dirname(os.path.abspath(__file__))
for locale, value in TRANSLATIONS.items():
    target = os.path.join(here, 'messages%s.properties' % ('_' + locale if locale else ''))
    with open(target, 'rb') as f:
        existing = f.read()
    if KEY.encode('utf-8') in existing:
        print('skip (already present):', locale)
        continue
    eol = b'\r\n' if b'\r\n' in existing else b'\n'
    with open(target, 'ab') as f:
        if not existing.endswith(b'\n'):
            f.write(eol)
        f.write(b'# Tooltip: a URL that was clicked is now in the clipboard' + eol)
        f.write(('%s = %s' % (KEY, value)).encode('utf-8') + eol)
