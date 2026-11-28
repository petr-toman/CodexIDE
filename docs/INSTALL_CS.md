# CodexIDE Community Fork — instalace a provoz (1.5.1)

Fork vychází z openconcerto/CodexIDE. Používá původní Java/SWT rozhraní a stejný Codex app-server.
Nepřidává další AI server ani nemění přihlášení k Codex CLI.

## Aktuální stav

Obě dokončené iterace jsou součástí `main`: spouštění CLI, ukládání nastavení a konverzací,
přepínač výpisů a zotavení po chybě. Dne 28. 11. 2026 uživatel potvrdil úspěšné testy v Eclipse.
Verze 1.5.0 upravuje zadávání a čitelnost odpovědí; hlavní stránka nastavení obsahuje
požadavky a odkaz na instalaci CLI. Nový vzhled ještě ověřte ve svém Eclipse.
Rozšířená integrace ADT a MCP formuláře jsou v dalším plánu.

## Oprava otevření konverzace (1.5.1)

Při přesunu nové záložky do uloženého skrytého docku se nyní dock zviditelní a konverzace
znovu aktivuje přes Eclipse. Pokud událost menu nemá aktivní okno, použije se dostupná
stránka existujícího okna. Případná chyba otevření se zobrazí dialogem a v Error Logu.
Aktualizace zachovává workspace i historii; není potřeba mazat nastavení.
Záznamy `Codex perf: ... MCP ... ready` jsou informace o připojení, nikoli chyby UI.

## Předpoklady

- Eclipse 2025-12 / 4.38 nebo novější; Java 21+ pro běh pluginu.
- Nainstalovaný a přihlášený Codex CLI (`codex --version`, `codex login status`).
- Pro SAP navíc ADT, přihlášený SAP projekt a zapnutý ADT MCP server.

## Instalace přes URL

1. **Help → Install New Software… → Add…**.
2. **Name:** `CodexIDE Community Fork (stable)`.
3. **Location:** `https://petr-toman.github.io/CodexIDE/updates/stable/`.
   Pro beta vydání použijte `https://petr-toman.github.io/CodexIDE/updates/beta/`.
4. Vyberte plugin, potvrďte instalaci a restartujte Eclipse.

Tuto adresu ponechte zapnutou v **Preferences → Install/Update → Available Software Sites**.
Další verze se nabídnou přes **Help → Check for Updates**. Automatické kontroly a stahování
lze nastavit v **Install/Update → Automatic Updates**. Adresu je možné přidat i po instalaci ze ZIPu.

Beta kanál obsahuje veřejně vydané beta i stabilní verze. Adresy `/updates/stable/` a
`/updates/latest/` poskytují pouze stabilní vydání a do prvního takového vydání budou prázdné.
GitHub Pages jsou zapnuté. Vydání `v1.5.1` publikujte bez příznaku pre-release; po úspěšném
nasazení se stejný balíček objeví v obou kanálech. Postup popisuje [PUBLISHING.md](PUBLISHING.md).

## Instalace ZIP

