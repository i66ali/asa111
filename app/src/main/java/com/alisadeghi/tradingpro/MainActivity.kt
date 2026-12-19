package com.alisadeghi.tradingpro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.sqrt

private val bg = Color(0xFF0B1220)
private val panel = Color(0xFF121D2E)
private val fg = Color(0xFFE8EEF8)
private val muted = Color(0xFF8EA0B8)
private val green = Color(0xFF18C78A)
private val red = Color(0xFFFF647C)
private val blue = Color(0xFF5C9DFF)

private data class Instrument(val symbol: String, val name: String, val group: String)
private val instruments = listOf(
    Instrument("EURUSD", "Euro / US Dollar", "Forex"), Instrument("GBPUSD", "Pound / US Dollar", "Forex"),
    Instrument("USDJPY", "US Dollar / Japanese Yen", "Forex"), Instrument("USDCHF", "US Dollar / Swiss Franc", "Forex"),
    Instrument("USDCAD", "US Dollar / Canadian Dollar", "Forex"), Instrument("AUDUSD", "Australian Dollar / US Dollar", "Forex"),
    Instrument("NZDUSD", "New Zealand Dollar / US Dollar", "Forex"), Instrument("EURGBP", "Euro / Pound", "Forex"),
    Instrument("EURJPY", "Euro / Yen", "Forex"), Instrument("GBPJPY", "Pound / Yen", "Forex"),
    Instrument("AUDJPY", "Australian Dollar / Yen", "Forex"), Instrument("EURCHF", "Euro / Swiss Franc", "Forex"),
    Instrument("XAUUSD", "Gold / US Dollar (Deriv indicative feed)", "Gold"), Instrument("XAGUSD", "Silver / US Dollar (Deriv indicative feed)", "Gold"),
    Instrument("BTCUSD", "Bitcoin / US Dollar", "Crypto"), Instrument("ETHUSD", "Ethereum / US Dollar", "Crypto"),
    Instrument("BNBUSD", "BNB / US Dollar", "Crypto"), Instrument("SOLUSD", "Solana / US Dollar", "Crypto"),
    Instrument("XRPUSD", "XRP / US Dollar", "Crypto"), Instrument("ADAUSD", "Cardano / US Dollar", "Crypto"),
    Instrument("DOGEUSD", "Dogecoin / US Dollar", "Crypto"), Instrument("LTCUSD", "Litecoin / US Dollar", "Crypto"),
    Instrument("TRXUSD", "TRON / US Dollar", "Crypto"), Instrument("AVAXUSD", "Avalanche / US Dollar", "Crypto"),
    Instrument("LINKUSD", "Chainlink / US Dollar", "Crypto"), Instrument("DOTUSD", "Polkadot / US Dollar", "Crypto"),
    Instrument("BCHUSD", "Bitcoin Cash / US Dollar", "Crypto"), Instrument("ATOMUSD", "Cosmos / US Dollar", "Crypto"),
    Instrument("UNIUSD", "Uniswap / US Dollar", "Crypto"), Instrument("ETCUSD", "Ethereum Classic / US Dollar", "Crypto"),
    Instrument("NEARUSD", "NEAR / US Dollar", "Crypto"), Instrument("APTUSD", "Aptos / US Dollar", "Crypto"),
    Instrument("SHIBUSD", "Shiba Inu / US Dollar", "Crypto"), Instrument("FILUSD", "Filecoin / US Dollar", "Crypto"),
    Instrument("AAPL", "Apple Inc.", "Stocks"), Instrument("NVDA", "NVIDIA", "Stocks"),
    Instrument("MSFT", "Microsoft", "Stocks"), Instrument("AMZN", "Amazon", "Stocks"),
    Instrument("GOOGL", "Alphabet", "Stocks"), Instrument("TSLA", "Tesla", "Stocks"),
    Instrument("META", "Meta Platforms", "Stocks"), Instrument("AMD", "AMD", "Stocks"),
    Instrument("NFLX", "Netflix", "Stocks"), Instrument("JPM", "JPMorgan", "Stocks"),
    Instrument("SPX500", "S&P 500 Index", "Indices"), Instrument("NAS100", "Nasdaq 100", "Indices"),
    Instrument("US30", "Dow Jones 30", "Indices"), Instrument("DXY", "US Dollar Index", "Indices")
)
private data class PriceAlert(val symbol: String, val target: Double, val above: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TradingApp() }
    }
}

