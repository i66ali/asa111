package com.alisadeghi.tradingpro

import android.os.Handler
import android.os.Looper
import okhttp3.*
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OhlcCandle(
    val time: Long, val open: Double, val high: Double, val low: Double,
    val close: Double, val volume: Double, val closed: Boolean
)

/** Direct public market-data access; no private IP or API key is required. */
class CandleDataClient {
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val handler = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var refreshTask: Runnable? = null
    @Volatile private var closed = false

    fun loadHistory(symbol: String, interval: String, limit: Int = 250,
                    onResult: (List<OhlcCandle>, String) -> Unit) {
        closed = false
        val s = norm(symbol)
        val binance = cryptoPair(s)
        when {
            binance != null -> loadBinance(s, binance, interval, limit, onResult)
            DerivFeed.isSupported(s) -> loadDerivHistory(s, interval, limit, onResult)
            yahooTicker(s) != null -> loadYahoo(s, interval, limit, onResult)
            else -> onResult(emptyList(), "No free public OHLC history configured for $s.")
        }
    }

    private fun norm(s: String) = s.uppercase().replace("/", "").replace("-", "")
    private fun cryptoPair(s: String): String? = when (s) {
        "BTCUSD","BTCUSDT" -> "BTCUSDT"; "ETHUSD","ETHUSDT" -> "ETHUSDT"
        "BNBUSD" -> "BNBUSDT"; "SOLUSD" -> "SOLUSDT"; "XRPUSD" -> "XRPUSDT"
        "ADAUSD" -> "ADAUSDT"; "DOGEUSD" -> "DOGEUSDT"; "LTCUSD" -> "LTCUSDT"
        "TRXUSD" -> "TRXUSDT"; "AVAXUSD" -> "AVAXUSDT"; "LINKUSD" -> "LINKUSDT"
        "DOTUSD" -> "DOTUSDT"; "BCHUSD" -> "BCHUSDT"; "ATOMUSD" -> "ATOMUSDT"
        "UNIUSD" -> "UNIUSDT"; "ETCUSD" -> "ETCUSDT"; "NEARUSD" -> "NEARUSDT"
        "APTUSD" -> "APTUSDT"; "SHIBUSD" -> "SHIBUSDT"; "FILUSD" -> "FILUSDT"
        else -> null
    }
    private fun coinbaseProduct(s: String): String? = when (s) {
        "BTCUSD","BTCUSDT" -> "BTC-USD"; "ETHUSD","ETHUSDT" -> "ETH-USD"
        "SOLUSD" -> "SOL-USD"; "XRPUSD" -> "XRP-USD"; "ADAUSD" -> "ADA-USD"
        "DOGEUSD" -> "DOGE-USD"; "LTCUSD" -> "LTC-USD"
        "TRXUSD" -> "TRX-USD"; "AVAXUSD" -> "AVAX-USD"; "LINKUSD" -> "LINK-USD"
        "DOTUSD" -> "DOT-USD"; "BCHUSD" -> "BCH-USD"; "ATOMUSD" -> "ATOM-USD"
        "UNIUSD" -> "UNI-USD"; "ETCUSD" -> "ETC-USD"; "NEARUSD" -> "NEAR-USD"
        "FILUSD" -> "FIL-USD"; else -> null
    }
    private fun fxPair(s: String): Boolean = s.length == 6 &&
        s.substring(0,3) in setOf("EUR","GBP","USD","AUD","NZD","CAD","CHF","JPY","SEK","NOK","SGD","HKD","MXN","ZAR") &&
        s.substring(3,6) in setOf("USD","EUR","JPY","CHF","CAD","GBP","AUD","NZD","SEK","NOK","SGD","HKD","MXN","ZAR")

    private fun binanceInterval(tf: String): String? = when (tf.lowercase()) {
        "1m" -> "1m"; "5m" -> "5m"; "15m" -> "15m"; "30m" -> "30m"
        "1h" -> "1h"; "4h" -> "4h"; "1d" -> "1d"; "1w" -> "1w"
        else -> null
    }

