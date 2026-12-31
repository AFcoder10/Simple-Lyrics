package com.lyrq.player.data.providers

import java.io.ByteArrayInputStream
import java.util.zip.InflaterInputStream

/** Tencent's QRC cipher: 3DES-ECB with two deliberately non-standard S-box entries. */
object QrcCodec {
    private val key = "!@#)(*$%123ZXC!@!@#)(NHL".toByteArray()
    private val lineRegex = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val tokenRegex = Regex("""(.*?)\((\d+),(\d+)\)""")
    private val lyricContentRegex = Regex("""LyricContent="(.*?)"\s*/>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val offsetRegex = Regex("""^\[offset:(-?\d+)]""", RegexOption.IGNORE_CASE)

    fun decrypt(hex: String): String? = runCatching {
        val data = decryptBytes(hex)
        InflaterInputStream(ByteArrayInputStream(data)).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrNull()

    private fun decryptBytes(hex: String): ByteArray {
        var data = hex.filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        require(data.size % 8 == 0)
        data = crypt(data, key.copyOfRange(16, 24), false)
        data = crypt(data, key.copyOfRange(8, 16), true)
        return crypt(data, key.copyOfRange(0, 8), false)
    }

    fun toTtml(raw: String, title: String? = null, artist: String? = null): String? {
        val content = lyricContentRegex.find(raw)?.groupValues?.get(1)?.let(::htmlDecode) ?: raw
        var offset = 0L
        val paragraphs = content.lineSequence().mapNotNull { source ->
            val row = source.trim()
            offsetRegex.find(row)?.let {
                offset = it.groupValues[1].toLongOrNull() ?: 0L
                return@mapNotNull null
            }
            val match = lineRegex.matchEntire(row) ?: return@mapNotNull null
            val start = ((match.groupValues[1].toLongOrNull() ?: return@mapNotNull null) + offset).coerceAtLeast(0L)
            val duration = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val tokens = tokenRegex.findAll(match.groupValues[3]).toList()
            if (tokens.isEmpty()) return@mapNotNull null
            val plainLine = tokens.joinToString("") { it.groupValues[1] }
            if (TtmlConverters.isCreditOrMetaLine(plainLine, start, title, artist)) return@mapNotNull null
            val spans = tokens.mapNotNull { m ->
                val text = m.groupValues[1].takeIf(String::isNotEmpty) ?: return@mapNotNull null
                val wordStart = ((m.groupValues[2].toLongOrNull() ?: return@mapNotNull null) + offset).coerceAtLeast(0L)
                val wordDuration = m.groupValues[3].toLongOrNull() ?: return@mapNotNull null
                TtmlConverters.formatSpan(wordStart, wordStart + wordDuration, text)
            }
            if (spans.isEmpty()) null
            else """<p begin="${TtmlConverters.sec(start)}" end="${TtmlConverters.sec(maxOf(start + duration, start + 50L))}">${spans.joinToString("")}</p>"""
        }.toList()
        return TtmlConverters.wrapWordTtml(paragraphs)
    }

    private fun crypt(input: ByteArray, key: ByteArray, encrypt: Boolean): ByteArray {
        val keys = schedule(key, encrypt)
        return ByteArray(input.size).also { output ->
            for (offset in input.indices step 8) {
                val block = input.copyOfRange(offset, offset + 8)
                var left = 0
                var right = 0
                repeat(32) {
                    left = left or bitNum(block, IPL[it], 31 - it)
                    right = right or bitNum(block, IPR[it], 31 - it)
                }
                repeat(15) { round ->
                    val previous = right
                    right = feistelF(right, keys[round]) xor left
                    left = previous
                }
                left = feistelF(right, keys[15]) xor left
                join(left, right).copyInto(output, offset)
            }
        }
    }

    private fun schedule(key: ByteArray, encrypt: Boolean): Array<ByteArray> {
        val schedule = Array(16) { ByteArray(6) }
        var c = 0
        var d = 0
        repeat(28) {
            c = c or bitNum(key, KEY_C[it], 31 - it)
            d = d or bitNum(key, KEY_D[it], 31 - it)
        }
        repeat(16) { round ->
            val shift = SHIFTS[round]
            c = ((c shl shift) or (c ushr (28 - shift))) and 0xfffffff0.toInt()
            d = ((d shl shift) or (d ushr (28 - shift))) and 0xfffffff0.toInt()
            val target = if (encrypt) round else 15 - round
            repeat(24) { j ->
                schedule[target][j ushr 3] = (schedule[target][j ushr 3].toInt() or bitR(c, KEY_COMP[j], 7 - (j and 7))).toByte()
            }
            for (j in 24 until 48) {
                schedule[target][j ushr 3] = (schedule[target][j ushr 3].toInt() or bitR(d, KEY_COMP[j] - 27, 7 - (j and 7))).toByte()
            }
        }
        return schedule
    }

    private fun feistelF(state: Int, key: ByteArray): Int {
        val t1 = bitL(state, 31, 0) or ((state and 0xf0000000.toInt()) ushr 1) or bitL(state, 4, 5) or bitL(state, 3, 6) or
            ((state and 0x0f000000) ushr 3) or bitL(state, 8, 11) or bitL(state, 7, 12) or ((state and 0x00f00000) ushr 5) or
            bitL(state, 12, 17) or bitL(state, 11, 18) or ((state and 0x000f0000) ushr 7) or bitL(state, 16, 23)
        val t2 = bitL(state, 15, 0) or ((state and 0x0000f000) shl 15) or bitL(state, 20, 5) or bitL(state, 19, 6) or
            ((state and 0x00000f00) shl 13) or bitL(state, 24, 11) or bitL(state, 23, 12) or ((state and 0x000000f0) shl 11) or
            bitL(state, 28, 17) or bitL(state, 27, 18) or ((state and 0x0000000f) shl 9) or bitL(state, 0, 23)
        val b0 = (t1 ushr 24 xor key[0].toInt()) and 0xff
        val b1 = (t1 ushr 16 xor key[1].toInt()) and 0xff
        val b2 = (t1 ushr 8 xor key[2].toInt()) and 0xff
        val b3 = (t2 ushr 24 xor key[3].toInt()) and 0xff
        val b4 = (t2 ushr 16 xor key[4].toInt()) and 0xff
        val b5 = (t2 ushr 8 xor key[5].toInt()) and 0xff
        val boxed = (SBOX[0][sboxBit(b0 ushr 2)] shl 28) or
            (SBOX[1][sboxBit(((b0 and 3) shl 4) or (b1 ushr 4))] shl 24) or
            (SBOX[2][sboxBit(((b1 and 15) shl 2) or (b2 ushr 6))] shl 20) or
            (SBOX[3][sboxBit(b2 and 63)] shl 16) or
            (SBOX[4][sboxBit(b3 ushr 2)] shl 12) or
            (SBOX[5][sboxBit(((b3 and 3) shl 4) or (b4 ushr 4))] shl 8) or
            (SBOX[6][sboxBit(((b4 and 15) shl 2) or (b5 ushr 6))] shl 4) or
            SBOX[7][sboxBit(b5 and 63)]
        var out = 0
        PPAIRS.forEach { (from, to) -> out = out or bitL(boxed, from, to) }
        return out
    }

    private fun join(left: Int, right: Int): ByteArray {
        val out = ByteArray(8)
        repeat(8) { k ->
            val base = 7 - k
            var v = 0
            repeat(4) { t ->
                v = v or bitR(right, base + 8 * t, 7 - 2 * t) or bitR(left, base + 8 * t, 6 - 2 * t)
            }
            out[INV_ORDER[k]] = v.toByte()
        }
        return out
    }

    private fun bitNum(bytes: ByteArray, b: Int, c: Int): Int {
        val index = (b / 32) * 4 + 3 - (b % 32) / 8
        return (((bytes[index].toInt() and 0xff) ushr (7 - b % 8)) and 1) shl c
    }

    private fun bitR(value: Int, b: Int, c: Int) = ((value ushr (31 - b)) and 1) shl c
    private fun bitL(value: Int, b: Int, c: Int) = ((value shl b) and Int.MIN_VALUE) ushr c
    private fun sboxBit(value: Int) = (value and 0x20) or ((value and 0x1f) ushr 1) or ((value and 1) shl 4)
    private fun htmlDecode(s: String) =
        s.replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#x27;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")

    private val SHIFTS = intArrayOf(1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1)
    private val KEY_C = intArrayOf(56, 48, 40, 32, 24, 16, 8, 0, 57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18, 10, 2, 59, 51, 43, 35)
    private val KEY_D = intArrayOf(62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37, 29, 21, 13, 5, 60, 52, 44, 36, 28, 20, 12, 4, 27, 19, 11, 3)
    private val KEY_COMP = intArrayOf(13, 16, 10, 23, 0, 4, 2, 27, 14, 5, 20, 9, 22, 18, 11, 3, 25, 7, 15, 6, 26, 19, 12, 1, 40, 51, 30, 36, 46, 54, 29, 39, 50, 44, 32, 47, 43, 48, 38, 55, 33, 52, 45, 41, 49, 35, 28, 31)
    private val IPL = intArrayOf(57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3, 61, 53, 45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7)
    private val IPR = intArrayOf(56, 48, 40, 32, 24, 16, 8, 0, 58, 50, 42, 34, 26, 18, 10, 2, 60, 52, 44, 36, 28, 20, 12, 4, 62, 54, 46, 38, 30, 22, 14, 6)
    private val PPAIRS = arrayOf(
        15 to 0, 6 to 1, 19 to 2, 20 to 3, 28 to 4, 11 to 5, 27 to 6, 16 to 7,
        0 to 8, 14 to 9, 22 to 10, 25 to 11, 4 to 12, 17 to 13, 30 to 14, 9 to 15,
        1 to 16, 7 to 17, 23 to 18, 13 to 19, 31 to 20, 26 to 21, 2 to 22, 8 to 23,
        18 to 24, 12 to 25, 29 to 26, 5 to 27, 21 to 28, 10 to 29, 3 to 30, 24 to 31,
    )
    private val INV_ORDER = intArrayOf(3, 2, 1, 0, 7, 6, 5, 4)
    private val SBOX = arrayOf(
        intArrayOf(14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7, 0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8, 4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0, 15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13),
        intArrayOf(15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10, 3, 13, 4, 7, 15, 2, 8, 15, 12, 0, 1, 10, 6, 9, 11, 5, 0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15, 13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9),
        intArrayOf(10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8, 13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1, 13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7, 1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12),
        intArrayOf(7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15, 13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9, 10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4, 3, 15, 0, 6, 10, 10, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14),
        intArrayOf(2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9, 14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6, 4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14, 11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3),
        intArrayOf(12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11, 10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8, 9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6, 4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13),
        intArrayOf(4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1, 13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6, 1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2, 6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12),
        intArrayOf(13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7, 1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2, 7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8, 2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11),
    )
}
