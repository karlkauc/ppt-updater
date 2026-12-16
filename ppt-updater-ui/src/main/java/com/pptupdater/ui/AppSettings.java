package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import java.nio.file.Path;
import java.util.Optional;
import java.util.prefs.Preferences;

/** Benutzereinstellungen (unter Windows in der Registry unter HKCU). */
public final class AppSettings {

    private static final String WORKSPACE = "workspace";
    static final int MAX_RECENT = 5;

    private final Preferences prefs;

    public AppSettings() {
        this(Preferences.userRoot().node("com/pptupdater/ui"));
    }

    public AppSettings(Preferences prefs) {
        this.prefs = prefs;
    }

    /** Zuletzt verwendetes Arbeitsverzeichnis. */
    public Optional<Path> workspace() {
        String value = prefs.get(WORKSPACE, null);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(Path.of(value));
    }

    public void setWorkspace(Path dir) {
        prefs.put(WORKSPACE, dir.toAbsolutePath().toString());
        java.util.List<String> recent = new java.util.ArrayList<>(recentWorkspaces().stream().map(Path::toString)
                .toList());
        recent.remove(dir.toAbsolutePath().toString());
        recent.addFirst(dir.toAbsolutePath().toString());
        prefs.put("recentWorkspaces", String.join("\n", recent.subList(0, Math.min(MAX_RECENT, recent.size()))));
    }

    /** Zuletzt verwendete Arbeitsverzeichnisse, neueste zuerst (höchstens fünf). */
    public java.util.List<Path> recentWorkspaces() {
        String value = prefs.get("recentWorkspaces", "");
        return value.isBlank() ? java.util.List.of()
                : java.util.Arrays.stream(value.split("\n")).filter(s -> !s.isBlank()).map(Path::of).toList();
    }

    public void clearWorkspace() {
        prefs.remove(WORKSPACE);
    }

    /** Gemerkter Fensterzustand oder leer beim ersten Start. */
    public Optional<WindowState> window() {
        double w = prefs.getDouble("window.width", -1);
        if (w <= 0) {
            return Optional.empty();
        }
        return Optional.of(new WindowState(prefs.getDouble("window.x", 0), prefs.getDouble("window.y", 0), w,
                prefs.getDouble("window.height", WindowState.DEFAULT_HEIGHT), prefs.getBoolean("window.maximized",
                        false)));
    }

    public void setWindow(WindowState state) {
        prefs.putDouble("window.x", state.x());
        prefs.putDouble("window.y", state.y());
        prefs.putDouble("window.width", state.width());
        prefs.putDouble("window.height", state.height());
        prefs.putBoolean("window.maximized", state.maximized());
    }

    /** Gemerkte Teilerposition einer Seite (Breite der Liste), sonst {@code fallback}. */
    public double divider(String page, double fallback) {
        return prefs.getDouble("divider." + page, fallback);
    }

    public void setDivider(String page, double position) {
        prefs.putDouble("divider." + page, position);
    }

    /** Gemerkte Größe (z. B. Höhe eines SQL-Felds), sonst {@code fallback}. */
    public double size(String key, double fallback) {
        return prefs.getDouble("size." + key, fallback);
    }

    public void setSize(String key, double value) {
        prefs.putDouble("size." + key, value);
    }

    /** Design: wie Windows, hell oder dunkel. */
    public ThemeManager.Mode theme() {
        try {
            return ThemeManager.Mode.valueOf(prefs.get("theme", ThemeManager.Mode.SYSTEM.name()));
        } catch (IllegalArgumentException e) {
            return ThemeManager.Mode.SYSTEM;
        }
    }

    public void setTheme(ThemeManager.Mode mode) {
        prefs.put("theme", mode.name());
    }

    /** Sprache der Oberfläche (wird beim Umschalten sofort übernommen). */
    public I18n.Language language() {
        try {
            return I18n.Language.valueOf(prefs.get("language", I18n.Language.SYSTEM.name()));
        } catch (IllegalArgumentException e) {
            return I18n.Language.SYSTEM;
        }
    }

    public void setLanguage(I18n.Language language) {
        prefs.put("language", language.name());
    }

    /** Zuletzt ausgewählte Präsentation (ID). */
    public Optional<String> lastPresentation() {
        return Optional.ofNullable(prefs.get("lastPresentation", null));
    }

    public void setLastPresentation(String id) {
        prefs.put("lastPresentation", id);
    }

    /** Zuletzt verwendeter Wert eines Laufparameters je Präsentation. */
    public Optional<String> lastParameter(String presentationId, String name) {
        return Optional.ofNullable(prefs.node("parameter").node(presentationId).get(name, null));
    }

    public void setLastParameter(String presentationId, String name, String value) {
        prefs.node("parameter").node(presentationId).put(name, value);
    }

    /** Vergisst die zuletzt verwendeten Laufparameter einer Präsentation; danach gelten ihre Vorschlagswerte. */
    public void clearLastParameters(String presentationId) {
        try {
            Preferences parameters = prefs.node("parameter");
            if (parameters.nodeExists(presentationId)) {
                parameters.node(presentationId).removeNode();
            }
        } catch (java.util.prefs.BackingStoreException e) {
            // Einstellungen nicht erreichbar: dann bleiben die alten Werte, die Demo lässt sich trotzdem anlegen
        }
    }

    /** Menüband reduziert (nur Registerkarten sichtbar). */
    public boolean ribbonCollapsed() {
        return prefs.getBoolean("ribbon.collapsed", false);
    }

    public void setRibbonCollapsed(boolean collapsed) {
        prefs.putBoolean("ribbon.collapsed", collapsed);
    }
}
