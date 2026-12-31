@file:Suppress("MagicNumber")

package ru.zpotify.feature.upload

private val LOSSLESS_PATTERN = Regex("""\b(flac|alac|ape|wav|lossless|24[- ]?bit|hi-?res)\b""", RegexOption.IGNORE_CASE)
private val SIZE_UNITS = listOf("B", "KB", "MB", "GB", "TB")
private const val BYTES_IN_KB = 1024L
private const val DAY_MS = 24L * 60 * 60 * 1000

internal fun formatTorrentSize(sizeBytes: Long): String {
    if (sizeBytes < 0L) return ""
    var value = sizeBytes.toDouble()
    var unitIndex = 0
    while (value >= BYTES_IN_KB && unitIndex < SIZE_UNITS.lastIndex) {
        value /= BYTES_IN_KB
        unitIndex++
    }
    val digits = if (unitIndex < 2) 0 else 1
    return String.format(java.util.Locale.ROOT, "%.${digits}f %s", value, SIZE_UNITS[unitIndex])
}

internal fun formatTorrentAge(
    publishedMillis: Long,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    if (publishedMillis <= 0L) return ""
    val days = (nowMillis - publishedMillis) / DAY_MS
    return when {
        days < 1L -> "today"
        days < 30L -> "$days d ago"
        days < 365L -> "${days / 30L} mo ago"
        else -> "${days / 365L} y ago"
    }
}

internal fun isLosslessTitle(title: String): Boolean = LOSSLESS_PATTERN.containsMatchIn(title)

internal fun initialTitleFromFileName(fileName: String): String =
    fileName
        .substringBeforeLast('.', fileName)
        .replace('-', ' ')
        .replace('_', ' ')
