package com.homebase.app.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The schema.org JSON-LD blocks that web pages and emails embed to describe themselves. */
object JsonLd {

    private val SCRIPT = Regex("""(?is)<script[^>]+application/ld\+json[^>]*>(.*?)</script>""")

    /** Every object in the page's JSON-LD, including those nested in "@graph" and "mainEntity". */
    fun objects(html: String): Sequence<JsonObject> = SCRIPT.findAll(html)
        .flatMap { flatten(runCatching { Json.parseToJsonElement(it.groupValues[1]) }.getOrNull()) }

    private fun flatten(e: JsonElement?): Sequence<JsonObject> = when (e) {
        is JsonArray -> e.asSequence().flatMap(::flatten)
        is JsonObject -> sequenceOf(e) + flatten(e["@graph"]) + flatten(e["mainEntity"])
        else -> emptySequence()
    }

    fun JsonObject.isType(type: String): Boolean = when (val t = this["@type"]) {
        is JsonArray -> t.any { (it as? JsonPrimitive)?.content == type }
        is JsonPrimitive -> t.content == type
        else -> false
    }

    fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

    fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
}
