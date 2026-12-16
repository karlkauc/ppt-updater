package com.pptupdater.ui;

import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/** Icons from the Feather set. */
final class Icons {

    private Icons() {
    }

    static FontIcon of(Ikon ikon) {
        return new FontIcon(ikon);
    }

    static FontIcon of(Ikon ikon, int size) {
        FontIcon icon = new FontIcon(ikon);
        icon.setIconSize(size);
        return icon;
    }
}
