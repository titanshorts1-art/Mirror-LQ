package com.mirrordiscipline.tracker.engine

/** A small JSON reader/writer, so backups need no library and can be tested on a plain JVM. */
object MiniJson {
    class JsonError(message: String) : Exception(message)

    fun encode(value: Any?): String = StringBuilder().also { write(it, value) }.toString()

    private fun write(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> quote(sb, v)
            is Boolean, is Int, is Long -> sb.append(v.toString())
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, x) in v) {
                    if (!first) sb.append(',')
                    first = false
                    quote(sb, k as String); sb.append(':'); write(sb, x)
                }
                sb.append('}')
            }
            is List<*> -> {
                sb.append('[')
                v.forEachIndexed { i, x -> if (i > 0) sb.append(','); write(sb, x) }
                sb.append(']')
            }
            else -> throw JsonError("Unsupported type ${v::class.simpleName}")
        }
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append(String.format("\\u%04x", c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }

    /** Returns Map, List, String, Long, Double, Boolean or null. Throws [JsonError] on bad input. */
    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value(0)
        p.skip()
        if (p.i != text.length) p.fail("Unexpected text after the data")
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun fail(msg: String): Nothing = throw JsonError("$msg (at position $i)")
        fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun expect(c: Char) { if (i >= s.length || s[i] != c) fail("Expected '$c'"); i++ }

        fun value(depth: Int): Any? {
            if (depth > 20) fail("Nested too deeply")
            skip()
            if (i >= s.length) fail("Unexpected end")
            return when (s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> num()
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) fail("Unexpected text")
            i += word.length; return v
        }

        private fun obj(depth: Int): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            expect('{'); skip()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                skip(); val k = str(); skip(); expect(':')
                m[k] = value(depth + 1); skip()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect('}'); return m
            }
        }

        private fun arr(depth: Int): List<Any?> {
            val l = ArrayList<Any?>()
            expect('['); skip()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                l += value(depth + 1); skip()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect(']'); return l
            }
        }

        private fun str(): String {
            if (i >= s.length || s[i] != '"') fail("Expected a string")
            i++
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("Unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) fail("Unterminated string")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                            'u' -> {
                                if (i + 4 > s.length) fail("Bad escape")
                                sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("Bad escape")); i += 4
                            }
                            else -> fail("Bad escape")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Any {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: fail("Unexpected text")
        }
    }
}
