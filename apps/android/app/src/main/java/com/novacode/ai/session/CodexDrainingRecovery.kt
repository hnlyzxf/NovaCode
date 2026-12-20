package com.novacode.ai.session

import com.novacode.ai.agent.obj
import com.novacode.ai.agent.stringOrNull
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal object CodexDrainingRecovery {
    suspend fun canRestart(request: suspend (String, JSONObject) -> JSONObject): Boolean {
        return try {
            val loaded = linkedSetOf<String>()
            val seenCursors = hashSetOf<String>()
            var cursor: String? = null
            var pages = 0
            do {
                if (++pages > 20) return false
                val page = request("thread/loaded/list", obj("limit" to 100, "cursor" to cursor))
                val data = page.optJSONArray("data") ?: return false
                for (i in 0 until data.length()) loaded += data.getString(i)
                cursor = page.stringOrNull("nextCursor")
                if (cursor != null && !seenCursors.add(cursor)) return false
            } while (cursor != null)
            for (id in loaded) {
                val thread = request("thread/read", obj("threadId" to id, "includeTurns" to false)).optJSONObject("thread")
                    ?: return false
                if (thread.optString("id") != id || thread.optJSONObject("status")?.optString("type") != "idle") return false
                val queue = request("thread/queue/list", obj("threadId" to id)).optJSONArray("data") ?: return false
                if (queue.length() != 0) return false
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
}
