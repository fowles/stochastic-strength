package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** Ending a workout early: keep what was logged, or drop the whole session. */
@Composable
internal fun EndWorkoutDialog(
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("End workout?") },
        text = { Text("Save what you've logged to your history, or discard this workout entirely.") },
        confirmButton = { TextButton(onClick = onSave) { Text("Save to history") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = onDiscard) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            }
        },
    )
}