@Composable
fun TradingApp() {
    var tab by remember { mutableStateOf("Chart") }
    var market by remember { mutableStateOf("All") }
    var symbol by remember { mutableStateOf("BTCUSD") }
    var tf by remember { mutableStateOf("15m") }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = darkColorScheme(background = bg, surface = panel, primary = blue, onSurface = fg)) {
        Scaffold(containerColor = bg, topBar = {
            Column(Modifier.background(bg).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("ALI SADEGHI", color = blue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("TRADING PRO", color = fg, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }) { Icon(Icons.Default.Search, null, tint = fg) }
                }
                if (searching) {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Search any supported symbol") })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("All", "Forex", "Gold", "Crypto", "Stocks", "Indices").forEach {
                        FilterChip(selected = market == it, onClick = { market = it }, label = { Text(it) })
                    }
                }
            }
        }, bottomBar = {
            NavigationBar(containerColor = panel) {
                listOf("Watchlist", "Chart", "Scanner", "Markets", "Gold Daily", "Pine Editor").forEach { item ->
                    NavigationBarItem(selected = tab == item, onClick = { tab = item },
                        icon = { Icon(when (item) { "Chart" -> Icons.Default.ShowChart; "Scanner" -> Icons.Default.Search; "Pine Editor" -> Icons.Default.Edit; "Markets" -> Icons.Default.Public; "Gold Daily" -> Icons.Default.CloudDownload; else -> Icons.Default.Star }, null) },
                        label = { Text(item, maxLines = 1) })
                }
            }
        }) { pad ->
            when (tab) {
                "Chart" -> ChartPage(pad, symbol, tf, { tf = it })
                "Scanner" -> MarketScannerPage(pad, { symbol = it; tab = "Chart" })
                "Pine Editor" -> PineEditorPage(pad)
                "Gold Daily" -> GoldDailyPage(pad)
                else -> WatchlistPage(pad, market, query, { symbol = it; tab = "Chart" })
            }
        }
    }
}

