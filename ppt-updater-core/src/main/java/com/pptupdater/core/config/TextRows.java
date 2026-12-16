package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Wie ein Text-Binding mehrere Ergebniszeilen verwendet. */
public enum TextRows {

    /** Nur die erste Zeile (Standard). */
    @JsonProperty("first")
    FIRST,

    /** Jeder Absatz mit Spalten-Platzhaltern wird je Zeile wiederholt (z. B. Aufzählung). */
    @JsonProperty("paragraphs")
    PARAGRAPHS
}
