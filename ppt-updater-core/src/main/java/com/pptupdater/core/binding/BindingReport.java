package com.pptupdater.core.binding;

import java.util.ArrayList;
import java.util.List;

/** Sammelt Hinweise und Warnungen eines Bindings für das Protokoll. */
public final class BindingReport {

    private final List<String> warnings = new ArrayList<>();
    private final List<String> infos = new ArrayList<>();
    private final List<com.pptupdater.core.run.ValueOrigin> origins = new ArrayList<>();

    /** Herkunft eines eingesetzten Werts; jeder Platzhalter wird einmal festgehalten. */
    public void origin(String placeholder, String value, String origin) {
        if (origins.stream().noneMatch(o -> o.placeholder().equals(placeholder))) {
            origins.add(new com.pptupdater.core.run.ValueOrigin(placeholder, value, origin));
        }
    }

    public List<com.pptupdater.core.run.ValueOrigin> origins() {
        return List.copyOf(origins);
    }
    private final List<org.apache.poi.xslf.usermodel.XSLFSlide> removedSlides = new ArrayList<>();

    /** Folie, die am Ende des Laufs entfernt wird (Folien-Binding). */
    public void removeSlide(org.apache.poi.xslf.usermodel.XSLFSlide slide) {
        if (!removedSlides.contains(slide)) {
            removedSlides.add(slide);
        }
    }

    public List<org.apache.poi.xslf.usermodel.XSLFSlide> removedSlides() {
        return List.copyOf(removedSlides);
    }

    /** Folie und Zielposition (1-basiert) für das Verschieben am Ende des Laufs. */
    public record SlideMove(org.apache.poi.xslf.usermodel.XSLFSlide slide, int position) {
    }

    private final List<SlideMove> moves = new ArrayList<>();

    /** Folie, die am Ende des Laufs an eine andere Position wandert (Folien-Binding {@code move}). */
    public void moveSlide(org.apache.poi.xslf.usermodel.XSLFSlide slide, int position) {
        moves.add(new SlideMove(slide, position));
    }

    public List<SlideMove> moves() {
        return List.copyOf(moves);
    }

    public void warn(String message) {
        warnings.add(message);
    }

    public void info(String message) {
        infos.add(message);
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    public List<String> infos() {
        return List.copyOf(infos);
    }

    public boolean hasWarnings() {
        return !warnings.isEmpty();
    }
}
