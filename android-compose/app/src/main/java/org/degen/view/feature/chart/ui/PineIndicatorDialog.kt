package org.degen.view.feature.chart.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.degen.view.R
import org.degen.view.data.pine.PineChartRepository
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineInput
import org.json.JSONObject

private const val initialIndicator = """//@version=6
indicator("EMA", overlay=true)
plot(ta.ema(close, 20), "EMA", color=color.orange)
"""

@Composable
internal fun PineIndicatorDialog(
    candles: List<AndroidCandle>,
    timeframe: String,
    onDismiss: () -> Unit,
    onApplied: (String, String) -> Unit,
) {
    var source by remember { mutableStateOf(initialIndicator) }
    var inputs by remember { mutableStateOf<List<PineInput>?>(null) }
    val values = remember { mutableStateMapOf<String, String>() }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val runError = stringResource(R.string.android_pine_error)
    val inputsError = stringResource(R.string.android_pine_inputs_error)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.android_pine_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.android_pine_source_label), style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(
                    value = source,
                    onValueChange = {
                        source = it
                        inputs = null
                        values.clear()
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 8,
                    maxLines = 14,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    placeholder = { Text(stringResource(R.string.android_pine_source_hint)) }
                )
                inputs?.forEach { input ->
                    OutlinedTextField(
                        value = values[input.id] ?: input.defaultValue,
                        onValueChange = { values[input.id] = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(input.title) },
                        singleLine = true,
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (loading) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(Modifier.align(Alignment.CenterVertically))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !loading && inputs != null,
                onClick = {
                    loading = true
                    error = null
                    scope.launch {
                        try {
                            val json = inputsJson(inputs.orEmpty(), values, context)
                            PineChartRepository.run(source, candles, "BTCUSDT", timeframe, json)
                            onApplied(source, json)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: runError
                        } finally {
                            loading = false
                        }
                    }
                }
            ) { Text(stringResource(R.string.android_pine_run)) }
        },
        dismissButton = {
            Row {
                TextButton(
                    enabled = !loading,
                    onClick = {
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                val found = PineChartRepository.inputs(source)
                                inputs = found
                                values.clear()
                                found.forEach { values[it.id] = it.defaultValue }
                                if (found.isEmpty()) {
                                    error = null
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                error = failure.message ?: inputsError
                            } finally {
                                loading = false
                            }
                        }
                    }
                ) { Text(stringResource(R.string.android_pine_load_inputs)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.android_pine_close)) }
            }
        }
    )
}

private fun inputsJson(
    inputs: List<PineInput>,
    values: Map<String, String>,
    context: android.content.Context,
): String {
    val json = JSONObject()
    fun invalidValue(title: String): Nothing = throw IllegalArgumentException(
        context.getString(R.string.android_pine_input_invalid, title)
    )
    inputs.forEach { input ->
        val text = values[input.id] ?: input.defaultValue
        val value: Any = when (input.kind) {
            "int", "time" -> text.toLongOrNull() ?: invalidValue(input.title)
            "float" -> text.toDoubleOrNull()?.takeIf(Double::isFinite) ?: invalidValue(input.title)
            "bool" -> text.toBooleanStrictOrNull() ?: invalidValue(input.title)
            "source" -> text
            "color" -> {
                val color = if (text.startsWith("#")) {
                    text.removePrefix("#").toLongOrNull(16)
                } else {
                    text.toLongOrNull()
                }
                color ?: invalidValue(input.title)
            }
            else -> text
        }
        json.put(input.id, value)
    }
    return json.toString()
}
