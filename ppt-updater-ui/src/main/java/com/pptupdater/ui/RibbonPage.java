package com.pptupdater.ui;

import java.util.List;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** Seite mit eigener Registerkarte im Menüband und Text für die Statusleiste. */
interface RibbonPage {

    /** Gruppen der Registerkarte dieser Seite (immer dieselben Objekte). */
    List<RibbonGroup> ribbonGroups();

    /** Kontextbezogene Registerkarten, die gerade gelten (z. B. „Bindingtools“ im Reiter Bindings). */
    default ObservableList<Ribbon.Tab> contextualTabs() {
        return FXCollections.emptyObservableList();
    }

    /** Text links in der Statusleiste, z. B. „Bereit“ oder „Ungespeicherte Änderungen“. */
    default ObservableValue<String> status() {
        return new SimpleStringProperty(StatusBar.ready());
    }

    /** Text in der Mitte der Statusleiste, z. B. die gewählte Präsentation. */
    default ObservableValue<String> detail() {
        return new SimpleStringProperty("");
    }
}
