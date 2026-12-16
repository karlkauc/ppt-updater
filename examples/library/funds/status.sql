-- @title.de  Ampel und Investitionsgrad
-- @title.en  Status light and investment ratio
-- @desc.de   Ampelstatus (green, yellow, red) und investierter Anteil des Fondsvermögens zum Stichtag.
-- @desc.en   Status light (green, yellow, red) and invested share of fund assets as of the reporting date.
-- @source    funddata
-- @tags      fund, status, shape
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  asOfDate   date    Stichtag | Reporting date
-- @column status    string  Ampelstatus | Status light
-- @column invested  number  Investitionsgrad | Investment ratio

SELECT status, invested FROM fund_status WHERE fund_id = :fundId AND as_of = :asOfDate
