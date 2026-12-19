package com.alisadeghi.tradingpro

/**
 * Native Kotlin implementation of the supplied UT Bot + LinReg + Longevity Zones
 * + S/R + dashboard indicator. This is not a general Pine Script interpreter.
 * The supplied script is detected by its indicator title and evaluated against OHLCV.
 */
data class PinePlot(val title: String, val values: List<Double>)
data class PineSignal(val title: String, val message: String, val fired: Boolean)
data class PineEvaluation(
    val plots: List<PinePlot>,
    val signals: List<PineSignal>,
    val errors: List<String>,
    val buyIndices: List<Int> = emptyList(),
    val sellIndices: List<Int> = emptyList(),
    val dashboard: List<Pair<String, String>> = emptyList()
)

object PineLiteEngine {
    fun evaluate(source: String, candles: List<OhlcCandle>): PineEvaluation {
        if (candles.isEmpty()) return PineEvaluation(emptyList(), emptyList(), listOf("No candle data"))
        return if (source.contains("UT Bot + LinReg", ignoreCase = true)) {
            evaluateUtLinReg(candles)
        } else {
            PineEvaluation(emptyList(), emptyList(),
                listOf("این موتور فقط اندیکاتور UT Bot + LinReg ارسالی را به‌صورت بومی اجرا می‌کند."))
        }
    }

