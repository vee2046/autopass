# 发布流程（GitHub Releases + App 内自动更新）

AutoPass 的「检查更新」读的是 GitHub 仓库的 **latest release**，拿到 release 里的 `.apk`
资产后下载并唤起系统安装器。所以发布只要做一件事：**打一个 tag，CI 自动出包 + 建 release**。

仓库：`https://github.com/vee2046/autopass.git`

---

## 一、一次性准备（只做一次）

### 1. 建仓库并推送

```bash
cd /Users/wuwei/Documents/dev/autopass
git remote add origin https://github.com/vee2046/autopass.git
git push -u origin main
```

### 2. 存 4 个 GitHub Secret

在仓库 **Settings → Secrets and variables → Actions → New repository secret** 里加：

| Secret 名 | 值 |
|---|---|
| `KEYSTORE_BASE64` | 见下面命令的输出 |
| `KEYSTORE_PASSWORD` | `autopass` |
| `KEY_ALIAS` | `autopass` |
| `KEY_PASSWORD` | `autopass` |

生成 `KEYSTORE_BASE64`（macOS）：

```bash
base64 -i ~/Documents/autopass-signing-backup/autopass.jks | pbcopy
```

> 密钥本体**不要**提交到 GitHub。仓库的 `.gitignore` 已经挡掉了 `*.jks` 和 `keystore.properties`。

---

## 二、每次发版

```bash
cd /Users/wuwei/Documents/dev/autopass

# 1. 确认工作区干净，版本号会在 CI 里按 tag 自动写入 build.gradle.kts
git status

# 2. 打 tag（版本号三段，v 开头）
git tag v0.2.1
git push origin v0.2.1
```

CI（`.github/workflows/release.yml`）会依次：

1. 从 Secret 还原 keystore
2. 把 tag 里的版本号写进 `build.gradle.kts`
   （`versionName = 0.2.1`，`versionCode = 201`—— 由 `major*10000 + minor*100 + patch` 算出）
3. `./gradlew :app:assembleRelease`
4. 用 `apksigner verify` 校验签名，不通过就中止
5. 建 GitHub Release（已存在同名 release 就覆盖 APK 资产）
6. 附带产出一个 build artifact

GitHub Actions 页面能看到构建日志；Release 页面能下载 `autopass-0.2.1.apk`。

### 验证自动更新闭环

1. 用**旧版本**的 App（已安装的用户）
2. 打开悬浮层 → 设置 → 更新 → 点「检查更新」
3. 应显示新版本号，点按钮下载 → 完成后点「安装」→ 唤起系统安装器

---

## 三、版本号规则

- tag 必须是 `vX.Y.Z` 三段，否则 CI 直接报错退出
- `versionCode = X*10000 + Y*100 + Z`，必须**单调递增**
  - v0.2.0 → 200
  - v0.2.1 → 201
  - v0.3.0 → 300
- App 内版本与 release 版本必须一致，所以版本号以 tag 为准，CI 会覆盖 `build.gradle.kts`

---

## 四、签名密钥

- 本机：`keystore/autopass.jks` + `keystore.properties`（都在 `.gitignore` 里）
- 备份：`~/Documents/autopass-signing-backup/`（含 README 与 SHA-256 校验和）
- **丢了密钥 = 已安装的 App 永远装不上新版本**，只能卸载重装，用户的无障碍配置和流程数据全丢
- 换机器时先复制备份，再 `git push` 打 tag

---

## 五、出问题怎么办

| 现象 | 处理 |
|---|---|
| CI 报 `缺少 Secret KEYSTORE_BASE64` | Secret 没配或名字拼错，回到第二节第 2 步 |
| CI 报 `APK 签名校验失败` | `keystore.properties` 里的密码与密钥不匹配，用备份里的那份 |
| App 里「检查更新」报网络错误 | GitHub API 限流或设备没网；点一次即可，失败不缓存 |
| App 里显示已是最新但实际有新版本 | tag 版本号没大于当前版本号，或 release 里没有 `.apk` 资产 |
| 装 APK 提示「未签名」或「签名不一致」 | 用了另一把密钥打包，必须用备份里的那把 |
