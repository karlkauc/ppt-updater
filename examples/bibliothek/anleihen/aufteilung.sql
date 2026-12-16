-- @title.de  Aufteilung des Anleihenteils
-- @title.en  Breakdown of the bond portfolio
-- @desc.de   Anteile des Anleihenteils nach Rating, Restlaufzeit oder Währung zum Stichtag; welche Aufteilung, legt
--            der Parameter dimension fest.
-- @desc.en   Shares of the bond portfolio by rating, remaining maturity or currency as of the reporting date; the
--            parameter dimension selects the breakdown.
-- @source    fondsdaten
-- @tags      anleihen, aufteilung, chart
-- @param  fundId     string           Fonds-ID | Fund ID
-- @param  stichtag   date             Stichtag | Reporting date
-- @param  dimension  string = rating  rating, laufzeit oder waehrung | rating, laufzeit or waehrung
-- @column bucket     string           Rating, Laufzeitband bzw. Währung | Rating, maturity band or currency
-- @column share      number           Anteil am Anleihenteil | Share of the bond portfolio

SELECT bucket, share FROM fund_bond_breakdown WHERE fund_id = :fundId AND as_of = :stichtag AND dimension = :dimension
ORDER BY sort_order
