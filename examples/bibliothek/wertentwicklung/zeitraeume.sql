-- @title.de  Wertentwicklung je Zeitraum
-- @title.en  Performance by period
-- @desc.de   Renditen je Anteilsklasse über 1 und 3 Monate, seit Jahresbeginn, 1 Jahr und seit Auflage (auch p. a.).
-- @desc.en   Returns per share class over 1 and 3 months, year to date, 1 year and since inception (also p. a.).
-- @source    fondsdaten
-- @tags      wertentwicklung, performance, tabelle
-- @param  fundId      string  Fonds-ID | Fund ID
-- @param  stichtag    date    Stichtag | Reporting date
-- @column label       string  Anteilsklasse bzw. Benchmark | Share class or benchmark
-- @column start_date  date    Auflagedatum | Inception date
-- @column r_1m        number  Rendite 1 Monat | 1-month return
-- @column r_3m        number  Rendite 3 Monate | 3-month return
-- @column r_ytd       number  Rendite seit Jahresbeginn | Year-to-date return
-- @column r_1y        number  Rendite 1 Jahr | 1-year return
-- @column r_since     number  Rendite seit Auflage | Return since inception
-- @column r_since_pa  number  Rendite seit Auflage p. a. | Return since inception p. a.

SELECT label, start_date, r_1m, r_3m, r_ytd, r_1y, r_since, r_since_pa FROM fund_period_return WHERE fund_id = :fundId
AND as_of = :stichtag ORDER BY sort_order
