-- @title.de  Eine Anteilsklasse
-- @title.en  One share class
-- @desc.de   Alle Angaben zu einer Anteilsklasse: ISIN, Währung, Kosten, Mindestanlage, Währungssicherung, Logo
--            und Link zum Factsheet, z. B. für eine Folie je Klasse.
-- @desc.en   All details of one share class: ISIN, currency, costs, minimum investment, currency hedging, logo and
--            link to the factsheet, e.g. for one slide per class.
-- @source    fondsdaten
-- @tags      fonds, stammdaten, anteilsklassen
-- @param  fundId          string  Fonds-ID | Fund ID
-- @param  share_class     string  Anteilsklasse | Share class
-- @column share_class     string  Anteilsklasse | Share class
-- @column isin            string  ISIN
-- @column currency        string  Währung der Klasse | Class currency
-- @column ter             number  Laufende Kosten (TER) | Ongoing charges (TER)
-- @column min_investment  number  Mindestanlage | Minimum investment
-- @column hedged          string  Währungsgesichert (ja/nein) | Currency hedged (ja/nein)
-- @column logo            string  Pfad zum Logo | Path to the logo
-- @column factsheet_url   string  Link zum Factsheet | Link to the factsheet

SELECT share_class, isin, currency, ter, min_investment, hedged, logo, factsheet_url FROM fund_share_class
WHERE fund_id = :fundId AND share_class = :share_class
