-- @title.de  Fonds und Benchmark indexiert
-- @title.en  Fund and benchmark indexed
-- @desc.de   Indexwerte (Basis 100) von Fonds, Benchmark und Peergroup in langer Form: eine Zeile je Tag und
--            Reihe, Reihen in der Reihenfolge der Quelle.
-- @desc.en   Index values (base 100) of fund, benchmark and peer group in long form: one row per day and series,
--            series in the order of the source.
-- @source    fondsdaten
-- @tags      wertentwicklung, benchmark, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column value_date   date    Datum | Date
-- @column series_name  string  Reihe (Fonds, Benchmark, Peergroup) | Series (fund, benchmark, peer group)
-- @column index_value  number  Indexwert | Index value

SELECT value_date, series_name, index_value FROM fund_comparison WHERE fund_id = :fundId AND value_date <= :stichtag
ORDER BY value_date