    private fun evaluateUtLinReg(c: List<OhlcCandle>): PineEvaluation {
        val n = c.size
        val close = c.map { it.close }
        val high = c.map { it.high }
        val low = c.map { it.low }
        val open = c.map { it.open }
        fun ema(src: List<Double>, len: Int): List<Double> {
            val out = MutableList(n) { Double.NaN }
            if (n == 0) return out
            val a = 2.0 / (len + 1.0)
            var v = src[0]
            for (i in 0 until n) { v = if (i == 0) src[i] else src[i] * a + v * (1-a); out[i] = v }
            return out
        }
        fun sma(src: List<Double>, len: Int): List<Double> =
            List(n) { i -> if (i + 1 < len) Double.NaN else src.subList(i-len+1, i+1).average() }
        fun highest(src: List<Double>, len: Int) =
            List(n) { i -> src.subList(maxOf(0, i-len+1), i+1).maxOrNull() ?: Double.NaN }
        fun lowest(src: List<Double>, len: Int) =
            List(n) { i -> src.subList(maxOf(0, i-len+1), i+1).minOrNull() ?: Double.NaN }

        val tr = List(n) { i ->
            val prev = if (i == 0) close[i] else close[i-1]
            maxOf(high[i]-low[i], kotlin.math.abs(high[i]-prev), kotlin.math.abs(low[i]-prev))
        }
        val atr = ema(tr, 14)
        // User script defaults: multiplier=2, ATR period=1 for both sides.
        val atr1 = tr
        val buyTrail = MutableList(n) { Double.NaN }
        val sellTrail = MutableList(n) { Double.NaN }
        for (i in 0 until n) {
            val loss = 2.0 * atr1[i]
            if (i == 0) {
                buyTrail[i] = close[i] - loss
                sellTrail[i] = close[i] + loss
            } else {
                val pB = buyTrail[i-1]; val pS = sellTrail[i-1]
                buyTrail[i] = when {
                    close[i] > pB && close[i-1] > pB -> maxOf(pB, close[i]-loss)
                    close[i] < pB && close[i-1] < pB -> minOf(pB, close[i]+loss)
                    else -> if (close[i] > pB) close[i]-loss else close[i]+loss
                }
                sellTrail[i] = when {
                    close[i] > pS && close[i-1] > pS -> maxOf(pS, close[i]-loss)
                    close[i] < pS && close[i-1] < pS -> minOf(pS, close[i]+loss)
                    else -> if (close[i] > pS) close[i]-loss else close[i]+loss
                }
            }
        }
        val linClose = List(n) { i -> linreg(close, 11, i) }
        val linOpen = List(n) { i -> linreg(open, 11, i) }
        val linHigh = List(n) { i -> linreg(high, 11, i) }
        val linLow = List(n) { i -> linreg(low, 11, i) }
        val linSignal = sma(linClose, 7)
        val buy = MutableList(n) { false }; val sell = MutableList(n) { false }
        val regime = MutableList(n) { 0.0 }
        var state = 0
        for (i in 1 until n) {
            val buyCross = close[i] > buyTrail[i] && close[i-1] <= buyTrail[i-1]
            val sellCross = sellTrail[i] > close[i] && sellTrail[i-1] <= close[i-1]
            val b = close[i] > buyTrail[i] && buyCross
            val s = close[i] < sellTrail[i] && sellCross
            if (b && state <= 0) { buy[i] = true; state = 1 }
            else if (s && state >= 0) { sell[i] = true; state = -1 }
            regime[i] = state.toDouble()
        }
        val plots = mutableListOf<PinePlot>()
        plots += PinePlot("UT Buy Trail", buyTrail)
        plots += PinePlot("UT Sell Trail", sellTrail)
        plots += PinePlot("LinReg Open", linOpen)
        plots += PinePlot("LinReg High", linHigh)
        plots += PinePlot("LinReg Low", linLow)
        plots += PinePlot("LinReg Close", linClose)
        plots += PinePlot("LinReg Signal", linSignal)
        plots += PinePlot("UT Regime", regime)
        // Rolling S/R levels, using the same lookback windows as the Pine source.
        listOf(1000,750,500,250,100,50,10).forEach { len ->
            plots += PinePlot("Resistance $len", highest(high, len))
            plots += PinePlot("Support $len", lowest(low, len))
        }
        // Longevity zones: confirmed one-bar pivots with half-ATR thickness.
        val upperZone = MutableList(n) { Double.NaN }
        val lowerZone = MutableList(n) { Double.NaN }
        var activeUpper = Double.NaN
        var activeLower = Double.NaN
        for (i in 1 until n) {
            val priorHigh = high.subList(maxOf(0, i-5), i).maxOrNull() ?: high[i-1]
            val priorLow = low.subList(maxOf(0, i-5), i).minOrNull() ?: low[i-1]
            val atrHalf = atr[i] * 0.5
            if (high[i-1] == priorHigh && high[i] < priorHigh) activeUpper = priorHigh - atrHalf * 0.5
            if (low[i-1] == priorLow && low[i] > priorLow) activeLower = priorLow + atrHalf * 0.5
            if (activeUpper.isFinite() && high[i] > activeUpper) activeUpper = Double.NaN
            if (activeLower.isFinite() && low[i] < activeLower) activeLower = Double.NaN
            upperZone[i] = activeUpper
            lowerZone[i] = activeLower
        }
        plots += PinePlot("Longevity Upper Zone", upperZone)
        plots += PinePlot("Longevity Lower Zone", lowerZone)
        val last = n - 1
        val signals = listOf(
            PineSignal("UT BUY", "UT Bot buy signal", buy[last]),
            PineSignal("UT SELL", "UT Bot sell signal", sell[last])
        )
        fun rsi(period: Int): Double {
            if (n <= period) return Double.NaN
            var gains = 0.0; var losses = 0.0
            for (i in n-period until n) {
                val change = close[i] - close[i-1]
                if (change >= 0) gains += change else losses -= change
            }
            if (losses == 0.0) return 100.0
            val rs = (gains / period) / (losses / period)
            return 100.0 - 100.0 / (1.0 + rs)
        }
        val ema9 = ema(close, 9).last()
        val ema21 = ema(close, 21).last()
        val macdFast = ema(close, 12)
        val macdSlow = ema(close, 26)
        val macdLine = macdFast.zip(macdSlow) { a, b -> a - b }
        val macdSig = ema(macdLine, 9).last()
        val avgVol = if (n >= 20) c.takeLast(20).map { it.volume }.average() else c.map { it.volume }.average()
        val currentVol = c.last().volume
        val vwapDen = c.sumOf { it.volume }.takeIf { it > 0.0 } ?: 1.0
        val vwap = c.sumOf { ((it.high + it.low + it.close) / 3.0) * it.volume } / vwapDen
        val atrNow = atr.last()
        val trend = when { ema9 > ema21 -> "BULL"; ema9 < ema21 -> "BEAR"; else -> "FLAT" }
        val dash = listOf(
            "Market state" to when { state > 0 -> "LONG"; state < 0 -> "SHORT"; else -> "NEUTRAL" },
            "Trend EMA 9/21" to trend,
            "RSI 14" to "%.1f".format(java.util.Locale.US, rsi(14)),
            "MACD" to if (macdLine.last() >= macdSig) "BULLISH" else "BEARISH",
            "VWAP" to if (close.last() >= vwap) "PRICE ABOVE" else "PRICE BELOW",
            "Volume" to if (currentVol >= avgVol) "ABOVE AVG" else "BELOW AVG",
            "ATR 14" to "%.5f".format(java.util.Locale.US, atrNow),
            "Support 50" to "%.5f".format(java.util.Locale.US, lowest(low, 50).last()),
            "Resistance 50" to "%.5f".format(java.util.Locale.US, highest(high, 50).last()),
            "LinReg Signal" to if (linClose.last() >= linSignal.last()) "BULLISH" else "BEARISH"
        )
        return PineEvaluation(plots, signals, emptyList(),
            buy.indices.filter { buy[it] }, sell.indices.filter { sell[it] }, dash)
    }

    private fun linreg(src: List<Double>, len: Int, end: Int): Double {
        if (end + 1 < len) return Double.NaN
        val start = end-len+1
        val xMean = (len-1)/2.0
        val yMean = src.subList(start, end+1).average()
        var num = 0.0; var den = 0.0
        for (j in 0 until len) {
            val dx = j-xMean
            num += dx*(src[start+j]-yMean)
            den += dx*dx
        }
        val slope = if (den == 0.0) 0.0 else num/den
        return yMean + slope*((len-1)-xMean)
    }
}
