# Další iterace CodexIDE

## 1. Spolehlivé zotavení — beta 1.4.2

Implementováno: detekce pádu, stav spojení a Reconnect, nezávislý Stop, zachování odeslaných
zpráv s kontextem a přílohami, kontrola historie a zákaz automatického opakování uživatelských
úkolů. Automatické testy používají falešný app-server. Plný Eclipse workbench a skutečný SAP
vyžadují ruční ověření na cílových počítačích.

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
