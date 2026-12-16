package com.pptupdater.core.config;

/**
 * File of a data source of type {@code excel} or {@code csv}.
 *
 * @param path         path to the file, absolute or relative to {@code datasources.json}
 * @param delimiter    CSV only: delimiter ({@code ;}, {@code ,}, {@code \t} or {@code |}); if not given it is detected
 *                     from the first line
 * @param charset      CSV only: character set, e.g. {@code UTF-8} or {@code windows-1252}; if not given UTF-8 and,
 *                     if the file is not valid UTF-8, windows-1252
 * @param decimalComma CSV only: {@code true} = decimal comma ({@code 1.234,5}), {@code false} = decimal point
 *                     ({@code 1,234.5}); if not given decimal comma with delimiter {@code ;}, otherwise decimal point
 * @param table        CSV only: name of the table in queries; if not given the file name without extension
 */
public record FileSource(String path, String delimiter, String charset, Boolean decimalComma, String table) {

    /** The path only (e.g. Excel). */
    public static FileSource of(String path) {
        return new FileSource(path, null, null, null, null);
    }

    /** Copy with another path. */
    public FileSource withPath(String newPath) {
        return new FileSource(newPath, delimiter, charset, decimalComma, table);
    }
}