    private fun loadBinance(s: String, pair: String, tf: String, limit: Int,
                            onResult: (List<OhlcCandle>, String) -> Unit) {
        val interval = binanceInterval(tf)
        if (interval == null) { onResult(emptyList(), "Unsupported candle interval: $tf"); return }
        val url = "https://data-api.binance.vision/api/v3/klines?symbol=$pair&interval=$interval&limit=${limit.coerceIn(1,1000)}"
        val req = Request.Builder().url(url).header("User-Agent","AliSadeghiTradingPro/0.6").build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                loadCoinbaseFallback(s, tf, limit, onResult, "Binance unavailable: ${e.message}")
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val arr = JSONArray(it.body?.string().orEmpty())
                        val out = mutableListOf<OhlcCandle>()
                        for (i in 0 until arr.length()) {
                            val row = arr.getJSONArray(i)
                            out.add(OhlcCandle(row.getLong(0)/1000, row.getString(1).toDouble(),
                                row.getString(2).toDouble(), row.getString(3).toDouble(),
                                row.getString(4).toDouble(), row.getString(5).toDouble(),
                                row.getLong(6) < System.currentTimeMillis()))
                        }
                        handler.post { onResult(out, "Binance public OHLC") }
                    } catch (e: Exception) {
                        loadCoinbaseFallback(s, tf, limit, onResult, "Binance response unavailable: ${e.message}")
                    }
                }
            }
        })
    }

    private fun derivGranularity(tf: String): Int? = when (tf.lowercase()) {
        "1m" -> 60; "5m" -> 300; "15m" -> 900; "30m" -> 1800
        "1h" -> 3600; "4h" -> 14400; "1d" -> 86400; "1w" -> 604800
        else -> null
    }

    private fun loadDerivHistory(s: String, tf: String, limit: Int,
                                 onResult: (List<OhlcCandle>, String) -> Unit) {
        val code = DerivFeed.derivSymbol(s) ?: return
        val granularity = derivGranularity(tf)
        if (granularity == null) { onResult(emptyList(), "Unsupported Deriv timeframe: $tf"); return }
        val req = Request.Builder().url("wss://api.derivws.com/trading/v1/options/ws/public").build()
        val historySocket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("ticks_history", code).put("count", limit.coerceIn(20, 500))
                    .put("end", "latest").put("style", "candles").put("granularity", granularity)
                    .put("req_id", 31).toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val root = JSONObject(text)
                    val arr = root.optJSONArray("candles") ?: return
                    val out = mutableListOf<OhlcCandle>()
                    for (i in 0 until arr.length()) {
                        val c = arr.getJSONObject(i)
                        val epoch = c.optLong("epoch")
                        // Deriv history may include the still-forming candle. Never mark it closed early.
                        val isClosed = epoch + granularity <= System.currentTimeMillis() / 1000L
                        out.add(OhlcCandle(epoch, c.optString("open").toDouble(),
                            c.optString("high").toDouble(), c.optString("low").toDouble(),
                            c.optString("close").toDouble(), 0.0, isClosed))
                    }
                    handler.post { if (!closed) onResult(out.sortedBy { it.time }.takeLast(limit), "Deriv public OHLC • indicative feed") }
                    webSocket.close(1000, "history received")
                } catch (e: Exception) {
                    handler.post { if (!closed) onResult(emptyList(), "Deriv history response could not be parsed: ${e.message}") }
                    webSocket.close(1000, "invalid history")
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handler.post { if (!closed) onResult(emptyList(), "Deriv history unavailable: ${t.message}") }
            }
        })
    }

    private fun connectDerivCandles(s: String, tf: String, onCandle: (OhlcCandle) -> Unit,
                                    onStatus: (String) -> Unit) {
        val code = DerivFeed.derivSymbol(s) ?: return
        val seconds = derivGranularity(tf)
        if (seconds == null) { onStatus("Unsupported Deriv timeframe: $tf"); return }
        val req = Request.Builder().url("wss://api.derivws.com/trading/v1/options/ws/public").build()
        var current: OhlcCandle? = null
        socket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("ticks", code).put("subscribe", 1).put("req_id", 32).toString())
                handler.post { if (!closed) onStatus("Live Deriv ticks → ${tf.uppercase()} candles • indicative") }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val tick = JSONObject(text).optJSONObject("tick") ?: return
                    val price = tick.optDouble("quote", 0.0)
                    if (price <= 0.0) return
                    val epoch = tick.optLong("epoch", System.currentTimeMillis() / 1000L)
                    val bucket = epoch / seconds * seconds
                    val old = current
                    if (old == null) {
                        current = OhlcCandle(bucket, price, price, price, price, 0.0, false)
                    } else if (old.time == bucket) {
                        current = old.copy(high = maxOf(old.high, price), low = minOf(old.low, price), close = price)
                    } else {
                        handler.post { if (!closed) onCandle(old.copy(closed = true)) }
                        current = OhlcCandle(bucket, price, price, price, price, 0.0, false)
                    }
                    current?.let { bar -> handler.post { if (!closed) onCandle(bar) } }
                } catch (_: Exception) { }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handler.post { if (!closed) onStatus("Deriv candle stream unavailable: ${t.message}") }
            }
        })
    }

    private fun loadCoinbaseFallback(s: String, tf: String, limit: Int,
                                     onResult: (List<OhlcCandle>, String) -> Unit, reason: String) {
        val product = coinbaseProduct(s)
        val granularity = when (tf.lowercase()) {
            "1m" -> 60; "5m" -> 300; "15m" -> 900; "1h" -> 3600
            "4h" -> 21600; "1d" -> 86400; else -> null
        }
        if (product == null || granularity == null) {
            handler.post { onResult(emptyList(), "$reason • no Coinbase fallback for this pair/timeframe") }; return
        }
        val url = "https://api.exchange.coinbase.com/products/$product/candles?granularity=$granularity"
        val req = Request.Builder().url(url).header("User-Agent","AliSadeghiTradingPro/0.6").build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                handler.post { onResult(emptyList(), "$reason • Coinbase fallback failed: ${e.message}") }
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val arr = JSONArray(it.body?.string().orEmpty())
                        val out = mutableListOf<OhlcCandle>()
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONArray(i)
                            out.add(OhlcCandle(r.getLong(0), r.getDouble(3), r.getDouble(2),
                                r.getDouble(1), r.getDouble(4), r.getDouble(5), true))
                        }
                        handler.post { onResult(out.sortedBy { c -> c.time }.takeLast(limit.coerceIn(1,300)),
                            "Coinbase public OHLC fallback") }
                    } catch (e: Exception) {
                        handler.post { onResult(emptyList(), "$reason • Coinbase parse error: ${e.message}") }
                    }
                }
            }
        })
    }

    private fun yahooTicker(s: String): String? = when {
        s in setOf("AAPL","NVDA","MSFT","AMZN","GOOGL","TSLA","META","AMD","INTC","ORCL","NFLX","JPM","V","WMT","DIS","KO","IBM","BABA") -> s
        s == "XAUUSD" || s == "GOLD" -> "GC=F"
        s == "XAGUSD" || s == "SILVER" -> "SI=F"
        s == "SPX500" || s == "SP500" -> "^GSPC"
        s == "NAS100" || s == "NDX" -> "^NDX"
        s == "US30" || s == "DJI" -> "^DJI"
        s == "DXY" -> "DX-Y.NYB"
        fxPair(s) -> "${s.substring(0,3)}${s.substring(3,6)}=X"
        else -> null
    }
    private fun yahooInterval(tf: String): Pair<String,String> = when (tf.lowercase()) {
        "1m" -> "1m" to "1d"; "5m" -> "5m" to "5d"; "15m" -> "15m" to "1mo"
        "1h" -> "60m" to "3mo"; "4h" -> "60m" to "6mo"; "1d" -> "1d" to "2y"
        "1w" -> "1wk" to "5y"; "1m" -> "1mo" to "10y"; else -> "1d" to "1y"
    }
    private fun loadYahoo(s: String, tf: String, limit: Int,
                          onResult: (List<OhlcCandle>, String) -> Unit) {
        val ticker = yahooTicker(s) ?: return
        val (interval, range) = yahooInterval(tf)
        val encoded = URLEncoder.encode(ticker, "UTF-8")
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded?range=$range&interval=$interval"
        val req = Request.Builder().url(url).header("User-Agent","Mozilla/5.0 AliSadeghiTradingPro").build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                handler.post { onResult(emptyList(), "Yahoo historical data unavailable: ${e.message}") }
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val result = JSONObject(it.body?.string().orEmpty()).getJSONObject("chart")
                            .getJSONArray("result").getJSONObject(0)
                        val times = result.getJSONArray("timestamp")
                        val q = result.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
                        val opens=q.getJSONArray("open"); val highs=q.getJSONArray("high")
                        val lows=q.getJSONArray("low"); val closes=q.getJSONArray("close")
                        val volumes=q.optJSONArray("volume") ?: JSONArray()
                        val out=mutableListOf<OhlcCandle>()
                        for (i in 0 until times.length()) {
                            if (opens.isNull(i)||highs.isNull(i)||lows.isNull(i)||closes.isNull(i)) continue
                            val epoch = times.getLong(i)
                            val seconds = when (tf.lowercase()) {
                                "1m" -> 60L; "5m" -> 300L; "15m" -> 900L; "30m" -> 1800L
                                "1h" -> 3600L; "4h" -> 14400L; "1d" -> 86400L; "1w" -> 604800L
                                else -> 86400L
                            }
                            val isClosed = epoch + seconds <= System.currentTimeMillis() / 1000L
                            out.add(OhlcCandle(epoch,opens.getDouble(i),highs.getDouble(i),
                                lows.getDouble(i),closes.getDouble(i),
                                if (i<volumes.length()&&!volumes.isNull(i)) volumes.optDouble(i,0.0) else 0.0,isClosed))
                        }
                        val normalized = if (tf.equals("4h", true)) {
                            out.groupBy { it.time / 14400L }.toSortedMap().values.map { bars ->
                                OhlcCandle(bars.first().time, bars.first().open, bars.maxOf { it.high },
                                    bars.minOf { it.low }, bars.last().close, bars.sumOf { it.volume }, true)
                            }
                        } else out
                        handler.post { onResult(normalized.takeLast(limit.coerceIn(1,1000)),
                            "Yahoo Finance • unofficial public historical endpoint") }
                    } catch (e: Exception) {
                        handler.post { onResult(emptyList(), "Yahoo history parse/source error: ${e.message}") }
                    }
                }
            }
        })
    }

    fun connect(symbol: String, interval: String, onCandle: (OhlcCandle)->Unit,
                onStatus: (String)->Unit) {
        close()
        closed=false
        val s=norm(symbol)
        val pair=cryptoPair(s)
        if (pair != null) {
            val tf=binanceInterval(interval)
            if (tf == null) { onStatus("Unsupported live candle interval: $interval"); return }
            val req=Request.Builder().url("wss://data-stream.binance.vision/ws/${pair.lowercase()}@kline_$tf").build()
            socket=http.newWebSocket(req,object:WebSocketListener(){
                override fun onOpen(webSocket:WebSocket,response:Response){handler.post{if(!closed)onStatus("Live Binance candle stream")}}
                override fun onMessage(webSocket:WebSocket,text:String){
                    try{
                        val k=JSONObject(text).getJSONObject("k")
                        val bar=OhlcCandle(k.getLong("t")/1000,k.getString("o").toDouble(),
                            k.getString("h").toDouble(),k.getString("l").toDouble(),
                            k.getString("c").toDouble(),k.getString("v").toDouble(),k.optBoolean("x",false))
                        handler.post{if(!closed)onCandle(bar)}
                    }catch(_:Exception){}
                }
                override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){
                    handler.post{if(!closed)onStatus("Live candle stream unavailable; reload history or change network: ${t.message}")}
                }
            })
        } else if (DerivFeed.isSupported(s)) {
            connectDerivCandles(s, interval, onCandle, onStatus)
        } else if (yahooTicker(s) != null) {
            onStatus("Yahoo public data is historical/indicative; refreshing chart every 60 seconds")
            val task=object:Runnable{override fun run(){
                if(closed)return
                loadYahoo(s,interval,300){bars,status-> if(!closed){bars.lastOrNull()?.let(onCandle);onStatus(status)}}
                if(!closed)handler.postDelayed(this,60_000L)
            }}
            refreshTask=task;handler.post(task)
        } else {
            onStatus("No intraday OHLC stream for this instrument from the selected free reference source.")
        }
    }

    fun close(){
        closed=true
        refreshTask?.let{handler.removeCallbacks(it)};refreshTask=null
        socket?.close(1000,"chart changed");socket=null
    }
}
