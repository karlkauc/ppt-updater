package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import java.util.Objects;
import javafx.application.Application;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;

/**
 * Hell/Dunkel-Design im Stil von Microsoft Office: AtlantaFX Primer Light bzw. Dark mit Office-Farben
 * ({@code office-light.css} bzw. {@code office-dark.css}, Akzent PowerPoint-Orangerot). Beide werden zu einem
 * Stylesheet zusammengefügt und als Standard-Stylesheet gesetzt, damit auch Dialoge, Menüs und Tooltips die
 * Office-Farben bekommen. Im Modus SYSTEM folgt die App der Einstellung des
 * Betriebssystems (unter Windows „Standard-App-Modus“), auch wenn sie sich während des Betriebs ändert.
 */
final class ThemeManager {

    /** Gewählter Modus. */
    enum Mode {
        SYSTEM, LIGHT, DARK;

        /** Beschriftung in der Sprache der Oberfläche. */
        String label() {
            return switch (this) {
                case SYSTEM -> tr("Wie Windows");
                case LIGHT -> tr("Hell");
                case DARK -> tr("Dunkel");
            };
        }
    }

    private final AppSettings settings;
    private final ObjectProperty<Mode> mode = new SimpleObjectProperty<>();
    private final ObjectProperty<Boolean> dark = new SimpleObjectProperty<>(false);
    private final ChangeListener<ColorScheme> systemListener = (o, a, scheme) -> apply();

    /** Benutzereinstellungen (auch für die Optionen, z. B. die Sprache). */
    AppSettings settings() {
        return settings;
    }

    ThemeManager(AppSettings settings) {
        this.settings = Objects.requireNonNull(settings);
        mode.set(settings.theme());
        Platform.getPreferences().colorSchemeProperty().addListener(systemListener);
        mode.addListener((o, a, m) -> {
            settings.setTheme(m);
            apply();
        });
        apply();
    }

    ObjectProperty<Mode> modeProperty() {
        return mode;
    }

    /** true, wenn gerade das dunkle Design aktiv ist. */
    ObjectProperty<Boolean> darkProperty() {
        return dark;
    }

    /** Wirksames Design für einen Modus und die Systemeinstellung. */
    static boolean isDark(Mode mode, ColorScheme system) {
        return switch (mode) {
            case LIGHT -> false;
            case DARK -> true;
            case SYSTEM -> system == ColorScheme.DARK;
        };
    }

    private void apply() {
        boolean useDark = isDark(mode.get(), Platform.getPreferences().getColorScheme());
        Application.setUserAgentStylesheet(userAgentStylesheet(useDark));
        dark.set(useDark);
    }

    private static final String[] STYLESHEETS = new String[2];

    /** Zusammengefügtes Stylesheet (Primer + Office-Farben) als data-URI; einmal je Variante erzeugt. */
    static synchronized String userAgentStylesheet(boolean dark) {
        int index = dark ? 1 : 0;
        if (STYLESHEETS[index] == null) {
            String primer = dark ? new PrimerDark().getUserAgentStylesheet()
                    : new PrimerLight().getUserAgentStylesheet();
            String css = read(PrimerLight.class, primer) + "\n" + read(ThemeManager.class,
                    dark ? "office-dark.css" : "office-light.css");
            STYLESHEETS[index] = "data:text/css;base64," + java.util.Base64.getEncoder()
                    .encodeToString(css.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return STYLESHEETS[index];
    }

    private static String read(Class<?> anchor, String resource) {
        try (java.io.InputStream in = anchor.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Stylesheet fehlt: " + resource);
            }
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    void dispose() {
        Platform.getPreferences().colorSchemeProperty().removeListener(systemListener);
    }
}
