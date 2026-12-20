<div align="center">

# ✦ NovaCode

### 在 Android 手机上使用 AI 编程代理，统一管理会话、模型与扩展配置

**Code Beyond Limits. · 新星闪耀，代码无限。**

将 Codex、Claude Code、OpenCode 等编程工具带到手机，让代码编写、终端操作与配置管理在一个应用中完成。

![平台](doc/photo/badge-platform.svg)
![Android](doc/photo/badge-android.svg)
![架构](doc/photo/badge-abi.svg)
[![许可证](doc/photo/badge-license.svg)](LICENSE)

**[界面展示](#界面展示) · [下载安装](#下载安装) · [快速开始](#快速开始) · [功能特性](#功能特性) · [常见问题](#常见问题) · [开发与构建](#开发与构建)**

[配置管理指南](doc/configuration.md) · [APK 构建指南](doc/github-actions-apk.md) · [Windows 本地构建](doc/android-local-build.md) · [English](README_EN.md)

</div>

## 为什么选择 NovaCode？

- **手机上的 AI 编程工作台** — 在统一界面中与编程代理对话，查看代码、处理审批并接收任务通知。
- **完整的 Linux 环境** — 在 Android 上通过 PRoot 运行 Debian，无需 Root，使用 Python、Git、Node.js 和 pnpm 等工具。
- **统一的模型与扩展配置** — 为 Claude Code、Codex、Gemini CLI 和 OpenCode 管理供应商、MCP、提示词与 Skills，减少手动修改配置文件的操作。
- **CLI 管理界面** — 安装、升级、卸载托管程序，查看版本、官方来源和后台日志，保留现有账号与配置。
- **Miuix 安卓界面** — 统一使用官方 Miuix 组件，支持跟随系统、明亮和深色三种主题模式；设置、CLI 管理与模型配置均为原生 Compose 页面。
- **熟悉的 CLI 工作方式** — 编程代理继续使用自身的账号与配置；Linux 用户也能通过本机 Web 界面管理配置。

## 界面展示

以下为 Android 真机部分界面：

<table>
  <tr>
    <td align="center"><img src="doc/photo/chat-main.png" width="210" alt="对话与文件读取" /><br /><sub>对话与文件读取</sub></td>
    <td align="center"><img src="doc/photo/sidebar.png" width="210" alt="会话侧栏" /><br /><sub>会话侧栏</sub></td>
    <td align="center"><img src="doc/photo/settings.png" width="210" alt="设置主页" /><br /><sub>设置主页</sub></td>
    <td align="center"><img src="doc/photo/exit-confirm.png" width="210" alt="返回键退出确认" /><br /><sub>返回键退出确认</sub></td>
  </tr>
</table>

## 下载安装

### 系统要求

| 平台 | 要求 | 当前功能范围 |
| --- | --- | --- |
| Android | Android 12 及以上（API 31+），ARM64 设备 | 对话、终端、文件浏览、用量统计、模型与扩展配置 |
| Linux | Python 3.11 及以上 | 本机 Web 配置管理器与配置管理命令行 |

### Android

本机已生成正式签名 Release APK，路径为 `artifacts/apk/NovaCode-1.0.0-release-arm64-v8a.apk`（附 `.sha256` 校验文件），支持 Android 12+ ARM64，已开启 R8 混淆与资源压缩（`debuggable = false`）。相关功能已在 Redmi/Xiaomi `24117RK2CC` HyperOS 真机上验证（文件读取、Root Chroot 挂载自愈、返回键退出确认与后台进程零残留回收）。环境与构建步骤见 [Windows 本地构建指南](doc/android-local-build.md)，CI 与正式签名流程见 [GitHub Actions APK 构建指南](doc/github-actions-apk.md)。

### Linux

在仓库根目录运行以下命令，即可启动本机配置管理界面。无需 Android SDK、Node.js 或第三方 Python 依赖。

```sh
python3 apps/linux/novacode.py serve
```

程序会自动打开浏览器。也可使用 `serve --no-browser` 获取访问地址，或使用 `serve --port 8765` 指定端口；按 `Ctrl+C` 关闭程序。

需要便携包时，可从成功完成的 GitHub Actions **CI → Linux configuration tests and package** 任务中下载 `novacode-linux` 产物，也可自行打包：

```sh
python3 tools/build-linux.py
tar -xzf artifacts/linux/novacode-linux.tar.gz
bash novacode-linux/apps/linux/novacode serve
```

## 快速开始

### 在手机上使用编程代理

1. 安装可用 APK，按应用引导初始化 Debian 运行环境。
2. 打开 **设置 → CLI 工具** 安装所需的编程代理 CLI，再按该工具的流程登录账号或配置 API Key；也可保留外部安装。
3. 创建对应的代理会话，选择工作目录并发送任务。
4. 在对话中查看执行结果、处理审批，在终端或文件浏览器中继续操作项目。

NovaCode 不内置编程代理程序、账号或 API Key，使用时需要自行准备。代理 CLI 在手机上的 Debian 环境中运行。

### 配置供应商、MCP、提示词与 Skills

1. Android 打开 **设置 → 模型与扩展配置**；Linux 启动本机 Web 配置管理器。
2. 选择 Claude Code、Codex、Gemini CLI 或 OpenCode。
3. 添加供应商，填写接口地址、API Key 和服务提供的实际模型 ID；按需添加 MCP、提示词或 Skills。
4. 保存并启用配置，结束当前任务后重新启动相应 CLI，使配置生效。

修改前会自动备份，可在配置界面恢复，也可导入、导出配置。完整操作与支持范围见 [配置管理指南](doc/configuration.md)。

## 功能特性

### 多代理会话

- **统一对话界面** — 支持 Codex、Claude Code、OpenCode、pi、DeepSeek Harness、Kimi Code、Antigravity、Qoder CLI、Grok Build 和 CodeBuddy Code。
- **丰富的内容展示** — 对话中显示表格、代码、数学公式、图片和视频。
- **审批与通知** — 在应用中处理代理审批，并通过通知了解任务状态。
- **提交状态提示** — 发送结果不确定时保留待确认标记，帮助核对任务是否已经提交。
- **浏览器与会话协作** — 代理可操作内置浏览器、创建会话和查看其他会话。

### 模型与供应商管理

统一管理供应商的新增、编辑、删除和切换，配置接口地址、API Key 与模型。当前配置面板支持以下四种工具：

| 功能 | Claude Code | Codex | Gemini CLI | OpenCode |
| --- | --- | --- | --- | --- |
| 供应商管理与切换 | ✓ | ✓ | ✓ | ✓ |
| 支持的接口 | Anthropic Messages 兼容 | OpenAI Responses 兼容 | Gemini Native 兼容 | OpenAI 兼容 |
| MCP 管理 | ✓ | ✓ | ✓ | ✓ |
| 全局提示词 | `CLAUDE.md` | `AGENTS.md` | `GEMINI.md` | — |
| 单文件 Skills 管理 | ✓ | ✓ | ✓ | ✓ |
| 自动备份、恢复与导入导出 | ✓ | ✓ | ✓ | ✓ |

供应商切换通过修改 CLI 配置文件生效。接口需与所选工具兼容；当前配置管理器不提供协议转换或自动故障转移。

### MCP、提示词与 Skills

- **MCP** — 新增、编辑、启用和停用服务器配置，由对应 CLI 在启动时读取。
- **提示词** — 为支持的工具管理全局指令，启用时备份并替换目标文件。
- **Skills** — 编辑、启用和停用单个 `SKILL.md`，支持四种工具各自的技能目录。
- **备份与迁移** — 修改前自动备份，支持恢复和 JSON 配置导入导出；写入中途失败时回滚。

### 终端与运行环境

- **Debian / PRoot** — 默认 ARM64 环境包含 Python、Git、Node.js 和 pnpm，无需 Root。
- **Root Chroot** — 已 Root 的设备可在环境设置中切换为内置 Debian Root Chroot；进入环境与复用热连接时会自动检测并修复失效的 `/storage/emulated/0` FUSE 绑定挂载（避免 `Socket not connected (os error 107)`）。退出应用时（含返回键确认退出、最近任务上划关闭、强制停止与异常退出）会自动回收 Root Chroot 命名空间及其中运行的代理服务进程。
- **退出确认** — 主界面根部按返回键会弹出确认对话框，避免误触退出；抽屉、预览、设置与浏览器等子页面的返回交互不受影响。
- **终端渲染** — 使用 Ghostty 的 `libghostty-vt` 解析输出，支持 Kitty 图形协议和 iTerm2 内嵌图片。
- **字体覆盖** — 支持中日韩文字、Nerd Font 图标、数学符号和表情。

### 文件、用量与 Linux 配置界面

- **文件浏览** — 在应用中浏览项目文件，配合终端与代理会话处理代码。
- **用量统计** — 在会话侧栏查看用量信息。
- **CLI 工具页** — 为 11 种 CLI 提供安装、升级、卸载、版本检查及后台日志；外部安装单独标记，卸载保留账号、配置和工作区。Node.js 需满足安装包要求；OpenCode 的 Android 会话需要 2.x，Antigravity 会话还需额外官方 ACP 组件。
- **Linux Web 界面** — 与 Android 共用核心，提供 CLI 安装管理、供应商、MCP、提示词、Skills 和备份管理。
- **Linux 命令行** — 支持 `status`、`export` 和 `import`，便于查看与迁移配置。

## 常见问题

<details>
<summary><strong>需要 Root 吗？</strong></summary>

不需要。默认通过 PRoot 运行 Debian。已 Root 的设备可选择 Root Chroot；切回 PRoot 需要清除应用数据，切换前请保存需要保留的文件和配置。

</details>

<details>
<summary><strong>会话支持的工具都能在配置面板中管理吗？</strong></summary>

会话与配置管理的支持范围不同。配置面板目前支持 Claude Code、Codex、Gemini CLI 和 OpenCode；各工具支持的提示词、Skills 和接口格式见上方功能表。

</details>

<details>
<summary><strong>切换供应商后为什么当前会话没有变化？</strong></summary>

配置切换不会自动重启已有会话或 CLI 进程。请先结束当前任务，再重新启动对应工具。项目级配置和当前进程的环境变量也可能覆盖全局配置。

</details>

<details>
<summary><strong>Linux 版本支持聊天和终端吗？</strong></summary>

当前 Linux 版本提供本机 Web 配置管理器与配置管理命令行，尚未移植 Android 的完整聊天、终端和用量界面。

</details>

<details>
<summary><strong>配置导出包含什么？可以导入 CC Switch 数据吗？</strong></summary>

导出采用 NovaCode version 1 JSON 格式，包含 API Key 和扩展配置，请妥善保存。导入会合并保存配置，之后需自行选择并启用条目；当前不直接导入 CC Switch 的 SQLite 数据库。

</details>

## 开发与构建

**技术栈**：Kotlin · Jetpack Compose · Java · Python · Debian / PRoot · Ghostty

Android 构建需要 JDK 21、Android SDK Platform 37.2、Build Tools 37.0.0 和 Python 3.11+。重新编译原生库还需要 NDK r27c、Zig 0.17.0 及相应工具链。

以下命令适用于 Linux 或 GitHub Actions runner，需先配置 JDK 与 Android SDK：

```sh
# 静态检查、编译与 JVM 测试
./tools/novacode verify --static
./gradlew :apps:android:compileDebugKotlin :apps:android:testDebugUnitTest

# 检查并准备运行资源，再构建 APK
python3 tools/bootstrap.py status
python3 tools/bootstrap.py
NOVACODE_ONLINE=1 ./novacode build gui
```

完整 APK 依赖未纳入 Git 的 rootfs、字体和原生组件。`bootstrap.py` 仅准备部分资源，仍需补齐缺失输入；资源准备、签名与发布步骤见 [APK 构建指南](doc/github-actions-apk.md)。构建统一使用 `novacode` 入口；内部包名与运行时路径仍兼容现有环境。

配置核心的测试与 Linux 打包命令：

```sh
python3 tools/tests/switch/test_configuration.py
python3 tools/build-linux.py
```

### 项目结构

| 路径 | 职责 |
| --- | --- |
| `apps/android` | Android 应用、Compose 界面、会话、浏览器与 CLI 桥接 |
| `apps/linux` | Linux 配置管理器入口 |
| `backend/core` | 共用的供应商、MCP、提示词、Skills 与备份核心 |
| `runtime/noroot` | Debian / PRoot 安装与运行环境 |
| `runtime/root`、`backend/root` | Root Chroot 环境与终端守护进程 |
| `shared` | 终端模拟器、终端视图、Ghostty JNI 与共享界面 |
| `gradle`、`tools` | 构建约定、资源准备、验证、测试与发布工具 |
| `doc` | 配置管理、APK 构建与品牌文档 |

## 贡献

欢迎使用中文或英文提交 Issue 和聚焦单一目标的 Pull Request。较大功能调整请先通过 Issue 讨论；提交前运行相关检查，并遵循 Conventional Commits。

贡献采用 GPL-3.0-only。新增第三方代码、字体或图标时，请保留原有版权与许可声明，并更新 [第三方组件声明](THIRD_PARTY_NOTICES.md)。签名材料、凭据、APK、构建输出和大体积二进制文件不应提交到仓库。

安全问题请避免在公开 Issue 中披露尚未公开的漏洞；第三方 CLI 或运行环境组件的问题应联系相应维护者。NovaCode 的专属私密报告渠道尚未公布。

## 致谢

感谢 [NovaCode](https://github.com/modao7067/luma) 作者 modao7067 及贡献者提供的项目基础，NovaCode 基于其 v1.2.2（`e7e7ce7`）继续开发；配置管理的交互设计参考了 [CC Switch](https://github.com/farion1231/cc-switch)。

感谢 Termux、Termix、Ghostty、PRoot、Debian、Maple Mono、compose-miuix-ui 及 Android、Kotlin 社区。组件来源与许可证见 [第三方组件声明](THIRD_PARTY_NOTICES.md)。

<a id="license"></a>

## License

NovaCode 采用 **GPL-3.0-only**，完整条款见 [LICENSE](LICENSE)。原有版权与来源声明保留在 [NOTICE](NOTICE)、[第三方组件声明](THIRD_PARTY_NOTICES.md) 和 [Android 应用声明](apps/android/NOTICE.md) 中。

分发源码或 APK 时，请遵循许可证要求，保留适用声明，并提供与所分发构建对应的完整源码及必要构建材料。本软件不提供任何担保。相关产品名称与图标归各自权利人所有，NovaCode 与各 CLI 厂商无隶属或背书关系。
