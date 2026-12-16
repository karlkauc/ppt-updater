-- @title.de  Anlageklassen im Zeitablauf
-- @title.en  Asset classes over time
-- @desc.de   Anteil der Anlageklassen je Monatsende in langer Form (eine Zeile je Monat und Klasse), bis zum
--            Stichtag (gestapelt auf 100 %).
-- @desc.en   Share of the asset classes per month end in long form (one row per month and class), up to the
--            reporting date (100 % stacked).
-- @source    fondsdaten
-- @tags      bestand, aufteilung, verlauf, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column month_end    date    Monatsende | Month end
-- @column asset_class  string  Anlageklasse | Asset class
-- @column share        number  Anteil am Fondsvermögen | Share of fund assets

SELECT month_end, asset_class, share FROM fund_asset_history WHERE fund_id = :fundId AND month_end <= :stichtag
ORDER BY month_end, sort_order
