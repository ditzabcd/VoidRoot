# VoidRoot

VoidRoot 是一个基于 OpenManager 的独立 GPL-3.0 Android 文件管理器与本地
工具集。它保留本地文件和压缩包管理、文本编辑、校验和与文件比较、APK
操作以及本地终端功能。

## 功能范围

- 本地存储、可移动存储卷和用户选择的文档树位置。
- 文件、压缩包、文本、校验和、比较及 APK 工具。
- 本地 shell；可通过 libsu 使用 root shell。需要由用户在 root 管理器中
  明确授权，支持 KernelSU、KernelSU Next、Magisk 和 APatch。
- 可从设备上已有的 APK 安装 TermEx 兼容扩展。VoidRoot 不会下载或构建扩展
  APK。
- AMOLED 黑色外观，发布版本仅面向 arm64-v8a。

VoidRoot 不包含远程存储或远程终端、服务器、保险库/媒体播放器产品、应用内
更新器、遥测或广告服务。特权操作需要实际 root 授权；普通本地文件操作不需要
root。

## 构建与验证

所有构建、依赖/工具链下载、需要 Gradle 的测试和 APK 验证都只在 GitHub
Actions 中执行。本地工作区不是构建环境。发布 APK 需要外部签名密钥；仓库中
不保存发布密钥。

Android CI 会运行单元测试、构建 release APK，并检查 arm64 包内容。CI 成功
不能证明设备兼容性；安装和 root 管理器行为仍需在设备上手动验证。范围和
验证状态见 [`docs/IMPLEMENTATION-PLAN.md`](docs/IMPLEMENTATION-PLAN.md) 与
[`docs/VOIDROOT-AUDIT.md`](docs/VOIDROOT-AUDIT.md)。

## 许可证与署名

VoidRoot 使用 GPL-3.0。它是基于 OpenManager 的独立项目；许可证见
[`LICENSE`](LICENSE)，源码中的版权声明保留了署名信息。
