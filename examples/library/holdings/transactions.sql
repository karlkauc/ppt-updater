-- @title.de  Transaktionen
-- @title.en  Transactions
-- @desc.de   Käufe und Verkäufe mit Nominale, Kurs und Betrag bis zum Stichtag, nach Datum sortiert (Anhang).
-- @desc.en   Purchases and sales with nominal, price and amount up to the reporting date, sorted by date
--            (appendix).
-- @source    funddata
-- @tags      holdings, transactions, table
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  asOfDate   date    Stichtag | Reporting date
-- @column trade_date  date    Handelstag | Trade date
-- @column side        string  Buy oder Sell | Buy or Sell
-- @column position    string  Bezeichnung | Name
-- @column isin        string  ISIN
-- @column nominal     number  Nominale bzw. Stück | Nominal or units
-- @column price       number  Kurs | Price
-- @column amount      number  Betrag | Amount

SELECT trade_date, side, position, isin, nominal, price, amount FROM fund_transaction WHERE fund_id = :fundId AND
trade_date <= :asOfDate ORDER BY trade_date, position
