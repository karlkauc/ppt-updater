package com.pptupdater.core.pptx;

import java.util.regex.Pattern;

/**
 * A placeholder in text: {@code {name}} or with a format {@code {name:MMMM yyyy}}.
 * Only names of letters, digits and _ count as placeholders, so ordinary
 * curly braces in the text stay untouched.
 *
 * @param name   parameter or column name
 * @param format optional format, otherwise {@code null}
 * @param text   the placeholder as it appears in the text
 */
public record Placeholder(String name, String format, String text) {

    public static final Pattern PATTERN =
            Pattern.compile("\\{([\\p{L}_][\\p{L}\\p{N}_]*)(?::([^{}]*))?}");
}
