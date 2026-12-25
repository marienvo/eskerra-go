package com.eskerra.go.core.inbox

import java.text.Collator
import java.util.Locale

/** Case and accent insensitive order in which `note2` precedes `note10`, like Studio's inbox. */
internal object NaturalOrder : Comparator<String> {

    private val chunk = Regex("""\d+|\D+""")

    override fun compare(a: String, b: String): Int {
        val collator = Collator.getInstance(Locale.US).apply { strength = Collator.PRIMARY }
        val left = chunk.findAll(a).map { it.value }.toList()
        val right = chunk.findAll(b).map { it.value }.toList()
        for (index in 0 until minOf(left.size, right.size)) {
            val x = left[index]
            val y = right[index]
            val result = if (x[0].isDigit() && y[0].isDigit()) {
                x.toBigInteger().compareTo(y.toBigInteger())
            } else {
                collator.compare(x, y)
            }
            if (result != 0) return result
        }
        return left.size.compareTo(right.size)
    }
}
