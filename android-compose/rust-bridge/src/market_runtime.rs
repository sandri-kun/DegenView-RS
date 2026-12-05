//! Android-side implementations of the market crate's ports and the one Binance candle entry point.

use degenview_market::{
    error::ProviderError,
    ports::{
        archive::{self, CandleArchive, Coverage, Merge, Series},
        cache::{CacheStore, Cached},
        clock::Clock,
        context::MarketContext,
        credentials::Credentials,
        diagnostics::Diagnostics,
        http::{self, Answer, Http, Request, Retry},
        ledger::RequestLedger,
    },
    venue::{Venue, candles::CandleRequest},
    venues::Venues,
};
use degenview_market_core::{DataSource, Kline, Timeframe, VenueSymbol};
use serde_json::Value;
use std::{
    sync::{Arc, OnceLock},
    time::{Duration, SystemTime, UNIX_EPOCH},
};

const RESPONSE_LIMIT: u64 = 8 * 1024 * 1024;

pub fn fetch_binance_candles(
    symbol: &str,
    timeframe: &str,
    count: usize,
) -> Result<Vec<Kline>, String> {
    let timeframe = Timeframe::parse(timeframe).map_err(|error| error.to_string())?;
    let symbol = VenueSymbol::new(DataSource::Binance, symbol);
    if symbol.as_str().is_empty() {
        return Err("A Binance symbol is required".to_owned());
    }

    venues()
        .binance
        .candles()
        .fetch(&CandleRequest::latest(&symbol, timeframe, count))
        .map_err(|error: ProviderError| format!("{error:?}"))
}

pub fn fetch_binance_candles_before(
    symbol: &str,
    timeframe: &str,
    before_open_time_ms: i64,
    count: usize,
) -> Result<Vec<Kline>, String> {
    let timeframe = Timeframe::parse(timeframe).map_err(|error| error.to_string())?;
    let symbol = VenueSymbol::new(DataSource::Binance, symbol);
    if symbol.as_str().is_empty() {
        return Err("A Binance symbol is required".to_owned());
    }
    if before_open_time_ms <= 0 {
        return Ok(Vec::new());
    }

    venues()
        .binance
        .candles()
        .fetch(&CandleRequest::between(
            &symbol,
            timeframe,
            0,
            before_open_time_ms,
            count,
        ))
        .map_err(|error: ProviderError| format!("{error:?}"))
}

fn venues() -> &'static Venues {
    static VENUES: OnceLock<Venues> = OnceLock::new();
    VENUES.get_or_init(|| {
        let context = MarketContext {
            http: Arc::new(AndroidHttp::new()),
            clock: Arc::new(SystemClock),
            credentials: Arc::new(NoCredentials),
            cache: Arc::new(NoCache),
            archive: Arc::new(NoArchive),
            ledger: Arc::new(NoLedger),
            diagnostics: Arc::new(NoDiagnostics),
            catalogs: Arc::new(degenview_market::catalog::registry::Registry::default()),
        };
        Venues::new(&context)
    })
}

struct AndroidHttp {
    agent: ureq::Agent,
}

impl AndroidHttp {
    fn new() -> Self {
        let config = ureq::Agent::config_builder()
            .timeout_global(Some(Duration::from_secs(15)))
            .http_status_as_error(false)
            .build();
        Self {
            agent: ureq::Agent::new_with_config(config),
        }
    }

    fn get_once(&self, request: &Request<'_>) -> Result<Answer, http::Error> {
        let mut builder = self.agent.get(request.url);
        for &(name, value) in request.headers {
            builder = builder.header(name, value);
        }
        let response = builder.call().map_err(network_error)?;
        read_answer(response, request.max_body_bytes.unwrap_or(RESPONSE_LIMIT))
    }

    fn post_once(&self, request: &Request<'_>, body: &str) -> Result<Answer, http::Error> {
        let mut builder = self
            .agent
            .post(request.url)
            .header("Content-Type", "application/json");
        for &(name, value) in request.headers {
            builder = builder.header(name, value);
        }
        let response = builder.send(body).map_err(network_error)?;
        read_answer(response, request.max_body_bytes.unwrap_or(RESPONSE_LIMIT))
    }
}