Samostatný instalační ZIP je také ke stažení v [Releases](https://github.com/petr-toman/CodexIDE/releases).
Případně lze použít artefakt sestavení:

1. Na [GitHub Actions](https://github.com/petr-toman/CodexIDE/actions/workflows/build.yml?query=branch%3Amain)
   otevřete úspěšný běh větve **main** a stáhněte artefakt **CodexIDE-update-site**.
   Stažení může vyžadovat přihlášení ke GitHubu. Rozbalte vnější ZIP: uvnitř je instalační
   `codexide-update-site-1.5.1-SNAPSHOT.zip`. Samostatný ZIP update site už nerozbalujte.
2. Eclipse → **Help → Install New Software… → Add… → Archive…** a vyberte ZIP update site.
3. Zvolte **CodexIDE Community Fork**, potvrďte instalaci a restartujte Eclipse.
4. Pokud již nainstalovaný upstream blokuje aktualizaci, odinstalujte pouze CodexIDE v
   **Help → About Eclipse → Installation Details**, restartujte a instalaci zopakujte.
   Nemažte workspace ani `.codex`.

Fork zachovává ID `org.codexide`, aby navázal na existující nastavení a pohledy.
Upstream a fork nejsou určeny k souběžné instalaci jako dva oddělené pluginy.
Balíček není podepsaný vydavatelským certifikátem.
Adresy codexide.org/com instalují upstream, ne tento fork. Pro automatické aktualizace
použijte výše uvedený kanál našeho forku; ruční instalace přes **Archive…** zůstává dostupná.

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

## Přílohy a nový vstup (1.5.0)

- **Sponka** otevře výběr více souborů; soubory lze také přetáhnout do vstupu.
- Každá příloha má vlastní štítek; křížek odebere pouze tuto přílohu. Ctrl+V / Cmd+V
  pro vložení obrázku ze schránky zůstává dostupné.
- Obrázky se posílají jako obrazový vstup. Ostatní soubory jako místní odkazy pro CLI,
  nikoli jako automaticky přečtený či nahraný obsah. Čtení závisí na nástrojích a oprávněních Codexu.
- Přílohy jsou součástí uloženého draftu/fronty i obnovy po chybě. Pokud soubor mezitím
  přesunete nebo smažete, původní cesta přestane být použitelná.
- Vstup roste podle textu do omezené výšky. **Access** a **Approval** jsou na samostatném
  řádku; **⋯** obsahuje výpisy a nastavení cíle. Název modelu se při úzkém okně zkrátí,
  celý zůstává v tooltipu.
- Stav spojení a využití účtu jsou nahoře. **Reconnect** se zobrazí při potřebě obnovy.
  Rutinní Idle/Active se zapisuje do záhlaví místo historie.
- Ruční obnovení je dostupné vždy přes **⋯ → Reconnect Codex**, i když spojení stále vypadá aktivní.

## Výpisy a vzhled

- **⋯ → Show command output (Logs)** zapíná výstupy příkazů ve všech chatech workspace.
- Krátký řádek s příkazem a jeho stavem zůstává vidět. Stav selhání a schvalovací panely se neskrývají.
- Náhled jednoho příkazu je omezený na 32 KiB a má vlastní posuvník. Limit se týká pouze GUI,
  nikoli výsledků, které model dostává od app-serveru. ANSI a další terminálové sekvence se čistí.
- Zprávy mají autora a **Copy**, větší rozestupy a písmo kódu přizpůsobené platformě.
- Blok kódu má vlastní kartu, jazyk a **Copy** bez Markdown značek. Dlouhý kód má vlastní
  posuvníky. Tabulky mají sloupce a vlastní **Copy** jako text oddělený tabulátory.
- Hotové bloky odpovědi se při dalším streamování nevytvářejí znovu; označený text v nich zůstane.
- Posun do historie zastaví automatické skákání dolů; návrat dolů opět zapne sledování.

## SAP a omezení testovací verze

MCP zůstává nastavené v Codex CLI. Eclipse s ADT musí běžet a SAP projekt být přihlášený.
Fork nepřidává nové SAP nástroje ani podporu editace všech ADT objektů.

Automatické sestavení a testy jádra/spuštění prošly na Linuxu, macOS a Windows; nativní SWT testy
běží na Linuxu. Základní provoz v Eclipse byl uživatelsky ověřen 28. 11. 2026. To není potvrzení
všech kombinací systému, perspektivy a SAP operací. Pro konkrétní SAP workflow ověřte chování
v testovacím prostředí; podrobný seznam scénářů je v [DEVELOPMENT.md](DEVELOPMENT.md).
Vzhled je průběžná úprava SWT rozhraní, nikoli úplný redesign.


## Zotavení po chybě (od 1.4.2)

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
