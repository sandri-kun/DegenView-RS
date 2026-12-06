//! Kotlin-facing Pine compilation and indicator execution.

use std::collections::HashMap;

use boltffi::{data, export};
use degenview_market_core::{Kline, Timeframe};

use crate::pine::{
    compiler::{self, NoLibraries, program::InputValue},
    outputs::PlotStyle,
    runtime::execution::ExecutionController,
    runtime::support::{SecurityDataProvider, SecurityKey, SeriesDepth},
    syntax::token::{Limits, ValueType},
};

#[data]
#[derive(Clone)]
pub struct PineInput {
    pub id: String,
    pub title: String,
    pub kind: String,
    pub default_value: String,
}

#[data]
#[derive(Clone)]
pub struct PinePlot {
    pub id: u32,
    pub title: String,
    pub style: String,
    pub color: u32,
    pub colors: Vec<u32>,
    pub color_valid: Vec<bool>,
    pub line_width: u32,
    pub hist_base: f64,
    pub offset: i64,
    pub force_overlay: bool,
    pub display: u32,
    pub values: Vec<f64>,
    pub valid: Vec<bool>,
}

#[data]
#[derive(Clone)]
pub struct PineHLine {
    pub id: u32,
    pub value: f64,
    pub color: u32,
    pub title: String,
    pub style: String,
    pub width: u32,
    pub display: u32,
}

#[data]
#[derive(Clone)]
pub struct PineColorSeries {
    pub id: u32,
    pub colors: Vec<u32>,
    pub valid: Vec<bool>,
}

#[data]
#[derive(Clone)]
pub struct PineLine {
    pub id: u32,
    pub x1: i64,
    pub y1: f64,
    pub x2: i64,
    pub y2: f64,
    pub color: u32,
    pub width: u32,
    pub style: String,
    pub extend: String,
    pub time_anchored: bool,
    pub force_overlay: bool,
}

#[data]
#[derive(Clone)]
pub struct PineBox {
    pub id: u32,
    pub left: i64,
    pub top: f64,
    pub right: i64,
    pub bottom: f64,
    pub border_color: u32,
    pub has_border: bool,
    pub border_width: u32,
    pub background_color: u32,
    pub has_background: bool,
    pub border_style: String,
    pub extend: String,
    pub time_anchored: bool,
    pub force_overlay: bool,
}

#[data]
#[derive(Clone, Copy)]
pub struct PineFillGradient {
    pub top: f64,
    pub bottom: f64,
    pub top_color: u32,
    pub bottom_color: u32,
}

#[data]
#[derive(Clone)]
pub struct PineFill {
    pub id: u32,
    pub anchor_kind: String,
    pub first_anchor_id: u32,
    pub second_anchor_id: u32,
    pub constant: bool,
    pub colors: Vec<u32>,
    pub color_valid: Vec<bool>,
    pub gradients: Vec<PineFillGradient>,
    pub gradient_valid: Vec<bool>,
}

#[data]
#[derive(Clone, Copy)]
pub struct PineLinefill {
    pub id: u32,
    pub line1_id: u32,
    pub line2_id: u32,
    pub color: u32,
}

#[data]
#[derive(Clone)]
pub struct PineMarker {
    pub id: u32,
    pub kind: String,
    pub values: Vec<bool>,
    pub character: String,
    pub color: u32,
    pub location: String,
    pub style: String,
    pub prices: Vec<f64>,
    pub price_valid: Vec<bool>,
    pub colors: Vec<u32>,
    pub color_valid: Vec<bool>,
    pub size: u32,
    pub texts: Vec<String>,
    pub text_valid: Vec<bool>,
    pub text_colors: Vec<u32>,
    pub text_color_valid: Vec<bool>,
    pub display: u32,
    pub force_overlay: bool,
}

#[data]
#[derive(Clone)]
pub struct PineArrow {
    pub id: u32,
    pub values: Vec<f64>,
    pub valid: Vec<bool>,
    pub up_colors: Vec<u32>,
    pub up_color_valid: Vec<bool>,
    pub down_colors: Vec<u32>,
    pub down_color_valid: Vec<bool>,
    pub min_height: f64,
    pub max_height: f64,
    pub display: u32,
    pub force_overlay: bool,
}

