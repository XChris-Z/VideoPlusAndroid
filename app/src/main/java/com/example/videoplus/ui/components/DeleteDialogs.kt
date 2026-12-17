package com.example.videoplus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videoplus.core.theme.VideoPlusTheme

@Composable
fun DeleteFileConfirmDialog(
    fileTitle: String,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.glassSheetSurface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "¿Eliminar archivo?",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Se borrará del historial y también del almacenamiento de tu teléfono.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textBody
                )
                if (fileTitle.isNotBlank()) {
                    Text(
                        text = fileTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancelar",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        confirmButton = {
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onConfirmDelete),
                shape = RoundedCornerShape(12.dp),
                color = colors.errorSurface,
                border = BorderStroke(1.dp, colors.errorBorder)
            ) {
                Text(
                    text = "Eliminar",
                    color = colors.error,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }
    )
}

@Composable
fun ClearHistoryConfirmDialog(
    itemCount: Int,
    onKeepFilesClearList: () -> Unit,
    onDeleteFilesAndList: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.glassSheetSurface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "Vaciar historial ($itemCount)",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Elige si deseas limpiar solo la lista o borrar también los archivos guardados en tu teléfono.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textBody
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onKeepFilesClearList),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.glassControlFill,
                    border = BorderStroke(0.9.dp, colors.glassDivider)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Solo limpiar lista",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onDeleteFilesAndList),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.error,
                    border = BorderStroke(1.dp, colors.errorBorder)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Borrar todo del teléfono",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancelar",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    )
}
