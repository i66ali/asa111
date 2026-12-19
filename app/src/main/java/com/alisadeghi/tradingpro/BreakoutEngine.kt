package com.alisadeghi.tradingpro

import kotlin.math.abs

data class BreakoutSignal(
    val state: String,
    val score: Int,
    val entry: Double,
    val stopLoss: Double,
    val tp1: Double,
    val tp2: Double,
    val tp3: Double,
    val support: Double,
    val resistance: Double,
    val reason: String
)

/** Conservative 15m-style breakout assessment; only closed candles can trigger BUY/SELL. */
object BreakoutEngine {
    fun evaluate(input: List<OhlcCandle>, confirmation: List<OhlcCandle> = emptyList()): BreakoutSignal? {
        val allBars = input.takeLast(120)
        val bars = allBars.filter { it.closed }.takeLast(100)
        if (bars.size < 30) return null
        val last = bars.last()
        val forming = allBars.lastOrNull()?.takeIf { !it.closed } ?: last
        val previous = bars.dropLast(1)
        val window = previous.takeLast(20)
        val support = window.minOf { it.low }
        val resistance = window.maxOf { it.high }
        val closes = bars.map { it.close }
        val ema9 = ema(closes, 9)
        val ema21 = ema(closes, 21)
        val atr = bars.takeLast(14).map { it.high - it.low }.average().coerceAtLeast(last.close * 0.0001)
        val avgVol = bars.dropLast(1).takeLast(20).map { it.volume }.average()
        val volumeOk = avgVol <= 0.0 || last.volume >= avgVol * 1.15
        val rsi = rsi(closes, 14)
        val confirmCloses = confirmation.filter { it.closed }.takeLast(100).map { it.close }
        val confirmReady = confirmCloses.size >= 22
        val confirmUp = confirmReady && ema(confirmCloses, 9) > ema(confirmCloses, 21)
        val confirmDown = confirmReady && ema(confirmCloses, 9) < ema(confirmCloses, 21)
        val range = (resistance - support).coerceAtLeast(atr)
        val nearResistance = resistance - forming.close <= atr * 0.45 && forming.close <= resistance
        val nearSupport = forming.close - support <= atr * 0.45 && forming.close >= support
        val compression = range / last.close < 0.035
        val breakoutUp = last.close > resistance && ema9 > ema21 && rsi in 50.0..78.0 && volumeOk && confirmUp
        val breakoutDown = last.close < support && ema9 < ema21 && rsi in 22.0..50.0 && volumeOk && confirmDown
        val direction = when {
            breakoutUp -> "BUY"
            breakoutDown -> "SELL"
            nearResistance && ema9 >= ema21 -> "WATCH BUY"
            nearSupport && ema9 <= ema21 -> "WATCH SELL"
            compression -> "WATCH"
            else -> "NO SETUP"
        }
        val isSell = direction == "SELL" || direction == "WATCH SELL"
        val entry = if (breakoutUp || breakoutDown) last.close else forming.close
        val risk = atr * 1.5
        val stop = if (isSell) entry + risk else entry - risk
        val sign = if (isSell) -1.0 else 1.0
        val score = (35 + (if (volumeOk) 15 else 0) + (if (abs(ema9 - ema21) / atr > 0.15) 15 else 0) +
            (if (compression) 10 else 0) + (if (breakoutUp || breakoutDown) 25 else if (nearResistance || nearSupport) 10 else 0)).coerceIn(0, 100)
        val reason = when (direction) {
            "BUY" -> "15m close broke 20-bar resistance; EMA/RSI and 1H trend confirm. Volume is checked when supplied."
            "SELL" -> "15m close broke 20-bar support; EMA/RSI and 1H trend confirm. Volume is checked when supplied."
            "WATCH BUY" -> "Price is approaching resistance; wait for a 15m close and 1H confirmation."
            "WATCH SELL" -> "Price is approaching support; wait for a 15m close and 1H confirmation."
            "WATCH" -> "Price range is compressed; wait for direction and confirmation."
            else -> "No high-quality breakout setup at the moment."
        }
        return BreakoutSignal(direction, score, entry, stop,
            entry + sign * risk, entry + sign * risk * 2.0, entry + sign * risk * 3.0,
            support, resistance, reason)
    }

    private fun ema(values: List<Double>, period: Int): Double {
        val k = 2.0 / (period + 1.0)
        return values.drop(1).fold(values.first()) { acc, v -> v * k + acc * (1.0 - k) }
    }
    private fun rsi(values: List<Double>, period: Int): Double {
        val changes = values.zipWithNext { a, b -> b - a }.takeLast(period)
        val up = changes.filter { it > 0 }.sum() / period
        val down = -changes.filter { it < 0 }.sum() / period
        if (down == 0.0) return 100.0
        val rs = up / down
        return 100.0 - 100.0 / (1.0 + rs)
    }
}
