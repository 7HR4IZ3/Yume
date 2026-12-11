package app.thraize.yume.data.remote.miruro

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class JsParseException(message: String) : Exception(message)

/** A name the page's serializer hoisted (`a`, `b`...), filled in by the statements before `return`. */
internal class JsRef(val name: String)

/**
 * Reads the JavaScript literals a SvelteKit page embeds as its state: objects with unquoted keys, strings with JS escapes,
 * `!0`/`!1`, `void 0`, `Array(n)` and names that refer to hoisted values. It does not run any script; it only reads data.
 */
internal class JsReader(private val s: String, var pos: Int = 0) {
    fun skipWs() {
        while (pos < s.length && s[pos].isWhitespace()) pos++
    }

    fun peek(): Char? {
        skipWs()
        return if (pos < s.length) s[pos] else null
    }

    fun expect(c: Char) {
        if (peek() != c) fail("expected '$c'")
        pos++
    }

    private fun fail(what: String): Nothing =
        throw JsParseException("$what at $pos near \"${s.substring(pos, minOf(s.length, pos + 40)).replace('\n', ' ')}\"")

    fun ident(): String {
        skipWs()
        val start = pos
        while (pos < s.length && (s[pos].isLetterOrDigit() || s[pos] == '_' || s[pos] == '$')) pos++
        if (pos == start || s[start].isDigit()) {
            pos = start
            fail("expected a name")
        }
        return s.substring(start, pos)
    }

    fun string(): String {
        val quote = s[pos++]
        val out = StringBuilder()
        while (true) {
            if (pos >= s.length) fail("unterminated string")
            val c = s[pos]
            when {
                c == quote -> { pos++; return out.toString() }
                c == '\\' -> {
                    val n = s[pos + 1]
                    when (n) {
                        'u' -> { out.append(s.substring(pos + 2, pos + 6).toInt(16).toChar()); pos += 6 }
                        'x' -> { out.append(s.substring(pos + 2, pos + 4).toInt(16).toChar()); pos += 4 }
                        'n' -> { out.append('\n'); pos += 2 }
                        't' -> { out.append('\t'); pos += 2 }
                        'r' -> { out.append('\r'); pos += 2 }
                        'b' -> { out.append('\b'); pos += 2 }
                        '0' -> { out.append('\u0000'); pos += 2 }
                        else -> { out.append(n); pos += 2 }
                    }
                }
                else -> { out.append(c); pos++ }
            }
        }
    }

    private fun number(): Any {
        val start = pos
        if (s[pos] == '-') pos++
        while (pos < s.length && (s[pos].isDigit() || s[pos] == '.' || s[pos] == 'e' || s[pos] == 'E' ||
                ((s[pos] == '+' || s[pos] == '-') && (s[pos - 1] == 'e' || s[pos - 1] == 'E')))) pos++
        val text = s.substring(start, pos)
        return text.toLongOrNull() ?: text.toDoubleOrNull() ?: fail("bad number")
    }

    fun value(): Any? {
        when (val c = peek() ?: fail("unexpected end")) {
            '{' -> return obj()
            '[' -> return arr()
            '"', '\'' -> return string()
            '!' -> { pos++; return !truthy(value()) }
            '-' -> return number()
            else -> if (c.isDigit()) return number()
        }
        return when (val name = ident()) {
            "true" -> true
            "false" -> false
            "null", "undefined" -> null
            "NaN", "Infinity" -> null
            "void" -> { value(); null }
            "Array" -> if (peek() == '(') {
                pos++
                val n = (value() as? Long)?.toInt() ?: 0
                expect(')')
                MutableList<Any?>(n) { null }
            } else JsRef(name)
            "new" -> { // `new Date(…)`: keep the call's text, as nothing here needs it evaluated
                ident()
                expect('(')
                val start = pos
                var depth = 1
                while (depth > 0) {
                    if (pos >= s.length) fail("unterminated call")
                    when (s[pos]) {
                        '(' -> depth++
                        ')' -> depth--
                        '"', '\'' -> { string(); continue }
                    }
                    pos++
                }
                s.substring(start, pos - 1)
            }
            else -> JsRef(name)
        }
    }

    private fun truthy(v: Any?): Boolean = when (v) {
        null -> false
        is Boolean -> v
        is Long -> v != 0L
        is Double -> v != 0.0
        is String -> v.isNotEmpty()
        else -> true
    }

