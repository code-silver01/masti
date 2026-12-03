package com.quickkahoot.app.cache

class QuestionCache(private val maxEntries: Int = 256) {

    private val lock = Any()
    private val cache = object : LinkedHashMap<String, String>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > maxEntries
        }
    }

    fun get(rawOcrText: String): String? {
        val key = normalizeKey(rawOcrText)
        if (key.isEmpty()) return null
        synchronized(lock) {
            return cache[key]
        }
    }

    fun put(rawOcrText: String, answer: String) {
        val key = normalizeKey(rawOcrText)
        val cleanAnswer = answer.trim()
        if (key.isNotEmpty() && cleanAnswer.isNotEmpty()) {
            synchronized(lock) {
                cache[key] = cleanAnswer
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            cache.clear()
        }
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun normalizeKey(rawText: String): String {
            return rawText
                .trim()
                .lowercase()
                .replace(WHITESPACE_REGEX, " ")
        }
    }
}
