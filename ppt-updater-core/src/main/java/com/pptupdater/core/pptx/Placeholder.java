package com.pptupdater.core.pptx;

import java.util.regex.Pattern;

/**
 * Ein Platzhalter im Text: {@code {name}} oder mit Format {@code {name:MMMM yyyy}}.
 * Nur Namen aus Buchstaben, Ziffern und _ gelten als Platzhalter, damit gewöhnliche
 * geschweifte Klammern im Text unberührt bleiben.
 *
 * @param name   Parameter- oder Spaltenname
 * @param format optionales Format, sonst {@code null}
 * @param text   der Platzhalter, wie er im Text steht
 */
public record Placeholder(String name, String format, String text) {

    public static final Pattern PATTERN =
            Pattern.compile("\\{([\\p{L}_][\\p{L}\\p{N}_]*)(?::([^{}]*))?}");
}
