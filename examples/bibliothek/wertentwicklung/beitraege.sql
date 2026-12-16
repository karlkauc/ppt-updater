-- @title.de  Performance-Beiträge
-- @title.en  Performance contributions
-- @desc.de   Beitrag jeder Position zur Wertentwicklung seit Jahresbeginn (Ø Gewicht × Rendite), absteigend.
-- @desc.en   Contribution of each holding to the year-to-date performance (avg. weight × return), descending.
-- @source    fondsdaten
-- @tags      wertentwicklung, contribution, tabelle
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column position      string  Bezeichnung | Name
-- @column asset_class   string  Anlageklasse | Asset class
-- @column avg_weight    number  Ø Gewicht | Avg. weight
-- @column position_ytd  number  Rendite der Position seit Jahresbeginn | Year-to-date return of the holding
-- @column contribution  number  Beitrag zur Wertentwicklung | Contribution to performance

SELECT position, asset_class, avg_weight, position_ytd, contribution FROM fund_contribution WHERE fund_id = :fundId
AND as_of = :stichtag ORDER BY contribution DESC
