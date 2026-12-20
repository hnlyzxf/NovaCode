# 模型与扩展配置

Android 入口：**设置 → 模型与扩展配置**。配置操作在当前应用的 Debian 环境中执行，PRoot 与 Root Chroot 使用相同核心。需要先安装运行环境；现有 CLI 桥服务版本低于 `cli-bridge-v121` 时，先结束当前任务，再通过现有 CLI 服务更新入口重启服务。

Android 界面统一接入官方 Miuix 0.9.4（`miuix-ui` 与 `miuix-preference`），使用原生 Compose 卡片、偏好项、分段选项、按钮、输入框、弹窗、进度与反馈。全局支持跟随系统、明亮和深色三种持久化主题模式，字体、字号缩放与文本选择沿用应用设置。`core/design` 集中管理主题映射和组件适配，业务页面与 Linux/Python 配置核心分离。AndroidX Material3 保留既有颜色和字体数据类型，以及侧栏手势与位移布局；侧栏的可见容器使用 Miuix Surface。

## CLI 安装、升级与卸载

Android 入口：**设置 → CLI 工具**，需要 `cli-bridge-v122` 或更新的服务。Linux Web 左侧选择 **CLI 安装与升级**。页面展示当前版本、安装来源、最新版本、Node.js 要求和最近操作日志；Android 保留控制会话列表的显示开关。Gemini CLI 可安装并配置，目前不在 Android 聊天工具列表中。

| CLI | 安装来源 |
| --- | --- |
| Codex | npm `@openai/codex` |
| Claude Code | npm `@anthropic-ai/claude-code` |
| Gemini CLI | npm `@google/gemini-cli` |
| OpenCode | npm `opencode-ai` |
| pi | npm `@mariozechner/pi-coding-agent` |
| DeepSeek Harness | npm `@deepseek-ai/dsh` |
| Kimi Code | npm `@moonshot-ai/kimi-code` |
| Qoder CLI | npm `@qoder-ai/qodercli` |
| CodeBuddy Code | npm `@tencent-ai/codebuddy-code` |
| Antigravity | `https://antigravity.google/cli/install.sh` |
| Grok Build | `https://x.ai/cli/install.sh`，stable 通道 |

打开页面只读取本地状态，不自动安装或联网查询。点击“检查更新”显式查询 npm 当前发行版；原生安装器在安装或升级时自行解析发行版。安装操作需要确认并联网下载，npm 使用官方 registry、明确解析到的版本和严格 engine 检查。运行环境中的 Node.js/npm 需满足相应要求；此页面暂不负责更新 Node.js。Antigravity 安装的是 agy CLI，Android 会话仍需匹配的官方 ACP server/localharness 组件。Android OpenCode 会话要求 2.x 原生 API，其他版本仅用于终端。

程序安装到 `~/.local/share/novacode/clis/<id>/current`，启动器位于 `~/.local/share/novacode/bin`。Android 的 PRoot、Root 服务与终端启动路径已加入此目录。Linux 终端请添加：

```sh
export PATH="$HOME/.local/share/novacode/bin:$PATH"
```

升级先安装并验证新程序，再替换当前版本；下载、依赖或验证失败时保留旧版本。原生安装器使用隔离 HOME，安装阶段的配置和 shell 变更留在托管目录内。启动 CLI 时仍使用真实 HOME，从原配置目录读取账号与设置。托管启动器被外部修改时拒绝覆盖或卸载，并提示先处理冲突。

外部安装会单独标记，可安装独立托管副本；外部程序请通过原安装方式升级或卸载。卸载仅删除 NovaCode 拥有的程序目录和启动器，保留账号、CLI 配置、工作区以及外部安装。安装/升级/卸载前应结束该 CLI 的当前任务。

任务由后台运行，每次只允许一个操作。离开 Android 页面后继续执行，返回页面恢复状态；CLI 桥空闲回收会避开活动安装任务。日志有长度限制并过滤敏感环境值，最近 20 次任务状态写入磁盘。运行时被强制终止后，下次访问会恢复未完成的替换并将旧任务标记为中断，可查看状态后重试。离开 Linux 页面后任务继续，但需要保持本机服务进程运行。

