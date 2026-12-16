-- @title.de  Positionen eines Fonds
-- @title.en  Holdings of a fund
-- @desc.de   Alle Positionen zum Stichtag mit Anlageklasse, ISIN, Gewicht, Marktwert und ESG-Einstufung, nach Gewicht
--            sortiert.
-- @desc.en   All holdings as of the reporting date with asset class, ISIN, weight, market value and ESG rating,
--            sorted by weight.
-- @source    fondsdaten
-- @tags      positionen, bestand
-- @param  fundId        string  Fonds-ID | Fund ID
-- @param  stichtag      date    Stichtag | Reporting date
-- @column asset_class   string  Anlageklasse | Asset class
-- @column position      string  Bezeichnung | Name
-- @column isin          string  ISIN
-- @column weight        number  Anteil am Fondsvermögen | Share of fund assets
-- @column market_value  number  Marktwert in Fondswährung | Market value in fund currency
-- @column esg           string  ESG-Einstufung | ESG rating

SELECT asset_class, position, isin, weight, market_value, esg FROM fund_position WHERE fund_id = :fundId AND
as_of = :stichtag ORDER BY sort_order
