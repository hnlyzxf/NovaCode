# Windows 本地 Android 构建

本机工具链已从临时目录迁入 `D:\Environment\Android`。JDK 21 位于其 `jdk` 子目录，Android SDK 位于 `sdk` 子目录；平台为 Android 37.2，Build Tools 为 37.0.0。用户环境变量 `JAVA_HOME`、`ANDROID_HOME` 和 `ANDROID_SDK_ROOT` 已配置，现有终端可加载下面的脚本：

```powershell
. D:\Environment\Android\Activate.ps1
```

在仓库根目录执行：

```powershell
.\gradlew.bat :apps:android:assembleDebug --console=plain
```

忽略的 `local.properties` 指向本机 SDK。工具链与构建日志保存在上述环境目录，不提交到 Git；Gradle 缓存继续使用用户原有目录。

当前构建所需的 494 项二进制与运行资源已恢复，并通过 `tools/artifacts.lock.json` 校验。恢复来源是上游 `v1.2.2` 的 APK，整个文件的 SHA-256 为 `6f749645f018a62ac4f5337c7eb6ae60c64a8d90f5dfa5bff0fdc443c8c80406`；仅提取匹配锁文件的资源和原生库，应用代码仍由本仓库编译。资源归档及恢复记录保存在忽略的 `artifacts/build-inputs/`。

```powershell
python tools/bootstrap.py status
python tools/assets.py check
```

用户提供的原始图标保存在 `apps/android/artwork/novacode-icon.png`。重新生成不同密度、自适应图标和预览，需要 Pillow：

```powershell
python -m pip install Pillow
python tools/build-launcher-icons.py
```

图标保留原图的彩色设计，去除外围白角，并在自适应图标安全区域内显示；系统主题图标使用对应的单色 N、代码与轨道图形。运行脚本后预览保存在 `artifacts/apk/launcher-preview.png`。

闪退修复版 APK 为 `artifacts/apk/NovaCode-1.3.0-debug-arm64-v8a-fixed.apk`，修复了终端原生库查找旧包名解码类、运行环境迁移使用较新文件读取 API，以及启动图标背景自引用的问题。应用包名为 `com.novacode.ai`，支持 Android 12 及以上 ARM64 设备，附有 SHA-256 校验文件。该包使用本机 Android 调试证书签名，供安装验收；正式发行使用自有 Release 证书，参见 [GitHub Actions 构建指南](github-actions-apk.md)。

目录选择修复版为 `artifacts/apk/NovaCode-1.3.0-debug-arm64-v8a-storage-fixed.apk`，包含上述闪退修复。在目录选择页点击“手机存储”可直接进入 `/storage/emulated/0`；未授予“所有文件访问权限”时会打开系统授权页，返回后自动重读目标目录。“内置工作区”可切回 `/workspace`。普通模式中的 `/` 是 Debian 虚拟根目录，无法通过它的上一级访问 Android 存储，手机存储需在授权后挂载。

真机验证通过应用进程执行打包的 `listFiles.py`，确认 `/sdcard` 与 `/storage/emulated/0` 返回相同的 19 个项目，Download 返回 59 个项目，目录子项路径保持在请求的逻辑路径下。用户也在手机上确认可以进入并选择目录。记录位于忽略的 `artifacts/storage-device-validation.log`；9 项目录浏览交互测试和工作区选择、存储映射回归测试通过。

首次启动引导版为 `artifacts/apk/NovaCode-1.3.0-debug-arm64-v8a-onboarding-fixed.apk`，包含上述修复。首次进入分三步配置普通 / Root 工作模式、显示的 CLI 工具与默认工具、存储 / 通知 / 后台运行权限；权限可稍后配置。引导完成后保存标记，不会在后续启动重复出现，也可在设置中点击“启动引导”重新打开。已有工具选择会预填，Root 切换复用现有流程并在执行前说明不可撤销。工具安装和账号配置在设置中完成。

引导、默认工具、首次启动及屏幕旋转等相关回归共 38 项测试通过，用户在真机确认引导完成后可进入主界面，重新打开不重复显示引导。测试日志为 `artifacts/onboarding-tests-final.log`，最终 APK 构建和 Lint 检查均通过，记录为 `artifacts/onboarding-final-apk-build.log` 和 `artifacts/onboarding-final-lint.log`。APK 已覆盖安装到真机，签名和 16 KB 对齐校验通过，附有 SHA-256 校验文件。