@Composable
fun MarketScannerPage(pad: PaddingValues, onSelect: (String) -> Unit) {
    val symbols = remember { listOf("BTCUSD", "ETHUSD", "BNBUSD", "SOLUSD", "XRPUSD", "EURUSD", "GBPUSD", "USDJPY", "XAUUSD") }
    val marketBars = remember { androidx.compose.runtime.mutableStateMapOf<String, List<OhlcCandle>>() }
    val higherBars = remember { androidx.compose.runtime.mutableStateMapOf<String, List<OhlcCandle>>() }
    val feedStates = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    DisposableEffect(Unit) {
        val clients = symbols.associateWith { CandleDataClient() }
        clients.forEach { (symbol, client) ->
            client.loadHistory(symbol, "1h", 80) { bars, _ -> higherBars[symbol] = bars }
            client.loadHistory(symbol, "15m", 100) { bars, status ->
                marketBars[symbol] = bars
                feedStates[symbol] = status
            }
            client.connect(symbol, "15m", { bar ->
                val old = marketBars[symbol].orEmpty()
                marketBars[symbol] = (old.filterNot { it.time == bar.time } + bar).sortedBy { it.time }.takeLast(120)
            }, { status -> feedStates[symbol] = status })
        }
        onDispose { clients.values.forEach { it.close() } }
    }
    LazyColumn(Modifier.padding(pad).fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("LIVE BREAKOUT SCANNER • 15M", color = blue, fontWeight = FontWeight.Bold)
            Text("9 liquid symbols • 15m setup + 1H trend filter • live candle updates", color = muted, fontSize = 10.sp)
            Text("BUY/SELL require a closed candle; WATCH is an early heads-up, not an entry order.", color = muted, fontSize = 10.sp)
        }
        items(symbols) { symbol ->
            val bars = marketBars[symbol].orEmpty()
            val confirmation = higherBars[symbol].orEmpty()
            val signal = remember(bars, confirmation) { BreakoutEngine.evaluate(bars, confirmation) }
            Card(Modifier.fillMaxWidth().clickable { onSelect(symbol) }, colors = CardDefaults.cardColors(containerColor = panel)) {
                Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(symbol, color = fg, fontWeight = FontWeight.Bold)
                        Text(signal?.state ?: "LOADING", color = when (signal?.state) { "BUY", "WATCH BUY" -> green; "SELL", "WATCH SELL" -> red; else -> blue }, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    if (signal != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Score ${signal.score}/100", color = muted, fontSize = 10.sp)
                            Text("Price ${"%.5f".format(bars.lastOrNull()?.close ?: signal.entry)}", color = fg, fontSize = 10.sp)
                            if (signal.state in setOf("BUY", "SELL", "WATCH BUY", "WATCH SELL"))
                                Text("SL ${"%.5f".format(signal.stopLoss)}", color = red, fontSize = 10.sp)
                        }
                        Text(signal.reason, color = muted, fontSize = 9.sp, maxLines = 2)
                    } else {
                        Text(feedStates[symbol] ?: "Waiting for 15m history…", color = muted, fontSize = 9.sp, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
fun WatchlistPage(pad: PaddingValues, market: String, query: String, onSelect: (String) -> Unit) {
    val list = instruments.filter { (market == "All" || it.group == market) &&
        (query.isBlank() || it.symbol.contains(query, true) || it.name.contains(query, true)) }
    LazyColumn(Modifier.padding(pad).fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        item { Text("MARKETS • ${list.size} INSTRUMENTS", color = blue, fontWeight = FontWeight.Bold) }
        items(list) { item ->
            Card(Modifier.fillMaxWidth().clickable { onSelect(item.symbol) }, colors = CardDefaults.cardColors(containerColor = panel)) {
                Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column { Text(item.symbol, color = fg, fontWeight = FontWeight.Bold); Text(item.name, color = muted, fontSize = 11.sp) }
                    Text(item.group, color = blue, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun ChartPage(pad: PaddingValues, symbol: String, tf: String, onTf: (String) -> Unit) {
    val context = LocalContext.current
    val instrument = instruments.firstOrNull { it.symbol == symbol } ?: Instrument(symbol, symbol, "Other")
    var liveTick by remember(symbol) { mutableStateOf<LiveTick?>(null) }
    var candles by remember(symbol, tf) { mutableStateOf<List<OhlcCandle>>(emptyList()) }
    var confirmCandles by remember(symbol) { mutableStateOf<List<OhlcCandle>>(emptyList()) }
    var candleStatus by remember(symbol, tf) { mutableStateOf("Loading OHLC history…") }
    var feedStatus by remember(symbol) { mutableStateOf("Connecting to public data source…") }
    var selectedIndicators by remember(symbol) { mutableStateOf(setOf("EMA 20")) }
    var drawingTool by remember(symbol) { mutableStateOf("Off") }
    var drawings by remember(symbol) { mutableStateOf(listOf<ChartMark>()) }
    var showAlertDialog by remember(symbol) { mutableStateOf(false) }
    var alertPrice by remember(symbol) { mutableStateOf("") }
    var alertAbove by remember(symbol) { mutableStateOf(true) }
    var alerts by remember(symbol) { mutableStateOf(loadAlerts(context, symbol)) }
    var alertMessage by remember(symbol) { mutableStateOf("") }
    val pinePrefs = remember { context.getSharedPreferences("pine_editor", android.content.Context.MODE_PRIVATE) }
    var pineCode by remember { mutableStateOf(pinePrefs.getString("script", null) ?: PINE_STARTER) }
    var pineEnabled by remember { mutableStateOf(pinePrefs.getBoolean("enabled", false)) }
    var lastPineAlertKey by remember(symbol, tf) { mutableStateOf("") }
    val pineEvaluation = remember(candles, pineCode, pineEnabled) {
        if (pineEnabled) PineLiteEngine.evaluate(pineCode, candles) else PineEvaluation(emptyList(), emptyList(), emptyList())
    }
    val firedPineSignal = pineEvaluation.signals.firstOrNull { it.fired }
    val breakoutSignal = remember(candles, confirmCandles) { BreakoutEngine.evaluate(candles, confirmCandles) }
    LaunchedEffect(candles.lastOrNull()?.time, firedPineSignal?.title, pineEnabled) {
        val barTime = candles.lastOrNull()?.time ?: 0L
        val key = "$barTime:${firedPineSignal?.title.orEmpty()}"
        if (pineEnabled && firedPineSignal != null && barTime > 0L && key != lastPineAlertKey) {
            lastPineAlertKey = key
            alertMessage = "PINE • ${firedPineSignal.title}: ${firedPineSignal.message}"
        }
    }

    DisposableEffect(symbol) {
        val client = MarketDataClient()
        client.connect(symbol, { tick ->
            liveTick = tick
            feedStatus = "${tick.marketDataKind.uppercase()} • ${tick.source}"
            val hit = alerts.firstOrNull { it.symbol == symbol && if (it.above) tick.price >= it.target else tick.price <= it.target }
            if (hit != null) {
                alertMessage = "${hit.symbol} reached ${"%.6f".format(hit.target)}"
                alerts = alerts - hit
                saveAlerts(context, symbol, alerts)
            }
        }, { feedStatus = it })
        onDispose { client.close() }
    }
    DisposableEffect(symbol) {
        val confirmClient = CandleDataClient()
        confirmClient.loadHistory(symbol, "1h", 100) { bars, _ -> confirmCandles = bars }
        onDispose { confirmClient.close() }
    }
    DisposableEffect(symbol, tf) {
        val client = CandleDataClient()
        client.loadHistory(symbol, tf.lowercase(), 240) { bars, status -> candles = bars; candleStatus = status }
        client.connect(symbol, tf.lowercase(), { bar ->
            candles = (candles.filterNot { it.time == bar.time } + bar).sortedBy { it.time }.takeLast(500)
        }, { status -> candleStatus = status })
        onDispose { client.close() }
    }

    Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 11.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(symbol, color = fg, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(instrument.name, color = muted, fontSize = 11.sp, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(liveTick?.price?.let { "%.5f".format(it) } ?: "—", color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(if (liveTick != null) liveTick!!.source else feedStatus, color = if (liveTick != null) green else muted, fontSize = 9.sp, maxLines = 2)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("1m", "5m", "15m", "1H", "4H", "1D", "1W").forEach { FilterChip(selected = tf == it, onClick = { onTf(it) }, label = { Text(it) }) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Indicators", color = muted, fontSize = 10.sp)
            listOf("EMA 20", "EMA 50", "SMA 20", "BB 20").forEach { name ->
                FilterChip(selected = name in selectedIndicators, onClick = {
                    selectedIndicators = if (name in selectedIndicators) selectedIndicators - name else selectedIndicators + name
                }, label = { Text(name, fontSize = 10.sp) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Draw", color = muted, fontSize = 10.sp)
            listOf("Off", "Horizontal", "Trendline").forEach { tool ->
                FilterChip(selected = drawingTool == tool, onClick = { drawingTool = tool }, label = { Text(tool, fontSize = 10.sp) })
            }
            TextButton(onClick = { drawings = emptyList() }) { Text("Clear", fontSize = 10.sp) }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = { showAlertDialog = true }) { Icon(Icons.Default.NotificationsActive, "Add alert", tint = blue) }
        }
        if (alertMessage.isNotBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF263B37))) {
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ALERT: $alertMessage", color = green, fontSize = 11.sp)
                    TextButton(onClick = { alertMessage = "" }) { Text("OK") }
                }
            }
        }
        if (alerts.isNotEmpty()) Text("Active price alerts: ${alerts.count { it.symbol == symbol }} • while chart is open", color = blue, fontSize = 10.sp)
        if (pineEnabled) {
            Text("Pine indicator ACTIVE • ${pineEvaluation.plots.size} plots • ${pineEvaluation.signals.size} alert rules", color = green, fontSize = 10.sp)
            pineEvaluation.errors.take(1).forEach { Text(it, color = red, fontSize = 9.sp) }
        }
        if (pineEnabled && pineEvaluation.dashboard.isNotEmpty()) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF171B25)),
                shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(horizontal = 11.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("UT BOT + LINREG • MARKET DASHBOARD", color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        val state = pineEvaluation.dashboard.firstOrNull { it.first == "Market state" }?.second ?: "—"
                        Text(state, color = if (state == "LONG") green else if (state == "SHORT") red else muted,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    pineEvaluation.dashboard.drop(1).chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            pair.forEach { (label, value) ->
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, color = muted, fontSize = 9.sp, maxLines = 1)
                                    Text(value, color = when { value.contains("BULL") || value == "LONG" || value == "ABOVE AVG" || value == "PRICE ABOVE" -> green; value.contains("BEAR") || value == "SHORT" || value == "BELOW AVG" || value == "PRICE BELOW" -> red; else -> fg },
                                        fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
        breakoutSignal?.let { signal ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF172437)),
                shape = RoundedCornerShape(10.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("BREAKOUT • ${signal.state}", color = when { signal.state == "BUY" || signal.state == "WATCH BUY" -> green; signal.state == "SELL" || signal.state == "WATCH SELL" -> red; else -> blue }, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        Text("Score ${signal.score}/100", color = fg, fontSize = 10.sp)
                    }
                    Text(signal.reason, color = muted, fontSize = 9.sp, maxLines = 2)
                    if (signal.state in setOf("BUY", "SELL", "WATCH BUY", "WATCH SELL")) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Entry ${"%.5f".format(signal.entry)}", color = fg, fontSize = 9.sp)
                            Text("SL ${"%.5f".format(signal.stopLoss)}", color = red, fontSize = 9.sp)
                            Text("TP1 ${"%.5f".format(signal.tp1)}", color = green, fontSize = 9.sp)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("TP2 ${"%.5f".format(signal.tp2)}", color = green, fontSize = 9.sp)
                            Text("TP3 ${"%.5f".format(signal.tp3)}", color = green, fontSize = 9.sp)
                            Text("S/R ${"%.5f".format(signal.support)} / ${"%.5f".format(signal.resistance)}", color = muted, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
        CandlestickChart(Modifier.fillMaxWidth().weight(1f).padding(top = 2.dp), candles, selectedIndicators, drawingTool, drawings, pineEvaluation.plots, symbol, liveTick?.price ?: candles.lastOrNull()?.close, pineEvaluation.buyIndices, pineEvaluation.sellIndices) { mark ->
            drawings = if (drawingTool == "Horizontal") drawings + mark else if (drawingTool == "Trendline" && drawings.count { it.kind == "Trendline" } % 2 == 1) drawings + mark else drawings + mark
        }
        Text(if (candles.isNotEmpty()) "$candleStatus • ${candles.size} candles" else candleStatus,
            color = if (candles.isNotEmpty()) green else muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("BUY/SELL only after candle close. WATCH is preliminary. Deriv FX/gold quotes are indicative, not your broker execution price.", color = muted, fontSize = 9.sp)
    }

    if (showAlertDialog) {
        AlertDialog(onDismissRequest = { showAlertDialog = false }, containerColor = panel,
            title = { Text("Price alert • $symbol", color = fg) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(alertPrice, { alertPrice = it }, label = { Text("Target price") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = alertAbove, onClick = { alertAbove = true }, label = { Text("Crosses above") })
                        FilterChip(selected = !alertAbove, onClick = { alertAbove = false }, label = { Text("Crosses below") })
                    }
                    Text("Alerts are checked while the chart remains open; background notifications are not enabled in this build.", color = muted, fontSize = 11.sp)
                    alerts.filter { it.symbol == symbol }.forEach { a ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${if (a.above) "Above" else "Below"} ${a.target}", color = fg)
                            TextButton(onClick = { alerts = alerts - a; saveAlerts(context, symbol, alerts) }) { Text("Remove") }
                        }
                    }
                }
            }, confirmButton = {
                TextButton(onClick = {
                    val value = alertPrice.toDoubleOrNull()
                    if (value != null && value > 0) {
                        alerts = alerts + PriceAlert(symbol, value, alertAbove)
                        saveAlerts(context, symbol, alerts)
                        alertPrice = ""
                        showAlertDialog = false
                    }
                }) { Text("Save alert") }
            }, dismissButton = { TextButton(onClick = { showAlertDialog = false }) { Text("Cancel") } })
    }
}

data class ChartMark(val kind: String, val x: Float, val y: Float)

@Composable
fun CandlestickChart(
    modifier: Modifier = Modifier,
    candles: List<OhlcCandle>,
    indicators: Set<String> = emptySet(),
    drawingTool: String = "Off",
    marks: List<ChartMark> = emptyList(),
    customPlots: List<PinePlot> = emptyList(),
    symbol: String = "",
    currentPrice: Double? = null,
    buyIndices: List<Int> = emptyList(),
    sellIndices: List<Int> = emptyList(),
    onMark: (ChartMark) -> Unit = {}
) {
    Canvas(modifier.background(panel, RoundedCornerShape(8.dp)).pointerInput(drawingTool, candles, currentPrice) {
        detectTapGestures { point ->
            if (drawingTool != "Off" && candles.isNotEmpty()) {
                val left = 10f; val right = 76f; val top = 18f; val bottom = 20f
                val h = (size.height - top - bottom).coerceAtLeast(1f)
                val candleLow = candles.minOf { it.low }; val candleHigh = candles.maxOf { it.high }
                val live = currentPrice?.takeIf { it.isFinite() && it > 0.0 }
                val baseLow = minOf(candleLow, live ?: candleLow)
                val baseHigh = maxOf(candleHigh, live ?: candleHigh)
                val rawRange = (baseHigh - baseLow).coerceAtLeast(0.0000001)
                val padding = rawRange * 0.04
                val low = baseLow - padding; val high = baseHigh + padding
                val price = high - ((point.y - top) / h).coerceIn(0f, 1f) * (high - low)
                onMark(ChartMark(drawingTool, point.x, price.toFloat()))
            }
        }
    }) {
        val left = 10f; val right = 76f; val top = 18f; val bottom = 20f
        val chartW = (size.width - left - right).coerceAtLeast(1f)
        val chartH = (size.height - top - bottom).coerceAtLeast(1f)
        if (candles.isEmpty()) {
            for (i in 0..5) { val y = top + chartH * i / 5f; drawLine(Color(0xFF26364B), Offset(left, y), Offset(size.width - right, y), 1f) }
        } else {
            val candleLow = candles.minOf { it.low }; val candleHigh = candles.maxOf { it.high }
            val live = currentPrice?.takeIf { it.isFinite() && it > 0.0 }
            val plotValues = customPlots.filterNot { it.title == "UT Regime" }
                .flatMap { it.values.takeLast(minOf(110, candles.size)) }
                .filter { it.isFinite() && it > 0.0 }
            val baseLow = minOf(candleLow, live ?: candleLow, plotValues.minOrNull() ?: candleLow)
            val baseHigh = maxOf(candleHigh, live ?: candleHigh, plotValues.maxOrNull() ?: candleHigh)
            val rawRange = (baseHigh - baseLow).takeIf { it > 0.0000001 } ?: 1.0
            val padding = rawRange * 0.04
            val low = baseLow - padding; val high = baseHigh + padding
            val range = high - low
            fun y(value: Double) = top + ((high - value) / range * chartH).toFloat()
            val axisPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(166, 180, 200)
                textSize = 10f
                textAlign = android.graphics.Paint.Align.RIGHT
                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            }
            val axisCanvas = drawContext.canvas.nativeCanvas
            val precision = when {
                symbol == "XAUUSD" -> 2
                symbol == "XAGUSD" -> 3
                symbol.endsWith("JPY") -> 3
                symbol in setOf("EURUSD", "GBPUSD", "USDCHF", "USDCAD", "AUDUSD", "NZDUSD", "EURGBP", "EURCHF", "AUDJPY", "EURJPY", "GBPJPY") -> 5
                symbol.endsWith("USD") && symbol !in setOf("XAUUSD", "XAGUSD") -> if (high < 1.0) 6 else 2
                else -> 2
            }
            fun priceText(value: Double): String = String.format(java.util.Locale.US, "%." + precision + "f", value)
            for (i in 0..5) {
                val yy = top + chartH * i / 5f
                val level = high - range * i / 5.0
                drawLine(Color(0xFF26364B), Offset(left, yy), Offset(size.width - right, yy), 1f)
                axisCanvas.drawText(priceText(level), size.width - 5f, yy + axisPaint.textSize * 0.35f, axisPaint)
            }
            val visibleStart = (candles.size - 110).coerceAtLeast(0)
            val visible = candles.takeLast(110)
            val step = chartW / visible.size.coerceAtLeast(1)
            val linOpen = customPlots.firstOrNull { it.title == "LinReg Open" }?.values?.takeLast(visible.size)
            val linHigh = customPlots.firstOrNull { it.title == "LinReg High" }?.values?.takeLast(visible.size)
            val linLow = customPlots.firstOrNull { it.title == "LinReg Low" }?.values?.takeLast(visible.size)
            val linClose = customPlots.firstOrNull { it.title == "LinReg Close" }?.values?.takeLast(visible.size)
            val regime = customPlots.firstOrNull { it.title == "UT Regime" }?.values?.takeLast(visible.size)
            visible.forEachIndexed { index, c ->
                val useLin = linOpen != null && linHigh != null && linLow != null && linClose != null &&
                    listOf(linOpen[index], linHigh[index], linLow[index], linClose[index]).all { it.isFinite() }
                val o = if (useLin) linOpen!![index] else c.open
                val h = if (useLin) linHigh!![index] else c.high
                val l = if (useLin) linLow!![index] else c.low
                val cl = if (useLin) linClose!![index] else c.close
                val state = regime?.getOrNull(index) ?: 0.0
                val color = if (useLin && state > 0) green else if (useLin && state < 0) red else if (cl >= o) green else red
                val x = left + index * step + step / 2
                drawLine(color, Offset(x, y(h)), Offset(x, y(l)), 1.3f)
                val bodyTop = minOf(y(o), y(cl))
                val bodyHeight = maxOf(1.4f, abs(y(o) - y(cl)))
                drawRect(color, Offset(x - step * .32f, bodyTop), Size((step * .64f).coerceAtLeast(1f), bodyHeight))
                val absoluteIndex = visibleStart + index
                if (absoluteIndex in buyIndices) {
                    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = android.graphics.Color.rgb(24, 199, 138); textSize = 10f
                        textAlign = android.graphics.Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }
                    axisCanvas.drawText("BUY", x, (y(l) + 16f).coerceAtMost(top + chartH - 2f), labelPaint)
                }
                if (absoluteIndex in sellIndices) {
                    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = android.graphics.Color.rgb(255, 100, 124); textSize = 10f
                        textAlign = android.graphics.Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }
                    axisCanvas.drawText("SELL", x, (y(h) - 7f).coerceAtLeast(top + 10f), labelPaint)
                }
            }
            fun drawSma(period: Int, color: Color) {
                if (visible.size < period) return
                val path = Path()
                for (i in period - 1 until visible.size) {
                    val avg = visible.subList(i - period + 1, i + 1).map { it.close }.average()
                    val point = Offset(left + i * step + step / 2, y(avg))
                    if (i == period - 1) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                }
                drawPath(path, color, style = Stroke(width = 2f))
            }
            fun drawEma(period: Int, color: Color) {
                if (visible.size < period) return
                val alpha = 2.0 / (period + 1.0)
                var ema = visible.take(period).map { it.close }.average()
                val path = Path()
                for (i in period - 1 until visible.size) {
                    if (i > period - 1) ema = visible[i].close * alpha + ema * (1.0 - alpha)
                    val point = Offset(left + i * step + step / 2, y(ema))
                    if (i == period - 1) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                }
                drawPath(path, color, style = Stroke(width = 2f))
            }
            if ("EMA 20" in indicators) drawEma(20, Color(0xFFFFC857))
            if ("EMA 50" in indicators) drawEma(50, Color(0xFFB18CFF))
            if ("SMA 20" in indicators) drawSma(20, Color(0xFF54D6E8))
            if ("BB 20" in indicators && visible.size >= 20) {
                val upper = Path(); val lower = Path()
                for (i in 19 until visible.size) {
                    val vals = visible.subList(i - 19, i + 1).map { it.close }
                    val mean = vals.average(); val sd = sqrt(vals.map { (it - mean) * (it - mean) }.average())
                    val x = left + i * step + step / 2
                    if (i == 19) { upper.moveTo(x, y(mean + 2 * sd)); lower.moveTo(x, y(mean - 2 * sd)) }
                    else { upper.lineTo(x, y(mean + 2 * sd)); lower.lineTo(x, y(mean - 2 * sd)) }
                }
                drawPath(upper, Color(0xFF6EA8FE), style = Stroke(1.5f)); drawPath(lower, Color(0xFF6EA8FE), style = Stroke(1.5f))
            }
            customPlots.filterNot { it.title in setOf("LinReg Open", "LinReg High", "LinReg Low", "LinReg Close", "UT Regime") ||
                it.title.startsWith("Resistance") || it.title.startsWith("Support") }.forEachIndexed { plotIndex, plot ->
                val values = plot.values.takeLast(visible.size)
                if (values.size >= 2) {
                    val path = Path(); var started = false
                    values.forEachIndexed { i, v ->
                        if (v.isFinite() && v >= low && v <= high) {
                            val pt = Offset(left + i * step + step / 2, y(v))
                            if (!started) { path.moveTo(pt.x, pt.y); started = true } else path.lineTo(pt.x, pt.y)
                        } else started = false
                    }
                    val colors = listOf(Color(0xFF58D6C5), Color(0xFFFFA657), Color(0xFFB99CFF), Color(0xFFFF6F91))
                    val plotColor = when {
                        plot.title.contains("Buy", true) || plot.title.contains("Support", true) -> Color(0xFF18C78A)
                        plot.title.contains("Sell", true) || plot.title.contains("Resistance", true) -> Color(0xFFFF647C)
                        plot.title.contains("Signal", true) -> Color(0xFF5C9DFF)
                        else -> colors[plotIndex % colors.size]
                    }
                    drawPath(path, plotColor, style = Stroke(width = 1.6f))
                }
            }
            val shownPrice = currentPrice?.takeIf { it.isFinite() && it > 0.0 } ?: visible.last().close
            val currentY = y(shownPrice)
            if (currentY in top..(top + chartH)) {
                drawLine(blue, Offset(left, currentY), Offset(size.width - right, currentY), 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)))
                val label = priceText(shownPrice)
                val markerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(55, 119, 220)
                    style = android.graphics.Paint.Style.FILL
                }
                val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = 10f
                    textAlign = android.graphics.Paint.Align.CENTER
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
                }
                val markerWidth = textPaint.measureText(label) + 10f
                val markerLeft = size.width - markerWidth - 1f
                axisCanvas.drawRoundRect(markerLeft, currentY - 8f, size.width - 1f, currentY + 8f, 3f, 3f, markerPaint)
                axisCanvas.drawText(label, markerLeft + markerWidth / 2f, currentY + 3.5f, textPaint)
            }
            val horizontal = marks.filter { it.kind == "Horizontal" }
            horizontal.forEach { mark -> drawLine(Color(0xFFFFD166), Offset(left, y(mark.y.toDouble())), Offset(size.width - right, y(mark.y.toDouble())), 2f) }
            val trend = marks.filter { it.kind == "Trendline" }
            trend.chunked(2).forEach { pair -> if (pair.size == 2) drawLine(Color(0xFFFF9F68), Offset(pair[0].x.coerceIn(left, size.width-right), y(pair[0].y.toDouble())), Offset(pair[1].x.coerceIn(left, size.width-right), y(pair[1].y.toDouble())), 2f) }
        }
    }
}

private fun loadAlerts(context: android.content.Context, symbol: String): List<PriceAlert> {
    val raw = context.getSharedPreferences("price_alerts", 0).getString("items", "[]") ?: "[]"
    val arr = JSONArray(raw); val out = mutableListOf<PriceAlert>()
    for (i in 0 until arr.length()) { val j = arr.optJSONObject(i) ?: continue
        if (j.optString("symbol") == symbol) out.add(PriceAlert(symbol, j.optDouble("target"), j.optBoolean("above")))
    }
    return out
}
private fun saveAlerts(context: android.content.Context, symbol: String, alerts: List<PriceAlert>) {
    val prefs = context.getSharedPreferences("price_alerts", 0)
    val old = JSONArray(prefs.getString("items", "[]") ?: "[]")
    val all = mutableListOf<PriceAlert>()
    for (i in 0 until old.length()) { val j = old.optJSONObject(i) ?: continue
        if (j.optString("symbol") != symbol) all.add(PriceAlert(j.optString("symbol"), j.optDouble("target"), j.optBoolean("above")))
    }
    all.addAll(alerts)
    val arr = JSONArray(); all.forEach { arr.put(JSONObject().put("symbol", it.symbol).put("target", it.target).put("above", it.above)) }
    prefs.edit().putString("items", arr.toString()).apply()
}

private const val PINE_STARTER = """//@version=6
indicator("UT Bot + LinReg Candles + Longevity Zones + S/R + Dashboard", overlay=true)
// Native Android implementation is calculated by PineLiteEngine from OHLCV data.
// Paste the original Pine source here if you want to keep it alongside this native runtime.
"""

@Composable
fun PineEditorPage(pad: PaddingValues) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("pine_editor", android.content.Context.MODE_PRIVATE) }
    var code by remember { mutableStateOf(prefs.getString("script", null) ?: PINE_STARTER) }
    var status by remember { mutableStateOf("Pine Script editor • locally saved") }
    Column(Modifier.padding(pad).fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column { Text("PINE EDITOR", color = blue, fontWeight = FontWeight.Bold, fontSize = 18.sp); Text("Edit, save and share scripts", color = muted, fontSize = 11.sp) }
            Text("v5", color = fg, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { prefs.edit().putString("script", code).apply(); status = "Saved on this device" }, modifier = Modifier.weight(1f)) { Text("Save") }
            Button(onClick = { prefs.edit().putString("script", code).putBoolean("enabled", true).apply(); status = "Saved and applied to chart • Pine alerts enabled" }, modifier = Modifier.weight(1.35f)) { Text("Apply to chart") }
            OutlinedButton(onClick = { code = PINE_STARTER; status = "Starter loaded" }, modifier = Modifier.weight(1f)) { Text("Template") }
            OutlinedButton(onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, code) }
                context.startActivity(android.content.Intent.createChooser(send, "Share Pine Script"))
            }, modifier = Modifier.weight(1f)) { Text("Share") }
        }
        OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth().weight(1f),
            textStyle = androidx.compose.ui.text.TextStyle(color = fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
            label = { Text("Pine Script") }, singleLine = false, maxLines = Int.MAX_VALUE)
        Text(status, color = muted, fontSize = 10.sp)
        Text("Native indicator runtime: the supplied UT Bot + LinReg script is recognized by its indicator title and calculated in Kotlin from chart OHLCV. It draws UT trails, LinReg curves and rolling S/R levels. This is not a general TradingView Pine compiler; arbitrary Pine scripts are not supported.", color = muted, fontSize = 10.sp)
    }
}


