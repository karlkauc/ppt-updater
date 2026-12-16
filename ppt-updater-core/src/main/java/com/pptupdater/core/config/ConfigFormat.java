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
 * Format version of the JSON files ({@code datasources.json}, {@code colors.json}, {@code libraries.json},
 * presentation configurations). Every saved file has {@code "formatVersion"} as its first field.
 *
 * <p>When reading: without the field, version 1 (files from before it was introduced); older versions are brought
 * up to date by {@link Migration} steps on the JSON tree; newer versions are rejected with an
 * understandable message instead of silently losing fields.
 *
 * @param current    current version that is written
 * @param migrations steps from version {@code from} to {@code from + 1}
 */
public record ConfigFormat(int current, List<Migration> migrations) {

    /** Name of the field in the files. */
    public static final String FIELD = "formatVersion";

    /** Current format version. */
    public static final int CURRENT = 1;

    /** Format of this program version. */
    public static final ConfigFormat DEFAULT = new ConfigFormat(CURRENT, List.of());

    /**
     * A migration step.
     *
     * @param type   kind of file (record type) the step applies to
     * @param from   source version; the result has version {@code from + 1}
     * @param action changes the tree in place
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
     * Reads the version of a parsed document.
     *
     * @throws ConfigException for an invalid value or a version newer than {@link #current()}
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

    /** Brings a document of version {@code version} up to date. */
    public ObjectNode migrate(ObjectNode tree, Class<?> type, int version) {
        for (int v = version; v < current; v++) {
            int from = v;
            migrations.stream().filter(m -> m.type() == type && m.from() == from)
                    .forEach(m -> m.action().accept(tree));
        }
        tree.put(FIELD, current);
        return tree;
    }

    /** Tree for saving: {@code formatVersion} as the first field, then the fields of the value. */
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

    /** Allows {@code formatVersion} at the top level when reading into the records. */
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
