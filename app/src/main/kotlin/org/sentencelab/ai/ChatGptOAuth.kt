package org.sentencelab.ai

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** System-browser PKCE flow. The callback listener binds only to IPv4 loopback, never the LAN. */
class ChatGptOAuth @Inject constructor(private val http: ChatGptHttp) {
    internal suspend fun signIn(hostId: String, previous: ChatGptRegistration?, openBrowser: (URI) -> Unit): ChatGptRegistration =
        withTimeout(5 * 60_000L) {
            withContext(Dispatchers.IO) {
                ServerSocket().use { listener ->
                    listener.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
                    listener.soTimeout = 1000
                    val redirect = "http://127.0.0.1:${listener.localPort}${ChatGptProtocol.CALLBACK_PATH}"
                    val state = ChatGptProtocol.random()
                    val nonce = ChatGptProtocol.random()
                    val verifier = ChatGptProtocol.random()
                    val authorization = ChatGptProtocol.authorization(redirect, hostId, state, nonce, verifier,
                        previous?.clientId, previous?.idToken, previous != null && ChatGptProtocol.PLAN_SCOPE !in previous.scopes)
                    withContext(Dispatchers.Main) { openBrowser(authorization) }
                    val (code, clientId) = receive(listener, state, previous?.clientId)
                    val tokens = http.json(ChatGptProtocol.TOKEN, form = mapOf(
                        "grant_type" to "authorization_code", "client_id" to clientId, "code" to code,
                        "code_verifier" to verifier, "redirect_uri" to redirect, "resource" to ChatGptProtocol.RESOURCE))
                    val idToken = tokens["id_token"]?.jsonPrimitive?.content ?: throw AiException(AiFailure.SIGN_IN)
                    val identity = ChatGptProtocol.verifyIdentity(idToken, http.json(ChatGptProtocol.JWKS), clientId, nonce, System.currentTimeMillis() / 1000)
                    if (previous != null && previous.subject != identity.subject) throw AiException(AiFailure.SIGN_IN)
                    registration(tokens, clientId, identity, idToken, previous?.model.orEmpty())
                }
            }
        }

    private suspend fun receive(listener: ServerSocket, state: String, clientId: String?): Pair<String, String> {
        while (true) {
            currentCoroutineContext().ensureActive()
            val socket = try { listener.accept() } catch (_: SocketTimeoutException) { continue }
            socket.use {
                socket.soTimeout = 2000
                try {
                    val input = socket.getInputStream()
                    val requestLine = line(input, 8192)
                    val parts = requestLine.split(' ')
                    if (parts.size != 3 || parts[0] != "GET" || parts[2] !in setOf("HTTP/1.0", "HTTP/1.1")) {
                        reply(socket, false); continue
                    }
                    // Consume bounded HTTP headers before closing, avoiding a reset from unread data.
                    var remaining = 16 * 1024
                    var host: String? = null
                    while (true) {
                        val header = line(input, remaining.coerceAtMost(8192))
                        remaining -= header.length + 2
                        if (header.isEmpty()) break
                        if (remaining <= 0) throw java.io.IOException("Header limit")
                        if (header.substringBefore(':').equals("Host", ignoreCase = true)) {
                            if (host != null) throw java.io.IOException("Duplicate host")
                            host = header.substringAfter(':', "").trim()
                        }
                    }
                    if (host != "127.0.0.1:${listener.localPort}") { reply(socket, false); continue }
                    val result = try { ChatGptProtocol.callback(parts[1], state, clientId) } catch (error: AiException) {
                        reply(socket, false)
                        // Only a state-verified denial ends the attempt; unrelated local requests do not.
                        if (error.failure == AiFailure.PLAN_PERMISSION) throw error
                        continue
                    }
                    reply(socket, true)
                    return result
                } catch (error: AiException) { throw error } catch (_: java.io.IOException) {
                    // Ignore malformed/abandoned local browser connections until the deadline.
                }
            }
        }
    }

    private suspend fun line(input: java.io.InputStream, limit: Int): String {
        val value = StringBuilder()
        while (value.length < limit) {
            currentCoroutineContext().ensureActive()
            val char = input.read()
            if (char == -1) throw java.io.IOException("Incomplete request")
            if (char == 10) return value.toString().trimEnd('\r')
            value.append(char.toChar())
        }
        throw java.io.IOException("Line limit")
    }

    private fun reply(socket: java.net.Socket, accepted: Boolean) {
        val body = if (accepted) "Authorization received. Return to SentenceLab to finish connecting." else "Authorization not accepted. Return to SentenceLab."
        val status = if (accepted) "200 OK" else "400 Bad Request"
        socket.getOutputStream().write(("HTTP/1.1 $status\r\nContent-Type: text/plain; charset=utf-8\r\n" +
            "Cache-Control: no-store\r\nContent-Security-Policy: default-src 'none'\r\nConnection: close\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n$body").toByteArray())
    }

    internal fun registration(tokens: JsonObject, clientId: String, identity: ChatGptIdentity, idToken: String, model: String): ChatGptRegistration {
        try {
            require(tokens["token_type"]?.jsonPrimitive?.content.equals("Bearer", ignoreCase = true))
            val access = tokens.getValue("access_token").jsonPrimitive.content
            val refresh = tokens.getValue("refresh_token").jsonPrimitive.content
            require(access.isNotBlank() && refresh.isNotBlank() && access.length <= 32768 && refresh.length <= 32768)
            require(access.none { it.isISOControl() } && refresh.none { it.isISOControl() })
            val expires = tokens.getValue("expires_in").jsonPrimitive.long
            require(expires in 1..86400)
            return ChatGptRegistration(clientId, identity.subject, identity.email, access, refresh, idToken,
                System.currentTimeMillis() + expires * 1000, tokens["scope"]?.jsonPrimitive?.content.orEmpty().split(' ').filter { it.isNotBlank() }.toSet(), model)
        } catch (_: Exception) { throw AiException(AiFailure.SIGN_IN) }
    }
}
