# 使用 GitHub Actions 构建 NovaCode APK

## 当前状态与后续目标

本机 Windows 环境已迁移 Android 工具链、补齐锁定运行资源并生成调试签名 APK，步骤与产物见 [Windows 本地构建指南](android-local-build.md)。本文继续提供 Linux runner 的 CI 构建与正式发布方案；尚未新增或触发专用 APK 工作流。

现有 [ci.yml](../.github/workflows/ci.yml) 在推送 `main` 或提交 Pull Request 时运行静态检查、Python 测试、Android 编译、JVM 测试、Lint 和未签名 Release 打包。它没有上传 APK 的步骤，也没有准备完整运行环境资源的步骤。CI 打包成功与 APK 能在手机上完整运行，需要分别验证。

建议先接入手动构建 Debug APK，完成安装与功能验证后，再配置自有证书签名和标签发布。

## 与参考文章的对应关系

参考：[使用 GitHub Actions 编译和发布 Android APK](https://blog.csdn.net/u011897062/article/details/139831630)。文章介绍检出代码、安装 JDK、Gradle 构建和标签发布流程。

NovaCode 根据当前仓库作以下适配：

| 参考文章 | NovaCode |
| --- | --- |
| JDK 11 | JDK 21，以本仓库构建要求为准 |
| 根目录 `assembleRelease` | 明确使用 `:apps:android:assembleDebug` 或 `:apps:android:assembleRelease` |
| 默认 `app/` 模块 | 模块为 `apps/android/app/` |
| 旧版 checkout/setup-java | 使用仓库现有的 `actions/checkout@v4`、`actions/setup-java@v4` |
| 发布 Action 和个人 TOKEN | 下载测试产物使用 `actions/upload-artifact@v4`；正式发布可使用 `gh release` 与内置 `GITHUB_TOKEN` |
| 推送任意标签即发布 | 先手动构建；正式签名接入后再启用 `v*` 标签发布 |

## 构建环境

以下版本来自当前仓库配置，升级时同步更新文档和工作流。

| 依赖 | 要求或来源 |
| --- | --- |
| Runner | Ubuntu x86_64，例如 `ubuntu-24.04` |
| JDK | Temurin 21 |
| Python | 3.12，满足项目 Python 3.11+ 要求 |
| Android SDK Platform | `platforms;android-37.2` |
| Android Build Tools | `build-tools;37.0.0` |
| Gradle | 使用仓库 Gradle Wrapper，当前为 9.8.2 |
| 原生库从源码构建时 | NDK r27c、Zig 0.17.0，以及相应原生构建依赖 |

工作流直接使用 `./gradlew` 联网解析依赖。`./tools/novacode build gui` 默认离线，使用该入口联网构建时需设置 `NOVACODE_ONLINE=1`。

## 必须准备的运行资源

Git 不包含完整 APK 所需的大文件。它们由 `tools/artifacts.lock.json` 固定版本、大小和校验值，包括 Debian rootfs、字体、pnpm、原生库和原生组件源码归档。

上游 [rootfs-v1 Release](https://github.com/modao7067/luma/releases/tag/rootfs-v1) 提供以下文件，下载后应放入 `runtime/noroot/src/main/assets/`：

| 文件 | 当前锁定 SHA-256 |
| --- | --- |
| `debian-arm64.zip.xz` | `6d3d64ff78226bc8f5de92caae49d2963e0f33111d9ae3fc3d417c9c87ae79ff` |
| `rootfs-manifest.json` | `a613536ac41bb1c044ec9b1d243302600baa78332984b2246f0305638117ca56` |

`python3 tools/bootstrap.py` 可恢复或下载部分资源并构建部分原生组件，但它不会自动补齐所有缺失项。例如衍生字体、compute 组件和 rootfs 仍需单独准备。以 `python3 tools/bootstrap.py status` 的结果判断资源是否完整。

### 推荐方式：预先准备受校验的构建资源包

在拥有完整构建资源的 Linux 环境中，先确认下列命令成功：

```bash
python3 tools/bootstrap.py status
python3 tools/assets.py check
```

再按锁文件白名单生成 ZIP。这个包只携带锁定的构建输入，不包含源码、签名证书或个人工作区。

```bash
python3 - <<'PY'
import hashlib
import json
import zipfile
from pathlib import Path

lock = json.loads(Path('tools/artifacts.lock.json').read_text())
bundle = Path('artifacts/novacode-build-inputs.zip')
bundle.parent.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(bundle, 'w', zipfile.ZIP_DEFLATED) as archive:
    for name in sorted(lock['artifacts']):
        archive.write(name, name)
print(hashlib.sha256(bundle.read_bytes()).hexdigest(), bundle)
PY
```

将资源包上传至自己管理的稳定下载地址。在 GitHub 仓库的 **Settings → Secrets and variables → Actions → Variables** 配置：

| Repository variable | 内容 |
| --- | --- |
| `NOVACODE_BUILD_INPUTS_URL` | 该 ZIP 的 HTTPS 下载地址，需允许 runner 直接访问 |
| `NOVACODE_BUILD_INPUTS_SHA256` | 上一步计算出的资源包 SHA-256 |

当前仓库没有提供这个整合资源包；必须先制作并配置，下面的模板才能完整运行。私有下载地址需要另行配置鉴权，模板按无需鉴权的地址编写。资源包中的依赖需要按各自许可证随附必要声明与对应源码。

## 手动构建 Debug APK 的模板

后续将以下内容保存为 `.github/workflows/build-apk.yml`。它会校验资源包和锁定输入、执行检查、构建带调试签名的 APK，并上传到 Actions Artifacts。此模板尚未在 GitHub runner 上实测。

```yaml
name: Build NovaCode APK

on:
  workflow_dispatch:

permissions:
  contents: read

concurrency:
  group: novacode-apk-${{ github.ref }}
  cancel-in-progress: true

jobs:
  build:
    runs-on: ubuntu-24.04
    timeout-minutes: 90
    env:
      PYTHONUTF8: '1'
      INPUTS_URL: ${{ vars.NOVACODE_BUILD_INPUTS_URL }}
      INPUTS_SHA256: ${{ vars.NOVACODE_BUILD_INPUTS_SHA256 }}
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-python@v5
        with:
          python-version: '3.12'
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
      - uses: android-actions/setup-android@v3
      - uses: gradle/actions/setup-gradle@v4
      - name: Static checks
        run: ./tools/novacode verify --static
      - name: Install Android SDK packages
        run: sdkmanager 'platforms;android-37.2' 'build-tools;37.0.0'
      - name: Restore pinned build inputs
        shell: bash
        run: |
          test -n "$INPUTS_URL" && test -n "$INPUTS_SHA256"
          mkdir -p artifacts
          curl --fail --location --retry 3 "$INPUTS_URL" -o artifacts/build-inputs.zip
          python3 - <<'PY'
          import hashlib
          import json
          import os
          import zipfile
          from pathlib import Path

          bundle = Path('artifacts/build-inputs.zip')
          expected = os.environ['INPUTS_SHA256'].strip().lower()
          if hashlib.sha256(bundle.read_bytes()).hexdigest() != expected:
              raise SystemExit('Build inputs ZIP SHA-256 mismatch')
          root = Path.cwd().resolve()
          names = set(json.loads(Path('tools/artifacts.lock.json').read_text())['artifacts'])
          with zipfile.ZipFile(bundle) as archive:
              members = archive.namelist()
              if len(members) != len(set(members)) or set(members) != names:
                  raise SystemExit('Build inputs must match the artifact lock file')
              for member in members:
                  target = (root / member).resolve()
                  if not target.is_relative_to(root):
                      raise SystemExit('Invalid build input path')
                  target.parent.mkdir(parents=True, exist_ok=True)
                  target.write_bytes(archive.read(member))
          PY
          python3 tools/bootstrap.py status
          python3 tools/assets.py check
      - name: JVM unit tests and Lint
        run: >-
          ./gradlew --console=plain :apps:android:testDebugUnitTest
          :apps:android:lintDebug :runtime:noroot:lintDebug :runtime:root:lintDebug
          :shared:terminal-view:lintDebug :shared:terminal-emulator:lintDebug
      - name: Build Debug APK
        run: ./gradlew --console=plain :apps:android:assembleDebug
      - name: Collect APK and checksum
        run: |
          mkdir -p artifacts/apk
          cp apps/android/app/build/outputs/apk/debug/*.apk artifacts/apk/NovaCode-debug-arm64-v8a.apk
          cd artifacts/apk
          sha256sum NovaCode-debug-arm64-v8a.apk > SHA256SUMS.txt
      - name: Upload APK
        uses: actions/upload-artifact@v4
        with:
          name: NovaCode-debug-arm64-v8a-${{ github.run_number }}
          path: artifacts/apk/
          if-no-files-found: error
          retention-days: 14
```

将文件提交到自己的 GitHub 仓库默认分支后，进入 **Actions → Build NovaCode APK → Run workflow**。完成后在该次运行页面的 **Artifacts** 下载 ZIP，解压得到 APK 和 `SHA256SUMS.txt`。Artifact 上传与发布到 GitHub Releases 是两个步骤。

Debug APK 可用于测试安装，但证书通常随临时 runner 变化，不保证跨次构建覆盖安装。正式分发应使用固定 Release 证书。

## 正式 Release 签名与标签发布

Release 构建命令为：

```bash
./gradlew --console=plain :apps:android:assembleRelease
```

当前 Gradle 仅在 `apps/android/signing/novacode-release.properties` 存在时启用 Release 签名。不存在时生成未签名 APK，不能作为可直接安装的正式包。Release 输出目录为 `apps/android/app/build/outputs/apk/release/`。

后续接入签名时，在 Actions Secrets 中保存证书的 Base64 内容及密码，建议使用 `NOVACODE_KEYSTORE_BASE64`、`NOVACODE_STORE_PASSWORD`、`NOVACODE_KEY_ALIAS`、`NOVACODE_KEY_PASSWORD`。在受信任的手动或标签构建中还原证书，并写入上述 properties 文件，字段为：

```properties
storeFile=signing/novacode-release.jks
storePassword=由 Secret 注入
keyAlias=由 Secret 注入
keyPassword=由 Secret 注入
```

相对 `storeFile` 路径以 `apps/android/` 为基准。密码写入 Java Properties 时需要正确转义反斜杠等特殊字符；不要直接拼接未经转义的密码。证书和 properties 保持忽略状态，在上传产物前清理，上传范围只选择 APK、校验值和必要报告。

`tools/release-policy.json` 当前保留上游证书指纹和旧 APK 参考路径。使用 NovaCode 自有证书后，需要审阅并更新 `signerSha256`、产物路径及旧版本比较配置；不应将上游签名校验当作可直接通过的 NovaCode 发布检查。资源准备和策略更新后，再执行：

```bash
python3 tools/delivery.py --target gui
```

正式发布工作流可加入 `push.tags: ['v*']`，并仅为发布 job 配置 `permissions: contents: write`。使用内置 `GITHUB_TOKEN`，将签名验证通过的 APK 和校验值上传至对应标签的 GitHub Release。版本号与 `versionCode` 在 `apps/android/app/build.gradle` 中维护，推送标签不会自动修改它们。

## 验收与常见问题

| 情况 | 检查方式 |
| --- | --- |
| Actions 没有 Run workflow | 确认模板已提交到默认分支、包含 `workflow_dispatch`，且仓库允许 Actions |
| 资源步骤立即失败 | 检查两个 Repository variables、下载权限和 SHA-256 |
| `bootstrap.py status` 报 missing/changed | 补齐锁文件中的资源，检查资源包是否对应当前版本；不要为消除报错直接重写锁文件 |
| SDK 或 Gradle 依赖不可用 | 检查指定版本是否可下载、SDK 许可及 runner 网络，按仓库版本统一调整 |
| Artifact 为空 | 检查构建任务和 `apps/android/app/build/outputs/apk/` 下的实际路径 |
| 安装提示签名冲突 | 同包名应用必须使用同一证书才能覆盖；卸载旧应用会删除其私有数据 |
| APK 可安装但环境初始化失败 | 检查 rootfs、字体、原生库和清单是否完整，并在 Android 12+ ARM64 真机上验证 |

首个可用包至少验证：桌面名称为 NovaCode、初始化页面及口号、Debian 环境初始化、终端创建、CLI 会话、中英文通知和 `Download/NovaCode/` 下载保存。Root 模式另在具备相应条件的设备上验证。

相关资料：[项目来源与许可证](../README.md#license)、[GitHub Actions 工作流语法](https://docs.github.com/en/actions/writing-workflows/workflow-syntax-for-github-actions)、[保存构建产物](https://docs.github.com/en/actions/using-workflows/storing-workflow-data-as-artifacts)。
