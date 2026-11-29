# 发布流程（GitHub Releases + App 内自动更新）

AutoPass 的「检查更新」读的是 GitHub 仓库的 **release 列表**，拿到第一个正式版 release 里的
`.apk` 资产后下载并唤起系统安装器。所以发布只要做一件事：**打一个 tag，CI 自动出包 + 建 release**。

仓库：`https://github.com/vee2046/autopass.git`（已建好，默认分支 `master`）

---

## 一、一次性准备（只做一次）

### 1. 存 4 个 GitHub Secret

推荐用仓库里的一键脚本（需要先 `gh auth login` 登录一次 GitHub 官方 CLI）：

```bash
cd <本仓库路径>
gh auth login          # 只做一次：GitHub.com → SSH → 浏览器确认
./scripts/setup-github-secrets.sh
```

脚本会从 `~/Documents/autopass-signing-backup/` 读密钥，自动写入这 4 个 Secret：

| Secret 名 | 值 |
|---|---|
| `KEYSTORE_BASE64` | `autopass.jks` 的 base64（脚本自动算） |
| `KEYSTORE_PASSWORD` | keystore 的仓库密码（**不要写进任何公开文件**） |
| `KEY_ALIAS` | 密钥别名（见 `keystore.properties` 的 `keyAlias`） |
| `KEY_PASSWORD` | 密钥密码（**不要写进任何公开文件**） |

> 密钥本体**不要**提交到 GitHub。仓库的 `.gitignore` 已经挡掉了 `*.jks` 和 `keystore.properties`。
>
> **密码绝对不要出现在公开的文档、截图、聊天记录里。** 密钥一旦泄露，攻击者就能签出
> 一个和你 App 签名一致的恶意包，用户点「检查更新」就会直接装上木马。
> 本仓库历史里曾出现过弱密码（已轮换，证书未变），现在密码只存在于三个地方：
> 本地 `keystore.properties`、离线备份目录、GitHub Actions Secret（加密存储）。
>
> 不用脚本的话，在仓库 **Settings → Secrets and variables → Actions → New repository secret**
> 里手动加同样这 4 个，`KEYSTORE_BASE64` 用
> `base64 -i ~/Documents/autopass-signing-backup/autopass.jks | pbcopy` 生成。

---

## 二、每次发版

先在仓库根目录的 [CHANGELOG.md](../CHANGELOG.md) 顶部写好这一版的中文更新说明，
CI 会自动把对应段落抽出来放到 Release 说明的最前面。

```bash
cd <本仓库路径>

# 1. 确认工作区干净，版本号会在 CI 里按 tag 自动写入 build.gradle.kts
git status

# 2. 打 tag（版本号三段，v 开头）
git tag v0.3.1
git push origin v0.3.1
```

CI（`.github/workflows/release.yml`）会依次：

1. 从 Secret 还原 keystore
2. 把 tag 里的版本号写进 `build.gradle.kts`
   （`versionName = 0.2.1`，`versionCode = 201`—— 由 `major*10000 + minor*100 + patch` 算出）
3. `./gradlew :app:assembleRelease`
4. 用 `apksigner verify` 校验签名，不通过就中止
5. 从 `CHANGELOG.md` 抽出这一版的段落，拼上自动生成的提交列表
6. 建 GitHub Release（已存在同名 release 就覆盖 APK 资产并刷新说明）
7. 附带产出一个 build artifact

GitHub Actions 页面能看到构建日志；Release 页面能下载 `autopass-0.2.1.apk`。

### 验证自动更新闭环

1. 装**旧版本**的 App（模拟器或真机）
2. 打开 AutoPass → 点「检查」（启动页底部那一行）
   - 或：悬浮面板 → ⚙ 设置 → 「检查更新」
3. 应显示新版本号 → 点「下载」→ 完成后点「安装」→ 唤起系统安装器

---

## 三、版本号规则

- tag 必须是 `vX.Y.Z` 三段，否则 CI 直接报错退出
- `versionCode = X*10000 + Y*100 + Z`，必须**单调递增**
  - v0.3.0 → 300（首个对外发布版）
  - v0.3.1 → 301
  - v0.4.0 → 400
- App 内版本与 release 版本必须一致，所以版本号以 tag 为准，CI 会覆盖 `build.gradle.kts`

---

## 四、签名密钥

- 本机：`keystore/autopass.jks` + `keystore.properties`（都在 `.gitignore` 里）
- 备份：`~/Documents/autopass-signing-backup/`（含 README 与 SHA-256 校验和）
- **丢了密钥 = 已安装的 App 永远装不上新版本**，只能卸载重装，用户的无障碍配置和流程数据全丢
- 换机器时先复制备份，再 `git push` 打 tag
- 本地 `assembleRelease` 与 CI 出的包用的是**同一把密钥**，签名一致，可以互相覆盖升级
- **密码不进仓库**：只存在于本地 `keystore.properties`、离线备份、GitHub Actions Secret 三处。
  v0.3.1 之前密码曾以明文出现在公开文档里，已轮换（只改密码不改证书，签名指纹保持 `057e8be9…`，
  已装的旧版本依然能覆盖升级）
- 第三方 action 全部锁到 commit SHA（见 `release.yml` 里 `uses:` 后面的 `# vX` 注释），
  因为发版工作流会把签名密钥还原到工作区，用可变的 tag 引用等于把钥匙挂在别人家门口

---

## 五、CI 用到的 Android SDK

两个工作流都不用 `android-actions/setup-android`（那个 action 因 cmdline-tools 下载地址变动
经常失败），而是直接用 GitHub runner 预装的 `$ANDROID_HOME`，只补装：

```
platforms;android-35   build-tools;35.0.0
```

本地要求：compileSdk 35 + JDK 17+。

---

## 六、出问题怎么办

| 现象 | 处理 |
|---|---|
| CI 报 `缺少 Secret KEYSTORE_BASE64` | Secret 没配或名字拼错，回第一节 |
| CI 报 `找不到 sdkmanager` | runner 镜像异常，重新跑一次；或改用自托管 runner |
| CI 报 `APK 签名校验失败` | `keystore.properties` 里的密码与密钥不匹配，用备份里的那份 |
| App 里「检查更新」报网络错误 | GitHub API 限流或设备没网；点一次即可，失败不缓存 |
| App 里显示「仓库里还没有发布正式版本」 | 仓库有但还没发 release，或最新的是草稿/预发布 |
| App 里显示「找不到 GitHub 仓库」 | 仓库名写错，或仓库不是公开仓库 |
| App 里显示已是最新但实际有新版本 | tag 版本号没大于当前版本号，或 release 里没有 `.apk` 资产 |
| 装 APK 提示「未签名」或「签名不一致」 | 用了另一把密钥打包，必须用备份里的那把 |