    private fun obj(): MutableMap<String, Any?> {
        expect('{')
        val m = LinkedHashMap<String, Any?>()
        while (true) {
            if (peek() == '}') { pos++; return m }
            val key = when (peek()) {
                '"', '\'' -> string()
                else -> if (s[pos].isDigit()) value().toString() else ident()
            }
            expect(':')
            m[key] = value()
            if (peek() == ',') pos++
        }
    }

    private fun arr(): MutableList<Any?> {
        expect('[')
        val a = ArrayList<Any?>()
        while (true) {
            if (peek() == ']') { pos++; return a }
            a += value()
            if (peek() == ',') pos++
        }
    }
}

object JsState {
    /** The value of the literal that starts right after [anchor] (like `items:` followed by `[ … ]`), or null when it is absent. */
    fun literalAfter(html: String, anchor: String): JsonElement? {
        val at = html.indexOf(anchor)
        if (at < 0) return null
        val reader = JsReader(html, at + anchor.length)
        return toJson(reader.value(), emptyMap(), 0)
    }

    /**
     * The state of the page script that contains [anchor]. SvelteKit writes it as
     * `(function(a, b…){a[0]={…};e.vtt="…";return [state]}(Array(1), …))`: values are hoisted into arguments and filled in
     * by assignments, and the returned state refers to them by name. This reads the assignments, then the state, and
     * resolves the names, giving back plain data. Null when the anchor is absent or its script is not of this shape.
     */
    fun evaluate(html: String, anchor: String): JsonElement? {
        val a = html.indexOf(anchor)
        if (a < 0) return null
        val scriptStart = html.lastIndexOf("<script", a)
        val scriptEnd = html.indexOf("</script>", a).let { if (it < 0) html.length else it }
        val fn = html.lastIndexOf("(function(", a)
        if (fn < scriptStart) return null

        val paramsEnd = html.indexOf("){", fn)
        if (paramsEnd < 0) return null
        val params = html.substring(fn + "(function(".length, paramsEnd).split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val bodyStart = paramsEnd + 2
        val argsMarker = html.lastIndexOf("}(", scriptEnd)
        if (argsMarker < bodyStart) return null
        val body = html.substring(bodyStart, argsMarker + 1)

        val vars = LinkedHashMap<String, Any?>()
        val args = JsReader(html.substring(argsMarker + 2, scriptEnd))
        for (name in params) {
            vars[name] = args.value()
            if (args.peek() == ',') args.pos++
        }

        val r = JsReader(body)
        while (true) {
            r.skipWs()
            if (body.startsWith("return", r.pos)) { r.pos += "return".length; break }
            val name = r.ident()
            val path = mutableListOf<Any>()
            while (true) {
                when (r.peek()) {
                    '[' -> { r.pos++; path += (r.value() as? Long)?.toInt() ?: throw JsParseException("bad index"); r.expect(']') }
                    '.' -> { r.pos++; path += r.ident() }
                    else -> break
                }
            }
            if (path.isEmpty()) throw JsParseException("statement without a target near $name")
            r.expect('=')
            assign(vars[name], path, r.value())
            if (r.peek() == ';' || r.peek() == ',') r.pos++
        }
        return toJson(r.value(), vars, 0)
    }

    @Suppress("UNCHECKED_CAST")
    private fun assign(root: Any?, path: List<Any>, value: Any?) {
        var node = root
        for (key in path.dropLast(1)) node = child(node, key)
        when (val last = path.last()) {
            is Int -> {
                val list = node as? MutableList<Any?> ?: throw JsParseException("not an array")
                while (list.size <= last) list.add(null)
                list[last] = value
            }
            is String -> (node as? MutableMap<String, Any?> ?: throw JsParseException("not an object"))[last] = value
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun child(node: Any?, key: Any): Any? = when (key) {
        is Int -> (node as? List<Any?>)?.getOrNull(key)
        else -> (node as? Map<String, Any?>)?.get(key as String)
    }

    @Suppress("UNCHECKED_CAST")
    private fun toJson(v: Any?, vars: Map<String, Any?>, depth: Int): JsonElement {
        if (depth > 64) return JsonNull
        return when (v) {
            null -> JsonNull
            is JsRef -> toJson(vars[v.name], vars, depth + 1)
            is Boolean -> JsonPrimitive(v)
            is Long -> JsonPrimitive(v)
            is Double -> JsonPrimitive(v)
            is String -> JsonPrimitive(v)
            is Map<*, *> -> JsonObject((v as Map<String, Any?>).mapValues { toJson(it.value, vars, depth + 1) })
            is List<*> -> JsonArray(v.map { toJson(it, vars, depth + 1) })
            else -> JsonNull
        }
    }
}
