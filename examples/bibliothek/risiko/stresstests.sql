-- @title.de  Stresstests
-- @title.en  Stress tests
-- @desc.de   Wertänderung des heutigen Portfolios in historischen und hypothetischen Szenarien (z. B. Aktienmärkte
--            −20 %, Zinsen +100 Bp.).
-- @desc.en   Change in value of today's portfolio in historical and hypothetical scenarios (e.g. equity markets
--            −20 %, rates +100 bp).
-- @source    fondsdaten
-- @tags      risiko, stresstest, tabelle
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column scenario  string  Szenario | Scenario
-- @column period    string  Zeitraum | Period
-- @column pnl       number  Wertänderung des Portfolios | Change in portfolio value

SELECT scenario, period, pnl FROM stress_scenario WHERE fund_id = :fundId AND as_of = :stichtag ORDER BY sort_order
