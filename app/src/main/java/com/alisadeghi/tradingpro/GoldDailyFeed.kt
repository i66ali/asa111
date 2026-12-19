package com.alisadeghi.tradingpro

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class GoldDailyResult(
    val quotes: List<GoldDailyQuote>,
    val lastUpdate: String,
    val source: String
)

/**
 * Reads the same public endpoint used by Gold Daily.
 * The endpoint supplies listed prices (Rial), not historical OHLC candles.
 */
internal object GoldDailyFeed {
    private const val ENDPOINT = "https://tools.daneshjooyar.com/api/v1/currencies"
    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    fun fetch(): GoldDailyResult {
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("User-Agent", "AliSadeghiTradingPro/GoldDaily")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val root = JSONObject(response.body?.string().orEmpty())
            if (root.optInt("success", 1) == 0) {
                error(root.optString("message", "Gold Daily API returned an unsuccessful response"))
            }

            val data = root.optJSONObject("data") ?: JSONObject()
            val output = mutableListOf<GoldDailyQuote>()
            appendRows(data.optJSONArray("golds"), "طلا", output)
            appendRows(data.optJSONArray("currencies"), "ارز", output)
            appendRows(data.optJSONArray("cryptocurrencies"), "رمزارز", output)

            return GoldDailyResult(
                quotes = output,
                lastUpdate = root.optString("last_update", ""),
                source = root.optString("source", "Gold Daily API")
            )
        }
    }

    private fun appendRows(
        array: org.json.JSONArray?,
        category: String,
        output: MutableList<GoldDailyQuote>
    ) {
        if (array == null) return
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val price = when {
                row.has("price") -> row.optDouble("price", 0.0)
                else -> 0.0
            }
            if (price <= 0.0) continue
            output += GoldDailyQuote(
                label = row.optString("label", row.optString("name", "—")),
                name = row.optString("name", ""),
                price = price.toLong(),
                symbol = row.optString("symbol", ""),
                category = category
            )
        }
    }
}
