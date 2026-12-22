package com.amolieres.setlistync.core.network

import io.ktor.client.plugins.logging.Logger

private val SECRET_QUERY_PARAMS = Regex("(?i)\\b(api_key|apikey|key|token|password)=[^&\\s\"]+")

/** Replaces the value of secret query parameters (e.g. `api_key=abc`) with `***`. */
internal fun String.redactSecrets(): String =
    replace(SECRET_QUERY_PARAMS) { "${it.groupValues[1]}=***" }

/** Wraps a Ktor [Logger] so that API keys never reach the logs. */
internal fun Logger.redacting(): Logger = object : Logger {
    override fun log(message: String) = this@redacting.log(message.redactSecrets())
}
