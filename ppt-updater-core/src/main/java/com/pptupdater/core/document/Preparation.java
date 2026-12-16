package com.pptupdater.core.document;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.library.ResolvedQuery;
import java.util.Map;

/** Was ein Dokument für Strukturschritte vor dem Befüllen braucht (z. B. Folien je Zeile vervielfältigen). */
public interface Preparation {

    LoadedPresentation presentation();

    /** Laufparameter. */
    Map<String, Object> parameters();

    /** Abfrage eines Bindings (direkt, aus Datei oder Bibliothek). */
    ResolvedQuery resolve(BindingConfig binding) throws ConfigException;

    /** Führt eine Abfrage mit den gegebenen Parametern aus. */
    QueryResult run(ResolvedQuery query, Map<String, Object> parameters) throws QueryException;
}
