# InfoTooltip — opakovaně použitelná komponenta nápovědy

## Účel

Komponenta `InfoTooltip` zobrazuje krátké vysvětlení konkrétního prvku bez zahlcení obrazovky. Aktuální Android implementace je v `android/app/src/main/java/com/autodiag/wican/ui/components/InfoTooltip.kt`.

## Aktuální chování

- Malé tlačítko `?` vedle vysvětlovaného prvku.
- Tooltip se zobrazí po klepnutí; je dostupný i přes přístupnou sémantiku.
- Texty aktuálně viditelných tooltipů jsou centralizované v `DiagnosticHelp.kt`.
- Text musí vysvětlit skutečné chování prvku, nikoli plánovanou funkci.
- Pokud je obrazovka simulovaná, musí to tooltip říct výslovně.

## Použití

```kotlin
InfoTooltip(
    text = DiagnosticHelp.RAW_CAN_MONITOR,
    contentDescription = "Nápověda k pasivnímu CAN monitoru"
)
```

Při přidání dalšího tooltipu:
1. Přidej stabilní textový klíč do `DiagnosticHelp.kt`.
2. Připoj `InfoTooltip` přímo k ovládacímu prvku.
3. Nastav srozumitelný `contentDescription`.
4. Aktualizuj [českou uživatelskou nápovědu](USER_GUIDE_CS.md).
5. Spusť Android build a dokumentační validátor.
