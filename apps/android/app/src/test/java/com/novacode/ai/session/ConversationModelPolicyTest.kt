package com.novacode.ai.session

import org.junit.Assert.*
import org.junit.Test

class ConversationModelPolicyTest {
    @Test fun configuredProviderExcludesUnrelatedNativeModelsAndKeepsCapabilities() {
        val selected = ModelOption("selected", "Selected", efforts = listOf("high"), defaultEffort = "high")
        val result = ConversationModelPolicy.options(listOf(ModelOption("other", "Other"), selected), listOf("custom", "selected", "custom"))
        assertEquals(listOf("custom", "selected"), result.map { it.id })
        assertEquals(selected, result[1])
        assertTrue(result[0].efforts.isEmpty())
    }

    @Test fun officialAccountKeepsNativeModelCatalog() {
        val native = listOf(ModelOption("native", "Native"))
        assertSame(native, ConversationModelPolicy.options(native, emptyList()))
    }

    @Test fun initialSendUsesSelectedModelOrActiveProviderDefault() {
        val configured = listOf("default", "selected")
        assertEquals("selected", ConversationModelPolicy.initialModel("selected", configured))
        assertEquals("default", ConversationModelPolicy.initialModel("", configured))
        assertEquals("default", ConversationModelPolicy.initialModel("previous-provider", configured))
        assertEquals("native", ConversationModelPolicy.initialModel("native", emptyList()))
    }
}
