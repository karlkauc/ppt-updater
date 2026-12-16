package com.pptupdater.core.run;

import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.Placeholder;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.regex.Matcher;

/**
 * Builds the file name of the output from the pattern, e.g. {@code MonthlyReport_{asOfDate}.pptx}.
 * Without a format of their own, dates appear as {@code 2026-10-31} so that files sort
 * correctly; a format is possible as in texts ({@code {asOfDate:yyyyMM}}). Characters that are not allowed
 * in Windows file names are replaced by {@code _}.
 */
public final class OutputNames {

    private OutputNames() {
    }

    public static String resolve(String pattern, Map<String, Object> parameters, ValueFormatter formatter) {
        Matcher m = Placeholder.PATTERN.matcher(pattern);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            Object value = parameters.get(m.group(1));
            String format = m.group(2);
            String text = value instanceof LocalDate d && (format == null || format.isBlank())
                    ? DateTimeFormatter.ISO_LOCAL_DATE.format(d)
                    : formatter.format(value, format);
            m.appendReplacement(sb, Matcher.quoteReplacement(sanitize(text)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    static String sanitize(String text) {
        return text.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
    }
}
