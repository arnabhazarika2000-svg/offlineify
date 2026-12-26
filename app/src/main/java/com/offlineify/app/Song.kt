package com.offlineify.app

import android.net.Uri

data class Song(
    val uri: Uri,
    val title: String,
    val artist: String = "Unknown artist",
    val durationMs: Long = 0L
)
