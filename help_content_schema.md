# AutoDiag-WiCAN-Pro — schéma nápovědy a tooltipů

Tento soubor definuje obsahový kontrakt pro nápovědu (stabilní ID, krátké vysvětlení, rozšířený popis, ověření, odkaz do znalostní báze a přístupný popisek). **Nejde o automaticky načítaný runtime katalog.**

Aktivní texty tooltipů aktuální Android UI jsou v `android/app/src/main/java/com/autodiag/wican/ui/components/DiagnosticHelp.kt` a vykresluje je komponenta `InfoTooltip.kt`. Při přidání nového ovládacího prvku musí vývojář doplnit text do tohoto katalogu a připojit tooltip přímo k prvku. Dokumentace pro uživatele je v [české uživatelské nápovědě](docs/USER_GUIDE_CS.md).

## Povinná pole obsahu

| Pole | Účel |
|---|---|
| `id` | Stabilní ID nápovědy |
| `short_tooltip` | Jedna až dvě věty vedle ovládacího prvku |
| `extended` | Popis, předpoklady, důsledky a bezpečnostní omezení |
| `verification` | `verified`, `partially_verified` nebo `unverified` |
| `kb_link` | Existující a ověřený odkaz na znalostní bázi |
| `a11y_label` | Přístupný popisek pro čtečky obrazovky |

## Obsahové zásady

1. Dostupnost (`AVAILABLE`, `PARTIAL`, `UNAVAILABLE`, `UNKNOWN`, `ERROR`) odděluj od úrovně ověření.
2. Rozlišuj údaj hlášený ECU, měření adaptéru, odvozenou hodnotu, odhad a replay.
3. U každého vozidlově specifického tvrzení uveď rozsah vozidla/ECU/firmwaru.
4. Vysvětli důsledek ovládací akce; read-only a write/command nikdy neslévej.
5. Neprezentuj skóre kandidáta jako pravděpodobnost nebo jistotu.
6. Nevymýšlej prahy, CAN ID, zdroje ani podporu vozidla.
7. Chybějící data označ jako nedostupná/neznámá, nikoli jako nulu.
8. Tooltip musí být aktivovatelný dotykem i přístupný přes sémantiku Androidu.

## Ukázková položka

```yaml
- id: "ui_sampling_rate_indicator"
  category: "diagnostic_ui"
  name: "Aktuální frekvence vzorkování"
  short_tooltip: "Jak často se právě reálně čtou hodnoty ze sběrnice."
  extended:
    description: >
      Efektivní (reálně dosažená) frekvence, ne cílová.
      Při omezení transportu nebo ECU může klesat.
  verification: "verified"
  a11y_label: "Aktuální efektivní frekvence vzorkování dat"
```

Ukázka popisuje požadovaný tvar obsahu; sama o sobě nedokazuje, že daná obrazovka nebo funkce je v aplikaci implementována.
