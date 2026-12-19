import asyncio
import json
import os
import time
from datetime import datetime, timezone
from typing import AsyncIterator
from urllib.request import Request, urlopen

import websockets
from dotenv import load_dotenv
from fastapi import FastAPI, WebSocket, WebSocketDisconnect

load_dotenv()
app = FastAPI(title="Ali Sadeghi Trading Pro Free Market Gateway", version="0.4.0")

# Optional MT5 override. Free public feeds work without credentials or API keys.
try:
    MT5_SYMBOL_MAP = json.loads(os.getenv("MT5_SYMBOL_MAP", "{}"))
except json.JSONDecodeError:
    MT5_SYMBOL_MAP = {}

# Internal symbols supported by free public feeds.
CRYPTO_BINANCE = {
    "BTCUSD": "btcusdt", "BTCUSDT": "btcusdt",
    "ETHUSD": "ethusdt", "ETHUSDT": "ethusdt",
    "BNBUSD": "bnbusdt", "SOLUSD": "solusdt",
    "XRPUSD": "xrpusdt", "ADAUSD": "adausdt",
    "DOGEUSD": "dogeusdt", "LTCUSD": "ltcusdt",
}
CRYPTO_COINBASE = {
    "BTCUSD": "BTC-USD", "BTCUSDT": "BTC-USD",
    "ETHUSD": "ETH-USD", "ETHUSDT": "ETH-USD",
    "SOLUSD": "SOL-USD", "XRPUSD": "XRP-USD",
    "ADAUSD": "ADA-USD", "DOGEUSD": "DOGE-USD", "LTCUSD": "LTC-USD",
}
# Frankfurter provides daily reference FX rates, not executable/live broker quotes.
FX_PAIRS = {
    "EURUSD": ("EUR", "USD"), "GBPUSD": ("GBP", "USD"),
    "USDJPY": ("USD", "JPY"), "USDCHF": ("USD", "CHF"),
    "USDCAD": ("USD", "CAD"), "AUDUSD": ("AUD", "USD"),
    "NZDUSD": ("NZD", "USD"), "EURGBP": ("EUR", "GBP"),
    "EURJPY": ("EUR", "JPY"), "GBPJPY": ("GBP", "JPY"),
    "EURCHF": ("EUR", "CHF"), "AUDJPY": ("AUD", "JPY"),
}


def utc_iso(ts: float | None = None) -> str:
    return datetime.fromtimestamp(ts or time.time(), tz=timezone.utc).isoformat()


def normalize_symbol(symbol: str) -> str:
    return symbol.strip().upper().replace("/", "").replace("-", "")


async def stream_mt5(symbol: str) -> AsyncIterator[dict]:
    """Optional broker feed, available only when MT5 terminal + Python package run on Windows."""
    try:
        import MetaTrader5 as mt5
    except Exception as exc:
        raise RuntimeError("MT5 is not installed; free public feed will be used where supported") from exc
    if not mt5.initialize():
        raise RuntimeError(f"MT5 initialize failed: {mt5.last_error()}")
    broker_symbol = MT5_SYMBOL_MAP.get(symbol, symbol)
    try:
        info = mt5.symbol_info(broker_symbol)
        if info is None:
            raise RuntimeError(f"MT5 symbol not found: {broker_symbol}")
        if not info.visible and not mt5.symbol_select(broker_symbol, True):
            raise RuntimeError(f"Could not select MT5 symbol: {broker_symbol}")
        last_signature = None
        while True:
            tick = mt5.symbol_info_tick(broker_symbol)
            if tick:
                bid, ask, last = float(tick.bid or 0), float(tick.ask or 0), float(tick.last or 0)
                price = last if last > 0 else ((bid + ask) / 2 if bid > 0 and ask > 0 else max(bid, ask))
                sig = (tick.time_msc, bid, ask, last)
                if price > 0 and sig != last_signature:
                    last_signature = sig
                    yield {"type": "tick", "symbol": symbol, "source": "MT5", "price": price,
                           "bid": bid, "ask": ask, "timestamp": utc_iso(tick.time),
                           "timestamp_ms": int(tick.time_msc), "market_data_kind": "broker_tick"}
            await asyncio.sleep(0.5)
    finally:
        mt5.shutdown()


async def stream_binance(symbol: str) -> AsyncIterator[dict]:
    pair = CRYPTO_BINANCE.get(symbol)
    if not pair:
        raise RuntimeError(f"No free Binance symbol mapping for {symbol}")
    url = f"wss://stream.binance.com:443/ws/{pair}@trade"
    async with websockets.connect(url, ping_interval=20, ping_timeout=20, close_timeout=5) as ws:
        async for raw in ws:
            data = json.loads(raw)
            price = float(data.get("p", 0))
            if price > 0:
                ts = int(data.get("T", int(time.time() * 1000)))
                yield {"type": "tick", "symbol": symbol, "provider_symbol": pair.upper(),
                       "source": "Binance Public", "price": price, "bid": 0, "ask": 0,
                       "timestamp": utc_iso(ts / 1000), "timestamp_ms": ts,
                       "market_data_kind": "live_crypto_trade", "quote_currency": "USDT"}


