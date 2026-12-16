-- @title.de  Profil gegen Benchmark
-- @title.en  Profile against benchmark
-- @desc.de   Bewertung von 1 bis 5 je Dimension (Rendite, Risiko, Kosten …) für Fonds und Benchmark (Netzdiagramm).
-- @desc.en   Score from 1 to 5 per dimension (return, risk, costs …) for fund and benchmark (radar chart).
-- @source    fondsdaten
-- @tags      fonds, profil, chart
-- @param  fundId     string  Fonds-ID | Fund ID
-- @param  stichtag   date    Stichtag | Reporting date
-- @column dimension        string  Dimension | Dimension
-- @column fund_score       number  Bewertung Fonds | Fund score
-- @column benchmark_score  number  Bewertung Benchmark | Benchmark score

SELECT dimension, fund_score, benchmark_score FROM fund_profile WHERE fund_id = :fundId AND as_of = :stichtag
ORDER BY sort_order
