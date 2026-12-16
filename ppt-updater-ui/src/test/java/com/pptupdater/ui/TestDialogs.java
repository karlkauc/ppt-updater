package com.pptupdater.ui;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/** Rückfragen mit vorgegebenen Antworten; protokolliert alle Fragen. */
final class TestDialogs implements Dialogs {

    final List<String> questions = new ArrayList<>();
    boolean confirmAnswer = true;
    SaveChoice saveAnswer = SaveChoice.DONT_SAVE;
    final Deque<String> textAnswers = new ArrayDeque<>();
    final Deque<Path> fileAnswers = new ArrayDeque<>();
    final Deque<String> passwordAnswers = new ArrayDeque<>();
    /** Antworten auf „Abfrage aus der Bibliothek wählen“: Referenz oder ID; leer = abgebrochen. */
    final Deque<String> libraryAnswers = new ArrayDeque<>();
    /** Antwort auf „In Bibliothek übernehmen“: ergänzt den Vorschlag; {@code null} = abgebrochen. */
    java.util.function.UnaryOperator<com.pptupdater.core.library.LibraryQuery> adoptAnswer = q -> null;
    /** Meldungen des Übernehmen-Dialogs zum zuletzt beantworteten Vorschlag. */
    List<String> adoptProblems = List.of();
    /** Antwort auf „Bibliotheken verwalten“: ändert die Liste; {@code null} = abgebrochen. */
    java.util.function.UnaryOperator<com.pptupdater.core.library.LibrariesConfig> librariesAnswer = c -> null;

    @Override
    public boolean confirm(String title, String text, String confirmLabel) {
        questions.add(title + " | " + text);
        return confirmAnswer;
    }

    @Override
    public void inform(String title, String text) {
        questions.add(title + " | " + text);
    }

    @Override
    public SaveChoice askSave(String question, String text) {
        questions.add(question + " | " + text);
        return saveAnswer;
    }

    @Override
    public Optional<String> askText(String title, String label, String initial) {
        questions.add(title);
        return Optional.ofNullable(textAnswers.poll());
    }

    @Override
    public Optional<Path> chooseFile(String title, String description, String... patterns) {
        questions.add(title);
        return Optional.ofNullable(fileAnswers.poll());
    }

    @Override
    public Optional<String> askPassword(String title, String label) {
        questions.add(title);
        return Optional.ofNullable(passwordAnswers.poll());
    }

    /** Speichern: vorgegebene Antwort oder, wenn keine vorgegeben ist, der vorgeschlagene Pfad. */
    @Override
    public Optional<Path> chooseSaveFile(String title, Path initial, String description, String... patterns) {
        questions.add(title + " | " + initial.getFileName());
        Path answer = fileAnswers.poll();
        return Optional.of(answer != null ? answer : initial);
    }

    @Override
    public Optional<com.pptupdater.core.library.LibraryQuery> chooseLibraryQuery(
            List<com.pptupdater.core.library.LibraryQuery> queries, com.pptupdater.core.library.LibraryQuery current) {
        questions.add("Abfrage aus der Bibliothek wählen | " + (current == null ? "" : current.ref()));
        String answer = libraryAnswers.poll();
        return answer == null ? Optional.empty() : queries.stream()
                .filter(q -> q.ref().equals(answer) || q.id().equals(answer)).findFirst();
    }

    @Override
    public Optional<com.pptupdater.core.library.LibraryQuery> adoptLibraryQuery(LibraryAdoption adoption) {
        var draft = adoption.draft();
        questions.add("In Bibliothek übernehmen | " + draft.library() + ":" + draft.id() + " "
                + draft.parameters().stream().map(p -> p.name() + " " + p.type()).toList());
        var answer = adoptAnswer.apply(draft);
        if (answer == null) {
            return Optional.empty();
        }
        var located = adoption.locate(answer);
        adoptProblems = adoption.problems(located);
        return adoptProblems.isEmpty() ? Optional.of(located) : Optional.empty();
    }

    @Override
    public Optional<com.pptupdater.core.library.LibrariesConfig> editLibraries(
            com.pptupdater.core.library.LibrariesConfig config, Path baseDir) {
        questions.add("Bibliotheken verwalten | " + config.libraries().stream()
                .map(com.pptupdater.core.library.LibraryConfig::id).toList());
        return Optional.ofNullable(librariesAnswer.apply(config)).filter(c -> c.problems().isEmpty());
    }
}
