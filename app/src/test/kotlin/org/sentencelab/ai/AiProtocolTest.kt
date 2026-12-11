package org.sentencelab.ai

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AiProtocolTest {
    @Test fun constructsChatCompletionsEndpointForCustomProviders() {
        assertEquals("https://api.openai.com/v1/chat/completions", AiProtocol.endpoint(" https://api.openai.com/v1/ ").toString())
        assertEquals("https://example.org:8443/api/v1/chat/completions", AiProtocol.endpoint("https://example.org:8443/api/v1").toString())
        assertEquals("https://example.org/chat/completions", AiProtocol.endpoint("https://example.org").toString())
    }

    @Test fun rejectsInsecureUrlsAndCredentialsInUrls() {
        listOf("http://example.org/v1", "file:///etc/passwd", "https://user:secret@example.org/v1",
            "https://example.org/v1?key=secret", "https://example.org/v1#secret", "not a URL",
            "https:///v1", "https://example.org:0/v1", "https://example.org:99999/v1",
            "https://example.org/v1/chat/completions").forEach { base ->
            failure(AiFailure.CONFIGURATION) { AiProtocol.endpoint(base) }
        }
    }

    @Test fun rejectsHeaderInjectionAndMissingModel() {
        failure(AiFailure.CONFIGURATION) { AiProtocol.validate(AiConfiguration(model = ""), "secret") }
        failure(AiFailure.CONFIGURATION) { AiProtocol.validate(AiConfiguration(model = "test"), "secret\r\nX-Key: leak") }
        failure(AiFailure.CONFIGURATION) { AiProtocol.validate(AiConfiguration(model = "test\n"), "") }
        failure(AiFailure.CONFIGURATION) { AiProtocol.validate(AiConfiguration(model = "a".repeat(161)), "") }
        failure(AiFailure.CONFIGURATION) { AiProtocol.validate(AiConfiguration(model = "test"), "a".repeat(4097)) }
    }

    @Test fun allowsKeylessPrivateServersWithoutAddingCredentialsToPayload() {
        AiProtocol.validate(AiConfiguration(baseUrl = "https://example.org/v1", model = "my-model"), "")
        val request = AiProtocol.request("my-model", "Tutor", "{\"reply\":\"test\"}").toString(Charsets.UTF_8)
        val json = Json.parseToJsonElement(request).jsonObject
        assertEquals("my-model", json.getValue("model").jsonPrimitive.content)
        assertFalse(json.getValue("stream").jsonPrimitive.boolean)
        assertEquals(1200, json.getValue("max_tokens").jsonPrimitive.int)
        val messages = json.getValue("messages").jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject.getValue("role").jsonPrimitive.content)
        assertEquals("user", messages[1].jsonObject.getValue("role").jsonPrimitive.content)
        assertFalse(request.contains("Authorization"))
    }

    @Test fun boundsRequestInUtf8Bytes() {
        failure(AiFailure.TOO_LARGE) { AiProtocol.request("test", "Tutor", "a".repeat(AiProtocol.MAX_PROMPT_BYTES)) }
        failure(AiFailure.TOO_LARGE) { AiProtocol.request("test", "Tutor", "я".repeat(AiProtocol.MAX_PROMPT_BYTES / 2)) }
    }

    @Test fun parsesTextAndTextPartsWithoutExecutingMarkup() {
        assertEquals("Use is.", AiProtocol.response("""{"choices":[{"message":{"content":" Use is. "}}]}"""))
        assertEquals("Rule\nExample", AiProtocol.response("""{"choices":[{"message":{"content":[{"type":"text","text":"Rule"},{"type":"image_url","image_url":"secret"},{"type":"text","text":"Example"}]}}]}"""))
        assertEquals("<script>not executed</script>", AiProtocol.response("""{"choices":[{"message":{"content":"<script>not executed</script>"}}]}"""))
    }

    @Test fun malformedAndEmptyResponsesHaveSafeErrors() {
        listOf("secret-key not JSON", "{}", "[]", """{"error":{"message":"secret-key"}}""",
            """{"choices":[]}""", """{"choices":[{"message":{"content":null}}]}""",
            """{"choices":[{"message":{"content":123}}]}""", """{"choices":[{"message":{"content":" "}}]}""").forEach {
            failure(AiFailure.RESPONSE) { AiProtocol.response(it) }
        }
    }

    @Test fun httpErrorsAreClassifiedWithoutEchoingProviderBodies() {
        assertEquals(AiFailure.CREDENTIALS, AiProtocol.httpFailure(401))
        assertEquals(AiFailure.CREDENTIALS, AiProtocol.httpFailure(403))
        assertEquals(AiFailure.RATE_LIMIT, AiProtocol.httpFailure(429))
        assertEquals(AiFailure.SERVER, AiProtocol.httpFailure(503))
        assertEquals(AiFailure.HTTP, AiProtocol.httpFailure(302))
        assertEquals(AiFailure.HTTP, AiProtocol.httpFailure(400))
    }

    private fun failure(expected: AiFailure, action: () -> Any?) {
        try { action(); fail("Expected $expected") } catch (error: AiException) {
            assertEquals(expected, error.failure)
            assertEquals(expected.name, error.message)
        }
    }
}
