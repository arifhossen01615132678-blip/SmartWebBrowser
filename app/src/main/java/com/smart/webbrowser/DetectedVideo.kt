package com.smart.webbrowser

data class DetectedVideo(
    val url: String,
    val title: String,
    val mimeType: String,
    val referer: String = "",
    val userAgent: String = "",
    val cookies: String = ""
)
