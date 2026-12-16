-- @title.de  Peergroup-Vergleich
-- @title.en  Peer group comparison
-- @desc.de   Volatilität, Rendite über 1 Jahr und Volumen in Mio. der Vergleichsfonds (Blasendiagramm).
-- @desc.en   Volatility, 1-year return and volume in millions of the peer funds (bubble chart).
-- @source    funddata
-- @tags      fund, peer-group, risk, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  asOfDate   date    Stichtag | Reporting date
-- @column peer_name   string  Vergleichsfonds | Peer fund
-- @column volatility  number  Volatilität | Volatility
-- @column return_1y   number  Rendite 1 Jahr | 1-year return
-- @column volume      number  Volumen in Mio. | Volume in millions

SELECT peer_name, volatility, return_1y, volume FROM fund_peer WHERE fund_id = :fundId AND as_of = :asOfDate
ORDER BY sort_order
