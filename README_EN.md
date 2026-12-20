<div align="center">

# ✦ NovaCode

### Run AI coding agents on Android with unified management for sessions, models, and extensions

**Code Beyond Limits.**

Bring Codex, Claude Code, OpenCode, and other coding tools to your phone—code editing, terminal operations, and configuration management in a single app.

![Platform](doc/photo/badge-platform.svg)
![Android](doc/photo/badge-android.svg)
![Architecture](doc/photo/badge-abi.svg)
[![License](doc/photo/badge-license.svg)](LICENSE)

**[Screenshots](#screenshots) · [Download & Install](#download--install) · [Quick Start](#quick-start) · [Features](#features) · [FAQ](#faq) · [Development & Build](#development--build)**

[Configuration Guide](doc/configuration.md) · [APK Build Guide](doc/github-actions-apk.md) · [Windows Local Build](doc/android-local-build.md) · [中文](README.md)

</div>

## Why NovaCode?

- **AI Coding Workbench on Your Phone** — Chat with coding agents in a unified interface, inspect code, handle approvals, and receive task notifications.
- **Full Linux Environment** — Run Debian on Android via PRoot without root, with access to Python, Git, Node.js, pnpm, and more.
- **Unified Model & Extension Config** — Manage providers, MCP servers, prompts, and Skills for Claude Code, Codex, Gemini CLI, and OpenCode without manually editing config files.
- **CLI Management UI** — Install, upgrade, and uninstall managed CLIs; view versions, official sources, and background logs while preserving existing accounts and configurations.
- **Miuix Android Interface** — Built consistently with official Miuix components, supporting System, Light, and Dark themes; Settings, CLI Management, and Model Configuration are all native Compose screens.
- **Familiar CLI Workflow** — Coding agents continue using their own accounts and configs; Linux users can also manage configurations through a local Web UI.

## Screenshots

Selected screenshots from a physical Android device:

<table>
  <tr>
    <td align="center"><img src="doc/photo/chat-main.png" width="210" alt="Chat and file reading" /><br /><sub>Chat and file reading</sub></td>
    <td align="center"><img src="doc/photo/sidebar.png" width="210" alt="Session sidebar" /><br /><sub>Session sidebar</sub></td>
    <td align="center"><img src="doc/photo/settings.png" width="210" alt="Settings home" /><br /><sub>Settings home</sub></td>
    <td align="center"><img src="doc/photo/exit-confirm.png" width="210" alt="Back-button exit confirmation" /><br /><sub>Back-button exit confirmation</sub></td>
  </tr>
</table>

## Download & Install

### System Requirements

| Platform | Requirements | Current Scope |
| --- | --- | --- |
| Android | Android 12 or later (API 31+), ARM64 device | Chat, terminal, file browser, usage stats, model & extension config |
| Linux | Python 3.11 or later | Local Web configuration manager and configuration CLI |

### Android

A release-signed APK has been built locally at `artifacts/apk/NovaCode-1.0.0-release-arm64-v8a.apk` (with a `.sha256` checksum file), targeting Android 12+ ARM64 with R8 shrinking and resource shrinking enabled (`debuggable = false`). Key features have been verified on a physical Redmi/Xiaomi `24117RK2CC` running HyperOS (file reading, Root Chroot mount self-healing, back-button exit confirmation, and zero-leak cleanup of background processes). See the [Windows Local Build Guide](doc/android-local-build.md) for environment and build steps, and the [GitHub Actions APK Build Guide](doc/github-actions-apk.md) for CI and release signing.

### Linux

Run the following command from the repository root to start the local configuration manager Web UI. No Android SDK, Node.js, or third-party Python dependencies are required.

```sh
python3 apps/linux/novacode.py serve
```

Your browser will open automatically. You can also pass `serve --no-browser` to print the URL without opening a browser, or `serve --port 8765` to choose a port. Press `Ctrl+C` to stop.

For a portable bundle, download the `novacode-linux` artifact from a successful **CI → Linux configuration tests and package** GitHub Actions run, or build it yourself:

```sh
python3 tools/build-linux.py
tar -xzf artifacts/linux/novacode-linux.tar.gz
bash novacode-linux/apps/linux/novacode serve
```

## Quick Start

### Using Coding Agents on Android

1. Install an available APK and follow the in-app guide to initialize the Debian runtime environment.
2. Open **Settings → CLI Tools** to install the coding agent CLI you need, then sign in or configure your API key following that tool's flow. Existing external installations can also be kept.
3. Create a session for the corresponding agent, choose a working directory, and send a task.
4. Review execution results and handle approvals in chat, and continue working on your project in the terminal or file browser.

NovaCode does not bundle coding agent binaries, accounts, or API keys—you must provide your own. Agent CLIs run inside the Debian environment on your phone.

### Configuring Providers, MCP, Prompts, and Skills

1. On Android, open **Settings → Model & Extension Config**; on Linux, launch the local Web configuration manager.
2. Select Claude Code, Codex, Gemini CLI, or OpenCode.
3. Add a provider with its API endpoint, API key, and actual model IDs offered by the service; optionally add MCP servers, prompts, or Skills.
4. Save and activate the configuration, then finish your current task and restart the corresponding CLI for changes to take effect.

Automatic backups are created before modifications and can be restored from the configuration UI. You can also import and export configurations. See the [Configuration Guide](doc/configuration.md) for full details and supported scope.

## Features

### Multi-Agent Sessions

- **Unified Chat Interface** — Supports Codex, Claude Code, OpenCode, pi, DeepSeek Harness, Kimi Code, Antigravity, Qoder CLI, Grok Build, and CodeBuddy Code.
- **Rich Content Rendering** — Displays tables, code, math formulas, images, and videos right in chat.
- **Approvals & Notifications** — Handle agent approvals in-app and track task status via notifications.
- **Submission Status Indicator** — Preserves a pending-confirmation marker when delivery status is uncertain so you can verify whether a task was submitted.
- **Browser & Session Collaboration** — Agents can operate the built-in browser, create new sessions, and inspect other sessions.

### Model & Provider Management

Add, edit, delete, and switch providers in one place, configuring API endpoints, API keys, and models. The configuration panel currently supports four tools:

| Feature | Claude Code | Codex | Gemini CLI | OpenCode |
| --- | --- | --- | --- | --- |
| Provider management & switching | ✓ | ✓ | ✓ | ✓ |
| Supported API format | Anthropic Messages compatible | OpenAI Responses compatible | Gemini Native compatible | OpenAI compatible |
| MCP management | ✓ | ✓ | ✓ | ✓ |
| Global prompt | `CLAUDE.md` | `AGENTS.md` | `GEMINI.md` | — |
| Single-file Skills management | ✓ | ✓ | ✓ | ✓ |
| Auto backup, restore & import/export | ✓ | ✓ | ✓ | ✓ |

Provider switching takes effect by updating the CLI's configuration files. Your endpoint must be compatible with the selected tool; the configuration manager does not currently perform protocol translation or automatic failover.

### MCP, Prompts, and Skills

- **MCP** — Add, edit, enable, and disable server configurations read by the corresponding CLI at startup.
- **Prompts** — Manage global instructions for supported tools; activating a prompt backs up and replaces the target file.
- **Skills** — Edit, enable, and disable individual `SKILL.md` files across each of the four tools' skill directories.
- **Backup & Migration** — Automatic backups before edits, restore support, and JSON config import/export; rolls back if a write fails mid-way.

### Terminal & Runtime Environment

- **Debian / PRoot** — Default ARM64 environment with Python, Git, Node.js, and pnpm—no root required.
- **Root Chroot** — Rooted devices can switch to the built-in Debian Root Chroot in environment settings. When entering the environment or reusing a warm connection, stale `/storage/emulated/0` FUSE bind mounts are automatically detected and repaired (avoiding `Socket not connected (os error 107)`). Exiting the app (back-button confirmation, swiping away from recents, force stop, or crash) automatically reclaims the Root Chroot namespace and any agent service processes running inside it.
- **Exit Confirmation** — Pressing Back at the root screen shows a confirmation dialog to prevent accidental exits; back navigation inside drawers, previews, settings, the browser, and other sub-pages is unaffected.
- **Terminal Rendering** — Powered by Ghostty's `libghostty-vt`, supporting the Kitty graphics protocol and iTerm2 inline images.
- **Font Coverage** — Covers CJK characters, Nerd Font icons, mathematical symbols, and emoji.

### Files, Usage & Linux Config UI

- **File Browser** — Browse project files in-app alongside the terminal and agent sessions.
- **Usage Stats** — View usage information in the session sidebar.
- **CLI Tools Page** — Install, upgrade, uninstall, check versions, and view background logs for 11 CLIs. External installations are labeled separately, and uninstalling preserves accounts, configs, and workspaces. Node.js must meet package requirements; OpenCode Android sessions require 2.x, and Antigravity sessions also require the official ACP component.
- **Linux Web UI** — Shares the core with Android, providing CLI installation management, providers, MCP, prompts, Skills, and backup management.
- **Linux CLI** — Supports `status`, `export`, and `import` for inspecting and migrating configurations.

## FAQ

<details>
<summary><strong>Is root required?</strong></summary>

No. By default, Debian runs via PRoot. Rooted devices can opt into Root Chroot; switching back to PRoot requires clearing app data, so save any files and configurations you want to keep before switching.

</details>

<details>
<summary><strong>Can every tool supported in chat be managed in the configuration panel?</strong></summary>

Session support and configuration management support differ. The configuration panel currently supports Claude Code, Codex, Gemini CLI, and OpenCode; see the feature table above for supported prompts, Skills, and API formats.

</details>

<details>
<summary><strong>Why didn't my current session change after switching providers?</strong></summary>

Switching configurations does not automatically restart existing sessions or CLI processes. Finish your current task and restart the tool. Project-level configs and environment variables in the current process may also override global settings.

</details>

<details>
<summary><strong>Does the Linux version support chat and terminal?</strong></summary>

The Linux version currently provides the local Web configuration manager and configuration CLI; the full Android chat, terminal, and usage UIs have not yet been ported.

</details>

<details>
<summary><strong>What is included in a configuration export? Can I import CC Switch data?</strong></summary>

Exports use the NovaCode version 1 JSON format and include API keys and extension configurations—store them securely. Importing merges saved entries; you must then select and activate entries manually. Direct import of CC Switch SQLite databases is not currently supported.

</details>

## Development & Build

**Tech Stack**: Kotlin · Jetpack Compose · Java · Python · Debian / PRoot · Ghostty

Building for Android requires JDK 21, Android SDK Platform 37.2, Build Tools 37.0.0, and Python 3.11+. Recompiling native libraries also requires NDK r27c, Zig 0.17.0, and the corresponding toolchains.

The following commands apply to Linux or a GitHub Actions runner with JDK and Android SDK configured:

```sh
# Static checks, compilation, and JVM tests
./tools/novacode verify --static
./gradlew :apps:android:compileDebugKotlin :apps:android:testDebugUnitTest

# Check/prepare runtime assets, then build the APK
python3 tools/bootstrap.py status
python3 tools/bootstrap.py
NOVACODE_ONLINE=1 ./novacode build gui
```

A full APK depends on rootfs, fonts, and native components that are not checked into Git. `bootstrap.py` only prepares part of those assets; you still need to supply missing inputs. See the [APK Build Guide](doc/github-actions-apk.md) for asset preparation, signing, and release steps. All builds go through the `novacode` entry point; internal package names and runtime paths remain compatible with existing environments.

Configuration core tests and Linux packaging commands:

```sh
python3 tools/tests/switch/test_configuration.py
python3 tools/build-linux.py
```

### Project Structure

| Path | Responsibility |
| --- | --- |
| `apps/android` | Android app, Compose UI, sessions, browser, and CLI bridges |
| `apps/linux` | Linux configuration manager entry point |
| `backend/core` | Shared core for providers, MCP, prompts, Skills, and backups |
| `runtime/noroot` | Debian / PRoot installation and runtime environment |
| `runtime/root`, `backend/root` | Root Chroot environment and terminal daemon |
| `shared` | Terminal emulator, terminal view, Ghostty JNI, and shared UI |
| `gradle`, `tools` | Build conventions, asset prep, verification, tests, and release tools |
| `doc` | Configuration, APK build, and branding documentation |

## Contributing

Issues and focused Pull Requests are welcome in either Chinese or English. Please open an Issue to discuss larger changes first, run relevant checks before submitting, and follow Conventional Commits.

Contributions are licensed under GPL-3.0-only. When adding third-party code, fonts, or icons, preserve original copyright and license notices and update [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Do not commit signing material, credentials, APKs, build outputs, or large binaries.

Please avoid disclosing unpatched security vulnerabilities in public Issues; report issues in third-party CLIs or runtime components to their respective maintainers. NovaCode does not yet have a dedicated private security reporting channel.

## Acknowledgements

Thanks to modao7067 and contributors to [NovaCode](https://github.com/modao7067/luma), on whose v1.2.2 (`e7e7ce7`) this project builds. The configuration manager UX was inspired by [CC Switch](https://github.com/farion1231/cc-switch).

Thanks also to Termux, Termix, Ghostty, PRoot, Debian, Maple Mono, compose-miuix-ui, and the Android and Kotlin communities. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for component sources and licenses.

<a id="license"></a>

## License

NovaCode is licensed under **GPL-3.0-only**; see [LICENSE](LICENSE) for full terms. Original copyright and attribution notices are preserved in [NOTICE](NOTICE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and [apps/android/NOTICE.md](apps/android/NOTICE.md).

When distributing source code or APKs, comply with license terms, retain applicable notices, and provide the complete corresponding source code and required build materials. This software is provided without warranty. All product names and icons belong to their respective owners; NovaCode is not affiliated with or endorsed by any CLI vendor.
