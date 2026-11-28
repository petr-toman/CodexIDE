# Další iterace CodexIDE

## Aktuální iterace: 1.4.10 — přehlednější konverzace

Verze 1.5.0 a 1.5.1 byly vráceny a zůstávají stažené. Na ověřenou 1.4.3 navázala 1.4.4
pouze se sponkou; uživatel potvrdil funkční konverzaci i skutečné rozpoznání obrázku.
Dále oznámil úspěšné předání CSV/PDF stejnou lokální cestou.

Dohodnutá 1.4.5 spojuje pouze obecné označení lokálních příloh a decentní vzhled konverzace:
odlišení otázek/odpovědí, sbalitelné technické detaily, zvýrazněné chyby a jeden stavový ukazatel.
Formát příloh a životní cyklus oken zůstávají zachované. Před publikací ověřit novou i existující
konverzaci v uživatelově Eclipse.

Na uživatelsky vyzkoušenou 1.4.5 navazuje 1.4.6: obecný editor skutečného CLI `config.toml`,
odkaz na parametry a lokální kontrola syntaxe. Připojení a spouštění MCP dál zajišťuje Codex.
Slučování technických událostí do jedné karty zůstává na přání uživatele odložené.

Kandidáta 1.4.6 uživatel odmítl: nové konverzace zůstávaly ve skrytém doku, dokud neotevřel
starší konverzaci z historie. 1.4.7 zachovává editor TOML a opravuje zobrazení cílového kontejneru.
Přidává skutečný workbench test před/po restartu a upravuje pouze velkou ikonu v hlavní liště.
Uživatel potvrdil funkční 1.4.7 v macOS Eclipse. 1.4.6 se nepublikuje.

1.4.8 přidává vysvětlení režimů, název Agent (Full Access) a skutečné dědění modelu/effort
z účinné CLI konfigurace pro adresář konverzace. Konkrétní volba v UI má přednost; návrat na CLI
přepíše předchozí volbu při dalším úkolu. Dokování, přílohy a vlastnictví MCP se nemění.
Uživatel 1.4.8 ověřil a potvrdil publikaci na update URL.

1.4.9 nahrazuje spodní řádek stavu připojení a Reconnect jednou ikonou v horní liště pohledu,
vedle New/History/Stop, s přesným tooltipem. Zachovává společnou obnovu všech konverzací,
drafty a zákaz automatického opakování úkolů. Samostatné SWT okno si ponechává fallback.
Uživatel potvrdil funkční 1.4.9 a připravuje její vydání.

1.4.10 odsazuje uživatelské otázky doprava, ponechává odpovědi přes šířku zleva a zjemňuje
jednotlivé technické události. Přidává sbalený rozpoznaný IDE kontext s původním plným Copy;
předávání dat CLI a lokálních příloh zůstává stejné. Události se na přání uživatele neslučují.
Kandidát vyžaduje další uživatelské ověření v macOS Eclipse před publikací.

Níže uvedené větší integrace jsou návrhy pro pozdější samostatné iterace.


## 1. Dokončeno: základ a spolehlivé zotavení (main, 1.4.2 beta)

Implementováno: detekce pádu, stav spojení a Reconnect, nezávislý Stop, zachování odeslaných
zpráv s kontextem a přílohami, kontrola historie a zákaz automatického opakování uživatelských
úkolů. Navazuje na dokončenou iteraci 1.4.1: hledání CLI na macOS, trvalé volby a obnova
konverzací, dokování a přepínatelné omezené výpisy. Obě iterace jsou začleněné do `main`.

CI prošlo na Linuxu, macOS a Windows; nativní SWT testy běží na Linuxu. Dne 28. 11. 2026
uživatel potvrdil úspěšné testy v Eclipse. Falešný app-server a tento provozní test nenahrazují
ověření všech konkrétních SAP operací. Verze 1.4.3 přidává nápovědu v nastavení a
je připravena pro stable i beta kanál; toto označení nerozšiřuje ověřený rozsah SAP integrace.

## 2. Propojení s ADT editorem

Volitelná integrace bez povinné SAP závislosti základního pluginu. Přikládat skutečný text výběru
z editoru, projekt a identitu objektu; rozlišovat neuložený obsah editoru a verzi přes MCP.
Doplnit přehledné štítky kontextu a navigaci z odpovědi na objekt/řádek. Zachovat podporu
běžných lokálních souborů. Ověřit Plan proti nástrojům MCP; lokální sandbox sám zápisu do SAP
nebrání. Teprve vynucované chování označit v UI jako garantovaný zákaz zápisu.

## 3. Diagnostika a MCP formuláře

Jedním panelem rozlišit CLI (cesta/verze/inicializace), účet, ADT MCP (dostupnost/token/nástroje)
a přihlášení SAP projektu. Používat bezpečné čtení, srozumitelné další kroky a kopírování
redigované diagnostiky. Přidat formulářové MCP dotazy podle schématu; současné automatické
odmítání formulářů v této betě zůstává.

## 4. Dlouhé konverzace a přehlednost

Postupné načítání historie, méně živých widgetů, sbalitelné karty nástrojů, průběžné parsování
měnící se části Markdownu, hledání v konverzaci a tlačítko přechodu na nejnovější zprávu.
Vycházet z měření skutečné konverzace a počtu widgetů. Omezování výpisů již z první bety
zachovat.

## Hlášený problém příloh v odložené 1.5.x

Uživatel viděl soubory v GUI, ale Codex/model jejich obsah nedostal. Další změnu příloh proto
ověřit od výběru v UI přes skutečný app-server request až po rozpoznání obsahu modelem.
Pouhá přítomnost názvu/odkazu `mention` není důkazem předání obsahu dokumentu.
Verze 1.4.4 zachovala původní předávání přes `localImage`. Po reálném ověření obrázku, CSV a PDF
uživatel požaduje jen změnu označení na lokální přílohy, bez nového upload protokolu či drag-and-drop.
Podpora konkrétního formátu závisí i na CLI/modelu; automatické testy ověřují přesné odeslané cesty.

## Konfigurace Codex CLI

Kandidát 1.4.6 přidává přímou editaci uživatelského TOML, referenci parametrů a kontrolu syntaxe,
se zachováním ostatních voleb. Další kroky mohou přidat přehled účinných hodnot/jejich původu,
projektovou konfiguraci a diagnostiku MCP. Nezavádět druhého vlastníka MCP připojení v pluginu.
