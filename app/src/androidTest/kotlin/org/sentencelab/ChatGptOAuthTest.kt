package org.sentencelab

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.ai.*

/** Exercises the actual loopback listener and token verification without opening an account. */
@RunWith(AndroidJUnit4::class)
class ChatGptOAuthTest {
    @Test fun browserCallbackUsesIssuedClientPkceAndVerifiedIdentity(): Unit = runBlocking {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val key = pair.public as RSAPublicKey
        fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        fun unsigned(bytes: ByteArray) = if (bytes.first() == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
        val jwks = buildJsonObject { put("keys", buildJsonArray { add(buildJsonObject {
            put("kty", "RSA"); put("kid", "test-key")
            put("n", encode(unsigned(key.modulus.toByteArray()))); put("e", encode(unsigned(key.publicExponent.toByteArray())))
        }) }) }
        var nonce = ""
        var challenge = ""
        var redirect = ""
        var exchanged = false
        val http = ChatGptHttp { endpoint ->
            if (endpoint.toString() == ChatGptProtocol.JWKS) FakeConnection(jwks.toString())
            else {
                assertEquals(ChatGptProtocol.TOKEN, endpoint.toString())
                val header = encode("""{"alg":"RS256","kid":"test-key"}""".toByteArray())
                val claims = buildJsonObject {
                    put("iss", ChatGptProtocol.ISSUER); put("sub", "verified-user"); put("email", "learner@example.org")
                    put("aud", "oaiapp_issued"); put("exp", System.currentTimeMillis() / 1000 + 300); put("nonce", nonce)
                }
                val signed = "$header.${encode(claims.toString().toByteArray())}"
                val signature = Signature.getInstance("SHA256withRSA").apply { initSign(pair.private); update(signed.toByteArray()) }.sign()
                val token = buildJsonObject {
                    put("id_token", "$signed.${encode(signature)}"); put("access_token", "test-access")
                    put("refresh_token", "test-refresh"); put("token_type", "Bearer"); put("expires_in", 3600)
                    put("scope", ChatGptProtocol.SCOPES)
                }
                FakeConnection(token.toString()) { body ->
                    val fields = parameters(body)
                    assertEquals("oaiapp_issued", fields["client_id"])
                    assertEquals("test-code", fields["code"])
                    assertEquals(redirect, fields["redirect_uri"])
                    assertEquals(challenge, ChatGptProtocol.challenge(fields.getValue("code_verifier")))
                    exchanged = true
                }
            }
        }
        val result = withTimeout(15_000) {
            ChatGptOAuth(http).signIn("urn:uuid:test-host", null) { authorization ->
                val params = parameters(authorization.rawQuery)
                assertEquals(ChatGptProtocol.DYNAMIC_CLIENT, params["client_id"])
                nonce = params.getValue("nonce")
                challenge = params.getValue("code_challenge")
                redirect = params.getValue("redirect_uri")
                val callback = URI(redirect)
                assertEquals("127.0.0.1", callback.host)
                launch(Dispatchers.IO) {
                    Socket(callback.host, callback.port).use { socket ->
                        socket.soTimeout = 5000
                        socket.getOutputStream().write(("GET ${callback.path}?code=test-code&state=${params.getValue("state")}&client_id=oaiapp_issued HTTP/1.1\r\nHost: 127.0.0.1:${callback.port}\r\n\r\n").toByteArray())
                        val response = socket.getInputStream().readBytes().decodeToString()
                        assertTrue(response.startsWith("HTTP/1.1 200"))
                        assertFalse(response.contains("test-code"))
                    }
                }
            }
        }
        assertTrue(exchanged)
        assertEquals("verified-user", result.subject)
        assertEquals("oaiapp_issued", result.clientId)
        assertTrue(ChatGptProtocol.PLAN_SCOPE in result.scopes)
    }

    @Test fun cancellationClosesTheLoopbackListener(): Unit = runBlocking {
        val port = CompletableDeferred<Int>()
        val http = ChatGptHttp { error("No network request expected") }
        val job = launch {
            ChatGptOAuth(http).signIn("urn:uuid:test-host", null) { uri ->
                port.complete(URI(parameters(uri.rawQuery).getValue("redirect_uri")).port)
            }
        }
        val selectedPort = withTimeout(5000) { port.await() }
        withTimeout(5000) { job.cancelAndJoin() }
        ServerSocket().use { it.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), selectedPort)) }
    }

    private fun parameters(raw: String): Map<String, String> = raw.split('&').associate {
        val parts = it.split('=', limit = 2)
        URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8")
    }

    private class FakeConnection(private val body: String, private val inspect: (String) -> Unit = {}) : HttpURLConnection(URL(ChatGptProtocol.TOKEN)) {
        private val output = ByteArrayOutputStream()
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode(): Int { inspect(output.toString("UTF-8")); return 200 }
        override fun getOutputStream() = output
        override fun getInputStream() = ByteArrayInputStream(body.toByteArray())
    }
}
