# v0.9.1 audit fixes

- Fixed candle closure classification for Deriv and Yahoo historical data. The current in-progress candle is no longer marked closed before its interval ends. This protects the scanner's closed-candle BUY/SELL rule.
- Revalidated ZIP integrity and compiled the pure Kotlin BreakoutEngine locally.

# v0.9.0 changes retained

- Binance public REST/WebSocket market data for crypto.
- Deriv public WebSocket ticks and OHLC history for supported Forex/Gold/Silver symbols.
- 15-minute breakout scanner with 1-hour trend confirmation.
- WATCH BUY / WATCH SELL pre-breakout states and Entry / SL / TP1-TP3 estimates.
- Existing chart, watchlist, UT Bot/LinReg PineLite, Pine Editor, manual alerts and Gold Daily screen retained.

No API keys or account tokens are embedded. Deriv quotes are indicative and can differ from broker prices. The full Android Gradle build still needs to be run in Android Studio or GitHub Actions because this environment has no Android SDK or Gradle installation and cannot reach the Gradle distribution host.
