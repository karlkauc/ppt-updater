package com.pptupdater.ui;

/** Seite, die ungespeicherte Änderungen haben kann (Rückfrage beim Schließen, „Alle speichern“). */
interface UnsavedChanges {

    boolean isDirty();

    /** Was ungespeichert ist, für die Rückfrage, z. B. „Datenquellen“ oder „Präsentation „X““. */
    String unsavedLabel();
}