#[data]
#[derive(Clone)]
pub struct PineIndicatorOutput {
    pub overlay: bool,
    pub bar_count: u32,
    pub first_bar_index: u32,
    pub plots: Vec<PinePlot>,
    pub hlines: Vec<PineHLine>,
    pub backgrounds: Vec<PineColorSeries>,
    pub bar_colors: Vec<PineColorSeries>,
    pub lines: Vec<PineLine>,
    pub boxes: Vec<PineBox>,
    pub fills: Vec<PineFill>,
    pub linefills: Vec<PineLinefill>,
    pub markers: Vec<PineMarker>,
    pub arrows: Vec<PineArrow>,
}

#[export]
pub fn pine_indicator_inputs(source: &str) -> Result<Vec<PineInput>, String> {
    let program = compiler::compile(source, Limits::default(), &NoLibraries);
    if !program.is_valid() {
        return Err(format_diagnostics(&program.diagnostics));
    }
    if program.declaration.script_type != compiler::program::ScriptType::Indicator {
        return Err("Only Pine indicators can be attached to a chart".to_owned());
    }
    Ok(program
        .input_schema
        .inputs
        .iter()
        .map(|input| PineInput {
            id: input.id.clone(),
            title: input.label().to_owned(),
            kind: if matches!(&input.default_value, InputValue::Source(_)) {
                "source".to_owned()
            } else {
                input.kind.name().to_owned()
            },
            default_value: input_value_text(&input.default_value),
        })
        .collect())
}

