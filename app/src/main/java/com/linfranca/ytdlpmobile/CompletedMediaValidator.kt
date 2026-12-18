package com.linfranca.ytdlpmobile

import java.io.File
import java.io.RandomAccessFile

object CompletedMediaValidator {
    /** Reject a well-formed MP4 init/container with no media payload. Unknown formats keep the existing path. */
    fun isEmptyIsoMedia(file: File): Boolean {
        if (file.extension.lowercase() !in setOf("mp4", "m4v", "m4a")) return false
        return runCatching {
            RandomAccessFile(file, "r").use { input ->
                val end = input.length()
                var ftyp = false
                var moov = false
                var position = 0L
                var boxes = 0
                val typeBytes = ByteArray(4)
                while (position < end) {
                    if (++boxes > 65_536 || end - position < 8) return@use false
                    input.seek(position)
                    val length = input.readInt().toLong() and 0xFFFF_FFFFL
                    input.readFully(typeBytes)
                    val type = String(typeBytes, Charsets.US_ASCII)
                    val header = if (length == 1L) 16L else 8L
                    if (end - position < header) return@use false
                    val size = when (length) {
                        0L -> end - position
                        1L -> input.readLong()
                        else -> length
                    }
                    if (size < header || size > end - position) return@use false
                    when (type) {
                        "ftyp" -> ftyp = true
                        "moov" -> moov = true
                        "mdat" -> if (size > header) return@use false
                    }
                    position += size
                }
                ftyp && moov
            }
        }.getOrDefault(false)
    }
    fun looksLikeMedia(file: File): Boolean {
        if (file.length() < 1024L || file.name.endsWith(".part") || file.name.endsWith(".ytdl")) return false
        val ext = file.extension.lowercase()
        if (ext !in setOf("mp4", "m4v", "m4a", "webm", "mkv", "mp3", "ogg", "opus", "ts")) return false
        val header = ByteArray(16)
        val count = file.inputStream().use { it.read(header) }
        if (count < 8) return false
        val kind = when (ext) {
            "mp4", "m4v", "m4a" -> 1
            "webm", "mkv" -> 2
            "ogg", "opus" -> 3
            "mp3" -> 4
            "ts" -> 5
            else -> return false
        }
        return NativeMedia.magic(header, count, kind)
    }
}
