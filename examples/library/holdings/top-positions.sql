-- @title.de  Größte Positionen
-- @title.en  Largest holdings
-- @desc.de   Die größten Positionen nach Gewicht mit Link zu weiteren Informationen; wie viele, legt der
--            Parameter count fest.
-- @desc.en   The largest holdings by weight with a link to further information; the parameter count sets how
--            many.
-- @source    funddata
-- @tags      holdings, positions, table
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  asOfDate   date    Stichtag | Reporting date
-- @param  count      number = 10  Anzahl Positionen | Number of holdings
-- @column position   string  Bezeichnung | Name
-- @column weight     number  Anteil am Fondsvermögen | Share of fund assets
-- @column info_url   string  Link zu Informationen | Link to information

SELECT position, weight, info_url FROM fund_holding WHERE fund_id = :fundId AND as_of = :asOfDate ORDER BY sort_order
FETCH FIRST :count ROWS ONLY
