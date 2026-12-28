#!/usr/bin/env python3
# Appends the mod announcement keys (announcement card in the games list) to all locale files.
# Apostrophes are doubled in the values with a {0} placeholder (MessageFormat).
import os

KEYS = ['modAnnouncement.' + k for k in (
    'update', 'status', 'confirm.title', 'confirm.text', 'done.title', 'done.text', 'failed', 'gameRunning')]

TRANSLATIONS = {
    'ca': ['Actualització automàtica', 'NOTÍCIES', 'Actualitzar {0}?',
           'TAF actualitzarà ara la teva còpia de {0} a l\'\'última versió, encara que les actualitzacions automàtiques estiguin desactivades per a aquest mod. La teva configuració d\'\'actualització automàtica no canvia.',
           'Mod actualitzat', '{0} està actualitzat.', 'No s\'\'ha pogut actualitzar {0}.',
           'No es poden actualitzar mods mentre ets en una partida o a la seva sala d\'espera.'],
    'cs': ['Automaticky aktualizovat', 'NOVINKA', 'Aktualizovat {0}?',
           'TAF nyní aktualizuje vaši kopii {0} na nejnovější verzi, i když jsou pro tento mod automatické aktualizace vypnuté. Vaše nastavení automatických aktualizací se nezmění.',
           'Mod aktualizován', '{0} je nyní aktuální.', '{0} se nepodařilo aktualizovat.',
           'Mody nelze aktualizovat, když jste ve hře nebo v její čekárně.'],
    'de': ['Auto-Update', 'NEUIGKEIT', '{0} aktualisieren?',
           'TAF aktualisiert deine Kopie von {0} jetzt auf die neueste Version, auch wenn automatische Updates für diese Mod ausgeschaltet sind. Deine Auto-Update-Einstellung bleibt unverändert.',
           'Mod aktualisiert', '{0} ist jetzt auf dem neuesten Stand.', '{0} konnte nicht aktualisiert werden.',
           'Mods können nicht aktualisiert werden, während du in einem Spiel oder dessen Warteraum bist.'],
    'es': ['Actualización automática', 'NOTICIAS', '¿Actualizar {0}?',
           'TAF actualizará ahora tu copia de {0} a la última versión, aunque las actualizaciones automáticas estén desactivadas para este mod. Tu configuración de actualización automática no cambia.',
           'Mod actualizado', '{0} está actualizado.', 'No se pudo actualizar {0}.',
           'No se pueden actualizar mods mientras estás en una partida o en su sala de espera.'],
    'fr': ['Mise à jour auto', 'ACTUALITÉ', 'Mettre à jour {0} ?',
           'TAF va maintenant mettre à jour votre copie de {0} vers la dernière version, même si les mises à jour automatiques sont désactivées pour ce mod. Votre réglage de mise à jour automatique reste inchangé.',
           'Mod mis à jour', '{0} est maintenant à jour.', '{0} n\'\'a pas pu être mis à jour.',
           'Impossible de mettre à jour un mod pendant que vous êtes dans une partie ou dans son salon d\'attente.'],
    'he': ['עדכון אוטומטי', 'חדשות', 'לעדכן את {0}?',
           'TAF יעדכן כעת את העותק שלך של {0} לגרסה האחרונה, גם אם העדכונים האוטומטיים כבויים עבור מוד זה. הגדרת העדכון האוטומטי שלך לא תשתנה.',
           'המוד עודכן', '{0} מעודכן כעת.', 'לא ניתן היה לעדכן את {0}.',
           'לא ניתן לעדכן מודים בזמן שאתם במשחק או בחדר ההמתנה שלו.'],
    'it': ['Aggiornamento automatico', 'NOVITÀ', 'Aggiornare {0}?',
           'TAF aggiornerà ora la tua copia di {0} all\'\'ultima versione, anche se gli aggiornamenti automatici sono disattivati per questa mod. L\'\'impostazione di aggiornamento automatico resta invariata.',
           'Mod aggiornata', '{0} è ora aggiornata.', 'Impossibile aggiornare {0}.',
           'Non è possibile aggiornare le mod mentre sei in una partita o nella sua sala d\'attesa.'],
    'ko': ['자동 업데이트', '소식', '{0}을(를) 업데이트할까요?',
           '이 모드의 자동 업데이트가 꺼져 있더라도 TAF가 지금 {0}을(를) 최신 버전으로 업데이트합니다. 자동 업데이트 설정은 바뀌지 않습니다.',
           '모드 업데이트 완료', '{0}이(가) 최신 상태입니다.', '{0}을(를) 업데이트할 수 없습니다.',
           '게임 중이거나 게임 대기실에 있는 동안에는 모드를 업데이트할 수 없습니다.'],
    'nl': ['Automatisch bijwerken', 'NIEUWS', '{0} bijwerken?',
           'TAF werkt je kopie van {0} nu bij naar de nieuwste versie, ook als automatische updates voor deze mod uitstaan. Je instelling voor automatische updates blijft ongewijzigd.',
           'Mod bijgewerkt', '{0} is nu bijgewerkt.', '{0} kon niet worden bijgewerkt.',
           'Mods kunnen niet worden bijgewerkt terwijl je in een spel of de wachtkamer ervan zit.'],
    'pl': ['Automatyczna aktualizacja', 'NOWOŚĆ', 'Zaktualizować {0}?',
           'TAF zaktualizuje teraz twoją kopię {0} do najnowszej wersji, nawet jeśli automatyczne aktualizacje są wyłączone dla tego moda. Twoje ustawienie automatycznych aktualizacji nie zmieni się.',
           'Mod zaktualizowany', '{0} jest teraz aktualny.', 'Nie udało się zaktualizować {0}.',
           'Nie można aktualizować modów, gdy jesteś w grze lub w jej poczekalni.'],
    'pt': ['Atualização automática', 'NOVIDADES', 'Atualizar {0}?',
           'O TAF vai agora atualizar a sua cópia de {0} para a versão mais recente, mesmo que as atualizações automáticas estejam desativadas para este mod. A sua configuração de atualização automática não muda.',
           'Mod atualizado', '{0} está atualizado.', 'Não foi possível atualizar {0}.',
           'Não é possível atualizar mods enquanto está num jogo ou na respetiva sala de espera.'],
    'ru': ['Автообновление', 'НОВОСТИ', 'Обновить {0}?',
           'TAF сейчас обновит вашу копию {0} до последней версии, даже если автоматические обновления для этого мода отключены. Ваша настройка автообновления не изменится.',
           'Мод обновлён', '{0}: установлена последняя версия.', 'Не удалось обновить {0}.',
           'Нельзя обновлять моды, пока вы находитесь в игре или в её комнате ожидания.'],
    'tr': ['Otomatik güncelle', 'HABER', '{0} güncellensin mi?',
           'Bu mod için otomatik güncellemeler kapalı olsa bile TAF şimdi {0} kopyanızı en son sürüme güncelleyecek. Otomatik güncelleme ayarınız değişmez.',
           'Mod güncellendi', '{0} artık güncel.', '{0} güncellenemedi.',
           'Bir oyunda veya oyunun bekleme odasındayken modlar güncellenemez.'],
    'uk': ['Автооновлення', 'НОВИНИ', 'Оновити {0}?',
           'TAF зараз оновить вашу копію {0} до останньої версії, навіть якщо автоматичні оновлення для цього мода вимкнено. Ваше налаштування автооновлення не зміниться.',
           'Мод оновлено', '{0}: встановлено останню версію.', 'Не вдалося оновити {0}.',
           'Не можна оновлювати моди, поки ви перебуваєте у грі або в її кімнаті очікування.'],
    'zh': ['自动更新', '新闻', '更新 {0}？',
           'TAF 现在会将您的 {0} 更新到最新版本，即使此模组的自动更新已关闭。您的自动更新设置不会改变。',
           '模组已更新', '{0} 现在是最新版本。', '无法更新 {0}。',
           '在游戏中或游戏等待室内时无法更新模组。'],
}

here = os.path.dirname(os.path.abspath(__file__))
for locale, values in TRANSLATIONS.items():
    assert len(values) == len(KEYS), locale
    target = os.path.join(here, 'messages_%s.properties' % locale)
    with open(target, 'rb') as f:
        existing = f.read()
    if KEYS[0].encode('utf-8') in existing:
        print('skip (already present):', locale)
        continue
    eol = b'\r\n' if b'\r\n' in existing else b'\n'
    with open(target, 'ab') as f:
        if not existing.endswith(b'\n'):
            f.write(eol)
        f.write(b'# Mod announcements in the games list' + eol)
        for key, value in zip(KEYS, values):
            f.write(('%s = %s' % (key, value)).encode('utf-8') + eol)
    print('appended:', locale)