/// Compiles and runs one Pine indicator over the supplied chart history.
/// `input_json` is an object keyed by Pine input variable name; omitted inputs use Pine defaults.
#[export]
pub fn run_pine_indicator(
    source: &str,
    candles_json: &str,
    symbol: &str,
    timeframe: &str,
    input_json: &str,
    now_ms: i64,
) -> Result<PineIndicatorOutput, String> {
    // BoltFFI's Android record-vector input currently reaches Rust with an invalid slice
    // pointer/length pair. Keep this boundary as a string and decode records on the Rust side.
    let candles: Vec<PineCandleInput> = serde_json::from_str(candles_json)
        .map_err(|error| format!("Invalid Pine candles JSON: {error}"))?;
    if candles.is_empty() {
        return Err("Pine requires at least one candle".to_owned());
    }
    if candles.iter().any(|candle| {
        !candle.open.is_finite()
            || !candle.high.is_finite()
            || !candle.low.is_finite()
            || !candle.close.is_finite()
            || !candle.volume.is_finite()
            || candle.high < candle.low
    }) {
        return Err("Pine candles contain invalid OHLCV values".to_owned());
    }
    let first_bar_index = candles.len().saturating_sub(10_000);
    let candles = candles
        .into_iter()
        .skip(first_bar_index)
        .collect::<Vec<_>>();
    let timeframe = Timeframe::parse(timeframe).map_err(|error| error.to_string())?;
    let program = compiler::compile(source, Limits::default(), &NoLibraries);
    if !program.is_valid() {
        return Err(format_diagnostics(&program.diagnostics));
    }
    if program.declaration.script_type != compiler::program::ScriptType::Indicator {
        return Err("Only Pine indicators can be attached to a chart".to_owned());
    }
    let mut inputs = HashMap::new();
    let supplied: serde_json::Value = serde_json::from_str(input_json)
        .map_err(|error| format!("Invalid Pine inputs JSON: {error}"))?;
    if !supplied.is_object() {
        return Err("Pine inputs must be a JSON object".to_owned());
    }
    for definition in &program.input_schema.inputs {
        let value = supplied
            .get(&definition.id)
            .map(|value| parse_input(value, definition))
            .transpose()?
            .unwrap_or_else(|| definition.default_value.clone());
        inputs.insert(definition.id.clone(), value);
    }

    let bars: Vec<Kline> = candles
        .into_iter()
        .map(|candle| Kline {
            open_time: candle.open_time_ms,
            close_time: candle.open_time_ms.saturating_add(timeframe.nominal_ms()),
            open: candle.open,
            high: candle.high,
            low: candle.low,
            close: candle.close,
            volume: candle.volume,
        })
        .collect();
    let symbol = symbol.trim();
    if symbol.is_empty() {
        return Err("A chart symbol is required to run Pine".to_owned());
    }
    let mut symbol_info = compiler::program::SymbolInfo::default();
    symbol_info.ticker = symbol.to_owned();
    symbol_info.ticker_id = format!("BINANCE:{symbol}");
    symbol_info.currency = "USDT".to_owned();
    symbol_info.kind = "crypto".to_owned();
    symbol_info.grid = degenview_market_core::market::bucket::Grid::Utc;
    let mut controller = ExecutionController::new(
        source,
        inputs,
        symbol_info,
        None,
        Limits::default(),
        &NoLibraries,
        Some(Box::new(ChartSecurityProvider {
            symbol: symbol.to_owned(),
            chart_interval_ms: timeframe.nominal_ms(),
            bars: bars.clone(),
        })),
        None,
    )
    .map_err(|diagnostic| format!("{}: {}", diagnostic.code, diagnostic.message))?
    .with_timeframe_seconds(timeframe.nominal_ms() as f64 / 1_000.0)
    .with_settle_delay(None);
    let output = controller.update(&bars, None, now_ms).output;
    Ok(PineIndicatorOutput {
        overlay: output.overlay,
        bar_count: output.bar_count.min(u32::MAX as usize) as u32,
        first_bar_index: first_bar_index.min(u32::MAX as usize) as u32,
        plots: output
            .plots
            .into_iter()
            .map(|plot| {
                let valid: Vec<bool> = plot.values.iter().map(Option::is_some).collect();
                let values = plot
                    .values
                    .into_iter()
                    .map(Option::unwrap_or_default)
                    .collect();
                let color_valid: Vec<bool> = plot.colors.iter().map(Option::is_some).collect();
                let colors = plot
                    .colors
                    .iter()
                    .map(|color| color.unwrap_or_default())
                    .collect();
                PinePlot {
                    id: plot.id.min(u32::MAX as usize) as u32,
                    title: plot.title.unwrap_or_default(),
                    style: plot_style_name(plot.style).to_owned(),
                    color: plot.color,
                    colors,
                    color_valid,
                    line_width: plot.line_width.min(u32::MAX as usize) as u32,
                    hist_base: plot.hist_base,
                    offset: plot.offset,
                    force_overlay: plot.force_overlay,
                    display: plot.display,
                    values,
                    valid,
                }
            })
            .collect(),
        hlines: output
            .hlines
            .into_iter()
            .filter(|line| line.value.is_finite())
            .map(|line| PineHLine {
                id: line.id.min(u32::MAX as usize) as u32,
                value: line.value,
                color: line.color,
                title: line.title.unwrap_or_default(),
                style: match line.style {
                    crate::pine::outputs::LineStyle::Solid => "solid",
                    crate::pine::outputs::LineStyle::Dotted => "dotted",
                    crate::pine::outputs::LineStyle::Dashed => "dashed",
                    _ => "solid",
                }
                .to_owned(),
                width: line.width.min(u32::MAX as usize) as u32,
                display: line.display,
            })
            .collect(),
        backgrounds: output.backgrounds.into_iter().map(color_series).collect(),
        bar_colors: output.bar_colors.into_iter().map(color_series).collect(),
        lines: output
            .lines
            .into_iter()
            .filter(crate::pine::outputs::LineOutput::is_complete)
            .map(|line| PineLine {
                id: line.id.min(u32::MAX as usize) as u32,
                x1: line.x1,
                y1: line.y1,
                x2: line.x2,
                y2: line.y2,
                color: line.color,
                width: line.width.min(u32::MAX as usize) as u32,
                style: line_style_name(line.style).to_owned(),
                extend: line.extend.pine_name().to_owned(),
                time_anchored: line.time_anchored,
                force_overlay: line.force_overlay,
            })
            .collect(),
        boxes: output
            .boxes
            .into_iter()
            .filter(crate::pine::outputs::BoxOutput::is_complete)
            .map(|boxed| PineBox {
                id: boxed.id.min(u32::MAX as usize) as u32,
                left: boxed.left,
                top: boxed.top,
                right: boxed.right,
                bottom: boxed.bottom,
                border_color: boxed.border_color.unwrap_or_default(),
                has_border: boxed.border_color.is_some(),
                border_width: boxed.border_width.min(u32::MAX as usize) as u32,
                background_color: boxed.background_color.unwrap_or_default(),
                has_background: boxed.background_color.is_some(),
                border_style: line_style_name(boxed.border_style).to_owned(),
                extend: boxed.extend.pine_name().to_owned(),
                time_anchored: boxed.time_anchored,
                force_overlay: boxed.force_overlay,
            })
            .collect(),
        fills: output.fills.into_iter().map(fill_output).collect(),
        linefills: output
            .linefills
            .into_iter()
            .map(|fill| PineLinefill {
                id: fill.id.min(u32::MAX as usize) as u32,
                line1_id: fill.line1.min(u32::MAX as usize) as u32,
                line2_id: fill.line2.min(u32::MAX as usize) as u32,
                color: fill.color,
            })
            .collect(),
        markers: output.markers.into_iter().map(marker_output).collect(),
        arrows: output.arrows.into_iter().map(arrow_output).collect(),
    })
}

