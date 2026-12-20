package com.example.ultron

import org.junit.Assert.assertEquals
import org.junit.Test

class UltronAgentRuntimeTest {
    @Test fun researchRequestsUseResearchAgent() {
        assertEquals(UltronAgent.DEEP_RESEARCH, UltronAgentRuntime.plan("Compare these options and include sources").agent)
    }

    @Test fun codeRequestsUseCodeAssistant() {
        assertEquals(UltronAgent.CODE_ASSISTANT, UltronAgentRuntime.plan("Debug this Kotlin compile error").agent)
    }

    @Test fun dailyBriefingsUseDigestAgent() {
        assertEquals(UltronAgent.MORNING_DIGEST, UltronAgentRuntime.plan("Give me my daily briefing").agent)
    }

    @Test fun ordinaryChatUsesSimpleAgent() {
        assertEquals(UltronAgent.SIMPLE, UltronAgentRuntime.plan("Hello ULTRON").agent)
    }

    @Test fun plansNeverClaimBackgroundMonitoringIsActive() {
        val plan = UltronAgentRuntime.plan("Monitor this and keep track every day")
        assertEquals(UltronAgent.MONITOR_OPERATIVE, plan.agent)
        org.junit.Assert.assertTrue(plan.systemGuidance.contains("Do not imply background monitoring"))
    }
}
