package com.novacode.ai.ui

import com.novacode.ai.session.CockpitActions

internal fun CockpitActions.createDefaultCliSession(cli: String = "Codex") =
    createCliSession(cli, title = "", environment = environment, cwd = "/workspace", model = "")