fn color_series(series: crate::pine::outputs::ColorOutput) -> PineColorSeries {
    let valid = series.colors.iter().map(Option::is_some).collect();
    let colors = series
        .colors
        .into_iter()
        .map(Option::unwrap_or_default)
        .collect();
    PineColorSeries {
        id: series.id.min(u32::MAX as usize) as u32,
        colors,
        valid,
    }
}

fn fill_output(fill: crate::pine::outputs::FillOutput) -> PineFill {
    let (anchor_kind, first_anchor_id, second_anchor_id) = match fill.anchors {
        crate::pine::outputs::FillAnchors::Plots(first, second) => (
            "plots",
            first.min(u32::MAX as usize) as u32,
            second.min(u32::MAX as usize) as u32,
        ),
        crate::pine::outputs::FillAnchors::Hlines(first, second) => (
            "hlines",
            first.min(u32::MAX as usize) as u32,
            second.min(u32::MAX as usize) as u32,
        ),
    };
    let color_valid = fill.colors.iter().map(Option::is_some).collect();
    let colors = fill
        .colors
        .iter()
        .map(|color| color.unwrap_or_default())
        .collect();
    let gradient_valid = fill.gradients.iter().map(Option::is_some).collect();
    let gradients = fill
        .gradients
        .iter()
        .map(|gradient| {
            gradient.map_or(
                PineFillGradient {
                    top: 0.0,
                    bottom: 0.0,
                    top_color: 0,
                    bottom_color: 0,
                },
                |gradient| PineFillGradient {
                    top: gradient.top,
                    bottom: gradient.bottom,
                    top_color: gradient.top_color,
                    bottom_color: gradient.bottom_color,
                },
            )
        })
        .collect();
    PineFill {
        id: fill.id.min(u32::MAX as usize) as u32,
        anchor_kind: anchor_kind.to_owned(),
        first_anchor_id,
        second_anchor_id,
        constant: fill.constant,
        colors,
        color_valid,
        gradients,
        gradient_valid,
    }
}

