-- @title.de  Alle Fonds
-- @title.en  All funds
-- @desc.de   Fonds-ID, Name und Währung aller Fonds, z. B. für eine Serie über alle Fonds.
-- @desc.en   Fund ID, name and currency of all funds, e.g. for a series over all funds.
-- @source    fondsdaten
-- @tags      fonds, stammdaten, serie
-- @column fund_id    string  Fonds-ID | Fund ID
-- @column fund_name  string  Name des Fonds | Fund name
-- @column currency   string  Fondswährung (ISO-Code) | Fund currency (ISO code)

SELECT fund_id, fund_name, currency FROM fund ORDER BY fund_id
