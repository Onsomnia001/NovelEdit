package com.example.novelconverter

data class ConvertResult(
    val text: String,
    val nameCount: Int,
    val pronounCount: Int,
    val swapCount: Int = 0,
)

object Converter {
    private val openToClose = mapOf(
        '\u201c' to '\u201d',
        '\u2018' to '\u2019',
        '\u300c' to '\u300d',
        '\u300e' to '\u300f',
    )
    private val sentenceBreaks = setOf('。', '！', '？', '；', '\n')

    private val pronounBase = listOf(
        "他自己" to "我自己",
        "他的" to "我的",
        "他" to "我",
    ).sortedByDescending { it.first.length }

    private val pronounPlural = listOf(
        "他自己" to "我自己",
        "他的" to "我的",
        "他们" to "我们",
        "他" to "我",
    ).sortedByDescending { it.first.length }

    fun convertToFirst(
        text: String,
        names: List<String>,
        enablePronoun: Boolean,
        resetAtSentence: Boolean,
        includePlural: Boolean,
    ): ConvertResult {
        val sortedNames = names.filter { it.isNotBlank() }
            .distinct()
            .sortedByDescending { it.length }
        if (sortedNames.isEmpty()) return ConvertResult(text, 0, 0)

        val pronouns = if (includePlural) pronounPlural else pronounBase
        val sb = StringBuilder(text.length)
        var i = 0
        val n = text.length
        val stack = ArrayDeque<Char>()
        var nameCount = 0
        var pronounCount = 0
        var seen = false

        while (i < n) {
            val ch = text[i]
            if (stack.isNotEmpty()) {
                if (ch == stack.last()) stack.removeLast()
                else if (ch in openToClose) stack.addLast(openToClose[ch]!!)
                sb.append(ch); i++; continue
            }

            val matchedName = sortedNames.firstOrNull { text.startsWith(it, i) }
            if (matchedName != null) {
                sb.append('我'); i += matchedName.length; nameCount++; seen = true; continue
            }

            if (ch in sentenceBreaks) {
                if (resetAtSentence) seen = false
                sb.append(ch); i++; continue
            }

            if (ch in openToClose) {
                stack.addLast(openToClose[ch]!!)
                sb.append(ch); i++; continue
            }

            if (enablePronoun && seen) {
                val match = pronouns.firstOrNull { text.startsWith(it.first, i) }
                if (match != null) {
                    sb.append(match.second); i += match.first.length; pronounCount++; continue
                }
            }

            sb.append(ch); i++
        }
        return ConvertResult(sb.toString(), nameCount, pronounCount)
    }

    fun switchPerspective(text: String, a: String, b: String): ConvertResult {
        if (a.isBlank() || b.isBlank()) return ConvertResult(text, 0, 0)

        val groupMe = listOf(
            "我自己" to "${a}自己",
            "我的" to "${a}的",
            "我" to a,
        ).sortedByDescending { it.first.length }

        val groupB = listOf(
            "${b}自己" to "我自己",
            "${b}的" to "我的",
            b to "我",
        ).sortedByDescending { it.first.length }

        val sb = StringBuilder(text.length)
        var i = 0
        val n = text.length
        val stack = ArrayDeque<Char>()
        var countA = 0
        var countB = 0

        while (i < n) {
            val ch = text[i]
            if (stack.isNotEmpty()) {
                if (ch == stack.last()) stack.removeLast()
                else if (ch in openToClose) stack.addLast(openToClose[ch]!!)
                sb.append(ch); i++; continue
            }
            if (ch in openToClose) {
                stack.addLast(openToClose[ch]!!)
                sb.append(ch); i++; continue
            }

            val matchMe = groupMe.firstOrNull { text.startsWith(it.first, i) }
            if (matchMe != null) {
                sb.append(matchMe.second); i += matchMe.first.length; countA++; continue
            }

            val matchB = groupB.firstOrNull { text.startsWith(it.first, i) }
            if (matchB != null) {
                sb.append(matchB.second); i += matchB.first.length; countB++; continue
            }

            sb.append(ch); i++
        }
        return ConvertResult(sb.toString(), countA, countB)
    }

    fun swapHeMe(text: String): ConvertResult {
        val sb = StringBuilder(text.length)
        var i = 0
        val n = text.length
        val stack = ArrayDeque<Char>()
        var swapCount = 0

        while (i < n) {
            val ch = text[i]
            if (stack.isNotEmpty()) {
                if (ch == stack.last()) stack.removeLast()
                else if (ch in openToClose) stack.addLast(openToClose[ch]!!)
                sb.append(ch); i++; continue
            }
            if (ch in openToClose) {
                stack.addLast(openToClose[ch]!!)
                sb.append(ch); i++; continue
            }
            if (ch == '他') { sb.append('我'); i++; swapCount++; continue }
            if (ch == '我') { sb.append('他'); i++; swapCount++; continue }
            sb.append(ch); i++
        }
        return ConvertResult(sb.toString(), 0, 0, swapCount)
    }
}