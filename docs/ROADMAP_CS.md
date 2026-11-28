# Další iterace CodexIDE

## 1. Dokončeno: základ a spolehlivé zotavení (main, 1.4.2 beta)

Implementováno: detekce pádu, stav spojení a Reconnect, nezávislý Stop, zachování odeslaných
zpráv s kontextem a přílohami, kontrola historie a zákaz automatického opakování uživatelských
úkolů. Navazuje na dokončenou iteraci 1.4.1: hledání CLI na macOS, trvalé volby a obnova
konverzací, dokování a přepínatelné omezené výpisy. Obě iterace jsou začleněné do `main`.

CI prošlo na Linuxu, macOS a Windows; nativní SWT testy běží na Linuxu. Dne 28. 11. 2026
uživatel potvrdil úspěšné testy v Eclipse. Falešný app-server a tento provozní test nenahrazují
ověření všech konkrétních SAP operací. Verze 1.4.3 přidává nápovědu v nastavení a
je připravena pro stable i beta kanál; toto označení nerozšiřuje ověřený rozsah SAP integrace.

## Nově v 1.5.0: vstup a čitelnost

Sponka, výběr více souborů a drag-and-drop, samostatně odebratelné přílohy, omezený růst vstupu,
oddělená oprávnění a kompaktní záhlaví. Kód má karty s jazykem a kopírováním; Markdown tabulky
jsou nativní virtuální tabulky. Hotové bloky zůstávají při streamování stejné. Celá historie zatím
virtualizovaná není a příkazy/MCP se ještě neseskupují do sbalitelné aktivity.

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
odmítání formulářů zůstává.

## 4. Dlouhé konverzace a přehlednost

Postupné načítání historie, méně živých widgetů, sbalitelné karty nástrojů, průběžné parsování
měnící se části Markdownu, hledání v konverzaci a tlačítko přechodu na nejnovější zprávu.
Vycházet z měření skutečné konverzace a počtu widgetů. Omezování výpisů již z první bety
zachovat.
