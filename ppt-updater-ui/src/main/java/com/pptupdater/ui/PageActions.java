package com.pptupdater.ui;

/** Actions of a page that can be triggered by keyboard shortcuts (as in Office). */
interface PageActions {

    /** Ctrl+S: save; {@code false} if there is nothing to save. */
    default boolean save() {
        return false;
    }

    /** Ctrl+Enter: create the presentation or series; {@code false} if not possible. */
    default boolean run() {
        return false;
    }

    /** Ctrl+N: create a new element (presentation, data source). */
    default boolean createNew() {
        return false;
    }

    /** Ctrl+D: duplicate the selected element. */
    default boolean duplicateSelected() {
        return false;
    }

    /** Del in the list: delete the selected element. */
    default boolean deleteSelected() {
        return false;
    }

    /** Ctrl+Z (outside text fields): undo the last change. */
    default boolean undo() {
        return false;
    }

    /** Ctrl+Y: redo the undone change. */
    default boolean redo() {
        return false;
    }

    /** Ctrl+F: focus the search field of the page; {@code false} if there is none. */
    default boolean find() {
        return false;
    }

    /** F2: rename the selected element (focus in the name field). */
    default boolean rename() {
        return false;
    }
}
