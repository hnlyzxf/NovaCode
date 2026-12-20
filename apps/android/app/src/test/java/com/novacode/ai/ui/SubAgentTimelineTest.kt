package com.novacode.ai.ui

import com.novacode.ai.i18n.NovaCodeI18n
import com.novacode.ai.session.ConversationItem
import com.novacode.ai.session.SubAgentState
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class SubAgentTimelineTest {
    private fun withLocale(locale: Locale, block: () -> Unit) {
        val savedLocale = Locale.getDefault()
        val savedOverride = NovaCodeI18n.overrideLanguage
        val savedProp = System.getProperty("novacode.lang")
        try {
            System.clearProperty("novacode.lang")
            Locale.setDefault(locale)
            NovaCodeI18n.resetForTest()
            block()
        } finally {
            Locale.setDefault(savedLocale)
            if (savedProp == null) System.clearProperty("novacode.lang") else System.setProperty("novacode.lang", savedProp)
            NovaCodeI18n.resetForTest()
            NovaCodeI18n.overrideLanguage = savedOverride
        }
    }

    @Test fun namelessAgentsDoNotShareTheirRoleAsTheirOnlyIdentity() {
        val first = SubAgentState("019a4100-7b31-75dd-bb19-26344622aa53", role = "worker")
        val second = first.copy(id = "019a4100-7b31-75dd-bb19-26344622bb64")
        withLocale(Locale.CHINA) {
            assertNotEquals(subAgentTitle(first), subAgentTitle(second))
            assertEquals("子代理 · 4622aa53", subAgentTitle(first))
            assertEquals("NovaCodeChild", subAgentTitle(first.copy(id = "NovaCodeChild")))
        }
        withLocale(Locale.US) {
            assertNotEquals(subAgentTitle(first), subAgentTitle(second))
            assertEquals("Sub-agent · 4622aa53", subAgentTitle(first))
            assertEquals("NovaCodeChild", subAgentTitle(first.copy(id = "NovaCodeChild")))
        }
    }

    @Test fun nativeIdentityStaysWithFirstToolAcrossWaitAndAnswer() {
        val messages = listOf(ConversationItem("spawn", "tool", turnId = "t1"),
            ConversationItem("answer", "assistant", turnId = "t1"), ConversationItem("wait", "tool", turnId = "t1"))
        val agents = listOf(SubAgentState("one", itemId = "spawn", turnId = "t1"), SubAgentState("two", itemId = "spawn", turnId = "t1"))
        val rows = conversationRows(messages, agents)
        assertEquals(listOf("one", "two"), rows.first().agents.map { it.id })
        assertEquals("message:answer", rows[1].id)
        assertTrue(rows.last().agents.isEmpty())
        assertEquals(rows.map { it.id }, conversationRows(messages, agents.map { it.copy(status = "succeeded") }).map { it.id })
    }
    @Test fun differentTurnsAndMissingParentNeverMergeIntoWrongWork() {
        val messages = listOf(ConversationItem("a", "tool", turnId = "t1"), ConversationItem("b", "tool", turnId = "t2"))
        val rows = conversationRows(messages, listOf(SubAgentState("one", turnId = "t2"), SubAgentState("two", turnId = "t3")))
        assertEquals(3, rows.size)
        assertTrue(rows[0].agents.isEmpty())
        assertEquals("one", rows[1].agents.single().id)
        assertEquals("agents:t3", rows[2].id)
        assertTrue(rows[2].entries.isEmpty())
    }
    @Test fun completionCountsNeverComeFromParentToolOutcome() {
        val rows = conversationRows(listOf(ConversationItem("spawn", "tool", outcome = "succeeded")),
            listOf(SubAgentState("child", itemId = "spawn", status = "running")))
        assertEquals("running", rows.single().agents.single().status)
        withLocale(Locale.CHINA) {
            assertEquals("等待中", subAgentStatus("pending"))
            assertEquals("已关闭", subAgentStatus("closed"))
            assertEquals("状态待确认", subAgentStatus("anything"))
        }
        withLocale(Locale.US) {
            assertEquals("Pending", subAgentStatus("pending"))
            assertEquals("Closed", subAgentStatus("closed"))
            assertEquals("Pending", subAgentStatus("anything"))
        }
        assertFalse(processEntryRetained(ConversationItem("closed", "tool", kind = "subAgent", outcome = "closed")))
        assertTrue(processEntryRetained(ConversationItem("legacy-closed", "tool", outcome = "closed")))
        assertTrue(processEntryRetained(ConversationItem("unknown", "tool", outcome = "unknown")))
    }

    @Test fun subAgentProcessItemUsesLocalizedNamelessTitle() {
        val nameless = SubAgentState("019a4100-7b31-75dd-bb19-26344622aa53", role = "swarm")
        withLocale(Locale.CHINA) {
            assertEquals("子代理 · 4622aa53", subAgentProcessItem(nameless).text)
        }
        withLocale(Locale.US) {
            assertEquals("Sub-agent · 4622aa53", subAgentProcessItem(nameless).text)
        }
    }
}
