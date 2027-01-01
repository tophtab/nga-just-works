package com.justwen.androidnga.base.network.retrofit

import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class OkHttpConnectionReuseTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun derivedIsolatedClientsReusePooledConnectionAcrossInstances() {
        server.enqueue(MockResponse().setBody("first"))
        server.enqueue(MockResponse().setBody("second"))

        val firstClient = NgaTransportPrimitives.newIsolatedClient(connectTimeoutSeconds = 10)
        val secondClient = NgaTransportPrimitives.newIsolatedClient(
            connectTimeoutSeconds = 15,
            strip503RetryAfter = true,
        )
        val url = server.url("/read.php?tid=1")

        firstClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            assertEquals("first", response.body?.string())
        }
        secondClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            assertEquals("second", response.body?.string())
        }

        assertEquals(0, server.takeRequest().sequenceNumber)
        assertEquals(1, server.takeRequest().sequenceNumber)
    }
}
