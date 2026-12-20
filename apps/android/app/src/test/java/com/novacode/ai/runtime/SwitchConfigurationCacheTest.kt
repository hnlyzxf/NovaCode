package com.novacode.ai.runtime

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SwitchConfigurationCacheTest {
    private fun state(environment: String, active: String, providers: String) {
        SwitchConfigurationCache.put(environment, "/switch/state", JSONObject("""{"active":$active,"providers":$providers}"""))
    }

    @Test fun onlyActiveProviderModelsAreOfferedWithPrimaryFirst() {
        val env = "cache-active-test"
        state(env, """{"codex":"active"}""", """[
            {"id":"inactive","cli":"codex","model":"other"},
            {"id":"active","cli":"codex","model":"primary","models":["second","primary"]}
        ]""")
        assertEquals(listOf("primary", "second"), SwitchConfigurationCache.configuredModelsForCli(env, "Codex"))
    }

    @Test fun officialProviderDoesNotInheritInactiveCustomModels() {
        val env = "cache-official-test"
        state(env, """{"codex":"official"}""", """[
            {"id":"inactive","cli":"codex","model":"other"},
            {"id":"official","cli":"codex","authMode":"official"}
        ]""")
        assertEquals(emptyList<String>(), SwitchConfigurationCache.configuredModelsForCli(env, "Codex"))
    }

    @Test fun savedButInactiveProviderDoesNotChangeConversationChoices() {
        val env = "cache-unswitched-test"
        state(env, "{}", """[{"id":"saved","cli":"codex","model":"other"}]""")
        assertEquals(emptyList<String>(), SwitchConfigurationCache.configuredModelsForCli(env, "Codex"))
    }

    @Test fun openCodeModelUsesConfiguredProviderPrefixAndPreservesModelNamespace() {
        val env = "cache-opencode-test"
        state(env, """{"opencode":"custom"}""", """[{"id":"custom","cli":"opencode","model":"org/model","models":["org/model","plain"]}]""")
        assertEquals(listOf("novacode/org/model", "novacode/plain"), SwitchConfigurationCache.configuredModelsForCli(env, "OpenCode"))
    }
}
