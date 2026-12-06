//! Narrow Android boundary. Keep Android UI and lifecycle in Compose; expose Rust domain behavior
//! here without pulling the desktop `eframe` application into the Android binary.

use boltffi::{data, export, scaffolding};

mod chart;
mod market;
mod market_runtime;
mod pine_bridge;
#[allow(dead_code, unused_imports)]
mod pine_model;
pub use pine_model::{clock, i18n, model};

#[allow(dead_code, unused_imports, unexpected_cfgs)]
#[path = "../upstream/pine/mod.rs"]
mod pine;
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

pub use chart::apply_binance_agg_trade;
pub use market::{
    fetch_binance_candles, fetch_binance_candles_before, history_capacity, history_page_size,
    history_retry_after_ms,
};
