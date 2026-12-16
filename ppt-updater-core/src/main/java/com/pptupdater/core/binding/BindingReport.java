package com.pptupdater.core.binding;

import java.util.ArrayList;
import java.util.List;

/** Collects notes and warnings of a binding for the report. */
public final class BindingReport {

    private final List<String> warnings = new ArrayList<>();
    private final List<String> infos = new ArrayList<>();
    private final List<com.pptupdater.core.run.ValueOrigin> origins = new ArrayList<>();

    /** Origin of an inserted value; every placeholder is recorded once. */
    public void origin(String placeholder, String value, String origin) {
        if (origins.stream().noneMatch(o -> o.placeholder().equals(placeholder))) {
            origins.add(new com.pptupdater.core.run.ValueOrigin(placeholder, value, origin));
        }
    }

    public List<com.pptupdater.core.run.ValueOrigin> origins() {
        return List.copyOf(origins);
    }
    private final List<org.apache.poi.xslf.usermodel.XSLFSlide> removedSlides = new ArrayList<>();

    /** Slide that is removed at the end of the run (slide binding). */
    public void removeSlide(org.apache.poi.xslf.usermodel.XSLFSlide slide) {
        if (!removedSlides.contains(slide)) {
            removedSlides.add(slide);
        }
    }

    public List<org.apache.poi.xslf.usermodel.XSLFSlide> removedSlides() {
        return List.copyOf(removedSlides);
    }

    /** Slide and target position (1-based) for moving at the end of the run. */
    public record SlideMove(org.apache.poi.xslf.usermodel.XSLFSlide slide, int position) {
    }

    private final List<SlideMove> moves = new ArrayList<>();

    /** Slide that moves to another position at the end of the run (slide binding {@code move}). */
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