internal data class GoldDailyQuote(
    val label: String,
    val name: String,
    val price: Long,
    val symbol: String,
    val category: String
)

@Composable
private fun GoldDailyPage(pad: PaddingValues) {
    var quotes by remember { mutableStateOf<List<GoldDailyQuote>>(emptyList()) }
    var lastUpdate by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("Gold Daily • Daneshjooyar API") }
    var message by remember { mutableStateOf("در حال دریافت اطلاعات بازار…") }
    var loading by remember { mutableStateOf(false) }
    var refreshSignal by remember { mutableStateOf(0) }
    var category by remember { mutableStateOf("همه") }

    suspend fun refresh() {
        loading = true
        try {
            val result = withContext(Dispatchers.IO) { GoldDailyFeed.fetch() }
            quotes = result.quotes
            lastUpdate = result.lastUpdate
            source = result.source
            message = if (quotes.isEmpty()) "سرویس داده‌ای برنگرداند." else "اطلاعات با موفقیت دریافت شد."
        } catch (e: Exception) {
            message = "خطا در دریافت اطلاعات: ${e.message ?: "اتصال برقرار نشد"}"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(refreshSignal) { refresh() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5 * 60 * 1000L)
            refresh()
        }
    }

    val visible = quotes.filter { category == "همه" || it.category == category }
    Column(
        Modifier.padding(pad).fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("GOLD DAILY MARKET DATA", color = blue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("منبع: $source", color = muted, fontSize = 10.sp)
                if (lastUpdate.isNotBlank()) Text("آخرین به‌روزرسانی: $lastUpdate", color = muted, fontSize = 10.sp)
            }
            IconButton(onClick = { refreshSignal++ }) {
                Icon(Icons.Default.CloudDownload, contentDescription = "Gold Daily", tint = if (loading) muted else green)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("همه", "طلا", "ارز", "رمزارز").forEach { item ->
                FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item) })
            }
        }
        Text(message, color = if (quotes.isNotEmpty()) green else muted, fontSize = 11.sp)
        if (loading && quotes.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(visible) { quote ->
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = panel)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(quote.label, color = fg, fontWeight = FontWeight.Bold)
                            Text("${quote.name} • ${quote.symbol}", color = muted, fontSize = 10.sp)
                        }
                        Text(
                            "%,d ریال".format(quote.price),
                            color = green,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}
