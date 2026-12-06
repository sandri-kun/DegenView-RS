use boltffi::export;
use crate::{market_runtime, AndroidCandle};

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

