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
 * Light/dark theme in the style of Microsoft Office: AtlantaFX Primer Light or Dark with Office colors
 * ({@code office-light.css} or {@code office-dark.css}, accent PowerPoint orange-red). Both are merged into one
 * stylesheet and set as the user agent stylesheet so that dialogs, menus and tooltips also get the
 * Office colors. In SYSTEM mode the app follows the setting of the
 * operating system (on Windows "Default app mode"), also when it changes while running.
 */
final class ThemeManager {

    /** Selected mode. */
    enum Mode {
        SYSTEM, LIGHT, DARK;

        /** Label in the language of the user interface. */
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

    /** User preferences (also for the options, e.g. the language). */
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

    /** true if the dark theme is currently active. */
    ObjectProperty<Boolean> darkProperty() {
        return dark;
    }

    /** Effective theme for a mode and the system setting. */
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

    /** Merged stylesheet (Primer + Office colors) as a data URI; created once per variant. */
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
