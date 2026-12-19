package com.alisadeghi.tradingpro

import android.os.Handler
import android.os.Looper
import okhttp3.*
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class LiveTick(
    val symbol: String,
    val price: Double,
    val bid: Double,
    val ask: Double,
    val source: String,
    val timestamp: String,
    val marketDataKind: String
)

/**
 * No personal gateway, server, account or API key is required.
 * Public endpoints are used directly from the Android app.
 */
class MarketDataClient {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val handler = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var derivFeed: DerivFeed? = null
    private var poll: Runnable? = null
    @Volatile private var closed = false
    private var fallbackAttempted = false

    fun connect(symbol: String, onTick: (LiveTick) -> Unit, onStatus: (String) -> Unit) {
        close()
        closed = false
        fallbackAttempted = false
        val s = symbol.uppercase().replace("/", "").replace("-", "")
        when {
            cryptoPair(s) != null -> connectBinance(s, onTick, onStatus)
            DerivFeed.isSupported(s) -> {
                derivFeed = DerivFeed()
                derivFeed?.connect(s, onTick, onStatus)
            }
            yahooSymbol(s) != null -> pollYahoo(s, onTick, onStatus)
            else -> onStatus("No configured free public source for $s")
        }
    }

    private fun cryptoPair(s: String): String? = when (s) {
        "BTCUSD", "BTCUSDT" -> "btcusdt"; "ETHUSD", "ETHUSDT" -> "ethusdt"
        "BNBUSD" -> "bnbusdt"; "SOLUSD" -> "solusdt"; "XRPUSD" -> "xrpusdt"
        "ADAUSD" -> "adausdt"; "DOGEUSD" -> "dogeusdt"; "LTCUSD" -> "ltcusdt"
        "TRXUSD" -> "trxusdt"; "AVAXUSD" -> "avaxusdt"; "LINKUSD" -> "linkusdt"
        "DOTUSD" -> "dotusdt"; "BCHUSD" -> "bchusdt"; "ATOMUSD" -> "atomusdt"
        "UNIUSD" -> "uniusdt"; "ETCUSD" -> "etcusdt"; "NEARUSD" -> "nearusdt"
        "APTUSD" -> "aptusdt"; "SHIBUSD" -> "shibusdt"; "FILUSD" -> "filusdt"
        else -> null
    }

    private fun cryptoProduct(s: String): String? = when (s) {
        "BTCUSD", "BTCUSDT" -> "BTC-USD"
        "ETHUSD", "ETHUSDT" -> "ETH-USD"
        "SOLUSD" -> "SOL-USD"
        "XRPUSD" -> "XRP-USD"
        "ADAUSD" -> "ADA-USD"
        "DOGEUSD" -> "DOGE-USD"
        "LTCUSD" -> "LTC-USD"
        "TRXUSD" -> "TRX-USD"; "AVAXUSD" -> "AVAX-USD"; "LINKUSD" -> "LINK-USD"
        "DOTUSD" -> "DOT-USD"; "BCHUSD" -> "BCH-USD"; "ATOMUSD" -> "ATOM-USD"
        "UNIUSD" -> "UNI-USD"; "ETCUSD" -> "ETC-USD"; "NEARUSD" -> "NEAR-USD"
        "FILUSD" -> "FIL-USD"
        else -> null
    }

