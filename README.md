# AutoPass

一个自用的 Android 自动点击 / 自动滑动工具。核心是**可视化编排自动操作流程**：

- 录制：在目标应用里正常操作，AutoPass 记录下点击 / 滑动
- 编排：把录到的步骤排成流程，可设延迟、重复次数、随机抖动、循环方式
- 执行：悬浮控制条一键运行 / 暂停 / 停止，屏幕保持常亮
- 记录：每次运行留下逐步骤的结果与耗时，方便排查失败原因

无广告、无网络权限，所有数据只存在本机。

## 特性

| 能力 | 说明 |
|---|---|
| 自动点击 | 单点点击，可设按压时长 |
| 自动长按 | 300ms+ 长按 |
| 自动滑动 | 直线 / 曲线滑动，时长可调 |
| 等待 | 固定延时 |
| 启动应用 | 按包名拉起 App |
| 系统按键 | 返回 / 主页 / 最近任务 / 通知栏 |
| 截图 | 保存到 App 私有目录 |
| 录制 | 触摸探索录制，自动区分点击与滑动 |
| 准星取点 | 手动拖动准星指定坐标，录制不准时的兜底 |
| 循环 | 执行一次 / 重复 N 次 / 一直执行 |
| 运行记录 | 每一步的成功失败与耗时 |

## 权限说明

App 不申请 `INTERNET`，不做任何网络请求。全部权限都需要你在系统设置里手动开启，
App 会在「设置 → 权限」里给出**一键跳转**按钮，点一下直接落到对应的系统页面：

| 权限 | 为什么需要 | 点击「去开启」跳转到 | 备注 |
|---|---|---|---|
| 无障碍服务 | 用 `dispatchGesture` 注入手势，模拟点击/滑动 | 系统「无障碍」列表页 | Android 没有按包名直达的公开接口，跳过去后在列表里找到 **AutoPass** 打开 |
| 悬浮窗 | 显示运行控制条、录制控制条、准星取点 | 本 App 的悬浮窗开关页 | 系统自带，可直接开关 |
| 通知（Android 13+） | 任务结束提醒 | 运行时弹窗询问；拒绝后可再点跳系统通知设置页 | 默认开启，可在「设置 → 执行参数」关掉 |
| 电池优化 | 防止后台被系统杀掉，任务跑到一半中断 | 系统「忽略电池优化」弹窗 | 一步到位；旁边还有「应用详情页」按钮 |
| 受限设置（Android 15+） | 侧载安装后系统默认限制无障碍开关 | 本 App 的应用详情页 | 进详情页后点右上角 ⋮ →「允许受限设置」 |

首页顶部也会提示，点「开无障碍」「开悬浮窗」直接跳对应页面，点「全部设置」进 App 内权限页。

> 无障碍是这套工具的命脉：没有它，App 只能显示界面，无法模拟任何点击。

## 构建

```bash
# 依赖：JDK 17+、Android SDK (compileSdk 35)
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk

# 发布版（需要自己的签名，见 keystore.properties.example）
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

现成的产物：

| 文件 | 大小 | 说明 |
|---|---|---|
| `AutoPass-v0.1.0-release.apk` | 1.1 MB | release，已签名（minify + 资源压缩） |
| `app/build/outputs/apk/debug/app-debug.apk` | 16 MB | debug，包名 `com.autopass.app.debug`，可用于 `run-as` 调试 |

`release` 签名用的 keystore 在 `keystore/autopass.jks`（别名 `autopass`，密码 `autopass`），
**自用可以，但开源发布前请换成你自己的 keystore**。

产品需求文档见 [docs/PRD.md](docs/PRD.md)。

## 自测

```bash
bash scripts/e2e_test.sh
```

脚本会启动模拟器、安装 APK、开启无障碍与悬浮窗权限、注入一条测试流程、
点击运行并回读 `runs.json` 校验执行结果。

## 使用

1. 打开 App →「设置 → 权限」→ 开启无障碍服务 + 授予悬浮窗。
2. 首页「新建流程 → 录制新操作」。
3. 切到目标应用，正常操作一遍（点击、滑动、长按都会被记录）。
4. 回到 AutoPass 点「完成录制」，步骤已加入流程。
5. 流程页点 ▶ 运行，悬浮控制条可暂停/停止（可拖动改变位置，跑完 3 秒后自动隐藏）。

录制不准（比如在游戏或自绘界面里）时，用「准星取点」手动指定坐标。

### 三种建流程的方式

| 方式 | 入口 | 适合 |
|---|---|---|
| 录制 | 新建流程 → 录制新操作 | 一次性、规则明确的操作序列 |
| 手动编排 | 新建流程 → 空白流程 | 需要精确控制延迟/重复次数的流程 |
| 单点连点 | 新建流程 → 单点连点器 | 签到、刷新的高频点击 |

## 外部触发（Tasker / adb / 快捷方式）

主 Activity 支持一个 Intent extra，指定后立即运行对应流程：

```bash
adb shell am start -n com.autopass.app/com.autopass.app.MainActivity \
  --es autopass_run_flow <流程 id>
```

流程 id 在流程编辑页顶部可见，也可以在导出的 `flows.json` 里查到。

## 项目结构

```
app/src/main/java/com/autopass/app/
├── MainActivity.kt          # 单 Activity + Compose 导航
├── AutoPassApp.kt           # Application，通知渠道
├── model/Model.kt           # 数据模型（kotlinx.serialization）
├── data/Store.kt            # 本地 JSON 存储 + 偏好设置
├── service/A11yService.kt   # 无障碍服务：手势注入 / 执行引擎 / 录制
├── overlay/                 # 悬浮控制条、准星取点
└── ui/                      # Compose 界面
```

## 已知限制

- 仅 Android，无 iOS（iOS 没有公开的跨 App 触摸注入 API）。
- 坐标以相对比例存储，换分辨率一般可用；极端布局（折叠屏展开、分屏）可能偏移。
- 录制依赖触摸探索（隐藏 API，个别 ROM 无效），此时请用准星取点。
- 目标应用若检测自动化行为，可能拒绝响应。

## 免责声明

仅供个人学习与自用。使用自动化功能可能违反目标应用的用户协议，由此产生的一切后果由使用者自行承担。

## License

GPL-3.0
