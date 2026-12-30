# Uživatelská nápověda AutoDiag-WiCAN-Pro (česky)

> **Stav projektu:** raný vývoj (v0.1-dev). Tato nápověda popisuje skutečné hranice aktuální implementace. Neznamená, že každá popsaná diagnostická oblast už má hotovou obrazovku nebo podporu každého vozidla.

## 1. Než začnete

AutoDiag-WiCAN-Pro je nezávislý open-source projekt pro diagnostiku vozidel přes rozhraní, jako je WiCAN PRO. Není to oficiální software Tesla ani jiného výrobce.

Dostupnost funkce závisí současně na:
- konkrétním vozidle, modelovém a výrobním rozsahu a trhu;
- řídicí jednotce (ECU) a jejím softwaru;
- adaptéru, jeho hardwarové revizi a firmwaru;
- použitém transportu a diagnostickém protokolu;
- ověřeném dekodéru, zdroji dat a podmínkách měření.

Samotné rozpoznání značky nebo modelu **neznamená**, že jsou dostupné všechny funkce.

## 2. Připojení a režimy

Aktivní Android vrstva rozlišuje tyto transportní režimy:

- **ELM327** – textové diagnostické požadavky přes adaptér. V aktuálním bezpečnostním základu jsou povoleny pouze validované read-only požadavky.
- **SLCAN_RAW** – příjem surového klasického CAN přes SLCAN. Monitor a záznam jsou pasivní RX; tato cesta neposílá CAN rámce.
- **SIMULATOR** – lokální simulátor pro vývoj a testy. Jeho data nejsou měřením skutečného vozidla.

Stavy spojení transportu:

| Stav | Význam |
|---|---|
| `DISCONNECTED` | Adaptér není připojen. |
| `CONNECTING` | Probíhá navazování spojení. |
| `CONNECTED` | Transportní spojení je navázáno; samo o sobě nepotvrzuje dostupnost konkrétních údajů vozidla. |
| `RECONNECTING` | Transport se pokouší obnovit přerušené spojení. |
| `ERROR` | Transport narazil na chybu. Zkontrolujte připojení a diagnostický záznam. |

Aplikační připojovací fáze navíc rozlišují inicializaci ELM327 a zjišťování schopností. „Připojeno“ tedy neznamená, že už byly úspěšně načteny všechny diagnostické údaje.

## 3. Dostupnost údaje není totéž co jeho ověření

Každá schopnost má dvě nezávislé informace: **dostupnost** a **úroveň ověření**.

### Stavy dostupnosti

| Stav | Význam | Co z toho nevyvozovat |
|---|---|---|
| `AVAILABLE` | Požadovaný údaj nebo funkce byly v této konfiguraci zpřístupněny. | Neznamená automaticky, že je dekodér ověřen pro všechny verze vozidla. |
| `PARTIAL` | K dispozici je jen část údajů nebo odpověď nelze plně interpretovat. | Neznamená úplný a bezchybný výsledek. |
| `UNAVAILABLE` | Zkoušený údaj nebyl v daném kontextu poskytnut nebo není dostupný. | Není to totéž co chyba připojení. |
| `UNKNOWN` | Schopnost nebyla ověřena nebo její výsledek zůstává nejasný. | Neznamená podporováno ani nepodporováno. |
| `ERROR` | Pokus o zjištění selhal chybou komunikace, zpracování nebo jinou chybou. | Nelze z něj vyvodit, že vozidlo danou funkci nepodporuje. |

Příklad: pokud ECU odpoví „NO DATA“, může jít o nedostupný údaj. Pokud se ale přeruší Wi-Fi nebo adaptér neodpoví, jde o chybu komunikace. Tyto situace se nesmějí zaměňovat.

### Úrovně ověření

| Úroveň | Význam |
|---|---|
| `UNVERIFIED` | Údaj, dekodér nebo postup zatím nemá dostatečné nezávislé ověření. |
| `PARTIALLY_VERIFIED` | Existuje dílčí důkaz, ale ne všechny části nebo podmínky jsou potvrzené. |
| `VERIFIED` | Ověření platí pro výslovně uvedený rozsah a podmínky. Nejde o univerzální potvrzení pro všechna vozidla. |

**Důležité:** `AVAILABLE + UNVERIFIED` je možné. Znamená to, že nějaká odpověď existuje, ale její interpretace nebo použitelnost ještě není plně ověřena.

**Míra jistoty (confidence)** není totéž co dostupnost nebo ověření. Aktivní datový model zatím nemá jedno univerzální číselné confidence pro všechny diagnostické oblasti. Pokud ji konkrétní report někdy zobrazí, musí uvést, z jakých dat, podmínek a rozsahu ji odvozuje. CAN mining skóre je pouze heuristické pořadí kandidátů – není to confidence ani pravděpodobnost správného dekódování.

