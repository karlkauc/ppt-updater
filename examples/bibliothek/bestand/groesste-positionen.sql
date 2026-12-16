-- @title.de  Größte Positionen
-- @title.en  Largest holdings
-- @desc.de   Die größten Positionen nach Gewicht mit Link zu weiteren Informationen; wie viele, legt der
--            Parameter anzahl fest.
-- @desc.en   The largest holdings by weight with a link to further information; the parameter anzahl sets how
--            many.
-- @source    fondsdaten
-- @tags      bestand, positionen, tabelle
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @param  anzahl     number = 10  Anzahl Positionen | Number of holdings
-- @column position   string  Bezeichnung | Name
-- @column weight     number  Anteil am Fondsvermögen | Share of fund assets
-- @column info_url   string  Link zu Informationen | Link to information

SELECT position, weight, info_url FROM fund_holding WHERE fund_id = :fundId AND as_of = :stichtag ORDER BY sort_order
FETCH FIRST :anzahl ROWS ONLY
