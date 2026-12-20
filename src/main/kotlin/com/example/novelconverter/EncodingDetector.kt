package com.example.novelconverter

import java.io.File
import java.nio.charset.Charset

object EncodingDetector {
    private val candidates = listOf("UTF-8", "GB18030", "GBK", "BIG5")

    fun detect(file: File): Charset {
        val head = ByteArray(4)
        file.inputStream().use { it.read(head) }

        if (head.size >= 2) {
            if (head[0] == 0xFF.toByte() && head[1] == 0xFE.toByte()) return Charsets.UTF_16LE
            if (head[0] == 0xFE.toByte() && head[1] == 0xFF.toByte()) return Charsets.UTF_16BE
        }
        if (head.size >= 3 &&
            head[0] == 0xEF.toByte() &&
            head[1] == 0xBB.toByte() &&
            head[2] == 0xBF.toByte()
        ) {
            return Charsets.UTF_8
        }

        for (name in candidates) {
            val cs = Charset.forName(name)
            if (canDecode(file, cs)) return cs
        }
        return Charset.forName("GB18030")
    }

    private fun canDecode(file: File, cs: Charset): Boolean = try {
        file.readText(cs)
        true
    } catch (_: Exception) {
        false
    }
}