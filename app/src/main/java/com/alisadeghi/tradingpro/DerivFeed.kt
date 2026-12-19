package com.alisadeghi.tradingpro

import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Public Deriv market feed. No account, token or API key is sent. */
class DerivFeed {
    private val client = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
    private val handler = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    @Volatile private var closed = false
    private var fallback: Runnable? = null

    fun connect(symbol: String, onTick: (LiveTick) -> Unit, onStatus: (String) -> Unit) {
        close()
        closed = false
        val code = derivSymbol(symbol) ?: run { onStatus("Deriv does not list a mapping for $symbol"); return }
        val request = Request.Builder().url("wss://api.derivws.com/trading/v1/options/ws/public").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("ticks", code).put("subscribe", 1).put("req_id", 2).toString())
                handler.post { if (!closed) onStatus("Connecting • Deriv public $code") }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val root = JSONObject(text)
                    val tick = root.optJSONObject("tick") ?: return
                    val price = tick.optDouble("quote", 0.0)
                    if (price <= 0.0) return
                    val epoch = tick.optLong("epoch", System.currentTimeMillis() / 1000L)
                    handler.post {
                        if (!closed) {
                            onTick(LiveTick(symbol.uppercase(), price,
                                tick.optDouble("bid", 0.0), tick.optDouble("ask", 0.0),
                                "Deriv Public • $code", epoch.toString(), "indicative_live_tick"))
                            onStatus("Live indicative quote • Deriv public feed")
                        }
                    }
                } catch (_: Exception) { }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handler.post { if (!closed) onStatus("Deriv public feed unavailable: ${t.message ?: "connection error"}") }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handler.post { if (!closed) onStatus("Deriv connection closed: $reason") }
            }
        })
    }

    fun close() {
        closed = true
        fallback?.let { handler.removeCallbacks(it) }
        fallback = null
        socket?.close(1000, "chart changed")
        socket = null
    }

    companion object {
        fun derivSymbol(symbol: String): String? {
            val s = symbol.uppercase().replace("/", "").replace("-", "")
            val supported = setOf("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "USDCAD", "AUDUSD", "NZDUSD",
                "EURGBP", "EURJPY", "GBPJPY", "AUDJPY", "EURCHF", "XAUUSD", "XAGUSD")
            if (s !in supported) return null
            return "frx$s"
        }
        fun isSupported(symbol: String) = derivSymbol(symbol) != null
    }
}
