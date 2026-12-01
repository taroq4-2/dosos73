package com.os73.dosos73

data class ClipRange(val start: Long, val end: Long) {
    init { require(start >= 0 && end > start && end <= Int.MAX_VALUE / 1000) }
    companion object {
        fun seconds(value: String): Long? {
            val parts = value.trim().split(':')
            if (parts.size !in 1..3 || parts.any { it.isEmpty() || it.length > 7 || !it.all(Char::isDigit) }) return null
            val numbers = parts.map { it.toLongOrNull() ?: return null }
            if (numbers.drop(1).any { it >= 60 }) return null
            return numbers.fold(0L) { total, n -> total * 60 + n }.takeIf { it <= Int.MAX_VALUE / 1000 }
        }
    }
}
