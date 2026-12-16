-- @title.de  Wertentwicklung über ein Jahr
-- @title.en  Performance over one year
-- @desc.de   Anteilswert (Klasse A) und Benchmark je Handelstag im letzten Jahr bis zum Stichtag, beide auf 100 zu
--            Beginn indexiert.
-- @desc.en   Net asset value (class A) and benchmark per trading day over the last year up to the reporting date,
--            both indexed to 100 at the start.
-- @source    fondsdaten
-- @tags      wertentwicklung, kurse, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column nav_date   date    Kursdatum | Price date
-- @column nav        number  Anteilswert, indexiert | Net asset value, indexed
-- @column benchmark  number  Benchmark, indexiert | Benchmark, indexed

SELECT p.nav_date, p.nav / FIRST_VALUE(p.nav) OVER (ORDER BY p.nav_date) * 100 AS nav,
       p.benchmark / FIRST_VALUE(p.benchmark) OVER (ORDER BY p.nav_date) * 100 AS benchmark
FROM fund_performance p
JOIN fund_period_return r ON r.fund_id = p.fund_id AND r.as_of = :stichtag AND r.share_class = 'A'
WHERE p.fund_id = :fundId AND p.nav_date >= r.from_1y AND p.nav_date <= :stichtag
ORDER BY p.nav_date
