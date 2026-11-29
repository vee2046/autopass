# 更新日志

本文件记录 AutoPass 每个版本的变更。CI 发版时会自动把对应段落抽出来写进 GitHub Release 说明。

格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

## [0.3.3] - 2026-11-29

### 修复

- 从系统设置页授权「安装未知应用」后返回 App，按钮不会自动变回「安装」——现在监听 `ON_START` / `ON_RESUME` 重新读取权限并刷新按钮（悬浮层宿主生命周期只到 STARTED，两个事件都监听）

> v0.3.2 带有上述刷新问题，**建议直接升级到 v0.3.3**。

## [0.3.2] - 2026-11-29

### 修复

- 安装 APK 前若缺少「安装未知应用」权限，App 会静默跳到系统设置页且不解释、按钮文案不变——现在单独建模成 `NeedsInstallPermission` 状态，文案改为「请先允许「安装未知应用」，再回来安装」，按钮改为「去授权」

### 变更

- CI 第三方 action 全部锁到 commit SHA（`checkout` / `setup-java` / `setup-gradle` / `upload-artifact`），避免可变 tag 被重指向后窃取还原出来的签名密钥

## [0.3.1] - 2026-11-29

### 安全

- **轮换签名密钥密码**。旧密码曾以明文出现在仓库的公开文档中，现已失效；只改密码、不改证书，签名指纹 `057e8be9…` 保持不变，已安装的用户仍可正常覆盖升级
- 清除公开文档中的密码明文与本机绝对路径
- `scripts/e2e_test.sh` 改用仓库相对路径推导 APK 位置（此前写死本机路径，别人 clone 下来跑不了）

## [0.3.0] - 2026-11-29

首个对外发布版本。

### 新增

- **「检查更新」**：读 GitHub `releases` 列表接口取第一个正式版（跳过草稿 / 预发布），比对版本号后下载 `.apk` 资产，用 FileProvider 唤起系统安装器。入口在启动页与设置面板；只用 `HttpURLConnection` + `kotlinx.serialization`，未引入网络库；**联网仅发生在用户主动点击时**
- **CI 发版流水线**：推 `v*` tag 自动构建已签名 release 包、校验签名、上传 GitHub Release 与构建产物
- 一键发版脚本 `scripts/setup-github-secrets.sh`：登录 → 写 4 个 Actions Secret → 打 tag → 盯流水线

### 变更

- **界面重心从全屏 App 搬到悬浮层**：App 前台是极简启动页（标识 + 两行权限状态 + 「显示悬浮面板」）；退后台后由一个悬浮窗接管 —— 简化条 52dp（全图标，零文字）、全功能页 236dp、录制条 48dp、准星取点面板 200dp
- 删掉 4 个全屏界面，净减 1375 行代码
- 固定深浅双主题，关闭 Android 12+ 动态取色（此前动态色会覆盖品牌蓝）
- 悬浮层内所有弹层改为「整块替换」或行内展开 —— 悬浮层没有 window token，任何 `AlertDialog` 都会崩
- 权限引导独立成页，五项权限各一键跳系统设置，并给出就绪度进度

### 修复

- 手势注入点击落在悬浮窗自己身上（悬浮窗挡住目标 App 左边缘时点到的是悬浮窗而非目标）：改为先临时摘掉悬浮窗视图再注入，并等待 80ms 让视图树更新

## [0.2.0] - 内部开发版

未对外发布。用于占位 `versionCode`，避免与首个 release 版本号冲突。

[0.3.3]: https://github.com/vee2046/autopass/releases/tag/v0.3.3
[0.3.2]: https://github.com/vee2046/autopass/releases/tag/v0.3.2
[0.3.1]: https://github.com/vee2046/autopass/releases/tag/v0.3.1
[0.3.0]: https://github.com/vee2046/autopass/releases/tag/v0.3.0