fn marker_output(marker: crate::pine::outputs::MarkerOutput) -> PineMarker {
    let price_valid = marker.prices.iter().map(Option::is_some).collect();
    let prices = marker
        .prices
        .iter()
        .map(|price| price.unwrap_or_default())
        .collect();
    let color_valid = marker.colors.iter().map(Option::is_some).collect();
    let colors = marker
        .colors
        .iter()
        .map(|color| color.unwrap_or_default())
        .collect();
    let text_valid = marker.texts.iter().map(Option::is_some).collect();
    let texts = marker
        .texts
        .iter()
        .map(|text| text.clone().unwrap_or_default())
        .collect();
    let text_color_valid = marker.text_colors.iter().map(Option::is_some).collect();
    let text_colors = marker
        .text_colors
        .iter()
        .map(|color| color.unwrap_or_default())
        .collect();
    PineMarker {
        id: marker.id.min(u32::MAX as usize) as u32,
        kind: match marker.kind {
            crate::pine::outputs::MarkerKind::Shape => "shape",
            crate::pine::outputs::MarkerKind::Character => "character",
        }
        .to_owned(),
        values: marker.values,
        character: marker.character.unwrap_or_default(),
        color: marker.color,
        location: marker.location.pine_name().to_owned(),
        style: marker.style.pine_name().to_owned(),
        prices,
        price_valid,
        colors,
        color_valid,
        size: marker_size(marker.size),
        texts,
        text_valid,
        text_colors,
        text_color_valid,
        display: marker.display,
        force_overlay: marker.force_overlay,
    }
}

fn arrow_output(arrow: crate::pine::outputs::ArrowOutput) -> PineArrow {
    let valid = arrow.values.iter().map(Option::is_some).collect();
    let values = arrow
        .values
        .iter()
        .map(|value| value.unwrap_or_default())
        .collect();
    let up_color_valid = arrow.up_colors.iter().map(Option::is_some).collect();
    let up_colors = arrow
        .up_colors
        .iter()
        .map(|color| color.unwrap_or_default())
        .collect();
    let down_color_valid = arrow.down_colors.iter().map(Option::is_some).collect();
    let down_colors = arrow
        .down_colors
        .iter()
        .map(|color| color.unwrap_or_default())
        .collect();
    PineArrow {
        id: arrow.id.min(u32::MAX as usize) as u32,
        values,
        valid,
        up_colors,
        up_color_valid,
        down_colors,
        down_color_valid,
        min_height: arrow.min_height,
        max_height: arrow.max_height,
        display: arrow.display,
        force_overlay: arrow.force_overlay,
    }
}

fn marker_size(size: crate::pine::outputs::Size) -> u32 {
    match size {
        crate::pine::outputs::Size::Auto => 9,
        crate::pine::outputs::Size::Tiny => 5,
        crate::pine::outputs::Size::Small => 7,
        crate::pine::outputs::Size::Normal => 10,
        crate::pine::outputs::Size::Large => 14,
        crate::pine::outputs::Size::Huge => 18,
        crate::pine::outputs::Size::Points(points) => u32::from(points).clamp(4, 48),
    }
}

#[derive(serde::Deserialize)]
struct PineCandleInput {
    open_time_ms: i64,
    open: f64,
    high: f64,
    low: f64,
    close: f64,
    volume: f64,
}

struct ChartSecurityProvider {
    symbol: String,
    chart_interval_ms: i64,
    bars: Vec<Kline>,
}

impl SecurityDataProvider for ChartSecurityProvider {
    fn candles(&self, key: &SecurityKey) -> Option<Vec<Kline>> {
        let requested_symbol = key
            .symbol
            .rsplit_once(':')
            .map_or(key.symbol.as_str(), |(_, ticker)| ticker)
            .split('@')
            .next()?;
        if !requested_symbol.eq_ignore_ascii_case(&self.symbol)
            || !key.interval.is_finite()
            || key.interval <= 0.0
        {
            return None;
        }
        let requested_ms = (key.interval * 1_000.0).round() as i64;
        if requested_ms <= 0
            || requested_ms < self.chart_interval_ms
            || requested_ms > 7 * 24 * 60 * 60 * 1_000
            || requested_ms % self.chart_interval_ms != 0
        {
            return None;
        }
        let mut result = if requested_ms == self.chart_interval_ms {
            self.bars.clone()
        } else {
            let mut buckets: Vec<Kline> = Vec::new();
            for bar in &self.bars {
                let open_time = bar.open_time.div_euclid(requested_ms) * requested_ms;
                if let Some(bucket) = buckets
                    .last_mut()
                    .filter(|bucket| bucket.open_time == open_time)
                {
                    bucket.high = bucket.high.max(bar.high);
                    bucket.low = bucket.low.min(bar.low);
                    bucket.close = bar.close;
                    bucket.close_time = open_time.saturating_add(requested_ms);
                    bucket.volume += bar.volume;
                } else {
                    buckets.push(Kline {
                        open_time,
                        close_time: open_time.saturating_add(requested_ms),
                        open: bar.open,
                        high: bar.high,
                        low: bar.low,
                        close: bar.close,
                        volume: bar.volume,
                    });
                }
            }
            buckets
        };
        if let SeriesDepth::Newest(count) = key.depth {
            let discard = result.len().saturating_sub(count);
            result.drain(..discard);
        }
        Some(result)
    }
}

