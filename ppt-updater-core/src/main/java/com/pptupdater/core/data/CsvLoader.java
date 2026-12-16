package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.FileSource;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Liest eine CSV-Datei als eine Tabelle: erste Zeile = Spaltennamen, Felder optional in Anführungszeichen (auch mit
 * Zeilenumbrüchen, {@code ""} = Anführungszeichen). Zahlen ({@code 1.234,5} bzw. {@code 1,234.5}) und deutsche
 * Datumswerte ({@code 31.12.2026}) werden umgewandelt; ISO-Datumswerte ({@code 2026-12-31}) erkennt
 * {@link H2TableWriter}.
 */
final class CsvLoader {

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private static final Pattern INTEGER = Pattern.compile("-?\\d{1,18}");

    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("d.M.uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private static final DateTimeFormatter GERMAN_DATE_TIME = DateTimeFormatter.ofPattern("d.M.uuuu H:mm[:ss]")
            .withResolverStyle(ResolverStyle.STRICT);

    /** Liest die Datei als Tabelle mit dem Namen aus {@code file.table} bzw. dem Dateinamen. */
    Map<String, QueryResult> read(FileSource file) throws QueryException {
        if (file == null || file.path() == null) {
            throw new QueryException(tr("Ungültiger Dateipfad: %s", (Object) null));
        }
        Path path;
        try {
            path = Path.of(file.path());
        } catch (java.nio.file.InvalidPathException e) {
            throw new QueryException(tr("Ungültiger Dateipfad: %s", file.path()), e);
        }
        if (!Files.isRegularFile(path)) {
            throw new QueryException(tr("Datei nicht gefunden: %s", path));
        }
        String text;
        try {
            text = decode(Files.readAllBytes(path), file.charset());
        } catch (IOException e) {
            throw new QueryException(tr("CSV-Datei nicht lesbar: %s (%s)", path, e.getMessage()), e);
        }
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        char delimiter = delimiter(file.delimiter(), text);
        boolean decimalComma = file.decimalComma() != null ? file.decimalComma() : delimiter == ';';
        List<List<String>> records = parse(text, delimiter);
        if (records.isEmpty()) {
            throw new QueryException(tr("CSV-Datei ist leer: %s", path));
        }
        List<String> columns = records.getFirst();
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 1; i < records.size(); i++) {
            List<String> record = records.get(i);
            if (record.size() == 1 && record.getFirst().isBlank()) {
                continue; // Leerzeile
            }
            if (record.size() > columns.size()) {
                throw new QueryException(tr("CSV-Datei %s, Zeile %d: %d Werte, erwartet %d", path.getFileName(), i + 1,
                        record.size(), columns.size()));
            }
            List<Object> row = new ArrayList<>(columns.size());
            for (int c = 0; c < columns.size(); c++) {
                row.add(c < record.size() ? value(record.get(c), decimalComma) : null);
            }
            rows.add(row);
        }
        String table = file.table() != null && !file.table().isBlank() ? file.table() : baseName(path);
        return Map.of(table, new QueryResult(columns, rows));
    }

    /** Dateiname ohne Endung. */
    static String baseName(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Angegebener Zeichensatz, sonst UTF-8 und bei ungültigem UTF-8 windows-1252 (Excel unter Windows). */
    static String decode(byte[] bytes, String charset) throws QueryException {
        if (charset != null && !charset.isBlank()) {
            try {
                return new String(bytes, Charset.forName(charset.strip()));
            } catch (IllegalCharsetNameException | UnsupportedCharsetException e) {
                throw new QueryException(tr("Unbekannter Zeichensatz: %s", charset), e);
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, WINDOWS_1252);
        }
    }

    /** Angegebenes Trennzeichen, sonst das häufigste aus {@code ; , Tab |} in der ersten Zeile. */
    static char delimiter(String configured, String text) throws QueryException {
        if (configured != null && !configured.isEmpty()) {
            String d = configured.equals("\\t") || configured.equalsIgnoreCase("tab") ? "\t" : configured;
            if (d.length() != 1) {
                throw new QueryException(tr("Trennzeichen muss genau ein Zeichen sein: %s", configured));
            }
            return d.charAt(0);
        }
        int end = text.indexOf('\n');
        String first = end < 0 ? text : text.substring(0, end);
        char best = ';';
        long bestCount = 0;
        for (char c : new char[] {';', ',', '\t', '|'}) {
            long count = first.chars().filter(ch -> ch == c).count();
            if (count > bestCount) {
                best = c;
                bestCount = count;
            }
        }
        return best;
    }

    /** Zerlegt den Text in Datensätze (RFC 4180, beliebiges Trennzeichen). */
    static List<List<String>> parse(String text, char delimiter) throws QueryException {
        List<List<String>> records = new ArrayList<>();
        List<String> record = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean fieldStarted = false;
        int line = 1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    if (c == '\n') {
                        line++;
                    }
                    field.append(c);
                }
            } else if (c == '"' && field.toString().isBlank()) {
                field.setLength(0);
                quoted = true;
                fieldStarted = true;
            } else if (c == delimiter) {
                record.add(field.toString());
                field.setLength(0);
                fieldStarted = true;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                record.add(field.toString());
                records.add(record);
                record = new ArrayList<>();
                field.setLength(0);
                fieldStarted = false;
                line++;
            } else {
                field.append(c);
                fieldStarted = true;
            }
        }
        if (quoted) {
            throw new QueryException(tr("CSV: Anführungszeichen ab Zeile %d nicht geschlossen", line));
        }
        if (fieldStarted || !field.isEmpty() || !record.isEmpty()) {
            record.add(field.toString());
            records.add(record);
        }
        return records;
    }

    /** Wandelt einen Feldinhalt um: leer = {@code null}, Zahl, deutsches Datum, sonst Text. */
    static Object value(String raw, boolean decimalComma) {
        String s = raw.strip();
        if (s.isEmpty()) {
            return null;
        }
        if (INTEGER.matcher(s).matches()) {
            return Long.valueOf(s);
        }
        BigDecimal number = number(s, decimalComma);
        if (number != null) {
            return number;
        }
        if (s.length() <= 10 && s.indexOf('.') > 0) {
            try {
                return LocalDate.parse(s, GERMAN_DATE);
            } catch (DateTimeParseException e) {
                // kein Datum
            }
        } else if (s.indexOf('.') > 0 && s.indexOf(':') > 0) {
            try {
                return LocalDateTime.parse(s, GERMAN_DATE_TIME);
            } catch (DateTimeParseException e) {
                // kein Datum mit Uhrzeit
            }
        }
        return s;
    }

    /** Zahl mit Dezimalkomma ({@code -1.234,5}) bzw. -punkt ({@code -1,234.5}); {@code null}, wenn keine Zahl. */
    static BigDecimal number(String s, boolean decimalComma) {
        String group = decimalComma ? "\\." : ",";
        String decimal = decimalComma ? "," : "\\.";
        if (!s.matches("-?(\\d{1,3}(" + group + "\\d{3})+|\\d+)(" + decimal + "\\d+)?")) {
            return null;
        }
        String plain = s.replace(decimalComma ? "." : ",", "");
        return new BigDecimal(decimalComma ? plain.replace(',', '.') : plain);
    }
}
