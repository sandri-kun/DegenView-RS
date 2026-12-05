//! Narrow Android boundary. Keep Android UI and lifecycle in Compose; expose Rust domain behavior
//! here without pulling the desktop `eframe` application into the Android binary.

use boltffi::{data, export, scaffolding};

mod market_runtime;
scaffolding!();

/// A market candle flattened into primitive values for the Kotlin chart painter.
#[data]
#[derive(Clone, Copy)]
pub struct AndroidCandle {
    pub open_time_ms: i64,
    pub open: f64,
    pub high: f64,
    pub low: f64,
    pub close: f64,
    pub volume: f64,
}

/// Returns the bridge contract version shown by the Android shell.
#[export]
pub fn android_bridge_version() -> String {
    env!("CARGO_PKG_VERSION").to_owned()
}

/// Computes the percentage move from an opening price to a current price.
///
/// Returns `0.0` for a zero opening price so invalid/empty market data cannot produce infinity.
#[export]
pub fn percent_change(open: f64, current: f64) -> f64 {
    if !open.is_finite() || !current.is_finite() || open == 0.0 {
        return 0.0;
    }
    (current - open) / open * 100.0
}

/// Returns the number of supported market timeframes from the shared Rust market model.
#[export]
pub fn supported_timeframe_count() -> u32 {
    degenview_market_core::Timeframe::PRESETS.len() as u32
}

/// Fetches a bounded candle series using the shared market provider and timeframe planner.
#[export]
pub fn fetch_binance_candles(
    symbol: &str,
    timeframe: &str,
    count: u32,
) -> Result<Vec<AndroidCandle>, String> {
    if count == 0 || count > 500 {
        return Err("Candle count must be between 1 and 500".to_owned());
    }

    market_runtime::fetch_binance_candles(symbol, timeframe, count as usize).map(|candles| {
        candles
            .into_iter()
            .map(|candle| AndroidCandle {
                open_time_ms: candle.open_time,
                open: candle.open,
                high: candle.high,
                low: candle.low,
                close: candle.close,
                volume: candle.volume,
            })
            .collect()
    })
}

/// Fetches the page immediately before an open time using the shared market provider.
#[export]
pub fn fetch_binance_candles_before(
    symbol: &str,
    timeframe: &str,
    before_open_time_ms: i64,
    count: u32,
) -> Result<Vec<AndroidCandle>, String> {
    if count == 0 || count as usize > degenview_market_core::market::history::PAGE {
        return Err("History page size must be between 1 and 1000".to_owned());
    }

    market_runtime::fetch_binance_candles_before(
        symbol,
        timeframe,
        before_open_time_ms,
        count as usize,
    )
    .map(map_candles)
}

#[export]
pub fn history_page_size() -> u32 {
    degenview_market_core::market::history::PAGE as u32
}

#[export]
pub fn history_capacity() -> u32 {
    degenview_market_core::market::history::FULL_CANDLES as u32
}

#[export]
pub fn history_retry_after_ms() -> u32 {
    degenview_market_core::market::history::RETRY_AFTER.as_millis() as u32
}

fn map_candles(candles: Vec<degenview_market_core::Kline>) -> Vec<AndroidCandle> {
    candles
        .into_iter()
        .map(|candle| AndroidCandle {
            open_time_ms: candle.open_time,
            open: candle.open,
            high: candle.high,
            low: candle.low,
            close: candle.close,
            volume: candle.volume,
        })
        .collect()
}

/// Applies one Binance aggregate trade to the current candle, opening the next bucket if needed.
#[export]
pub fn apply_binance_agg_trade(
    current: AndroidCandle,
    timeframe: &str,
    trade_json: &str,
) -> Result<AndroidCandle, String> {
    let timeframe =
        degenview_market_core::Timeframe::parse(timeframe).map_err(|error| error.to_string())?;
    let unit = timeframe.unit();
    if unit == degenview_market_core::TimeUnit::Month {
        return Err("Calendar-month live aggregation is not supported".to_owned());
    }

    let trade: serde_json::Value = serde_json::from_str(trade_json)
        .map_err(|error| format!("Invalid Binance trade: {error}"))?;
    let price = trade["p"]
        .as_str()
        .and_then(|value| value.parse::<f64>().ok())
        .filter(|value| value.is_finite() && *value > 0.0)
        .ok_or_else(|| "Binance trade has an invalid price".to_owned())?;
    let quantity = trade["q"]
        .as_str()
        .and_then(|value| value.parse::<f64>().ok())
        .filter(|value| value.is_finite() && *value >= 0.0)
        .ok_or_else(|| "Binance trade has an invalid quantity".to_owned())?;
    let trade_time = trade["T"]
        .as_i64()
        .filter(|value| *value >= 0)
        .ok_or_else(|| "Binance trade has an invalid timestamp".to_owned())?;

    let span = timeframe.nominal_ms();
    let bucket = if unit == degenview_market_core::TimeUnit::Week {
        const THREE_DAYS_MS: i64 = 3 * 24 * 60 * 60 * 1_000;
        (trade_time + THREE_DAYS_MS).div_euclid(span) * span - THREE_DAYS_MS
    } else {
        trade_time.div_euclid(span) * span
    };

    if bucket < current.open_time_ms {
        return Ok(current);
    }
    if bucket > current.open_time_ms {
        return Ok(AndroidCandle {
            open_time_ms: bucket,
            open: price,
            high: price,
            low: price,
            close: price,
            volume: quantity,
        });
    }

    Ok(AndroidCandle {
        high: current.high.max(price),
        low: current.low.min(price),
        close: price,
        volume: current.volume + quantity,
        ..current
    })
}