fn parse_input(
    value: &serde_json::Value,
    definition: &crate::pine::compiler::program::InputDefinition,
) -> Result<InputValue, String> {
    if matches!(&definition.default_value, InputValue::Source(_)) {
        return value
            .as_str()
            .map(|value| InputValue::Source(value.to_owned()))
            .ok_or_else(|| format!("Input {} must be a source name", definition.id));
    }
    let kind = definition.kind;
    let invalid = || format!("Input value does not match Pine type {}", kind.name());
    match kind {
        ValueType::Int | ValueType::Time => value.as_i64().map(InputValue::Int).ok_or_else(invalid),
        ValueType::Float => value
            .as_f64()
            .filter(|number| number.is_finite())
            .map(InputValue::Float)
            .ok_or_else(invalid),
        ValueType::Bool => value.as_bool().map(InputValue::Bool).ok_or_else(invalid),
        ValueType::String => value
            .as_str()
            .map(|value| InputValue::String(value.to_owned()))
            .ok_or_else(invalid),
        ValueType::Color => value
            .as_u64()
            .filter(|value| *value <= u32::MAX as u64)
            .map(|value| InputValue::Color(value as u32))
            .ok_or_else(invalid),
        _ => Err(format!(
            "Pine input type {} cannot be changed from Android",
            kind.name()
        )),
    }
}

fn input_value_text(value: &InputValue) -> String {
    match value {
        InputValue::Int(value) => value.to_string(),
        InputValue::Float(value) => value.to_string(),
        InputValue::Bool(value) => value.to_string(),
        InputValue::String(value) | InputValue::Source(value) => value.clone(),
        InputValue::Color(value) => value.to_string(),
    }
}

fn format_diagnostics(diagnostics: &[crate::pine::Diagnostic]) -> String {
    diagnostics
        .iter()
        .filter(|diagnostic| diagnostic.severity == crate::pine::DiagnosticSeverity::Error)
        .map(|diagnostic| format!("{}: {}", diagnostic.code, diagnostic.message))
        .collect::<Vec<_>>()
        .join("\n")
}

fn plot_style_name(style: PlotStyle) -> &'static str {
    match style {
        PlotStyle::Line => "line",
        PlotStyle::Stepline => "stepline",
        PlotStyle::Histogram => "histogram",
        PlotStyle::Columns => "columns",
        PlotStyle::Area => "area",
        PlotStyle::Circles => "circles",
        PlotStyle::Cross => "cross",
        PlotStyle::SteplineDiamond => "stepline_diamond",
    }
}

fn line_style_name(style: crate::pine::outputs::LineStyle) -> &'static str {
    match style {
        crate::pine::outputs::LineStyle::Solid => "solid",
        crate::pine::outputs::LineStyle::Dotted => "dotted",
        crate::pine::outputs::LineStyle::Dashed => "dashed",
        crate::pine::outputs::LineStyle::ArrowLeft => "arrow_left",
        crate::pine::outputs::LineStyle::ArrowRight => "arrow_right",
        crate::pine::outputs::LineStyle::ArrowBoth => "arrow_both",
    }
}
