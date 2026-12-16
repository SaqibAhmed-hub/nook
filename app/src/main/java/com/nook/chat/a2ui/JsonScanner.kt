package com.nook.chat.a2ui

/** Finds balanced JSON objects inside free text (model output is rarely clean). */
internal object JsonScanner {

    /** The balanced `{...}` starting at [start], respecting strings and escapes; null if unbalanced. */
    fun objectAt(text: String, start: Int): String? {
        if (start < 0 || start >= text.length || text[start] != '{') return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            when {
                escaped -> escaped = false
                c == '\\' && inString -> escaped = true
                c == '"' -> inString = !inString
                !inString && c == '{' -> depth++
                !inString && c == '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    /** Every top-level object in [text], in order (handles JSONL and pretty-printed sequences). */
    fun allObjects(text: String): List<String> {
        val result = mutableListOf<String>()
        var i = text.indexOf('{')
        while (i >= 0) {
            val obj = objectAt(text, i) ?: break
            result += obj
            i = text.indexOf('{', i + obj.length)
        }
        return result
    }
}
