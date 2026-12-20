package com.novacode.ai.session

object CliCatalog {
    val ids = listOf("Codex", "OpenCode", "pi", "DeepSeek Harness", "Kimi Code", "Claude Code", "Antigravity", "Qoder CLI", "Grok Build", "CodeBuddy Code")
    val sortedIds: List<String> = ids.sortedWith(compareBy<String, String>(String.CASE_INSENSITIVE_ORDER) { it }.thenBy { it })
    val temporarilyDisabled: Set<String> = emptySet()
    val visibleIds: List<String> = ids.filterNot { it in temporarilyDisabled }
    val visibleSortedIds: List<String> = sortedIds.filterNot { it in temporarilyDisabled }
    val bridged = ids.filterNot { it == "Codex" || it == "OpenCode" }.toSet()
    val nativeProtocols = mapOf("CodeBuddy Code" to listOf("codebuddy-http-acp"), "Antigravity" to listOf("antigravity-agy-acp", "antigravity-cli-stream-json", "antigravity-acp"),
        "Claude Code" to listOf("claude-stream-json", "claude-tui-pty-v1"),
        "Kimi Code" to listOf("kimi-web-v1", "kimi-acp"),
        "pi" to listOf("pi-rpc", "pi-native-sdk-v1"),
        "Grok Build" to listOf("grok-acp", "grok-private-leader-v1"))
    val switchManagedIds: Set<String> = setOf("claude", "codex", "gemini", "opencode")

    private val catalogToSwitchId: Map<String, String> = mapOf(
        "Codex" to "codex",
        "Claude Code" to "claude",
        "OpenCode" to "opencode",
        "Gemini CLI" to "gemini",
        "Qoder CLI" to "qoder",
        "Kimi Code" to "kimi",
        "DeepSeek Harness" to "deepseek",
        "Grok Build" to "grok",
        "CodeBuddy Code" to "codebuddy",
        "Antigravity" to "antigravity",
        "pi" to "pi",
    )

    private val switchToDisplayName: Map<String, String> = mapOf(
        "codex" to "Codex",
        "claude" to "Claude Code",
        "opencode" to "OpenCode",
        "gemini" to "Gemini CLI",
        "qoder" to "Qoder CLI",
        "kimi" to "Kimi Code",
        "deepseek" to "DeepSeek Harness",
        "grok" to "Grok Build",
        "codebuddy" to "CodeBuddy Code",
        "antigravity" to "Antigravity",
        "pi" to "Pi",
    )

    fun switchIdForCatalog(catalogId: String): String =
        catalogToSwitchId[catalogId] ?: catalogId.lowercase()

    fun switchDisplayName(switchId: String): String =
        switchToDisplayName[switchId] ?: displayName(switchId)

    fun enabledSwitchIds(enabledClis: Set<String>): Set<String> =
        enabledClis.mapTo(linkedSetOf()) { switchIdForCatalog(it) }

    fun displayName(cli: String): String = when (cli) {
        "pi" -> "Pi"
        else -> cli
    }
}
data class CliCapabilities(
    val queue: Boolean = true, val steer: Boolean = true, val stop: Boolean = true,
    val images: Boolean = true, val skills: Boolean = true, val maxSkills: Int = Int.MAX_VALUE,
    val rename: Boolean = true, val compact: Boolean = true, val diff: Boolean = true,
)
