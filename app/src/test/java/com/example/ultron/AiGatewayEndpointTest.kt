package com.example.ultron

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