async def stream_coinbase(symbol: str) -> AsyncIterator[dict]:
    product = CRYPTO_COINBASE.get(symbol)
    if not product:
        raise RuntimeError(f"No free Coinbase symbol mapping for {symbol}")
    url = "wss://ws-feed.exchange.coinbase.com"
    async with websockets.connect(url, ping_interval=20, ping_timeout=20, close_timeout=5) as ws:
        await ws.send(json.dumps({"type": "subscribe", "product_ids": [product], "channels": ["ticker"]}))
        async for raw in ws:
            data = json.loads(raw)
            if data.get("type") == "ticker" and data.get("product_id") == product:
                price = float(data.get("price", 0))
                if price > 0:
                    ts_text = data.get("time") or utc_iso()
                    yield {"type": "tick", "symbol": symbol, "provider_symbol": product,
                           "source": "Coinbase Public", "price": price,
                           "bid": float(data.get("best_bid", 0) or 0),
                           "ask": float(data.get("best_ask", 0) or 0),
                           "timestamp": ts_text, "timestamp_ms": int(time.time() * 1000),
                           "market_data_kind": "live_crypto_trade", "quote_currency": "USD"}


def fetch_frankfurter(base: str, quote: str) -> dict:
    url = f"https://api.frankfurter.dev/v1/latest?base={base}&symbols={quote}"
    req = Request(url, headers={"User-Agent": "AliSadeghiTradingPro/0.3"})
    with urlopen(req, timeout=12) as response:
        return json.loads(response.read().decode("utf-8"))


async def stream_frankfurter(symbol: str) -> AsyncIterator[dict]:
    pair = FX_PAIRS.get(symbol)
    if not pair:
        raise RuntimeError(f"{symbol} is not in the free FX reference-rate symbol list")
    base, quote = pair
    last_date = None
    while True:
        try:
            result = await asyncio.to_thread(fetch_frankfurter, base, quote)
            price = float(result["rates"][quote])
            rate_date = result.get("date", "")
            if price > 0 and rate_date != last_date:
                last_date = rate_date
                yield {"type": "tick", "symbol": symbol, "provider_symbol": f"{base}/{quote}",
                       "source": "Frankfurter (daily reference)", "price": price,
                       "bid": 0, "ask": 0, "timestamp": f"{rate_date}T00:00:00+00:00",
                       "timestamp_ms": int(time.time() * 1000),
                       "market_data_kind": "daily_reference_rate", "is_delayed_reference": True}
        except Exception as exc:
            yield {"type": "status", "status": "provider_error", "message": f"Frankfurter: {exc}"}
        await asyncio.sleep(900)  # Avoid needless requests; this is a daily reference feed.


async def stream_auto(symbol: str) -> AsyncIterator[dict]:
    """Auto-select a no-key public feed by asset class; retry with fallback providers."""
    if symbol in CRYPTO_BINANCE:
        while True:
            try:
                async for tick in stream_binance(symbol):
                    yield tick
            except Exception as binance_error:
                yield {"type": "status", "status": "fallback", "message": f"Binance unavailable: {binance_error}",
                       "next_source": "Coinbase Public"}
            try:
                async for tick in stream_coinbase(symbol):
                    yield tick
            except Exception as coinbase_error:
                yield {"type": "status", "status": "fallback", "message": f"Coinbase unavailable: {coinbase_error}",
                       "next_source": "Binance Public", "retry_in_seconds": 5}
            await asyncio.sleep(5)
    elif symbol in FX_PAIRS:
        async for tick in stream_frankfurter(symbol):
            yield tick
    else:
        # Precious metals and equities need a broker or a separately licensed data provider.
        try:
            async for tick in stream_mt5(symbol):
                yield tick
        except Exception as exc:
            yield {"type": "status", "status": "unsupported_free_feed", "symbol": symbol,
                   "message": f"No no-key public feed configured for {symbol}. Optional MT5 failed: {exc}",
                   "supported_free_crypto": sorted(CRYPTO_BINANCE.keys()),
                   "supported_free_fx": sorted(FX_PAIRS.keys())}
            return




# ---------------- Historical and streaming OHLC candles ----------------
BINANCE_INTERVALS = {"1m","3m","5m","15m","30m","1h","2h","4h","6h","12h","1d","1w"}
def binance_interval(tf: str) -> str:
    if tf not in BINANCE_INTERVALS:
        raise ValueError(f"Unsupported Binance timeframe: {tf}")
    return tf

