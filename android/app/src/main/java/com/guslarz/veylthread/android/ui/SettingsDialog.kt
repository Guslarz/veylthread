package com.guslarz.veylthread.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun SettingsDialog(
    sensitivity: Int,
    onSensitivityChange: (Int) -> Unit,
    about: @Composable () -> Unit,
    onDismiss: () -> Unit,
) {
    val label = "Touchpad sensitivity"
    val value = "$sensitivity%"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsHeading("Touchpad")
                Text("Sensitivity · $value")
                Slider(
                    value = sensitivity.toFloat(),
                    onValueChange = { onSensitivityChange(it.roundToInt()) },
                    valueRange = 50f..200f,
                    steps = 5,
                    modifier = Modifier.semantics {
                        contentDescription = label
                        stateDescription = value
                    },
                )
                HorizontalDivider()
                SettingsHeading("About")
                about()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun SettingsHeading(title: String) {
    Text(
        title,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}