## 当前支持

| 功能 | Claude Code | Codex | Gemini CLI | OpenCode |
| --- | --- | --- | --- | --- |
| 供应商新增、编辑、删除、切换 | ✓ | ✓ | ✓ | ✓ |
| 地址、API Key、模型管理 | Anthropic Messages 兼容 | OpenAI Responses 兼容 | Gemini Native 兼容 | OpenAI 兼容 |
| 读取当前供应商 | ✓ | ✓ | ✓ | ✓ |
| MCP 新增、编辑、启用、停用 | ✓ | ✓ | ✓ | ✓ |
| 全局提示词切换 | CLAUDE.md | AGENTS.md | GEMINI.md | — |
| 单文件 Skill 编辑、启用、停用 | ✓ | ✓ | ✓ | ✓ |
| 配置导入导出、自动备份恢复 | ✓ | ✓ | ✓ | ✓ |

添加供应商时可使用当前填写的请求地址与 API Key 获取模型列表，按 OpenAI、Anthropic 或 Gemini 协议处理认证与分页，搜索后选择；也可手动填写模型 ID。编辑时空 Key 使用已有密钥，获取模型不会修改配置。预设仅提供官方或兼容端点，不内置账号、API Key 或固定模型名称。切换仅影响配置文件；现有会话和 CLI 进程不会自动重启。项目级配置和当前进程环境变量可能覆盖全局配置。

MCP 配置使用 JSON 对象，如 `{"command":"node","args":["/path/to/server.js"],"env":{"TOKEN":"your-token"}}` 或 `{"url":"https://example.test/mcp"}`。“测试连接”会启动 stdio 进程或请求 HTTP 服务，执行 MCP 初始化并回收测试进程；保存与启用本身不会启动 MCP 进程；相应 CLI 在下次运行时读取配置。OpenCode 会转换为其 `mcp` 配置格式，Codex 写入 `mcp_servers`。

提示词切换会替换目标全局指令文件并备份原文。每个 CLI 同时启用一份托管提示词；恢复此前内容使用备份。Skills 支持单文件编辑，也支持公开 HTTPS Git 仓库导入、附属文件安装与更新；目录需含 `SKILL.md`，拒绝越界和符号链接，附件限制为 128 个文件 / 4 MiB。Codex 使用 `~/.agents/skills`，其他 CLI 使用各自配置目录下的 `skills`。

API Key 在列表中隐藏，编辑时留空保留原 Key。NovaCode 数据目录和备份目录在 Linux/Android 中设置为 `0700`，写入文件为 `0600`。导出文件包含明文 Key 和扩展配置，应保存在私密位置。导入仅合并保存配置，不自动激活，也不覆盖相同 ID 的活动条目。格式为 NovaCode version 1 JSON，目前不直接导入 cc-switch SQLite 数据库。

每次配置操作自动备份目标文件和管理状态，使用原子写入与恢复日志；单次多文件修改中途失败时会回滚。恢复会校验文件是否仍等于该次修改后的内容，避免覆盖 CLI 或用户后来修改的配置。存在后续修改时先恢复较新的备份。JSON 的格式会重新排版；Codex TOML 保留无关注释和配置，复杂布局无法安全编辑时会拒绝修改。存在 `opencode.jsonc` 时需先自行合并为 `opencode.json`。

## 官方账号

设置 → 官方账号集中管理 Codex、Claude Code、Gemini CLI 和 OpenCode。登录调用各 CLI 的真实授权流程，支持设备码 / 浏览器、交互输入、取消、重试和退出。登录前需安装 CLI；切换官方配置会备份并清理自定义 API 端点，保留无关配置与官方凭据。账号页的“存在凭据”表示本地文件存在，不代表已验证远程有效性。实际授权需要真机或 Linux 联网验收。

