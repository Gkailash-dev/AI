package com.nestfinder.voice.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nestfinder.voice.AssistantEngine
import com.nestfinder.voice.Interaction

/**
 * Shows the "why we need this" explanation before the system permission prompt, whenever the engine
 * reports that an action is waiting on a runtime permission. Hosted once above all screens.
 */
@Composable
fun PermissionHost(engine: AssistantEngine, interaction: Interaction.Permission?) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        engine.onPermissionResult()
    }
    if (interaction == null) return
    AlertDialog(
        onDismissRequest = { engine.onPermissionResult() },
        title = { Text("Permission needed") },
        text = {
            Column {
                interaction.kinds.forEach { kind ->
                    Text(kind.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Text(kind.why, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { launcher.launch(interaction.kinds.map { it.manifestPermission }.toTypedArray()) }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = { engine.onPermissionResult() }) { Text("Not now") } },
    )
}
