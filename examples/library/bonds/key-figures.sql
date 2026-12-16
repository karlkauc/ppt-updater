-- @title.de  Kennzahlen des Anleihenteils
-- @title.en  Key figures of the bond portfolio
-- @desc.de   Rendite, Duration, Kupon, Rating usw. des Anleihenteils als fertig formatierter Text.
-- @desc.en   Yield, duration, coupon, rating etc. of the bond portfolio as formatted text.
-- @source    funddata
-- @tags      bonds, key-figures, table
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  asOfDate   date    Stichtag | Reporting date
-- @column label       string  Kennzahl | Key figure
-- @column value_text  string  Wert (formatiert) | Value (formatted)

SELECT label, value_text FROM fund_bond_kpi WHERE fund_id = :fundId AND as_of = :asOfDate ORDER BY sort_order