## 4. Zdroj dat, měření a odhady

U diagnostického údaje je nutné rozlišovat, odkud pochází:

- **Údaj hlášený vozidlem/ECU** – hodnota přišla v odpovědi řídicí jednotky. AutoDiag ji nemusí sám měřit.
- **Měření rozhraní** – například přijaté CAN rámce, počet bajtů nebo časové značky, které zaznamenal adaptér či aplikace.
- **Odvozená hodnota** – výpočet z jiných vstupů; musí být označen jako odvozený.
- **Odhad** – výsledek modelu nebo aproximace, nikoli přímá odpověď vozidla.
- **Raw / undecoded** – surová data bez potvrzeného významu.
- **Replay** – data přehrávaná ze záznamu, nikoli aktuální živá komunikace.

Evidence v jádře může uchovávat zdroj, identifikátor ECU, profil vozidla, surovou reprezentaci, čas, dostupnost a ověření. Pokud některý údaj chybí, aplikace ho nesmí doplnit domněnkou.

## 5. Vozidlo a rozsah platnosti

Výsledek diagnostiky je platný pouze pro rozsah, ke kterému byl získán.

Přednostní identifikace je VIN, pokud jej vozidlo bezpečně poskytne. Pokud VIN není dostupné, může být výsledek navázán pouze na aktuální diagnostickou relaci (`session`). Rozsah podle modelu, roku, trhu, baterie, ECU nebo firmwaru je méně konkrétní a musí být výslovně uveden.

- Nepřenášejte automaticky ověření z jiného VIN nebo jiné generace.
- VIN z více ECU se může lišit; nesoulad je třeba zobrazit a prověřit.
- Tržní specifikace (např. USA/EU) musí vycházet z identifikovaného zdroje, nikoli z jazyka telefonu nebo odhadu.
- Candidate signál pro Tesla Model 3/Y není potvrzený signál jen proto, že má uvedené CAN ID v technickém dokumentu.

## 6. Živá data – důležité omezení aktuální obrazovky

Obrazovka `SEOBD · Live Data` je v aktuální UI větvi **simulovaný náhled**. Hodnoty se generují pro demonstraci grafů a výběru signálů; nejsou načítány ze skutečného vozidla. Označení `SIMULATED` a `UNVERIFIED` proto není kosmetické – znamená, že z těchto čísel nelze vyvozovat stav motoru ani baterie.

Skutečný diagnostický vzorek musí mít čas, zdroj, kvalitu, jednotku a úroveň ověření. Zastaralá nebo chybějící hodnota se nesmí zobrazovat jako aktuální živé měření.

## 7. Live CAN Monitor a záznam

Monitor `SLCAN / classic CAN 2.0` zobrazuje přijaté rámce:

- **RX** = příjem rámců z vozidla/adaptéru.
- **ID (HEX)** = identifikátor CAN v šestnáctkové soustavě.
- **STD / EXT** = standardní 11bitový nebo rozšířený 29bitový identifikátor.
- **DLC** = počet datových bajtů rámce.
- **RTR** = vzdálený rámec; nejde o běžný datový payload.
- **Frame rate** = počet přijatých rámců za sekundu.
- **Bytes** = počet přijatých bajtů.

Filtr ID omezuje zobrazené rámce, nikoli komunikaci ve vozidle. Pauza zastaví přidávání rámců do viditelného seznamu; sama o sobě neznamená zastavení sběrnice. Vymazání seznamu maže lokální zobrazenou historii/statistiky, nikoli paměť vozidla.

Záznam SLCAN v jádře je pasivní: ukládá přijaté rámce. Značka `ACTION_STARTED`, `ACTION_COMPLETED` nebo `NOTE` pouze anotuje čas a popis ruční činnosti uživatele. **Značka nic neposílá do vozidla a nedokazuje, že vozidlo akci přijalo.**

### Experiment a porovnání

CAN mining porovnává časová okna:
1. **Baseline** – referenční stav před ruční akcí.
2. **Event** – okno kolem ruční akce.
3. **Post-event** – stav po akci.

Porovnání může označit změněné identifikátory, payloady a bajtové pozice. Klasifikace `PERIODIC`, `EVENT` a `MIXED` popisuje časový vzor provozu. Heuristika počítadla označuje bajty, které se *mohou* chovat jako rolling counter.

Výsledek je **kandidát k dalšímu ověření**, ne dekódovaný povel, příčina změny ani důkaz kauzality. Skóre kandidáta slouží k řazení/porovnání podle heuristiky; není to pravděpodobnost správnosti ani procento jistoty. Kandidát se nesmí použít jako spouštěč ovládání auta.

## 8. Baterie, články a Riso

