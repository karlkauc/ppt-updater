package com.pptupdater.core.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Tabelle mit festen Werten einer Datenquelle vom Typ {@code inline}.
 *
 * @param columns Spaltennamen
 * @param rows    Zeilen mit je einem Wert pro Spalte: Zahl, Text, {@code true}/{@code false} oder {@code null};
 *                Texte im Format {@code JJJJ-MM-TT} werden zu Datumswerten, wenn die ganze Spalte so aussieht
 */
public record InlineTable(List<String> columns, List<List<Object>> rows) {

    public InlineTable {
        columns = columns == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(columns));
        List<List<Object>> copy = new ArrayList<>();
        if (rows != null) {
            for (List<Object> row : rows) {
                // null-Werte sind erlaubt, daher keine List.copyOf
                copy.add(row == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(row)));
            }
        }
        rows = Collections.unmodifiableList(copy);
    }
}
