package com.amolieres.setlistync.core.network

import io.ktor.client.plugins.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals

class LogRedactionTest {

    @Test
    fun `masks the api key and keeps the other parameters`() {
        assertEquals(
            "REQUEST: https://api.getsong.co/search/?api_key=***&type=both&lookup=song:creep",
            "REQUEST: https://api.getsong.co/search/?api_key=SECRET123&type=both&lookup=song:creep".redactSecrets()
        )
    }

    @Test
    fun `masks a trailing key and is case insensitive`() {
        assertEquals("GET /x?API_KEY=***", "GET /x?API_KEY=abc".redactSecrets())
    }

    @Test
    fun `leaves messages without secrets untouched`() {
        val message = "RESPONSE: 200 OK https://api.deezer.com/search?q=creep"
        assertEquals(message, message.redactSecrets())
    }

    @Test
    fun `redacting logger forwards the masked message`() {
        val logged = mutableListOf<String>()
        val logger = object : Logger { override fun log(message: String) { logged += message } }

        logger.redacting().log("REQUEST: https://x.test/?api_key=SECRET")

        assertEquals(listOf("REQUEST: https://x.test/?api_key=***"), logged)
    }
}
