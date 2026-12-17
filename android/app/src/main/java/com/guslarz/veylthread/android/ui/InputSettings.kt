package com.guslarz.veylthread.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlin.math.roundToInt

@Composable
internal fun InputSettings(sensitivity: Int, onSensitivityChange: (Int) -> Unit, onDismiss: () -> Unit) {
    val label = "Touchpad sensitivity"
    val value = "$sensitivity%"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Input settings") },
        text = {
            Column {
                Text("$label · $value")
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
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
