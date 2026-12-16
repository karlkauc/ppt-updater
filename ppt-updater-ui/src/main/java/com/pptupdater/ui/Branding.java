package com.pptupdater.ui;

import java.util.List;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

/** App-Icon in allen Größen (erzeugt von src/packaging/make-icons.py). */
final class Branding {

    /** Verfügbare Icon-Größen; JavaFX wählt für Fenster und Taskbar die passende. */
    static final List<Integer> ICON_SIZES = List.of(16, 20, 24, 32, 40, 48, 64, 128, 256);

    private Branding() {
    }

    static Image icon(int size) {
        return new Image(Branding.class.getResourceAsStream("icon-" + size + ".png"));
    }

    static List<Image> windowIcons() {
        return ICON_SIZES.stream().map(Branding::icon).toList();
    }

    /** Logo in der angegebenen Größe; aus dem 256-px-Bild verkleinert, damit es auch auf HiDPI scharf ist. */
    static ImageView logo(double size) {
        ImageView view = new ImageView(icon(256));
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setSmooth(true);
        view.setPreserveRatio(true);
        view.getStyleClass().add("app-logo");
        return view;
    }
}
