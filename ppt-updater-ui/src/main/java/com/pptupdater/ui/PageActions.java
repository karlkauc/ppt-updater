package com.pptupdater.ui;

/** Aktionen einer Seite, die über Tastenkürzel (wie in Office) ausgelöst werden können. */
interface PageActions {

    /** Strg+S: speichern; {@code false}, wenn es nichts zu speichern gibt. */
    default boolean save() {
        return false;
    }

    /** Strg+Enter: Präsentation bzw. Serie erzeugen; {@code false}, wenn nicht möglich. */
    default boolean run() {
        return false;
    }

    /** Strg+N: neues Element (Präsentation, Datenquelle) anlegen. */
    default boolean createNew() {
        return false;
    }

    /** Strg+D: gewähltes Element duplizieren. */
    default boolean duplicateSelected() {
        return false;
    }

    /** Entf in der Liste: gewähltes Element löschen. */
    default boolean deleteSelected() {
        return false;
    }

    /** Strg+Z (außerhalb von Textfeldern): letzte Änderung rückgängig machen. */
    default boolean undo() {
        return false;
    }

    /** Strg+Y: rückgängig gemachte Änderung wiederholen. */
    default boolean redo() {
        return false;
    }

    /** Strg+F: Suchfeld der Seite fokussieren; {@code false}, wenn es keines gibt. */
    default boolean find() {
        return false;
    }

    /** F2: gewähltes Element umbenennen (Fokus ins Namensfeld). */
    default boolean rename() {
        return false;
    }
}
