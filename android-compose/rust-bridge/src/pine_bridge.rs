//! Kotlin-facing Pine compilation and indicator execution.

use std::collections::HashMap;

use boltffi::{data, export};
use degenview_market_core::{Kline, Timeframe};

use crate::pine::{
    compiler::{self, NoLibraries, program::InputValue},
    outputs::PlotStyle,
    runtime::execution::ExecutionController,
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
pub struct PineIndicatorOutput {
    pub overlay: bool,
    pub bar_count: u32,
    pub plots: Vec<PinePlot>,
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
            kind: input.kind.name().to_owned(),
            default_value: input_value_text(&input.default_value),
        })
        .collect())
}

/// Compiles and runs one Pine indicator over the supplied chart history.
/// `input_json` is an object keyed by Pine input variable name; omitted inputs use Pine defaults.
#[export]
pub fn run_pine_indicator(
    source: &str,
    candles: Vec<crate::AndroidCandle>,
    symbol: &str,
    timeframe: &str,
    input_json: &str,
    now_ms: i64,
) -> Result<PineIndicatorOutput, String> {
    if candles.is_empty() || candles.len() > 10_000 {
        return Err("Pine requires between 1 and 10000 candles".to_owned());
    }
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
            .map(|value| parse_input(value, definition.kind))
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
        None,
        None,
    )
    .map_err(|diagnostic| format!("{}: {}", diagnostic.code, diagnostic.message))?
    .with_timeframe_seconds(timeframe.nominal_ms() as f64 / 1_000.0)
    .with_settle_delay(None);
    let output = controller.update(&bars, None, now_ms).output;
    Ok(PineIndicatorOutput {
        overlay: output.overlay,
        bar_count: output.bar_count.min(u32::MAX as usize) as u32,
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
                PinePlot {
                    id: plot.id.min(u32::MAX as usize) as u32,
                    title: plot.title.unwrap_or_default(),
                    style: plot_style_name(plot.style).to_owned(),
                    color: plot.color,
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
    })
}

fn parse_input(value: &serde_json::Value, kind: ValueType) -> Result<InputValue, String> {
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
