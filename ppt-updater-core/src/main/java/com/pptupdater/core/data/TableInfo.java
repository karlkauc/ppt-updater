package com.pptupdater.core.data;

import java.util.List;

/**
 * Tabelle oder Sicht mit ihren Spalten (für die Auswahl beim Schreiben von Abfragen).
 *
 * @param name    Name, bei fremdem Schema mit Schema-Präfix
 * @param columns Spaltennamen in Tabellenreihenfolge
 */
public record TableInfo(String name, List<String> columns) {
}