def fetch_binance_klines(symbol: str, interval: str, limit: int) -> list:
    pair = CRYPTO_BINANCE.get(symbol)
    if not pair:
        raise RuntimeError("Free historical OHLC is currently configured for crypto symbols only")
    interval = binance_interval(interval)
    url = f"https://api.binance.com/api/v3/klines?symbol={pair.upper()}&interval={interval}&limit={max(1,min(limit,1000))}"
    req = Request(url, headers={"User-Agent":"AliSadeghiTradingPro/0.4"})
    with urlopen(req, timeout=15) as response:
        rows = json.loads(response.read().decode("utf-8"))
    return [{
        "time": int(row[0] // 1000), "open": float(row[1]), "high": float(row[2]),
        "low": float(row[3]), "close": float(row[4]), "volume": float(row[5]),
        "closed": int(row[6]) < int(time.time()*1000)
    } for row in rows]

@app.get("/candles/{symbol}")
async def historical_candles(symbol: str, interval: str = "1h", limit: int = 300):
    symbol = normalize_symbol(symbol)
    try:
        candles = await asyncio.to_thread(fetch_binance_klines, symbol, interval, limit)
        return {"symbol":symbol, "interval":interval, "source":"Binance Public REST",
                "market_data_kind":"exchange_ohlc", "candles":candles}
    except Exception as exc:
        return {"symbol":symbol, "interval":interval, "source":"unavailable",
                "market_data_kind":"unavailable", "candles":[], "message":str(exc)}

@app.websocket("/ws/candles/{symbol}")
async def candle_socket(websocket: WebSocket, symbol: str):
    await websocket.accept()
    symbol = normalize_symbol(symbol)
    interval = websocket.query_params.get("interval", "1m")
    try:
        pair = CRYPTO_BINANCE.get(symbol)
        if not pair:
            await websocket.send_json({"type":"status","status":"unsupported",
                "message":"Live exchange candles are currently available for supported crypto pairs only."})
            await websocket.close()
            return
        interval = binance_interval(interval)
        url = f"wss://stream.binance.com:443/ws/{pair}@kline_{interval}"
        async with websockets.connect(url, ping_interval=20, ping_timeout=20, close_timeout=5) as ws:
            async for raw in ws:
                data = json.loads(raw)
                k = data.get("k", {})
                await websocket.send_json({"type":"candle","symbol":symbol,"interval":interval,
                    "source":"Binance Public","market_data_kind":"exchange_ohlc",
                    "time":int(k.get("t",0)//1000),"open":float(k.get("o",0)),
                    "high":float(k.get("h",0)),"low":float(k.get("l",0)),
                    "close":float(k.get("c",0)),"volume":float(k.get("v",0)),
                    "closed":bool(k.get("x",False))})
    except WebSocketDisconnect:
        pass
    except Exception as exc:
        try:
            await websocket.send_json({"type":"status","status":"error","message":str(exc)})
            await websocket.close(code=1011)
        except Exception:
            pass


@app.get("/health")
async def health():
    return {
        "status": "ok", "service": "Ali Sadeghi Trading Pro", "version": "0.4.0",
        "free_crypto": "Binance public WebSocket with Coinbase public fallback; no API key",
        "free_forex": "Frankfurter daily reference rates; no API key; not intraday/live broker quotes",
        "mt5_optional": True,
        "crypto_symbols": sorted(CRYPTO_BINANCE.keys()),
        "forex_symbols": sorted(FX_PAIRS.keys()),
    }


@app.websocket("/ws/{symbol}")
async def market_socket(websocket: WebSocket, symbol: str):
    await websocket.accept()
    symbol = normalize_symbol(symbol)
    requested = websocket.query_params.get("source", "auto").lower()
    await websocket.send_json({"type": "status", "status": "connected", "symbol": symbol,
                               "requested_source": requested, "timestamp": utc_iso()})
    try:
        if requested == "mt5":
            iterator = stream_mt5(symbol)
        elif requested == "binance":
            iterator = stream_binance(symbol)
        elif requested == "coinbase":
            iterator = stream_coinbase(symbol)
        elif requested == "frankfurter":
            iterator = stream_frankfurter(symbol)
        else:
            iterator = stream_auto(symbol)
        async for item in iterator:
            await websocket.send_json(item)
    except WebSocketDisconnect:
        pass
    except Exception as exc:
        try:
            await websocket.send_json({"type": "status", "status": "error", "symbol": symbol,
                                       "message": str(exc), "timestamp": utc_iso()})
            await websocket.close(code=1011)
        except Exception:
            pass
