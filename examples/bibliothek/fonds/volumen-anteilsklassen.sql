-- @title.de  Volumen je Anteilsklasse
-- @title.en  Volume per share class
-- @desc.de   Volumen der Anteilsklassen je Monatsende in Mio., bis zum Stichtag (gestapelte Fläche).
-- @desc.en   Volume of the share classes per month end in millions, up to the reporting date (stacked area).
-- @source    fondsdaten
-- @tags      fonds, volumen, anteilsklassen, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column month_end  date    Monatsende | Month end
-- @column class_a    number  Klasse A in Mio. | Class A in millions
-- @column class_i    number  Klasse I in Mio. | Class I in millions
-- @column class_usd  number  Klasse USD hedged in Mio. | Class USD hedged in millions

SELECT month_end, class_a, class_i, class_usd FROM fund_class_volume WHERE fund_id = :fundId AND month_end <= :stichtag
ORDER BY month_end