## Linux

Linux 版本是本机 Web 配置与 CLI 管理器，使用 Python 3.11 及以上版本的标准库，无需 Android SDK 或第三方 Python 依赖。配置管理本身无需 Node.js，npm CLI 安装需要相应 Node.js/npm。暂未移植 Android 的完整聊天、终端和用量界面。

源码启动：

```sh
python3 apps/linux/novacode.py serve
```

程序绑定 `127.0.0.1`，自动打开带临时访问令牌的本机页面。使用 `serve --no-browser` 在终端获得访问地址；`--port 8765` 可指定端口。访问令牌不嵌入静态页面，API 校验令牌、Host 与 Origin。关闭程序使用 Ctrl+C。

```sh
python3 apps/linux/novacode.py status
python3 apps/linux/novacode.py export /private/location/novacode-config.json
python3 apps/linux/novacode.py import /private/location/novacode-config.json
python3 tools/build-linux.py
tar -xzf artifacts/linux/novacode-linux.tar.gz
bash novacode-linux/apps/linux/novacode serve
```

`--home` 与 `--data-dir` 放在子命令之前，可用于隔离测试。默认尊重 `CLAUDE_CONFIG_DIR`、`CODEX_HOME`、`XDG_CONFIG_HOME` 和 `NOVACODE_SWITCH_HOME`。打包产物包含运行源码、配置页面、许可证和本文档。

## 结构

```text
Android Compose 设置页 ─► SwitchConfigurationAccess ─► 已认证 CLI 桥接口
                                                        │
Linux Web / CLI ───────────────────────────────► SwitchService
                                                 ├─ Adapters：CLI 配置格式与路径
                                                 ├─ CliManager：官方安装、后台任务、版本与所有权
                                                 └─ Storage：锁、原子写入、备份、恢复
```

`backend/core/novacode_core` 是配置核心的唯一源码位置；Gradle 将其中 Python 文件生成到 `cli_bridge/novacode_core` 资源目录，Linux 直接使用同一模块。Android 模块为 `:apps:android`，源码命名空间为 `com.novacode.ai`。`feature` 分离设置、外观、官方账号、CLI、供应商、工作区和用量页面；`core/design` 使用官方 Miuix，`session/FilePreviewCoordinator.kt` 承担文件预览协调。终端运行时继续位于 `runtime`，原生终端画布和键盘控件保留。

验证：`python3 tools/tests/switch/test_configuration.py` 覆盖配置适配器、备份、导入冲突、并发修改、HTTP 认证及 Linux 包。`python3 tools/tests/switch/test_cli_manager.py` 使用假安装器验证官方来源、升级失败保留旧版、卸载保留配置、并发任务、所有权冲突、请求幂等、日志脱敏与中断恢复，不安装真实代理。`python3 tools/tests/switch/test_bridge.py` 在 Linux 验证已认证配置与 CLI API，以及后台任务阻止空闲退出；Windows 因缺少 POSIX `fcntl` 跳过此测试。Android 交互测试为 `NOVACODE_ONLINE=1 ./tools/novacode test-ui '*SwitchSettingsInteractionTest*'`、`NOVACODE_ONLINE=1 ./tools/novacode test-ui '*CliToolsSettingsInteractionTest*'` 和 `NOVACODE_ONLINE=1 ./tools/novacode test-ui '*MiuixSettingsInteractionTest*'`，覆盖供应商编辑重试、CLI 操作确认及 320dp 深浅色设置导航。Android 编译及交互验证需 JDK 21、Android SDK 和相应运行资源。

## 后续扩展

参考 cc-switch 的功能设计，当前采用独立实现，没有复制其 Rust/React 源码。尚未实现本地代理协议转换、自动故障转移、健康探测、项目配置组合、WebDAV/S3 云同步和托盘自动更新。已有 Android 用量统计与会话功能保持原入口。这些功能需要独立的协议和生命周期设计，不能通过修改供应商配置冒充代理能力。
