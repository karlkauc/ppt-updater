-- @title.de  Kursspanne
-- @title.en  Price range
-- @desc.de   Hoch, Tief und Schlusskurs je Handelstag bis zum Stichtag (Kursdiagramm).
-- @desc.en   High, low and closing price per trading day up to the reporting date (stock chart).
-- @source    fondsdaten
-- @tags      wertentwicklung, kurse, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column price_date  date    Handelstag | Trading day
-- @column high        number  Tageshoch | Daily high
-- @column low         number  Tagestief | Daily low
-- @column close       number  Schlusskurs | Closing price

SELECT price_date, high, low, close FROM fund_price WHERE fund_id = :fundId AND price_date <= :stichtag
ORDER BY price_date
