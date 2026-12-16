package com.pptupdater.core.run;

/**
 * Origin of an inserted value (text bindings).
 *
 * @param placeholder placeholder, e.g. {@code {fund_name}}
 * @param value       inserted text
 * @param origin      origin, e.g. "Column FUND_NAME, row 1" or "Parameter asOfDate"
 */
public record ValueOrigin(String placeholder, String value, String origin) {
}
