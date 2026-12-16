package com.pptupdater.core.data;

import java.util.List;

/**
 * Table or view with its columns (for the selection while writing queries).
 *
 * @param name    name, with schema prefix for a foreign schema
 * @param columns column names in table order
 */
public record TableInfo(String name, List<String> columns) {
}
