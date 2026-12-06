use crate::AndroidCandle;
use boltffi::export;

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
