package com.autodiag.wican.ui.components

/** Czech-first explanations for controls that are currently exposed in the Android UI. */
object DiagnosticHelp {
    const val LIVE_DATA_PREVIEW =
        "Toto je simulovaný náhled. Čísla a grafy se generují v aplikaci; nejde o živé hodnoty z vozidla. Pro skutečnou diagnostiku musí být připojen ověřený zdroj dat a jeho stav musí být zřetelně označen."

    const val RAW_CAN_MONITOR =
        "Monitor pouze přijímá (RX) a zobrazuje klasické CAN rámce přes SLCAN. Filtr mění jen zobrazení. Pauza zastaví přidávání do seznamu, ne provoz sběrnice. Zachycené rámce ani značky ruční akce se neposílají zpět do vozidla."
}
