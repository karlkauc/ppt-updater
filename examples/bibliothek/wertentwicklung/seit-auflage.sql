-- @title.de  Wertentwicklung seit Auflage
-- @title.en  Performance since inception
-- @desc.de   Täglicher Anteilswert (NAV) und Benchmark von der Auflage bis zum gewählten Tag, aufsteigend.
-- @desc.en   Daily net asset value (NAV) and benchmark from inception to the chosen day, ascending.
-- @source    fondsdaten
-- @tags      wertentwicklung, kurse, chart
-- @param  fonds      string  Fonds-ID | Fund ID
-- @param  bis        date    Letzter enthaltener Tag | Last day included
-- @column nav_date   date    Kursdatum | Price date
-- @column nav        number  Anteilswert | Net asset value
-- @column benchmark  number  Benchmark (gleiche Basis) | Benchmark (same base)

SELECT nav_date, nav, benchmark FROM fund_performance WHERE fund_id = :fonds AND nav_date <= :bis ORDER BY nav_date
