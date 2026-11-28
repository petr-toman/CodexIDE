# CodexIDE Community Fork — testovací sestavení

Fork vychází z openconcerto/CodexIDE. Používá původní Java/SWT rozhraní a stejný Codex app-server.
Nepřidává další AI server ani nemění přihlášení k Codex CLI.

## Instalace ZIP

1. Stáhněte artefakt posledního úspěšného běhu **Build and regression tests** v tomto forku.
   Rozbalte vnější ZIP z GitHub Actions: uvnitř je samotný ZIP update site.
2. Eclipse → **Help → Install New Software… → Add… → Archive…** a vyberte ZIP update site.
3. Zvolte **CodexIDE Community Fork**, potvrďte instalaci a restartujte Eclipse.
4. Pokud již nainstalovaný upstream blokuje aktualizaci, odinstalujte pouze CodexIDE v
   **Help → About Eclipse → Installation Details**, restartujte a instalaci zopakujte.
   Nemažte workspace ani `.codex`.

Fork zachovává ID `org.codexide`, aby navázal na existující nastavení a pohledy.
Upstream a fork nejsou určeny k souběžné instalaci jako dva oddělené pluginy.
Testovací balíček není podepsaný vydavatelským certifikátem.

## macOS: běžné spuštění z Docku

1. CLI musí být nainstalované a přihlášené (`codex --version`, `codex login status`).
2. Spusťte Eclipse normálně. Fork hledá CLI v PATH, Homebrew (`/opt/homebrew/bin/codex`,
   `/usr/local/bin/codex`) a `~/.local/bin/codex`. Potom jednou zkusí přihlašovací zsh,
   s limitem pěti sekund. Neotvírá okno terminálu.
3. Pro jiné umístění otevřete **Eclipse → Settings → Codex → Connection and Appearance**,
   zvolte **Codex executable → Browse…** a **Save and reconnect**.
   Tato stránka funguje i při nefunkčním spojení.

Volitelně lze za `-vmargs` v `eclipse.ini` přidat samostatný řádek:

```text
-Dcodex.executable=/opt/homebrew/bin/codex
```

Priorita: Preferences → `-Dcodex.executable` → `CODEX_EXECUTABLE` → automatické hledání.
CLI se spouští přímo jako `codex app-server` přes standardní vstup/výstup.
Pro npm instalaci se doplňují běžné cesty k Homebrew Node.js. Automatické hledání nativního CLI
ve Windows zůstává zachované.

## Co se ukládá

- Režim Ask/Code/Full Access/Plan, model, reasoning effort a schvalování z lišty.
- ID konverzace, název, volby a rozepsaný text pro obnovení pohledu.
- Zapnutí výstupů příkazů a automatického otevření Codexu po startu.

Nová instalace začíná v Code/workspace-write s on-request schvalováním. Full Access a automatické
schvalování se obnoví jen po jejich výslovném výběru. Obnovení voleb neprovádí zápis do
globálního `~/.codex/config.toml`; ukládají se do nastavení workspace.

## Výpisy a vzhled

- **Logs** v liště zapíná výstupy příkazů ve všech chatech workspace.
- Krátký řádek s příkazem a jeho stavem zůstává vidět. Stav selhání a schvalovací panely se neskrývají.
- Náhled jednoho příkazu je omezený na 32 KiB a má vlastní posuvník. Limit se týká pouze GUI,
  nikoli výsledků, které model dostává od app-serveru. ANSI a další terminálové sekvence se čistí.
- Zprávy mají autora a **Copy**, větší rozestupy a písmo kódu přizpůsobené platformě.
- Posun do historie zastaví automatické skákání dolů; návrat dolů opět zapne sledování.

## SAP a omezení testovací verze

MCP zůstává nastavené v Codex CLI. Eclipse s ADT musí běžet a SAP projekt být přihlášený.
Fork nepřidává nové SAP nástroje ani podporu editace všech ADT objektů.

Prošlo sestavení a automatické testy jádra a SWT komponent na Linuxu. Ještě je potřeba na skutečném
Macu/Windows potvrdit spuštění z Docku, restart Eclipse s více konverzacemi, umístění v perspektivě
ABAP a spojení s reálným CLI/SAP MCP. Vzhled je první úprava SWT rozhraní, nikoli úplný redesign.


## Beta 1.4.2: zotavení po chybě

Nový ZIP nainstaluj stejným postupem přes **Help → Install New Software → Add → Archive**.
Jde o aktualizaci stávajícího pluginu. Po instalaci Eclipse restartuj.

- Nad vstupem je stav spojení a tlačítko **Reconnect**. Při pádu Codexu se zastaví indikátor práce
  a pozastaví fronta; rozepsaný text zůstane editovatelný.
- Reconnect spustí nový app-server a obnoví otevřené konverzace. Předchozí úkol znovu neposílá.
  Přerušený úkol může být částečně provedený; obnova spojení jeho změny nevrací zpět.
- Pod odeslanou zprávou je stav doručení. **Accepted by Codex** znamená přijetí zprávy,
  nikoli dokončení práce. **Delivery unknown** může znamenat přijetí bez doručeného potvrzení.
- U nejasného výsledku nejdřív použij **Check history**. Shoda nového záznamu potvrdí přijetí;
  nenalezení zprávy samo o sobě nedokazuje, že nebyla přijata. **Edit as draft** před obnovou
  provede dostupnou kontrolu a při přetrvávající nejistotě vyžádá rozhodnutí. Obnova draftu
  uchová přílohy a původní kontext; odeslání vyžaduje další stisk **Send**.
- **Stop** běží samostatně od běžných požadavků. Pokud app-server nepotvrdí zastavení,
  použij Reconnect. Před potvrzením zahájení se Stop provede po obdržení ID úkolu.
- Po výpadku zůstává fronta pozastavená až do **Resume**. Výstupy přerušeného úkolu zkontroluj.

Tato verze řeší zotavení. Rozšířený ADT kontext, MCP formuláře a diagnostika jsou plánované
samostatně. Plan chrání lokální soubory sandboxem; oprávnění k SAP MCP je třeba nastavovat
samostatně. Přímou práci se SAPem a úplný restart Eclipse ověř v testovacím workspace.
