# CodexIDE Community Fork — instalace a provoz (1.4.10 kandidát)

Fork vychází z openconcerto/CodexIDE. Používá původní Java/SWT rozhraní a stejný Codex app-server.
Nepřidává další AI server ani nemění přihlášení k Codex CLI.

## Návrat z 1.5.0 / 1.5.1 na 1.4.3

Verze 1.5.0 a 1.5.1 byly po uživatelském testování staženy z aktualizačních kanálů.
Zdrojový kód byl vrácen na 1.4.3; navazující malé iterace 1.4.4 a 1.4.5 vycházejí z tohoto základu. Původní ZIP se nepřepisuje.

1. Otevřete **About Eclipse IDE → Installation Details → Installation History**.
   Na macOS bývá About v nabídce Eclipse; ve Windows v Help.
2. Vyberte konfiguraci před instalací 1.5.x a ověřte v jejím seznamu **CodexIDE 1.4.3**.
3. Klikněte **Revert** a restartujte Eclipse.
4. Pokud vhodná konfigurace není dostupná, odinstalujte pouze CodexIDE přes **Installed Software**,
   restartujte a nainstalujte původní [ZIP 1.4.3](https://github.com/petr-toman/CodexIDE/releases/download/v1.4.3/CodexIDE_1.4.3_update_site.zip)
   přes **Install New Software → Add → Archive**. Workspace ani `.codex` nemažte.

Samotné **Check for Updates** nainstalovanou 1.5.x automaticky nesníží na 1.4.3.
Ponechte zapnutý příslušný update kanál; stažené verze se z něj již nenabízejí.

## Vzhled a lokální přílohy od 1.4.5

Verzi 1.4.4 se sponkou uživatel úspěšně ověřil, včetně rozpoznání obrázku modelem;
později potvrdil také CSV a PDF. V 1.4.5 zůstává předání lokálních cest stejné (`localImage`).
Plugin používá označení **přílohy / lokální soubory** a při výběru nabízí všechny soubory.
Více příloh lze přidat před odesláním; jejich cesty jsou v nápovědě nad počtem příloh.
Nejde o nový převodník dokumentů ani záruku podpory libovolného formátu každým modelem.

Otázky mají jemné podbarvení, odpovědi stávající Markdown a technické události sbalitelný detail.
Šipka rozbalí úplný popis a dostupný výstup; **Logs** dál ovládá výstupy příkazů globálně.
Chyby jsou zvýrazněné i ve sbaleném stavu. Stav připojení/práce/čekání je v jednom ukazateli
nad vstupem. Přijaté zprávy nemají zbytečná neaktivní tlačítka; zotavení po chybě zůstává dostupné.

Před publikací nainstalujte ZIP přes **Install New Software → Add → Archive**, restartujte
Eclipse a ověřte otevření nové i starší konverzace, odpověď s přílohami a rozbalení detailů.
Vydání 1.4.5 nemění dokování, vznik konverzací, nastavení MCP ani formát odesílaných příloh.

## Oprava neviditelných konverzací (ověřená 1.4.7)

Kandidáta 1.4.6 nepublikujte. Po zavření poslední konverzace mohl kontejner zůstat skrytý;
nové konverzace pak vznikaly, ale objevily se až po otevření starší konverzace z historie.
1.4.7 při otevření znovu zobrazí příslušnou větev dokovacího kontejneru a aktivuje pohled.
Hlavní lišta má novou 16px vektorovou ikonu; původní 32px ikona byla samostatný problém.
Není třeba mazat workspace ani konfiguraci CLI.

Uživatel opravu potvrdil; při dalších změnách v macOS znovu ověřte: zavřít všechny konverzace, restartovat Eclipse,
**Codex → New Conversation**, opakované otevření, History → dvojklik, otevření tlačítkem
v hlavní liště a zachování vlastního umístění doku. Linuxový test skutečného workbenche
ověřuje čerstvý i obnovený workspace; macOS tím není plně ověřený.

## Přehlednější konverzace (kandidát 1.4.10)

Tvoje otázky mají světle tónovanou bublinu odsazenou doprava; odpovědi Codexu začínají zleva
na plnou dostupnou šířku. V úzkém doku se odsazení zmenší. Technické události zůstávají jednotlivé,
mají menší rozestupy a tlumenější vzhled. U příkazu se ukazuje krátký souhrn; celý příkaz je v tooltipu
a po rozbalení detailu, výstup dále zpřístupňuje i přepínač Logs. Chyby poznáš podle symbolu,
stavu, barevného textu a tenkého akcentu, bez širokého červeného pozadí.

Rozpoznaný automaticky připojený kontext IDE je sbalený pod otázkou jako **Eclipse context**.
Kliknutím zobrazíš metadata; **Copy** kopíruje celou původní zprávu včetně kontextu. Předávání
textu a lokálních příloh do CLI zůstává stejné. Neznámý formát nebo příklad uvnitř kódu se neskrývá.
Nápověda režimu nad vstupem je méně výrazná. Potvrzení přijetí je malé a vpravo pod otázkou;
neodeslané/nejistě doručené zprávy dál výrazně nabízejí obnovu. Události se neslučují do společného boxu.

Před vydáním ověř široký i úzký panel, delší otázku, odpověď s kódem, rozbalení chyby/příkazu,
kontext Eclipse, Copy a přiložený lokální soubor. Zachované dokování a Reconnect rovněž krátce ověř.

## Stav připojení v horní liště (od 1.4.9)

Vpravo nahoře v pohledu konverzace, vedle New/History/Stop, je nová ikona připojení.
Nahrazuje spodní řádek Connected/Ready a tlačítko Reconnect. Tooltip obsahuje přesný stav CLI;
barva i symbol rozlišují připojování, připravenost, práci, čekání na rozhodnutí a chybu.
Nejde o samostatnou kontrolu dostupnosti MCP/SAP.

Kliknutí obnoví sdílené připojení Codexu pro všechny otevřené konverzace. Běžící úkol může být
přerušen; zprávy se znovu automaticky neodesílají a drafty zůstávají. Během připojování je akce
neaktivní. Stejná akce je v menu pohledu pod **Reconnect Codex**. Samostatné SWT okno si ponechává
původní label/tlačítko jako fallback.

Před vydáním ověřte v macOS umístění/tooltip ikony, normální odpověď, Stop a obnovu spojení
se dvěma otevřenými konverzacemi a neodeslaným draftem. Dokování a modelová konfigurace
z uživatelsky ověřené 1.4.8 zůstávají zachované.

## Režimy a zdroj modelu (od 1.4.8)

Prázdná konverzace ukazuje vysvětlení zvoleného režimu. Po zahájení zůstává stručná nápověda
u vstupu a podrobný tooltip. Přepnutí nemaže rozepsanou zprávu ani přílohy.

| Režim | Význam |
| --- | --- |
| Chat | Dotazy, vysvětlení a průzkum; výchozí lokální sandbox pouze pro čtení. |
| Code | Agent upravuje projekt, spouští příkazy a testy v pracovním sandboxu. |
| Agent (Full Access) | Původní Full Access: bez lokálního sandboxu Codexu, i mimo projekt; platí oprávnění OS. |
| Plan | Průzkum a návrh postupu; lokálně read-only a instrukce neprovádět změnové operace. |

Ask/Auto je samostatná volba schvalování. MCP používá vlastní oprávnění; lokální read-only
samo nevynucuje zákaz zápisu do SAP. Změna voleb platí pro další nový úkol, nikoli právě běžící.

Ve výběru modelů zvolte **Use CLI configuration**. Lišta zobrazí **CLI: skutečný model**;
zdroj a přesné ID jsou také v tooltipu. CLI vyhodnotí nastavení pro pracovní adresář konverzace,
včetně projektových vrstev a profilu. Konkrétní model/effort zvolený v konverzaci má přednost.
Po návratu na CLI se příští úkol řídí znovu načtenou konfigurací, včetně změn TOML na disku.
Pokud model v konfiguraci chybí, použije se implicitní výchozí model CLI. Chyba čtení zastaví
odeslání a zachová zprávu pro obnovu. Samotná změna modelu nic nezapisuje do TOML.

Před vydáním ověřte novou konverzaci, všechny režimy, zachování draftu a přiložených souborů,
odlišný model v TOML a v liště, návrat na CLI i po restartu a jeden reálný dotaz přes sap_adt.

## CLI Configuration

1. Otevřete **Preferences → Codex → CLI Configuration** (macOS: Eclipse → Settings).
2. Nad editorem je skutečná cesta k uživatelskému `config.toml` a klikací odkaz na
   [referenci parametrů](https://developers.openai.com/codex/config-reference/).
   Cesta respektuje `CODEX_HOME`; výchozí je `~/.codex/config.toml`.
3. Upravte text přímo. **Check TOML syntax** ověří TOML 1.0 a ukáže řádek/sloupec první chyby.
   Nekontroluje podporu voleb vaší verzí CLI, existenci modelu ani spojení MCP.
4. **Save** nebo **Apply and Close** uloží soubor; existující obsah se zálohuje do
   `config.toml.codexide.bak`. Komentáře, neznámé klíče a pořadí zůstávají zachované.
   Chybná syntaxe a souběžná změna souboru zabrání přepsání, rozepsaný text zůstane v editoru.
5. **Reload from disk** načte změny z jiného editoru. Zahození neuložených úprav vyžaduje potvrzení.
6. Až bude vhodná chvíle, použijte **Connection and Appearance → Save and reconnect** pro
   načtení startovní konfigurace. Samotné uložení Codex nerestartuje a nepřeruší běžící úkol.

Stránka funguje i bez připojeného Codexu, včetně opravy neplatného TOML blokujícího start CLI.
Obsah se neposílá modelu. Nastavení je společné s dalšími klienty používajícími stejný Codex home;
projektové nastavení a volby konkrétní konverzace mohou uživatelské výchozí hodnoty přepsat.
Připojení k MCP dál spravuje Codex; editor je stejný pro SAP/ABAP, PHP s Dockerem i jiné použití.

## Aktuální stav

Obě dokončené iterace jsou součástí `main`: spouštění CLI, ukládání nastavení a konverzací,
přepínač výpisů a zotavení po chybě. Dne 28. 11. 2026 uživatel potvrdil úspěšné testy v Eclipse.
Verze 1.4.3 doplňuje na hlavní stránku nastavení požadavky a odkaz na instalaci CLI.
Rozšířená integrace ADT a MCP formuláře jsou v dalším plánu.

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
`/updates/latest/` poskytují pouze stabilní vydání. Kandidáta `v1.4.10` publikujte až po ověření
bez příznaku pre-release; po úspěšném nasazení se stejný balíček objeví v obou kanálech. Postup popisuje [PUBLISHING.md](PUBLISHING.md).

## Instalace ZIP

Samostatný instalační ZIP je také ke stažení v [Releases](https://github.com/petr-toman/CodexIDE/releases).
Případně lze použít artefakt sestavení:

1. Na [GitHub Actions](https://github.com/petr-toman/CodexIDE/actions/workflows/build.yml?query=branch%3Amain)
   otevřete úspěšný běh větve **main** a stáhněte artefakt **CodexIDE-update-site**.
   Stažení může vyžadovat přihlášení ke GitHubu. Rozbalte vnější ZIP: uvnitř je instalační
   `codexide-update-site-1.4.10-SNAPSHOT.zip`. Samostatný ZIP update site už nerozbalujte.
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

Zotavení z předchozí verze zůstává zachované. Rozšířený ADT kontext, MCP formuláře a diagnostika jsou plánované
samostatně. Plan chrání lokální soubory sandboxem; oprávnění k SAP MCP je třeba nastavovat
samostatně. Přímou práci se SAPem a úplný restart Eclipse ověř v testovacím workspace.
