-- @title.de  Anteilsklassen eines Fonds
-- @title.en  Share classes of a fund
-- @desc.de   ISIN, Währung, laufende Kosten (TER), Mindestanlage und Währungssicherung je Anteilsklasse.
-- @desc.en   ISIN, currency, ongoing charges (TER), minimum investment and currency hedging per share class.
-- @source    fondsdaten
-- @tags      fonds, stammdaten, anteilsklassen, tabelle
-- @param  fundId     string  Fonds-ID | Fund ID
-- @column share_class     string  Anteilsklasse | Share class
-- @column isin            string  ISIN
-- @column currency        string  Währung der Klasse | Class currency
-- @column ter             number  Laufende Kosten (TER) | Ongoing charges (TER)
-- @column min_investment  number  Mindestanlage | Minimum investment
-- @column hedged          string  Währungsgesichert (ja/nein) | Currency hedged (ja/nein)

SELECT share_class, isin, currency, ter, min_investment, hedged FROM fund_share_class WHERE fund_id = :fundId
ORDER BY sort_order
