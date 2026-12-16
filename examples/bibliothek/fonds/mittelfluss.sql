-- @title.de  Mittelfluss und Fondsvolumen
-- @title.en  Net flows and fund volume
-- @desc.de   Nettomittelfluss und Fondsvolumen je Monatsende in Mio., bis zum Stichtag (Kombi-Chart).
-- @desc.en   Net flows and fund volume per month end in millions, up to the reporting date (combo chart).
-- @source    fondsdaten
-- @tags      fonds, volumen, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column month_end  date    Monatsende | Month end
-- @column net_flow   number  Nettomittelfluss in Mio. | Net flow in millions
-- @column volume     number  Fondsvolumen in Mio. | Fund volume in millions

SELECT month_end, net_flow, volume FROM fund_flow WHERE fund_id = :fundId AND month_end <= :stichtag ORDER BY month_end
