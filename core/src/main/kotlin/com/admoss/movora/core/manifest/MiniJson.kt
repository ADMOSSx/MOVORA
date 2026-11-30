package com.admoss.movora.core.manifest

/**
 * Minimal dependency-free JSON for small, flat documents (manifests, journals, sidecars).
 * Values: Map<String, Any?>, List<Any?>, String, Long, Double, Boolean, null.
 * Parsing untrusted text is bounded: nesting depth is capped and integers must fit a Long.
 */
object MiniJson {
    private const val MAX_DEPTH = 64

    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value(0)
        p.skipWs()
        p.require(p.i == text.length, "trailing characters")
        return v
    }

    fun write(value: Any?): String = StringBuilder().also { append(it, value) }.toString()

    private fun append(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> string(sb, v)
            is Boolean -> sb.append(v)
            is Int, is Long -> sb.append(v.toString())
            is Double -> {
                require(!v.isNaN() && !v.isInfinite()) { "NaN/Infinity cannot be written as JSON" }
                sb.append(v.toString())
            }
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, x) in v) {
                    require(k is String) { "JSON object keys must be strings" }
                    if (!first) sb.append(',')
                    first = false
                    string(sb, k); sb.append(':'); append(sb, x)
                }
                sb.append('}')
            }
            is List<*> -> {
                sb.append('[')
                v.forEachIndexed { idx, x -> if (idx > 0) sb.append(','); append(sb, x) }
                sb.append(']')
            }
            else -> throw IllegalArgumentException("unsupported JSON value type ${v::class.simpleName}")
        }
    }

    private fun string(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(val s: String) {
        var i = 0

        fun require(ok: Boolean, what: String) {
            if (!ok) throw IllegalArgumentException("invalid JSON: $what at index $i")
        }

        fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
        }

        fun value(depth: Int): Any? {
            require(depth <= MAX_DEPTH, "nesting too deep")
            skipWs()
            require(i < s.length, "unexpected end")
            return when (val c = s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> { require(c == '-' || c.isDigit(), "unexpected '$c'"); num() }
            }
        }

        fun literal(word: String, v: Any?): Any? {
            require(s.startsWith(word, i), "expected $word")
            i += word.length
            return v
        }

        fun obj(depth: Int): Map<String, Any?> {
            i++
            val m = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                skipWs()
                require(i < s.length && s[i] == '"', "expected object key")
                val k = str()
                skipWs()
                require(i < s.length && s[i] == ':', "expected ':'")
                i++
                m[k] = value(depth + 1)
                skipWs()
                require(i < s.length, "unterminated object")
                if (s[i] == ',') { i++; continue }
                require(s[i] == '}', "expected ',' or '}'")
                i++
                return m
            }
        }

        fun arr(depth: Int): List<Any?> {
            i++
            val l = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                l += value(depth + 1)
                skipWs()
                require(i < s.length, "unterminated array")
                if (s[i] == ',') { i++; continue }
                require(s[i] == ']', "expected ',' or ']'")
                i++
                return l
            }
        }

        fun str(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                require(i < s.length, "unterminated string")
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        require(i < s.length, "bad escape")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000c'); 'n' -> sb.append('\n')
                            'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> {
                                require(i + 4 <= s.length, "bad \\u escape")
                                val code = s.substring(i, i + 4).toIntOrNull(16)
                                require(code != null, "bad \\u escape")
                                sb.append(code!!.toChar()); i += 4
                            }
                            else -> require(false, "unknown escape '\\$e'")
                        }
                    }
                    c < ' ' -> require(false, "raw control character in string")
                    else -> sb.append(c)
                }
            }
        }

        fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            require(i < s.length && s[i].isDigit(), "bad number")
            while (i < s.length && s[i].isDigit()) i++
            var isDouble = false
            if (i < s.length && s[i] == '.') { isDouble = true; i++; while (i < s.length && s[i].isDigit()) i++ }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                isDouble = true; i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                while (i < s.length && s[i].isDigit()) i++
            }
            val text = s.substring(start, i)
            return if (isDouble) {
                text.toDoubleOrNull() ?: throw IllegalArgumentException("invalid JSON: bad number '$text'")
            } else {
                text.toLongOrNull() ?: throw IllegalArgumentException("invalid JSON: integer out of range '$text'")
            }
        }
    }
}
