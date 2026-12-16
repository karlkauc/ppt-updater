package com.pptupdater.core.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Document properties of the output (File → Info in PowerPoint). All texts may contain placeholders such as
 * {@code {asOfDate}}; empty values keep the value of the template.
 *
 * @param title    title
 * @param subject  subject
 * @param author   author
 * @param keywords keywords
 * @param category category
 * @param status   status, e.g. "Draft" or "Final"
 * @param custom   custom properties (name → text), e.g. {@code "Reporting date": "{asOfDate}"}
 */
public record DocumentProperties(String title, String subject, String author, String keywords, String category,
                                 String status, Map<String, String> custom) {

    public DocumentProperties {
        custom = custom == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(custom));
    }
}
