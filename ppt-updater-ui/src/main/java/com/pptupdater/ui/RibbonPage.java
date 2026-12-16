package com.pptupdater.ui;

import java.util.List;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** Page with its own tab in the ribbon and text for the status bar. */
interface RibbonPage {

    /** Groups of the tab of this page (always the same objects). */
    List<RibbonGroup> ribbonGroups();

    /** Contextual tabs that currently apply (e.g. "Binding Tools" in the Bindings tab). */
    default ObservableList<Ribbon.Tab> contextualTabs() {
        return FXCollections.emptyObservableList();
    }

    /** Text on the left of the status bar, e.g. "Ready" or "Unsaved changes". */
    default ObservableValue<String> status() {
        return new SimpleStringProperty(StatusBar.ready());
    }

    /** Text in the middle of the status bar, e.g. the selected presentation. */
    default ObservableValue<String> detail() {
        return new SimpleStringProperty("");
    }
}
