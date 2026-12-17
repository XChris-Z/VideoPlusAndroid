package com.example.videoplus.ui.utils

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri

object MediaIntentHelper {

    fun openMedia(context: Context, contentUri: String, mimeType: String) {
        val uri = runCatching { contentUri.toUri() }.getOrNull() ?: return
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(viewIntent, "Reproducir con")
        runCatching {
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, "No se encontró una app para abrir este archivo.", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareMedia(context: Context, contentUri: String, mimeType: String, title: String) {
        val uri = runCatching { contentUri.toUri() }.getOrNull() ?: return
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Compartir archivo")
        runCatching {
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, "No se pudo abrir el menú de compartir.", Toast.LENGTH_SHORT).show()
        }
    }
}
