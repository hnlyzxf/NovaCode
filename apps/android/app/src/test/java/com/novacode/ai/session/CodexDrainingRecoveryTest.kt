package com.novacode.ai.session

import com.novacode.ai.agent.RpcRejected
import com.novacode.ai.agent.obj
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CodexDrainingRecoveryTest {
    private fun request(status: String = "idle", queued: Boolean = false): suspend (String, JSONObject) -> JSONObject = { method, _ ->
        when (method) {
            "thread/loaded/list" -> obj("data" to JSONArray(listOf("old")))
            "thread/read" -> obj("thread" to obj("id" to "old", "status" to obj("type" to status)))
            "thread/queue/list" -> obj("data" to if (queued) JSONArray(listOf("pending")) else JSONArray())
            else -> error("Unexpected request: $method")
        }
    }

    @Test fun structuredDrainingReasonIsDistinctFromOtherRejections() {
        assertTrue(RpcRejected(-32600, "draining", "serverShuttingDown").isServerShuttingDown)
        assertFalse(RpcRejected(-32600, "invalid request").isServerShuttingDown)
    }

    @Test fun idleEmptyServiceCanRestart() = runBlocking {
        assertTrue(CodexDrainingRecovery.canRestart(request()))
        assertTrue(CodexDrainingRecovery.canRestart { _, _ -> obj("data" to JSONArray()) })
    }

    @Test fun activeTasksAndQueuedInputsPreventRestart() = runBlocking {
        assertFalse(CodexDrainingRecovery.canRestart(request(status = "active")))
        assertFalse(CodexDrainingRecovery.canRestart(request(queued = true)))
    }

    @Test fun unreadableStatePreventsRestart() = runBlocking {
        assertFalse(CodexDrainingRecovery.canRestart { _, _ -> throw RpcRejected(-32601, "unsupported") })
        assertFalse(CodexDrainingRecovery.canRestart { _, _ -> JSONObject() })
        assertFalse(CodexDrainingRecovery.canRestart { _, _ -> obj("data" to JSONArray(), "nextCursor" to "repeat") })
    }

    @Test fun cancellationDoesNotBecomePermissionToRestart() = runBlocking {
        try {
            CodexDrainingRecovery.canRestart { _, _ -> throw CancellationException("cancelled") }
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
    }
}
