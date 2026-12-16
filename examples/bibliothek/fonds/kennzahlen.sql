-- @title.de  Kennzahlen eines Fonds
-- @title.en  Key figures of a fund
-- @desc.de   Monats- und Jahreswerte der Kennzahlen (Volatilität, Sharpe Ratio, Max. Drawdown …) zum Stichtag, in
--            der Reihenfolge des Factsheets.
-- @desc.en   Monthly and year-to-date key figures (volatility, Sharpe ratio, max. drawdown …) as of the reporting
--            date, in factsheet order.
-- @source    fondsdaten
-- @tags      kennzahlen, factsheet
-- @param  fundId       string  Fonds-ID | Fund ID
-- @param  stichtag     date    Stichtag | Reporting date
-- @column label        string  Kennzahl | Key figure
-- @column value_month  number  Wert im Monat | Value for the month
-- @column value_ytd    number  Wert seit Jahresbeginn | Year-to-date value

SELECT label, value_month, value_ytd FROM fund_kpi WHERE fund_id = :fundId AND as_of = :stichtag ORDER BY sort_order
