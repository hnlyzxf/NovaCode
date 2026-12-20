package com.novacode.ai.ui

import java.lang.reflect.Proxy
import com.novacode.ai.session.CliCatalog
import com.novacode.ai.session.CockpitActions
import org.junit.Assert.*
import org.junit.Test

class DirectSessionCreationTest {
    private fun recording(calls: MutableList<List<Any?>>) = Proxy.newProxyInstance(
        CockpitActions::class.java.classLoader, arrayOf(CockpitActions::class.java),
    ) { _, method, args ->
        if (method.name == "getEnvironment") return@newProxyInstance com.novacode.ai.GuiProduct.environment
        check(method.name == "createCliSession") { "Unexpected action: ${method.name}" }
        calls += args!!.toList()
        null
    } as CockpitActions

    @Test fun initialEntryUsesCodexNativeDefaults() {
        val calls = mutableListOf<List<Any?>>()
        recording(calls).createDefaultCliSession()
        assertEquals(listOf(listOf("Codex", "", com.novacode.ai.GuiProduct.environment, "/workspace", "")), calls)
    }

    @Test fun explicitEntryUsesItsOwnCliAndOneCallPerPress() {
        val calls = mutableListOf<List<Any?>>()
        val actions = recording(calls)
        CliCatalog.ids.forEach(actions::createDefaultCliSession)
        actions.createDefaultCliSession("OpenCode")
        assertEquals(CliCatalog.ids + "OpenCode", calls.map { it[0] })
        assertEquals(CliCatalog.ids.size + 1, calls.size)
        calls.forEach { assertEquals(listOf("", com.novacode.ai.GuiProduct.environment, "/workspace", ""), it.drop(1)) }
    }
}
