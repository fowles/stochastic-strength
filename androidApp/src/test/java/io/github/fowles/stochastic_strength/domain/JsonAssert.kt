package io.github.fowles.stochastic_strength.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals

/**
 * Same JSON tree: key order ignored, numbers compared by value (org.json wrote `40.0` as `40`),
 * strings and booleans compared exactly.
 */
fun assertJsonEquivalent(expected: String, actual: String) {
    fun check(path: String, e: JsonElement, a: JsonElement) {
        when (e) {
            is JsonObject -> {
                val ao = a as? JsonObject ?: error("$path: expected object, was $a")
                assertEquals("$path keys", e.keys, ao.keys)
                for (k in e.keys) check("$path.$k", e.getValue(k), ao.getValue(k))
            }
            is JsonArray -> {
                val aa = a as? JsonArray ?: error("$path: expected array, was $a")
                assertEquals("$path size", e.size, aa.size)
                e.indices.forEach { check("$path[$it]", e[it], aa[it]) }
            }
            JsonNull -> assertEquals(path, JsonNull, a)
            is JsonPrimitive -> {
                val ap = a as? JsonPrimitive ?: error("$path: expected primitive, was $a")
                assertEquals("$path isString", e.isString, ap.isString)
                val en = e.content.toDoubleOrNull()
                if (!e.isString && en != null) assertEquals(path, en, ap.content.toDouble(), 0.0)
                else assertEquals(path, e.content, ap.content)
            }
        }
    }
    check("$", Json.parseToJsonElement(expected), Json.parseToJsonElement(actual))
}
