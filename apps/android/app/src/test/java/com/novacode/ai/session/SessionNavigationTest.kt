package com.novacode.ai.session

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SessionNavigationTest {
    private val records = listOf(SessionRecord("older", "旧会话", "noroot", "/work"), SessionRecord("last", "最后", "noroot", "/work"))
    @Test fun explicitBlankNeverFallsBackToLegacyOrLastSession() {
        val nav = SessionNavigation(true, null, BlankSessionDraft(cli = "Claude Code"))
        assertNull(restoredSelection(nav, records, "older", "noroot"))
        assertNull(restoredSelection(nav, records, "last", "noroot"))
        assertEquals("Claude Code", nav.blank.cli)
    }
    @Test fun blankDraftRoundtripDoesNotAllocateASessionOrLoseAttachments() {
        val blank = BlankSessionDraft(cli = "pi", cwd = "/original", text = "未发消息",
            images = mutableListOf(StoredImage("image", "private://image", "/image", "image")),
            skills = mutableListOf(DraftSkill("skill", "Skill", "/skill")), model = "selected", effort = "high")
        val restored = decodeNavigation(JSONObject(encodeNavigation(SessionNavigation(true, null, blank)).toString()))
        assertNull(restored.selectedId); assertEquals(blank, restored.blank)
        assertFalse(encodeNavigation(restored).has("sessions")); assertFalse(encodeNavigation(restored).has("threadId"))
    }
    @Test fun legacySelectionContractRemainsUntilExplicitNavigationWasSaved() {
        val legacy = decodeNavigation(null)
        assertEquals("older", restoredSelection(legacy, records, "older", "noroot"))
        assertEquals("last", restoredSelection(legacy, records, null, "noroot"))
    }
    @Test fun oldBlankDraftDefaultsToCliModelWithoutMigration() {
        val json = encodeNavigation(SessionNavigation(true, null))
        json.getJSONObject("blank").remove("model")
        json.getJSONObject("blank").remove("effort")
        val restored = decodeNavigation(json)
        assertEquals("", restored.blank.model)
        assertEquals("", restored.blank.effort)
    }

    @Test fun navigationSnapshotKeepsSelectedModelAndEffort() {
        val nav = SessionNavigation(true, null, BlankSessionDraft(model = "selected", effort = "high"))
        val snapshot = nav.snapshot()
        nav.blank.model = "changed"
        assertEquals("selected", snapshot.blank.model)
        assertEquals("high", snapshot.blank.effort)
    }
    @Test fun missingExplicitSelectionAndOtherEnvironmentNeverChooseAnotherSession() {
        assertNull(restoredSelection(SessionNavigation(true, "removed"), records, "older", "noroot"))
        assertNull(restoredSelection(SessionNavigation(true, "older"), records, "older", "root"))
    }
}
