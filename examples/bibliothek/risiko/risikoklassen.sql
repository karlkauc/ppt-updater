-- @title.de  Aufteilung nach Risikoklassen
-- @title.en  Breakdown by risk class
-- @desc.de   Anteil des Fondsvermögens je Risikoklasse zum Stichtag, in der Reihenfolge der Quelle (von sehr
--            niedrig bis sehr hoch); die Anteile ergeben zusammen 100 %.
-- @desc.en   Share of fund assets per risk class as of the reporting date, in the order of the source (from very
--            low to very high); the shares add up to 100 %.
-- @source    fondsdaten
-- @tags      risiko, aufteilung, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column risk_class  string  Risikoklasse | Risk class
-- @column share       number  Anteil am Fondsvermögen | Share of fund assets

SELECT risk_class, share FROM risk_allocation WHERE fund_id = :fundId AND as_of = :stichtag
