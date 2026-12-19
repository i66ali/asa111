# Ali Sadeghi Trading Pro — Public Feeds + Breakout Scanner (v0.9.1)

## Market data (no API key)
- **Crypto:** Binance public REST (`data-api.binance.vision`) for OHLC history and Binance public WebSocket (`data-stream.binance.vision`) for live trades/candles.
- **Forex / Gold / Silver:** Deriv public WebSocket (`api.derivws.com/trading/v1/options/ws/public`) for live ticks and tick-history candles. The app requests public market data only; it does not send a login, token, or API key.
- **Important:** Deriv quotes are provider-specific indicative quotes. They may differ from a user's broker feed or executable prices. Instrument availability depends on Deriv's currently active symbols and network/region access.
- Stocks and indices still use the existing Yahoo Finance public chart endpoint, which is unofficial and may be delayed, rate-limited, or unavailable. They are not part of the guaranteed live-feed set.

## Scanner and signals
- Added a 15-minute live scanner for BTC, ETH, BNB, SOL, XRP, EURUSD, GBPUSD, USDJPY and XAUUSD.
- Added a breakout assessment based on 20-bar support/resistance, EMA 9/21, RSI, ATR-style range, volume when supplied by the source, and a 1-hour EMA trend confirmation.
- BUY/SELL are only produced from a **closed** candle with trend, RSI and volume checks. WATCH states can appear while the current candle approaches a level.
- Entry, stop loss and three risk-multiple targets are estimates from the selected data provider, not trade instructions or guaranteed outcomes.
- The Chart screen also shows the selected symbol's breakout assessment. Historical Deriv/Yahoo candles are marked open until their interval has elapsed, so an unfinished candle cannot trigger a confirmed BUY/SELL.

## Existing features retained
- Native UT Bot / LinReg indicator engine, chart renderer, Pine Editor, watchlist, manual price alerts and Gold Daily section.
- 15m is the default chart timeframe.

## Build
Open in Android Studio and run Gradle sync, then Build > Build APK(s). GitHub Actions is configured to build a debug APK with JDK 17 and Gradle 8.9.

## Limitations
- Public endpoints can impose rate limits, change availability, or block connections in some regions/networks.
- The scanner currently monitors the nine listed instruments, not every symbol on every exchange.
- Signals are informational only. This app does not place trades, guarantee profits, or run background notifications in this build.
- Verify the feed against your broker before using prices for a live decision.
