package com.yourstudio.calculatorhub.tools

import org.json.JSONObject

/** Tiny helpers for the JSON stored with a history entry so it can refill the form. */
internal fun payloadOf(vararg pairs: Pair<String, Any?>): String = JSONObject().apply { pairs.forEach { (k, v) -> put(k, v) } }.toString()

internal fun String?.readPayload(): JSONObject? = this?.let { runCatching { JSONObject(it) }.getOrNull() }

internal fun JSONObject?.str(key: String, default: String = ""): String = this?.optString(key, default) ?: default
internal fun JSONObject?.bool(key: String, default: Boolean = false): Boolean = this?.optBoolean(key, default) ?: default