- Rozdíl napětí článků (`cell ΔV`) je kontextové pozorování. Hodnoťte jej spolu se SOC, teplotou, proudem a fází (klid, zátěž, zotavení, AC/DC nabíjení).
- Okamžitě nejnižší napětí při akceleraci automaticky neznamená nejslabší článek.
- Neexistuje jedno univerzální číslo mV, které by samo o sobě dokazovalo závadu u všech baterií.
- `Riso` / izolační údaj může být číselná hodnota, stavové hlášení nebo surová neinterpretovaná odpověď. Stav „OK“ není totéž co fyzicky změřený odpor v MΩ.
- Údaj `SOH` hlášený vozidlem je třeba odlišit od odhadu AutoDiag.

Pokud vozidlo údaj neposkytuje, správný výsledek je `UNAVAILABLE` nebo `UNKNOWN`, nikoli dopočítaná nula.

## 9. Automatizace a důsledky akcí

Automatizační pravidlo pracuje se stabilním sémantickým identifikátorem signálu, ne s neověřeným CAN ID.

| Třída akce | Důsledek |
|---|---|
| `READ_LOG_ANALYZE` | Čtení, ukládání záznamu a analýza. |
| `NOTIFY_ALERT` | Upozornění nebo oznámení; musí mít limity, audit a ověřený zdroj signálu. |
| `WRITE_COMMAND` | Zápis nebo ovládání. V aktuálním read-only evaluátoru je blokováno a nelze je povolit pouhým zapnutím pravidla. |

Pravidla jsou ve výchozím stavu vypnutá. Simulace / dry-run nad záznamem pouze ukazuje, kdy by pravidlo reagovalo; neposílá příkazy do vozidla. Aktuální implementace jádra obsahuje deterministický vyhodnocovač, ale neznamená to, že je hotový uživatelský editor, živý Tesla producent dat nebo univerzální ovládání vozidla.

Budoucí ovládací funkce musí být samostatná, vozidlově specifická, ověřená a autorizovaná vrstva. CAN learning zůstává pasivní RX; ovládání nesmí vzniknout přehráním zachycených rámců. Případná Tesla API integrace je oddělená od CAN snifferu.

## 10. Chyby a bezpečné řešení

| Příznak | Co ověřit |
|---|---|
| `DISCONNECTED` | Napájení adaptéru, Wi-Fi/BLE, správnou IP a port. |
| `RECONNECTING` | Stabilitu napájení, signál Wi-Fi a dostupnost adaptéru; po reconnectu začíná nová transportní relace. |
| `ERROR` | Detail chyby a zda selhal transport, inicializace nebo konkrétní diagnostický dotaz. |
| `UNAVAILABLE` | Zda danou službu/údaj podporuje konkrétní ECU a konfigurace. Neopakujte nebezpečné příkazy. |
| `PARTIAL` | Která část odpovědi chybí nebo není dekódována. |
| `UNKNOWN` | Chybí důkaz; neinterpretujte stav jako podporovaný. |
| `UNVERIFIED` | Výsledek nepoužívejte pro rozhodnutí o opravě ani automatické ovládání. |

Pokud se objeví bezpečnostní varování vozidla, řiďte se pokyny výrobce a nepokračujte v experimentu, který by mohl ovlivnit brzdy, řízení, airbagy nebo vysokonapěťovou soustavu.

## 11. Co je aktuálně hotové a co je pouze cíl

**Aktivní technické základy:** ELM327 read-only požadavky, transportní stavy a reconnect generace, pasivní SLCAN RX stream, monitorovací stav, záznam/přehrávání a offline CAN porovnání, capability discovery pro základní OBD dotazy, model evidence a read-only automatizační evaluátor.

**Omezení aktuální UI:** Live Data je simulovaný náhled. Raw CAN monitor zobrazuje RX. Některé jádrové funkce zatím nemají plně dokončené uživatelské obrazovky.

**Plánované / neověřené oblasti:** univerzální podpora vozidel, hotové Tesla live data, dekódování všech Tesla CAN kandidátů, plný automatizační editor, obecné ovládání vozidla, coding, adaptace, reset, actuator test, firmware update a CAN TX.

## 12. Související technická dokumentace

- [Architektura aplikace](ARCHITECTURE_OVERVIEW.md)
- [Zjišťování schopností vozidla](CAPABILITY_DISCOVERY.md)
- [Diagnostická matice funkcí](DIAGNOSTIC_FEATURE_MATRIX.md)
- [Automatizační engine](AUTOMATION_ENGINE.md)
- [Pasivní RAW CAN pipeline](RAW_CAN_LIVE_PIPELINE.md)
- [Rozsah Tesla diagnostiky](TESLA_DIAGNOSTIC_SCOPE.md)
- [Diagnostická znalostní báze a zdroje](DIAGNOSTIC_KNOWLEDGE_BASE.md)
- [Hlavní implementační plán](TODAY_MASTER_PLAN_2026-09-02.md)
