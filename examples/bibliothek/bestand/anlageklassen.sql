-- @title.de  Aufteilung nach Anlageklassen
-- @title.en  Breakdown by asset class
-- @desc.de   Anteil jeder Anlageklasse am Fondsvermögen zum Stichtag (Ring- oder Kreisdiagramm).
-- @desc.en   Share of each asset class in fund assets as of the reporting date (doughnut or pie chart).
-- @source    fondsdaten
-- @tags      bestand, aufteilung, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column asset_class  string  Anlageklasse | Asset class
-- @column share        number  Anteil am Fondsvermögen | Share of fund assets

SELECT asset_class, share FROM fund_allocation WHERE fund_id = :fundId AND as_of = :stichtag ORDER BY sort_order
