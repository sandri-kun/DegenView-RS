package org.degen.view.feature.chart.model

/** Android request lifecycle matching market-core's OlderHistory policy. */
internal data class ChartHistoryState(
    val loaded: Boolean = false,
    val exhausted: Boolean = false,
    val inFlight: Boolean = false,
    val retryAtMs: Long? = null,
) {
    fun untouched(): Boolean = !loaded && !exhausted && !inFlight && retryAtMs == null

    fun shouldRequest(nearOldest: Boolean, held: Int, capacity: Int, nowMs: Long): Boolean =
        !exhausted && !inFlight && held < capacity &&
            (untouched() || (nearOldest && (retryAtMs == null || nowMs >= retryAtMs)))

    fun arrived(added: Int): ChartHistoryState = copy(
        loaded = loaded || added > 0,
        exhausted = added == 0,
        inFlight = false,
        retryAtMs = null,
    )

    fun failed(nowMs: Long, retryAfterMs: Long): ChartHistoryState =
        copy(inFlight = false, retryAtMs = nowMs + retryAfterMs)
}
