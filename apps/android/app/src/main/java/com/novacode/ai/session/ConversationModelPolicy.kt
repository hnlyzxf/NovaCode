package com.novacode.ai.session

internal object ConversationModelPolicy {
    fun options(nativeModels: List<ModelOption>, configuredIds: List<String>): List<ModelOption> {
        if (configuredIds.isEmpty()) return nativeModels
        val byId = nativeModels.associateBy { it.id }
        return configuredIds.distinct().map { id -> byId[id] ?: ModelOption(id, id) }
    }

    fun initialModel(selected: String, configuredIds: List<String>): String =
        if (configuredIds.isEmpty() || selected in configuredIds) selected else configuredIds.first()
}
