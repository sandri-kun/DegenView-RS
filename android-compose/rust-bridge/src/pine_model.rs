//! Minimal, platform-neutral model adapters required by the vendored upstream Pine runtime.

#[macro_export]
macro_rules! tr {
    ($text:literal) => {
        $text
    };
}

#[macro_export]
macro_rules! tr_c {
    ($context:literal, $text:literal) => {
        $text
    };
}

pub mod i18n {
    pub(crate) use crate::{tr, tr_c};
}

pub mod clock {
    pub fn now_ms() -> i64 {
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map_or(0, |duration| duration.as_millis() as i64)
    }
}

pub mod model {
    pub use chart::kind::ChartKind;

    pub mod chart {
        #[path = "../../../../upstream/model/chart/kind.rs"]
        pub mod kind;
        #[path = "../../../../upstream/model/chart/synthetic/mod.rs"]
        pub mod synthetic;
    }

    pub mod forecast {
        #[path = "../../../../upstream/model/forecast/volume_profile.rs"]
        pub mod volume_profile;
    }

    pub mod alert {
        pub mod message {
            #[derive(Clone, Debug, Default, PartialEq)]
            pub struct AlertMessageContext {
                pub ticker: Option<String>,
                pub exchange: Option<String>,
                pub interval: Option<String>,
                pub open: Option<f64>,
                pub high: Option<f64>,
                pub low: Option<f64>,
                pub close: Option<f64>,
                pub volume: Option<f64>,
                pub time_ms: Option<i64>,
                pub now_ms: i64,
            }

            pub fn render(template: &str, context: &AlertMessageContext) -> String {
                let values = [
                    ("ticker", context.ticker.as_deref()),
                    ("exchange", context.exchange.as_deref()),
                    ("interval", context.interval.as_deref()),
                ];
                let mut result = template.to_owned();
                for (key, value) in values {
                    if let Some(value) = value {
                        result = result.replace(&format!("{{{{{key}}}}}"), value);
                    }
                }
                for (key, value) in [
                    ("open", context.open),
                    ("high", context.high),
                    ("low", context.low),
                    ("close", context.close),
                    ("volume", context.volume),
                ] {
                    if let Some(value) = value.filter(|value| value.is_finite()) {
                        result = result.replace(&format!("{{{{{key}}}}}"), &value.to_string());
                    }
                }
                result
            }
        }
    }
}
