-- @title.de  Stammdaten eines Fonds
-- @title.en  Master data of a fund
-- @desc.de   Name und Fondswährung, z. B. für Titel und Fußzeilen.
-- @desc.en   Name and fund currency, e.g. for titles and footers.
-- @source    fondsdaten
-- @tags      fonds, stammdaten
-- @param  fundId     string  Fonds-ID | Fund ID
-- @column fund_name  string  Name des Fonds | Fund name
-- @column currency   string  Fondswährung (ISO-Code) | Fund currency (ISO code)

SELECT fund_name, currency FROM fund WHERE fund_id = :fundId
