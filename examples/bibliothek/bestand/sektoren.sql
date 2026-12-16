-- @title.de  Sektoren gegen Benchmark
-- @title.en  Sectors against benchmark
-- @desc.de   Gewicht je Branche (Aktien) bzw. Anleiheart im Fonds und in der Benchmark (Balkendiagramm).
-- @desc.en   Weight per sector (equities) or bond type in the fund and in the benchmark (bar chart).
-- @source    fondsdaten
-- @tags      bestand, aufteilung, benchmark, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column sector            string  Sektor | Sector
-- @column fund_weight       number  Gewicht im Fonds | Weight in the fund
-- @column benchmark_weight  number  Gewicht in der Benchmark | Weight in the benchmark

SELECT sector, fund_weight, benchmark_weight FROM fund_sector WHERE fund_id = :fundId AND as_of = :stichtag
ORDER BY sort_order
