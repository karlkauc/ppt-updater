-- @title.de  Monatsrenditen
-- @title.en  Monthly returns
-- @desc.de   Rendite von Fonds und Benchmark je Monat bis zum Stichtag, mit Jahr und Monatsname für
--            zweistufige Kategorien.
-- @desc.en   Return of fund and benchmark per month up to the reporting date, with year and month name for
--            two-level categories.
-- @source    fondsdaten
-- @tags      wertentwicklung, performance, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column year_no           number  Jahr | Year
-- @column month_name        string  Monatsname | Month name
-- @column fund_return       number  Rendite Fonds | Fund return
-- @column benchmark_return  number  Rendite Benchmark | Benchmark return

SELECT year_no, month_name, fund_return, benchmark_return FROM fund_monthly_return WHERE fund_id = :fundId AND
month_end <= :stichtag ORDER BY month_end
