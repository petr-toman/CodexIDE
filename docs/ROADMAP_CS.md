# Další iterace CodexIDE

## Aktuální rozhodnutí: návrat na 1.4.3

Iterace 1.5.0 a 1.5.1 byly z `main` kompletně vráceny. Následující práce začíná z ověřené
1.4.3 po jednotlivých malých změnách. První kandidát je pouze výměna ikony `+` za sponku;
změny layoutu, vykreslování a práce s přílohami budou samostatné kroky. Před každým vydáním
ověřit otevření nové i existující konverzace v uživatelově Eclipse na macOS.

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
Kandidát 1.4.4 zachovává obrázkové přílohy 1.4.3; obecné dokumenty řešit odděleně.
