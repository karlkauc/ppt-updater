-- @title.de  Ampel und Investitionsgrad
-- @title.en  Status light and investment ratio
-- @desc.de   Ampelstatus (grün, gelb, rot) und investierter Anteil des Fondsvermögens zum Stichtag.
-- @desc.en   Status light (grün, gelb, rot) and invested share of fund assets as of the reporting date.
-- @source    fondsdaten
-- @tags      fonds, status, form
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column status    string  Ampelstatus | Status light
-- @column invested  number  Investitionsgrad | Investment ratio

SELECT status, invested FROM fund_status WHERE fund_id = :fundId AND as_of = :stichtag
