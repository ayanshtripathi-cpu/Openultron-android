package com.example.ultron

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertEquals

class AiGatewayEndpointTest {
    @Test fun acceptsStandardHttpsProviderEndpoint() {
        assertTrue(UltronAiGateway.isSecureEndpoint("https://api.example.com/v1"))
    }

    @Test fun acceptsHttpsEndpointWithPortAndPath() {
        assertTrue(UltronAiGateway.isSecureEndpoint("https://gateway.example.com:8443/api/v1"))
    }

    @Test fun rejectsPlainHttpEndpoint() {
        assertFalse(UltronAiGateway.isSecureEndpoint("http://api.example.com/v1"))
    }

    @Test fun rejectsEndpointWithoutHost() {
        assertFalse(UltronAiGateway.isSecureEndpoint("https:///v1"))
    }

    @Test fun rejectsEmbeddedCredentialsAndQueryStrings() {
        assertFalse(UltronAiGateway.isSecureEndpoint("https://user:pass@example.com/v1"))
        assertFalse(UltronAiGateway.isSecureEndpoint("https://example.com/v1?token=secret"))
    }
    @Test fun parsesOpenAiCompatibleModelIds() {
        val payload = """{"data":[{"id":"gpt-test"},{"id":"model-alpha"}]}"""
        assertEquals(listOf("gpt-test", "model-alpha"),
            UltronAiGateway.parseModelIds(AiProvider.OPENAI, payload))
    }

    @Test fun parsesGeminiModelsAndExcludesModelsWithoutGenerationSupport() {
        val payload = """{"models":[
            {"name":"models/gemini-flash","supportedGenerationMethods":["generateContent"]},
            {"name":"models/text-embedding","supportedGenerationMethods":["embedContent"]}
        ]}"""
        assertEquals(listOf("gemini-flash"),
            UltronAiGateway.parseModelIds(AiProvider.GEMINI, payload))
    }

    @Test fun parsesAnthropicModelIds() {
        val payload = """{"data":[{"id":"claude-test"}]}"""
        assertEquals(listOf("claude-test"),
            UltronAiGateway.parseModelIds(AiProvider.CLAUDE, payload))
    }
    @Test fun localOnlyPreviewsAreExcludedFromHistoryAndAiContext() {
        val filePreview = "ULTRON: File preview (local only; not sent to AI):\\nprivate text"
        val clipboardPreview = "ULTRON: Clipboard preview (local only; not saved or sent to AI):\\nprivate text"
        assertFalse(shouldPersistChatMessage(filePreview))
        assertFalse(shouldPersistChatMessage(clipboardPreview))
        assertFalse(shouldIncludeInAiHistory(filePreview))
        assertFalse(shouldIncludeInAiHistory(clipboardPreview))
        assertTrue(shouldPersistChatMessage("YOU: hello"))
        assertTrue(shouldIncludeInAiHistory("ULTRON: normal answer"))
    }
}