impl Http for AndroidHttp {
    fn get(&self, request: &Request<'_>) -> Result<String, http::Error> {
        let attempts = if request.retry == Retry::Transient {
            2
        } else {
            1
        };
        for attempt in 0..attempts {
            let result = self.get_once(request).and_then(|answer| {
                if (200..300).contains(&answer.status) {
                    Ok(answer.body)
                } else {
                    Err(http::Error::Status(answer.status))
                }
            });
            match result {
                Err(error) if attempt + 1 < attempts && error.is_transient() => {
                    std::thread::sleep(Duration::from_millis(250));
                }
                result => return result,
            }
        }
        unreachable!("the retry loop always returns its final result")
    }

    fn get_raw(&self, request: &Request<'_>) -> Result<Answer, http::Error> {
        self.get_once(request)
    }

    fn post_json(&self, request: &Request<'_>, body: &str) -> Result<Answer, http::Error> {
        self.post_once(request, body)
    }
}

fn read_answer(
    mut response: ureq::http::Response<ureq::Body>,
    limit: u64,
) -> Result<Answer, http::Error> {
    let status = response.status().as_u16();
    let set_cookies = response
        .headers()
        .get_all("set-cookie")
        .iter()
        .filter_map(|value| value.to_str().ok())
        .map(str::to_owned)
        .collect();
    let body = response
        .body_mut()
        .with_config()
        .limit(limit)
        .read_to_string()
        .map_err(|error| match error {
            ureq::Error::BodyExceedsLimit(limit) => http::Error::BodyTooLarge(limit),
            error => http::Error::Network(error.to_string()),
        })?;
    Ok(Answer {
        status,
        body,
        set_cookies,
    })
}

fn network_error(error: ureq::Error) -> http::Error {
    match error {
        ureq::Error::StatusCode(status) => http::Error::Status(status),
        error => http::Error::Network(error.to_string()),
    }
}

struct SystemClock;

impl Clock for SystemClock {
    fn now_ms(&self) -> i64 {
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map_or(0, |duration| duration.as_millis() as i64)
    }
}

struct NoCredentials;

impl Credentials for NoCredentials {
    fn alpaca(&self) -> Option<(String, String)> {
        None
    }
    fn oanda(&self) -> Option<degenview_market_core::market::oanda::OandaCredentials> {
        None
    }
    fn cmc(&self) -> Option<String> {
        None
    }
    fn tiingo(&self) -> Option<String> {
        None
    }
}

struct NoCache;

impl CacheStore for NoCache {
    fn get_value(&self, _: &str, _: &str, _: Duration) -> Option<Cached<Value>> {
        None
    }
    fn put_value(&self, _: &str, _: &str, _: Value) {}
}

struct NoArchive;

impl CandleArchive for NoArchive {
    fn candles(&self, _: &Series, _: i64, _: i64, _: usize) -> Result<Vec<Kline>, archive::Error> {
        Ok(Vec::new())
    }
    fn store(&self, _: &Series, _: &[Kline], _: Option<Coverage>) -> Result<(), archive::Error> {
        Ok(())
    }
    fn merge(&self, _: &Series, _: i64, merge: &mut Merge<'_>) -> Result<(), archive::Error> {
        merge(None, None);
        Ok(())
    }
    fn coverage(&self, _: &Series) -> Result<Option<Coverage>, archive::Error> {
        Ok(None)
    }
}

struct NoLedger;

impl RequestLedger for NoLedger {
    fn record_request(&self, _: DataSource, _: i64) -> Result<(), archive::Error> {
        Ok(())
    }
    fn requests_since(&self, _: DataSource, _: i64) -> Result<u64, archive::Error> {
        Ok(0)
    }
    fn record_download(&self, _: DataSource, _: i64, _: usize) -> Result<(), archive::Error> {
        Ok(())
    }
    fn downloaded_since(&self, _: DataSource, _: i64) -> Result<u64, archive::Error> {
        Ok(0)
    }
}

struct NoDiagnostics;

impl Diagnostics for NoDiagnostics {
    fn note(&self, _: DataSource, _: &str) {}
}