    private fun connectCoinbase(s: String, onTick: (LiveTick) -> Unit, onStatus: (String) -> Unit) {
        val product = cryptoProduct(s) ?: return connectBinance(s, onTick, onStatus)
        val req = Request.Builder().url("wss://ws-feed.exchange.coinbase.com").build()
        socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"type":"subscribe","product_ids":["$product"],"channels":["ticker"]}""")
                handler.post { if (!closed) onStatus("Connected • Coinbase public feed") }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val j = JSONObject(text)
                    if (j.optString("type") == "ticker" && j.optString("product_id") == product) {
                        val price = j.optDouble("price", 0.0)
                        if (price > 0) handler.post {
                            if (!closed) onTick(LiveTick(s, price, j.optDouble("best_bid", 0.0),
                                j.optDouble("best_ask", 0.0), "Coinbase Public",
                                j.optString("time"), "live_crypto_trade"))
                        }
                    } else if (j.optString("type") == "error") {
                        fallbackAttempted = true
                        connectBinance(s, onTick, onStatus)
                    }
                } catch (_: Exception) { }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!closed && !fallbackAttempted) {
                    fallbackAttempted = true
                    connectBinance(s, onTick, onStatus)
                } else if (!closed) handler.post { onStatus("Public crypto feed unavailable: ${t.message}") }
            }
        })
    }

    private fun connectBinance(s: String, onTick: (LiveTick) -> Unit, onStatus: (String) -> Unit) {
        val pair = when (s) {
            "BTCUSD", "BTCUSDT" -> "btcusdt"; "ETHUSD", "ETHUSDT" -> "ethusdt"
            "BNBUSD" -> "bnbusdt"; "SOLUSD" -> "solusdt"; "XRPUSD" -> "xrpusdt"
            "ADAUSD" -> "adausdt"; "DOGEUSD" -> "dogeusdt"; "LTCUSD" -> "ltcusdt"
            "TRXUSD" -> "trxusdt"; "AVAXUSD" -> "avaxusdt"; "LINKUSD" -> "linkusdt"
            "DOTUSD" -> "dotusdt"; "BCHUSD" -> "bchusdt"; "ATOMUSD" -> "atomusdt"
            "UNIUSD" -> "uniusdt"; "ETCUSD" -> "etcusdt"; "NEARUSD" -> "nearusdt"
            "APTUSD" -> "aptusdt"; "SHIBUSD" -> "shibusdt"; "FILUSD" -> "filusdt"
            else -> null
        } ?: run { handler.post { onStatus("No free public feed for $s") }; return }
        val req = Request.Builder().url("wss://data-stream.binance.vision/ws/${pair}@trade").build()
        socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                handler.post { if (!closed) onStatus("Connected • Binance public feed") }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val j = JSONObject(text); val price = j.optDouble("p", 0.0)
                    if (price > 0) handler.post { if (!closed) onTick(LiveTick(
                        s, price, 0.0, 0.0, "Binance Public", j.optString("T"), "live_crypto_trade")) }
                } catch (_: Exception) { }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handler.post { if (!closed) onStatus("Binance public feed unavailable in this network/region: ${t.message}") }
            }
        })
    }

    private fun fxPair(s: String): Pair<String, String>? {
        val currencies = setOf("EUR","GBP","USD","JPY","CHF","CAD","AUD","NZD","SEK","NOK","SGD","HKD","MXN","ZAR")
        if (s.length != 6 || s.substring(0,3) !in currencies || s.substring(3,6) !in currencies || s.substring(0,3)==s.substring(3,6)) return null
        return s.substring(0, 3) to s.substring(3, 6)
    }

    private fun pollFrankfurter(s: String, onTick: (LiveTick) -> Unit, onStatus: (String) -> Unit) {
        val (base, quote) = fxPair(s) ?: return
        fun fetch() {
            if (closed) return
            val req = Request.Builder().url("https://api.frankfurter.dev/v1/latest?base=$base&symbols=$quote").build()
            client.newCall(req).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    handler.post { if (!closed) onStatus("Frankfurter reference-rate error: ${e.message}") }
                }
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            val j = JSONObject(it.body?.string().orEmpty())
                            val price = j.getJSONObject("rates").getDouble(quote)
                            handler.post { if (!closed) {
                                onTick(LiveTick(s, price, 0.0, 0.0, "Frankfurter • daily reference",
                                    j.optString("date"), "daily_reference_rate"))
                                onStatus("Daily reference rate • not a live broker quote")
                            } }
                        } catch (e: Exception) {
                            handler.post { if (!closed) onStatus("Could not read FX reference rate: ${e.message}") }
                        }
                    }
                }
            })
        }
        fetch()
        val task = object : Runnable { override fun run() { fetch(); if (!closed) handler.postDelayed(this, 30 * 60 * 1000L) } }
        poll = task
        handler.postDelayed(task, 30 * 60 * 1000L)
    }

    private fun yahooSymbol(s: String): String? = when (s) {
        "AAPL", "NVDA", "MSFT", "AMZN", "GOOGL", "TSLA", "META", "AMD", "INTC", "ORCL", "NFLX", "JPM", "V", "WMT", "DIS", "KO", "IBM", "BABA" -> s
        "XAUUSD", "GOLD" -> "GC=F"
        "XAGUSD", "SILVER" -> "SI=F"
        "SPX500", "SP500" -> "^GSPC"
        "NAS100", "NDX" -> "^NDX"
        "US30", "DJI" -> "^DJI"
        "DXY" -> "DX-Y.NYB"
        else -> if (fxPair(s) != null) "${s.substring(0,3)}${s.substring(3,6)}=X" else null
    }

    private fun pollYahoo(s: String, onTick: (LiveTick) -> Unit, onStatus: (String) -> Unit) {
        val ticker = yahooSymbol(s) ?: return
        fun fetch() {
            if (closed) return
            val url = "https://query1.finance.yahoo.com/v8/finance/chart/${java.net.URLEncoder.encode(ticker, "UTF-8")}?range=1d&interval=1m"
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 AliSadeghiTradingPro").build()
            client.newCall(req).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    handler.post { if (!closed) onStatus("Yahoo public quote unavailable: ${e.message}") }
                }
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            val result = JSONObject(it.body?.string().orEmpty())
                                .getJSONObject("chart").getJSONArray("result").getJSONObject(0)
                            val meta = result.getJSONObject("meta")
                            val price = meta.optDouble("regularMarketPrice", 0.0)
                            if (price > 0) handler.post { if (!closed) onTick(LiveTick(
                                s, price, 0.0, 0.0, "Yahoo Finance • unofficial public endpoint",
                                meta.optString("regularMarketTime"), "indicative_quote")) }
                            else handler.post { if (!closed) onStatus("No current Yahoo quote for $s") }
                        } catch (e: Exception) {
                            handler.post { if (!closed) onStatus("Yahoo quote parse error: ${e.message}") }
                        }
                    }
                }
            })
        }
        fetch()
        val task = object : Runnable { override fun run() { fetch(); if (!closed) handler.postDelayed(this, 60_000L) } }
        poll = task
        handler.postDelayed(task, 60_000L)
    }

    fun close() {
        closed = true
        poll?.let { handler.removeCallbacks(it) }; poll = null
        socket?.close(1000, "screen closed"); socket = null
        derivFeed?.close(); derivFeed = null
    }
}
