package com.pptupdater.core.document;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.library.ResolvedQuery;
import java.util.Map;

/** What a document needs for structural steps before filling (e.g. repeating slides per row). */
public interface Preparation {

    LoadedPresentation presentation();

    /** Run parameters. */
    Map<String, Object> parameters();

    /** Query of a binding (inline, from a file or from the library). */
    ResolvedQuery resolve(BindingConfig binding) throws ConfigException;

    /** Runs a query with the given parameters. */
    QueryResult run(ResolvedQuery query, Map<String, Object> parameters) throws QueryException;
}
