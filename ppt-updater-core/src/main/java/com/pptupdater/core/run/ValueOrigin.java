package com.pptupdater.core.run;

/**
 * Herkunft eines eingesetzten Werts (Text-Bindings).
 *
 * @param placeholder Platzhalter, z. B. {@code {fund_name}}
 * @param value       eingesetzter Text
 * @param origin      Herkunft, z. B. „Spalte FUND_NAME, Zeile 1“ oder „Parameter asOfDate“
 */
public record ValueOrigin(String placeholder, String value, String origin) {
}
