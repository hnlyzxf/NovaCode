package com.novacode.ai.ui

internal fun modelEffortLabel(model: String, effort: String): String =
    listOf(model, effort).filter { it.isNotBlank() }.joinToString("·")
