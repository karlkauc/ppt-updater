package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.deser.DeserializationProblemHandler;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * Formatversion der JSON-Dateien ({@code datasources.json}, {@code farben.json}, {@code bibliotheken.json},
 * Präsentationskonfigurationen). Jede gespeicherte Datei trägt {@code "formatVersion"} als erstes Feld.
 *
 * <p>Beim Lesen gilt: ohne Feld Version 1 (Dateien von vor der Einführung); ältere Versionen werden über
 * {@link Migration}-Schritte auf dem JSON-Baum auf den aktuellen Stand gebracht; neuere Versionen werden mit
 * verständlicher Meldung abgelehnt, statt Felder still zu verlieren.
 *
 * @param current    aktuelle Version, die geschrieben wird
 * @param migrations Schritte von Version {@code from} auf {@code from + 1}
 */
public record ConfigFormat(int current, List<Migration> migrations) {

    /** Name des Felds in den Dateien. */
    public static final String FIELD = "formatVersion";

    /** Aktuelle Formatversion. */
    public static final int CURRENT = 1;

    /** Format dieser Programmversion. */
    public static final ConfigFormat DEFAULT = new ConfigFormat(CURRENT, List.of());

    /**
     * Ein Umstellungsschritt.
     *
     * @param type   Dateiart (Record-Typ), für die der Schritt gilt
     * @param from   Ausgangsversion; das Ergebnis hat Version {@code from + 1}
     * @param action ändert den Baum an Ort und Stelle
     */
    public record Migration(Class<?> type, int from, java.util.function.Consumer<ObjectNode> action) {
        public Migration {
            Objects.requireNonNull(type);
            Objects.requireNonNull(action);
        }
    }

    public ConfigFormat {
        migrations = List.copyOf(migrations);
    }

    /**
     * Liest die Version eines eingelesenen Dokuments.
     *
     * @throws ConfigException bei ungültigem Wert oder einer Version, die neuer ist als {@link #current()}
     */
    public int versionOf(JsonNode tree, String source) throws ConfigException {
        JsonNode node = tree == null ? null : tree.get(FIELD);
        if (node == null || node.isNull()) {
            return 1;
        }
        if (!node.canConvertToExactIntegral() || node.asInt() < 1) {
            throw new ConfigException(source, List.of(tr("Ungültige Formatversion '%s' (erwartet: ganze Zahl ab 1)",
                    node.asText())));
        }
        int version = node.asInt();
        if (version > current) {
            throw new ConfigException(source, List.of(tr("Datei wurde mit einer neueren Version von PPT Updater"
                    + " erstellt (Format %d, unterstützt bis %d); bitte PPT Updater aktualisieren", version, current)));
        }
        return version;
    }

    /** Bringt ein Dokument der Version {@code version} auf den aktuellen Stand. */
    public ObjectNode migrate(ObjectNode tree, Class<?> type, int version) {
        for (int v = version; v < current; v++) {
            int from = v;
            migrations.stream().filter(m -> m.type() == type && m.from() == from)
                    .forEach(m -> m.action().accept(tree));
        }
        tree.put(FIELD, current);
        return tree;
    }

    /** Baum zum Speichern: {@code formatVersion} als erstes Feld, danach die Felder des Werts. */
    public ObjectNode toTree(ObjectMapper mapper, Object value) {
        ObjectNode result = mapper.createObjectNode();
        result.put(FIELD, current);
        JsonNode body = mapper.valueToTree(value);
        if (body instanceof ObjectNode object) {
            object.remove(FIELD);
            result.setAll(object);
        }
        return result;
    }

    /** Lässt {@code formatVersion} auf oberster Ebene beim Einlesen in die Records zu. */
    static final class FieldHandler extends DeserializationProblemHandler {
        @Override
        public boolean handleUnknownProperty(DeserializationContext ctxt, JsonParser p, JsonDeserializer<?> deserializer,
                                             Object beanOrClass, String propertyName) throws IOException {
            var context = p.getParsingContext();
            boolean topLevel = context != null && context.getParent() != null && context.getParent().inRoot();
            if (FIELD.equals(propertyName) && topLevel) {
                p.skipChildren();
                return true;
            }
            return false;
        }
    }
}
