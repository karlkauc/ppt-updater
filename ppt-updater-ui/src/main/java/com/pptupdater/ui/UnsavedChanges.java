package com.pptupdater.ui;

/** Page that can have unsaved changes (question when closing, "Save all"). */
interface UnsavedChanges {

    boolean isDirty();

    /** What is unsaved, for the question, e.g. "Data sources" or "Presentation "X"". */
    String unsavedLabel();
}
