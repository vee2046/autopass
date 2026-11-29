# AutoPass UI 重设计 v2 · 悬浮优先

> 目录：`docs/ui-redesign/`
> 交付物：`index.html`（设计系统总览）/ `screens.html`（17 屏画板）/ `tokens.css`（唯一真源）/ `screens/*.png` / `build.sh` / `render.mjs`
> 约束：`app/src/` **一行未改**（`git diff -- app/` 为空）。本目录只出设计稿与实施说明，代码改动全部写在下面第 5 节的落地清单里。

---

## 1. 新版 vs 旧版定位对比

> **v1：全屏 App 为主 + 悬浮层为辅；v2：悬浮态为主，全屏 App 退化为一个启动页。**

| | v1（已否） | v2（本版） |
|---|---|---|
| 主界面 | 流程列表 / 编辑器 / 运行记录 / 设置 / 权限中心，全屏多页 | **只有 1 屏**：品牌标记 + 两条权限状态 + 「显示悬浮面板」按钮 |
| 操作入口 | 在全屏 App 里完成，再退到后台看悬浮条 | **全部在悬浮层完成**，App 只是"回到悬浮层"的入口 |
| 悬浮层角色 | 附庸：跑起来才出现 | **主角**：两种形态随时可用，全功能页可建流程 / 编排 / 执行 / 看记录 |
| 悬浮层形态 | 简化条 + 全功能面板（面板偏宽 340dp） | 简化条 **52×184 零文字** + 全功能页 **236 宽单列**（≤ 2/3 屏） |
| 流程信息 | 悬浮条显示流程名 + 进度文字 | 简化条**一个字都没有**，进度改用一条 3px 竖线表达 |
| 子视图 | 各自独立页面 / 弹层 | **同一块面板整块替换**，绝不叠浮层、绝不弹 AlertDialog |
| 背景 | 虚构的第三方 App 界面（"栖霞打卡"） | **中性抽象壁纸**，只有渐变和柔光斑，没有任何文字 / 图标 / 卡片 |

设计原则一句话：**悬浮优先 · 极简收敛**。每屏最多一个品牌色实心元素；悬浮层里的品牌色只留给"当前主操作"。

---

## 2. 悬浮层两态规格表

两种形态共用同一个窗口、同一个位置：**左侧边距 8px，垂直居中**
（对应现状 `gravity = Gravity.START or Gravity.CENTER_VERTICAL; x = dp(8); y = 0`，这一条**不改**）。

### 2.1 简化版 · 零文字胶囊

| 项 | 规格 |
|---|---|
| 尺寸 | **52 × 184**（44 按钮 + 左右各 4px 内距） |
| 圆角 | 26（胶囊） |
| 位置 | left 8px，垂直居中，整条可拖动 |
| 背景 | `rgba(18,22,31,0.92)` + 1px `rgba(255,255,255,0.09)` + backdrop blur(18px) |
| 文字 | **零**。4 个图标按钮之外不出现任何文字、数字、进度文案 |
| 进度 | 左内缘 **3px 竖向进度线**，品牌蓝自上而下按 `stepIndex / totalSteps` 填充；空闲时线透明 |

| # | 按钮 | 图标 | 状态表现 |
|---|---|---|---|
| 1 | 执行 | 播放三角 / 运行中变双竖条（暂停）/ 暂停中回到播放三角（继续） | 可用 = 品牌蓝 `#4C8DFF` **实心填充**；不可用 = 暗灰 `#7C879A` |
| 2 | 停止 | 实心圆角方块 | 运行 / 暂停中 = 危险红 `#FF6B76` 实心；空闲 = 暗灰（禁用） |
| 3 | 准星 | 眼睛（开 = 描边轮廓 + 实心瞳孔，关 = 灰色描边） | 开 = 明黄 `#FFF200`；关 = 中性灰 `#6C7586`。语义 = 「运行时显示点击位置标记」，与 `settings.showStepMarker` 同一数据源 |
| 4 | 全页面 | 四角展开箭头 | 中性描边灰 `#9AA5B8`，永远可用 |

> 准星按钮用的是「描边轮廓 + 实心瞳孔」而不是整块实心填充：Lucide 的眼睛轮廓一旦整体填色就会糊成一个椭圆，失去"眼"的辨识度。实心的是瞳孔，语义等价。

### 2.2 全功能页 · 单列面板

| 项 | 规格 |
|---|---|
| 宽度 | **236**（≤ 390 × 2/3 = 260，取更小值） |
| 圆角 | 20 |
| 位置 | left 8px，垂直居中，整块可拖动 |
| 最大高度 | ≤ 屏高 60%（844 × 0.6 = 506；实际最高一屏 411） |
| 背景 | 同款深色玻璃 + 1px 描边 |
| 结构 | 单列，从上到下：顶部行、（权限提示行）、流程列表、底部操作行 |

**① 顶部行（40px）**
- 左：8px 状态点 + 12px 状态文字
  - 状态点颜色：就绪 = 绿 `#35D07F` / 运行中 = 绿（1.4s 脉动）/ 暂停 = 琥珀 `#FFB020` / 录制中 = 红 `#FF4D5E` / 权限缺失 = 琥珀
  - 文字示例：`就绪 · 3 个流程`、`运行中 · 订单确认`、`已暂停 · 订单确认`、`权限缺失`
- 右：3 个 28px 图标按钮 —— 历史（时钟）、参数（齿轮）、收起（向下箭头，回简化版）
- 状态文字右侧空白区 = 拖动区

**② 权限提示行**（仅权限缺失时出现）
琥珀 12px「未开启无障碍，无法执行」+ 两个 11px 描边小胶囊「无障碍」「悬浮窗」。

**③ 流程列表**（每行 46px，两行文字）
- 第 1 行：流程名 13px（单行省略）+ 两个 24px 图标按钮：播放三角（运行，品牌蓝描边）、三点竖排（更多）
- 第 2 行：11px 灰 `12 步 · 循环 · 上次 10:24`
- 点「更多」后**该行原地展开**出一排 24px 图标：编辑（铅笔）、复制、收藏（星）、删除（垃圾桶，危险红）。**不弹浮层、不弹对话框**
- 列表为空：居中 12px 灰字「还没有流程」

**④ 底部操作行（44px）**
4 个等分项 = 32px 图标 + 下方 10px 标签：新建（加号）、录制（实心圆点，录制中变对勾）、导入、导出（Lucide `import` / `export`，向下托盘 / 向上托盘，形状可区分）。

**⑤ 子视图（整块替换面板内容，不是弹层）**

| 子视图 | 顶部行 | 内容 |
|---|---|---|
| 运行中 | `运行中 · 流程名` | 列表下方 11px 灰进度 `3/12 步 · 8s`；当前行左侧 2px 品牌色竖条 |
| 编辑态 | 返回箭头 + 「编辑流程」+ 对勾（保存） | 名称行 14px + 循环模式 3 个分段胶囊 + 步骤列表 + 「添加步骤」（前置加号图标） |
| 步骤参数态 | 同编辑态 | 某一行行内展开：前置延迟 / 重复次数 / 重复间隔 / 随机抖动，各用「减号 值 加号」步进器（值 tabular-nums 等宽）+ 底部备注行 |
| 历史态 | 返回箭头 + 「运行记录」+ 清空（11px 灰字） | 每行：状态点 + 流程名 13px + 11px 灰 `10:24 · 6s · 12/12 步`；失败行补 11px 红错误信息 |
| 删除确认态 | — | 整块替换为居中「删除「订单确认」？」+ 取消（描边）/ 删除（危险红实心）。**绝不用 AlertDialog 视觉** |
| 执行参数态 | 返回箭头 + 「执行参数」 | 3 个步进器（默认间隔 500ms / 随机抖动 0ms / 手势间隙 60ms）+ 3 个开关行（保持屏幕常亮 / 结束后通知 / 运行时显示点击位置） |

### 2.3 另外三种悬浮形态 + 全屏启动页

**准星取点（悬浮层第 3 个形态）**

| 项 | 规格 |
|---|---|
| 准星 | 56px，明黄 `#FFF200` 实心圆盘 + 黑十字，位于屏幕中部偏上，可拖动 |
| 配套面板 | **左下角**，宽 200px，圆角 18，1px 描边，深色玻璃底 |
| 模式选择 | 顶部一行 4 选 1 分段胶囊：点击 / 长按 / 起点 / 终点。选中 = 品牌蓝描边 + 品牌蓝文字 + 淡品牌底（不做实心块，保证每屏只有一个品牌色实心元素） |
| 坐标 | 两行 11px 等宽 tabular-nums：`X 50.0% · 195px` / `Y 40.2% · 339px` |
| 方向微调 | 十字 4 个 24px 按钮（上 / 左 / 下 / 右），每次微调 1% |
| 主操作 | 底部一个品牌蓝实心宽按钮「添加」 |
| 关闭 | 面板右上角一个叉号按钮 |
| 显示 / 隐藏 | **没有文字按钮**：点准星本体切换显隐 |

**录制条**

| 项 | 规格 |
|---|---|
| 尺寸 | 竖排胶囊 **48 × 100**，left 8px，垂直居中，可拖动 |
| 顶部 | 12px **脉动红点**（1.4s 呼吸，缩放 1.0 到 1.25），右上角叠一个 11px 数字徽标（红底白字圆角方）表示已录步数 |
| 底部 | 品牌蓝实心圆对勾按钮，完成录制 |
| 文字 | **零**。除步数徽标里的数字外不出现任何文字 |

**全屏 App = 极简启动页（只此一屏）**

| 位置 | 内容 |
|---|---|
| 顶部 | 44px 圆角方形品牌标记（内含十字 + 圆点的 AutoPass 徽标）+「AutoPass」20px 半粗 +「本地自动化执行器」11px 灰 |
| 中部 | 两个权限行，各 = 24px 图标 + 名称 14px + 右侧状态（绿色对勾 或 11px 品牌色「去开启」文字按钮）：无障碍服务、显示在其他应用上层 |
| 底部主按钮 | 「显示悬浮面板」品牌蓝实心，宽 200px，圆角 14，高 48，15px 白字 |
| 最底 | 11px 灰 `v0.1.11 · 数据仅存本机` |
| **绝对不出现** | 流程列表、设置项、卡片网格、编辑入口、底部导航栏 |

---

## 3. 逐个代码文件的新旧对照表

| 文件 | 现状 | v2 目标 | 改了什么 & 为什么 |
|---|---|---|---|
| `overlay/FloatingManager.kt` | `panelWidth() = min(screenW - dp(24), dp(340))` | `min(screenW * 2 / 3, dp(236))` | **P0 前置阻塞**。340dp 会吃掉 87% 屏宽，压住目标 App 的操作区；改成 ≤ 2/3 屏且固定 236dp |
| 同上 · `refresh()` | 空闲时 `!MainActivity.isForeground` 才显示 | 允许 App 前台也显示 | **P0 前置阻塞**。v2 的全屏 App 只有启动页，功能全在悬浮层；App 在前台却藏起悬浮层，用户根本进不去。全屏 App 里也需要「显示悬浮面板」按钮把面板叫出来 |
| 同上 · `syncWidth()` | `compact = recording \|\| !showFullPanel`，即 `WRAP_CONTENT` / `panelWidth()` | 简化条固定 52dp；录制条 48dp；全功能页 236dp | 现状简化条是 `WRAP_CONTENT`，内容一变宽度就跳。固定宽度让窗口拖动手感稳定 |
| 同上 · `setContent` 的 `when` | 录制 / 删除 / 历史 / 编辑 / `!showFullPanel` / 全功能页 | **完全沿用**，再补两个子视图 | 现有状态机已经是"整块替换同一窗口内容"，正好满足"不能用 AlertDialog"的硬约束。只需新增 `showParams`（执行参数）与 `expandedFlowId`（流程行展开）两个状态位 |
| 同上 · `FloatingRunBar` 调用 | 传 `flowName` / `progressLine` / `message` / `barMsg` | 只传 `runState` / `stepIndex` / `totalSteps` / `pointerOn` | 简化条改成零文字，这些参数全部作废；`barMsg`/`msg` 瞬时提示也一并删（无处可显示） |
| 同上 · `runProgressLine()` | 返回 `"3/12 步 · 8s"` 字符串 | 改成返回 `(stepIndex, totalSteps)` 数值 | 简化条要的是进度线不是文案；全功能页才需要文字进度 |
| `ui/ManagerScreen.kt` · `FloatingRunBar` | 4 个 IconButton + 3 段 Text（流程名 / 状态 / 提示），宽 40dp 的图标 | **4 个 44×44 纯图标按钮**，容器 52×184 | 现在有文字所以容器必然是"内容自适应"的宽胶囊。v2 要 52px 窄条，必须把文字全部删掉 |
| 同文件 · `FloatingRecordBar` | 录制图标 + 「录制中」+「已录 N 步」+ 取点 + 完成 | **48×100 胶囊**：脉动红点 + 步数徽标 + 蓝色对勾 | 同上，零文字化；已录步数改用红点右上角的数字徽标 |
| 同文件 · `ManagerScreen` | 卡片式流程列表（`Card` + 收藏星 + 4 个图标按钮排在第二行） | 单列无卡片，两行文字 + 播放三角 / 三点竖排 | v1 的卡片堆叠是"仪表盘感"的来源；悬浮层里没有卡片容器，只有一条分隔线 |
| 同文件 · `FlowRow` | 每行常驻 收藏 / 运行 / 编辑 / 复制 / 删除 5 个按钮 | 每行只留播放三角 / 三点竖排，其余在点「更多」后**行内展开** | 5 个常驻按钮在 236px 宽度里挤成一团；改成行内展开后默认状态干净，展开时也不弹任何东西 |
| 同文件 · `MiniButton` | 通用小按钮 | 拆成 `IconButtonGhost` / `IconButtonBrand` / `IconButtonDanger` 三档语义 | v2 要求"品牌色只用于当前主操作"，必须能区分主操作 / 中性 / 危险三档，而不是一个通用组件 |
| 同文件 · `ManagerEditor` / `StepRow` / `StepParamsEditor` | 全屏编辑器的组件，含可编辑名称与步骤 | 改为悬浮面板内的紧凑版 | 步骤行改为「12px 类型色方块 + 类型名 + 摘要 + 展开箭头」；参数用步进器，**不再有 TextField**（悬浮层没有输入法焦点） |
| 同文件 · `DeleteConfirm` | 已经是整块替换布局（注释里明确写了不能用 AlertDialog） | 沿用，视觉改成玻璃面板内居中两按钮 | 逻辑已经对了，只需要换视觉：标题 13px、副文案 11px、取消描边 / 删除危险红实心 |
| `overlay/OverlayController.kt` · 准星面板 | 原生 View 面板：标题「准星取点 · 点击」+ 坐标 + **两行两个模式胶囊** + 上下左右四向微调 + 添加 / 隐藏 / 关闭 三个按钮 | 改成**左下角 200px 玻璃浮层**：4 选 1 分段胶囊（点击/长按/起点/终点）+ 坐标两行 + 十字 4 向微调 + 品牌蓝宽「添加」+ 右上角叉号 | 原生 View 实现的模式选择要两行、且有「显示/隐藏」文字按钮。v2 把模式收成一行分段胶囊，**砍掉"显示/隐藏"文字按钮**（点准星本体切换显隐），关闭按钮收成一个叉号 |
| 同文件 · `CrosshairView` | 明黄实心圆盘 + 描边圆 + 十字 | 保持 | 0xFFFFF200 实心圆盘 + 黑十字已经是产品识别色，不动 |
| 同文件 · `nudge()` | 每次微调 `w/100`（1%） | 保持 | 方向键每次 1% 是既有能力 |
| 同文件 · 准星面板位置 | `Gravity.BOTTOM or CENTER_HORIZONTAL`（底部居中） | `Gravity.BOTTOM or Gravity.START`，`x = dp(8)` | v2 要求面板在左下角，和悬浮层左对齐；底部居中会挡住目标 App 的底部按钮 |
| `MainActivity.kt` | 多路由全屏 App（Home / Editor / Runs / Settings），`AppRoot` 里维护 `Route` sealed class | **退化为单屏启动页** | 只保留：品牌标记 + 「AutoPass」+ 「本地自动化执行器」+ 两条权限行（无障碍服务 / 显示在其他应用上层）+ 「显示悬浮面板」主按钮 + `v0.1.11 · 数据仅存本机`。**没有**流程列表 / 设置项 / 卡片网格 / 编辑入口 / 底部导航栏 |
| 同文件 · 原生弹框通道 | `EXTRA_TEXT_*` / `EXTRA_NUMBER_*` / `EXTRA_IMPORT` / `EXTRA_EXPORT` | **全部保留** | 悬浮层没有输入法焦点，重命名 / 精确数字输入 / 导入导出仍必须回前台 Activity 弹原生框。这是 v2 里"全屏 App 唯一的职责" |
| 同文件 · `isForeground` | 用于判断悬浮层可见性 | 改由 `refresh()` 决定，App 前台也允许显示 | 同 `FloatingManager.refresh()` |
| `ui/Ui.kt` · `AutoPassTheme` | `Build.VERSION.SDK_INT >= S` 时用 `dynamicDarkColorScheme` / `dynamicLightColorScheme` | **关掉动态取色**，固定 `DarkColors` / `LightColors` | **P0 前置阻塞**。Android 12+ 动态取色会用系统壁纸色覆盖 `primary`，品牌蓝会被替换成壁纸色，悬浮层主操作按钮就跟着变色，品牌识别直接崩 |
| 同文件 · `Ui.kt` 组件 | `SectionCard` / `SwitchRow` / `NumberField` / `NumberStepper` / `StatusDot` / `PermissionRow` / `DotIcon` | 删掉 `SectionCard`、`NumberField`；`NumberStepper` 改名 `Stepper` 并只留减号 / 加号；新增 `IconButtonGhost` 等三档图标按钮 | 全屏 App 退化为启动页后，`SectionCard` / `NumberField` 没人用了；悬浮层不能有 TextField，`NumberField` 必须删干净 |
| `res/values/themes.xml` | `parent="android:Theme.Material.Light.NoActionBar"`，`windowBackground = @android:color/white` | 改深色：`windowBackground = #0B0E14`，状态栏 / 导航栏透明 | 现状是浅色主题 + 纯白背景，深色系统下会闪白；启动页深色底需要 windowBackground 就是 #0B0E14，否则冷启动有一帧白闪 |
| `res/values/colors.xml` | 只有 `ic_launcher_background = #2E5BFF` | 保留，另加 `autopass_bg = #0B0E14` | 供 themes.xml 引用 |
| `data/Store.kt` · `Settings` | 已有 `defaultIntervalMs` / `defaultJitterMs` / `keepScreenOn` / `notifyOnFinish` / `gestureGapMs` / `showStepMarker` | **不改** | 执行参数子视图直接映射这 6 个既有字段，无需新增存储 |
| `model/Model.kt` | `StepType` 7 种 / `LoopMode` 3 种 / `Flow` / `Step` / `StepParams` / `RunRecord` | **不改** | 设计稿里的 7 个步骤类型色、3 个循环模式、逐步骤结果与耗时，全部来自现有模型，没有编造能力 |

---

## 4. 可直接抄的 Kotlin 片段

### 4.1 `ui/Color.kt`（新增）

```kotlin
package com.autopass.app.ui

import androidx.compose.ui.graphics.Color

// —— 品牌 ——
val Brand        = Color(0xFF4C8DFF)
val BrandSoft    = Color(0x1A4C8DFF)   // rgba(76,141,255,0.10~0.14)
val BrandInk     = Color(0xFF04122B)

// —— 语义状态 ——
val RunC         = Color(0xFF2FD3A5)
val PauseC       = Color(0xFFFFB020)
val RecC         = Color(0xFFFF4D5E)
val DangerC      = Color(0xFFFF6B76)
val OkC          = Color(0xFF35D07F)

// —— 产品识别色：执行位置准星 ——
val CrosshairC   = Color(0xFFFFF200)

// —— 文字（深色版）——
// text-3 用 #7C879A 而不是 #6C7586：#6C7586 在 #0B0E14 上只有 4.16:1，达不到 AA。
// #7C879A 在 #0B0E14 上 5.3:1，在悬浮玻璃底 #12161F 上 4.54:1。
val Text1        = Color(0xFFE8ECF5)
val Text2        = Color(0xFF9AA5B8)
val Text3        = Color(0xFF7C879A)

// —— 悬浮层玻璃 ——
val GlassBg      = Color(0xEB12161F)   // rgba(18,22,31,0.92)
val GlassBorder  = Color(0x17FFFFFF)   // rgba(255,255,255,0.09)
val Hairline     = Color(0x12FFFFFF)   // rgba(255,255,255,0.07)
```

### 4.2 `ui/StepColors.kt`（新增）

```kotlin
package com.autopass.app.ui

import androidx.compose.ui.graphics.Color
import com.autopass.app.model.StepType

/** 7 种步骤类型的标识色（与设计稿 tokens.css 的 --step-* 一一对应） */
fun StepType.color(): Color = when (this) {
    StepType.TAP          -> Color(0xFF4C8DFF)
    StepType.LONG_PRESS   -> Color(0xFFA78BFA)
    StepType.SWIPE        -> Color(0xFF2FD3A5)
    StepType.WAIT         -> Color(0xFF8A93A6)
    StepType.LAUNCH_APP   -> Color(0xFFFFA657)
    StepType.KEY          -> Color(0xFF38BDF8)
    StepType.SCREENSHOT   -> Color(0xFFF472B6)
}
```

### 4.3 `ui/Theme.kt`（改写 `AutoPassTheme`）

```kotlin
package com.autopass.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    error = DangerC,
    background = Color(0xFFF4F6FA),
    surface = Color.White,
    onSurface = Text1,
    onSurfaceVariant = Text2,
    outlineVariant = Color(0x1A101624)
)

private val DarkColors = darkColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    error = DangerC,
    background = Color(0xFF0B0E14),
    surface = Color(0xFF12161F),
    onSurface = Text1,
    onSurfaceVariant = Text2,
    outlineVariant = Color(0x17FFFFFF)
)

/**
 * 注意：这里刻意 **不使用** dynamicDarkColorScheme / dynamicLightColorScheme。
 * Android 12+ 动态取色会用系统壁纸色覆盖 primary，品牌蓝会被替换掉，
 * 悬浮层的主操作按钮会跟着系统壁纸变色，品牌识别就丢了。
 */
@Composable
fun AutoPassTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content
    )
}
```

### 4.4 `ui/Type.kt`（新增）

```kotlin
package com.autopass.app.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 悬浮层字阶：正文 11–13px，启动页产品名 20px；数字用等宽 tabular-nums */
object AppType {
    val Product = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
    val Title   = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val Name    = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    val Body    = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val Label   = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal)
    val Caption = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal)
    val Micro   = TextStyle(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Normal)
    val Mono    = TextStyle(
        fontSize = 11.sp, lineHeight = 16.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium
    )
}
```

### 4.5 `ui/Shape.kt`（新增）

```kotlin
package com.autopass.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

object AppShape {
    val Panel  = RoundedCornerShape(20.dp)   // 全功能页
    val Bar    = RoundedCornerShape(26.dp)   // 简化版 / 录制条胶囊
    val XPanel = RoundedCornerShape(18.dp)   // 准星面板
    val Block  = RoundedCornerShape(14.dp)
    val Button = RoundedCornerShape(14.dp)
    val Pill   = RoundedCornerShape(999.dp)
}
```

### 4.6 简化版 4 按钮悬浮条（关键 Compose 代码）

```kotlin
package com.autopass.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.autopass.app.service.RunState

/**
 * 简化版悬浮条：52 × 184，零文字。
 * 4 个 44×44 图标按钮：执行 / 停止 / 准星 / 全页面。
 * 进度用左内缘 3px 竖线表达，不出现任何进度文案。
 */
@Composable
fun FloatingRunBar(
    runState: RunState,
    stepIndex: Int,
    totalSteps: Int,
    pointerOn: Boolean,
    onRunOrResume: () -> Unit,
    onStop: () -> Unit,
    onTogglePointer: () -> Unit,
    onSwitchFull: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val running = runState == RunState.RUNNING
    val paused  = runState == RunState.PAUSED
    val active  = running || paused

    val ratio = if (totalSteps > 0) (stepIndex.toFloat() / totalSteps).coerceIn(0f, 1f) else 0f
    val anim by animateFloatAsState(
        targetValue = ratio,
        animationSpec = tween(240),
        label = "stepRatio"
    )

    Box(
        modifier = modifier
            .size(width = 52.dp, height = 184.dp)
            .clip(AppShape.Bar)
            .background(GlassBg)
            .border(1.dp, GlassBorder, AppShape.Bar)
    ) {
        // 左内缘 3px 竖向进度线（空闲透明）
        if (active) {
            Box(
                Modifier
                    .padding(start = 2.dp, top = 20.dp, bottom = 20.dp)
                    .width(3.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
            ) {
                Box(
                    Modifier
                        .fillMaxHeight(anim)
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(Brand)
                )
            }
        }

        Column(
            Modifier
                .align(Alignment.Center)
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1 执行 / 暂停 / 继续
            IconButton44(
                tint = if (active || true) Brand else Text3,
                onClick = onRunOrResume
            ) {
                Icon(
                    imageVector = if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (running) "暂停" else "执行",
                    tint = Brand,
                    modifier = Modifier.size(24.dp)
                )
            }
            // 2 停止（空闲时禁用）
            IconButton44(
                tint = if (active) DangerC else Text3.copy(alpha = 0.72f),
                enabled = active,
                onClick = onStop
            ) {
                Icon(Icons.Filled.Stop, "停止", Modifier.size(24.dp), tint = if (active) DangerC else Text3)
            }
            // 3 准星（运行时显示点击位置）
            IconButton44(tint = if (pointerOn) CrosshairC else Text3, onClick = onTogglePointer) {
                Icon(Icons.Outlined.Visibility, "点击位置标记", Modifier.size(22.dp),
                    tint = if (pointerOn) CrosshairC else Text3)
            }
            // 4 全功能页
            IconButton44(tint = Text2, onClick = onSwitchFull) {
                Icon(Icons.Outlined.OpenInFull, "全功能面板", Modifier.size(22.dp), tint = Text2)
            }
        }
    }
}

@Composable
private fun IconButton44(
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        Modifier
            .size(44.dp)
            .clip(AppShape.Block)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) { content() }
}
```

> Compose 侧注意：`FloatingManager.setContent` 里的 ComposeView 挂在系统窗口上，**没有 window token**，
> 任何 `AlertDialog` / `Dialog` 都会抛 `BadTokenException`。删除确认、编辑、记录、参数全部用整块替换布局。

---

## 5. 落地顺序 P0–P6

### P0 · 前置阻塞项（不做这三条，后面全白做）

| # | 事项 | 文件 | 理由 |
|---|---|---|---|
| P0-1 | `panelWidth()` 改成 `min(screenW * 2 / 3, dp(236))` | `FloatingManager.kt` | 现状 340dp 会吃掉 87% 屏宽；且 ≤ 2/3 屏是"悬浮层不能挡住目标 App"的地基 |
| P0-2 | `refresh()` 可见性条件放开：App 在前台也允许显示悬浮面板 | `FloatingManager.kt` | v2 的全屏 App 只有启动页，藏起悬浮层用户就没有入口了 |
| P0-3 | 关闭 Android 12+ 动态取色（`dynamicDarkColorScheme` / `dynamicLightColorScheme`） | `ui/Ui.kt` | 否则系统壁纸色覆盖品牌蓝，悬浮层主操作按钮跟着变色 |
| P0-4 | `themes.xml` 改深色：`windowBackground = #0B0E14`，状态栏 / 导航栏透明 | `res/values/themes.xml` | 现状 Light + 纯白 windowBackground，深色系统下冷启动白闪 |

### P1 · 简化版悬浮条（4 按钮化）
- `FloatingRunBar` 重做成 52×184 零文字胶囊，4 个 44×44 图标按钮
- 加 3px 竖向进度线（`stepIndex / totalSteps`）
- `FloatingManager` 传参从 `flowName` / `progressLine` / `message` 改成 `runState` / `stepIndex` / `totalSteps` / `pointerOn`
- 删掉 `barMsg` / `msg` 瞬时提示（零文字条里无处显示）
- `syncWidth()` 简化条固定 52dp、录制条固定 48dp

### P2 · 全功能页布局（236 宽单列）
- `ManagerScreen` 去卡片化：单列 + 分隔线，两行文字
- 顶部行（状态点 + 状态文字 + 3 个 28px 工具按钮）、流程行 46px、底部操作行 44px
- `FlowRow` 只留播放三角 / 三点竖排；`MiniButton` 拆成三档语义图标按钮
- 底部分段控件、步进器、开关行等组件按第 4 节 token 落地

### P3 · 子视图（整块替换，不叠浮层）
- 流程行原地展开（编辑 / 复制 / 收藏 / 删除），新增 `expandedFlowId` 状态
- 编辑流程 + 步骤参数行内展开（步进器，无 TextField）
- 执行参数子视图（3 个步进器 + 3 个开关行，映射 `Settings` 既有字段）
- 运行中态的进度文字 + 当前行 2px 品牌竖条
- 权限提示行

### P4 · 准星面板
- `OverlayController` 的准星面板改成左下角 200px 玻璃浮层（`Gravity.BOTTOM or START`，`x = dp(8)`）
- 模式选择收成一行 4 选 1 分段胶囊；**砍掉「显示/隐藏」文字按钮**（点准星本体切换显隐）
- 方向微调改成十字 4 向；底部一个品牌蓝宽「添加」；右上角叉号关闭

### P5 · 录制条
- `FloatingRecordBar` 重做成 48×100 胶囊：12px 脉动红点（1.4s 呼吸，缩放 1.0 到 1.25）+ 右上角步数徽标 + 蓝色对勾完成键，零文字

### P6 · 全屏启动页 + 清理旧屏幕
- `MainActivity` 的 `AppRoot` 退化为单屏：品牌标记 + 产品名 + 副标 + 两条权限行 + 「显示悬浮面板」主按钮 + 版本脚注
- **删除** `HomeScreen.kt` / `EditorScreen.kt` / `RunsScreen.kt` / `SettingsScreen.kt` / `ManagerRuns.kt` 及 `Route` 中的 Home / Runs / Settings / Editor 分支
- 保留 `EXTRA_TEXT_*` / `EXTRA_NUMBER_*` / `EXTRA_IMPORT` / `EXTRA_EXPORT` 原生弹框通道（重命名、精确数字、导入导出仍要回前台）
- 清理 `Ui.kt` 里没人用的 `SectionCard` / `NumberField`

---

## 6. 已知取舍（主动砍掉的）

| 砍掉的 | 原因 |
|---|---|
| **全屏 App 的流程列表页** | v2 定位是悬浮优先。流程列表在 236dp 的悬浮面板里已经够用，全屏再放一份就是两个信息源 |
| **全屏 App 的运行记录页 / 运行详情页** | 运行记录是"看一眼就关"的场景，悬浮层里 4 行就能看全 |
| **全屏 App 的设置页 / 权限中心页** | 只有两条权限 + 6 个参数，全部收进悬浮层；启动页只留权限状态行 |
| **全屏 App 的底部导航栏** | 只有一屏，没有导航的语义 |
| **全屏 App 的卡片网格 / 编辑入口** | 同上，单屏不需要网格 |
| **准星面板的「显示/隐藏准星」文字按钮** | 准星本体就是可点的，点它切换显隐即可。多一个文字按钮 = 多一个可能误触的元素 |
| **准星面板的标题「准星取点 · 点击」** | 模式已经在分段胶囊里选中态可见，标题是冗余信息 |
| **简化版的流程名 / 状态文字 / 进度文案 / 瞬时提示** | 「零文字」是简化版的全部价值。进度改用一条竖线；执行目标是哪个流程由全功能页和通知承担 |
| **简化版胶囊上的「准星取点」入口** | 准星按钮的语义是"运行时显示点击位置"（`settings.showStepMarker`），不是取点。取点只在录制 / 编辑流程里发生 |
| **全功能页流程行的常驻收藏星** | 收藏是低频操作，收到「更多」菜单里，默认列表更干净 |
| **面板子视图的浮动小窗 / 对话框** | 悬浮层无 window token，`AlertDialog` 会 `BadTokenException` 崩溃；一律整块替换 |

### 规格冲突的取舍记录

| 冲突 | 处理 | 依据 |
|---|---|---|
| 2.3 要求准星面板「选中分段 = 品牌蓝实心白字」+「添加 = 品牌蓝实心宽按钮」，两处品牌蓝实心 vs 全局「每屏最多一个品牌色实心元素」 | **选中分段改为品牌蓝描边 + 品牌蓝文字 + 淡品牌底**；`添加` 保留唯一品牌蓝实心 | 按 brief「2.x 内部有冲突选更极简、更小的那个」。主操作（添加）比状态指示（选中）更重要，砍掉选中态的实心 |
| 2.3 说权限提示是「一行」：12px 文案 + 两个 11px 胶囊 | 改成**两行块**（文字一行 + 胶囊一行） | 实测 236px 宽下可用宽 216px，文案 132px + 两个胶囊 100px = 232px > 216px，挤不进一行。文案原文保留 |
| 2.2 底部行「32px 图标 + 10px 标签」放进 44px 高 | 图标盒改 26px（内含 22px 图形），标签 10px/12px 行高，合计 40px 居中 | 32 + 10 = 42px 文字行高算进去会超 44px，标签会被裁 |
| 准星按钮「开 = 实心填充」 | 眼睛轮廓描边、**瞳孔实心** | Lucide 眼睛轮廓整体填色会糊成一个椭圆，失去辨识度；实心瞳孔等价表达"开" |
| 简报给 text3 = `#6C7586`，但要求对比度 ≥ 4.5:1 | 深色主题实际用 **#7C879A**（#0B0E14 上 5.3:1，玻璃底上 4.54:1） | #6C7586 在 #0B0E14 上只有 4.16:1，达不到 AA。浅色主题仍用 #6C7586（白底 4.64:1） |
| 悬浮层宽度「不超过 2/3 屏且尽量小」 | 全功能页固定 **236**（390 × 2/3 = 260，取更小值）；简化条 52、录制条 48 | 236 足够放下 216px 内容宽，且比 260 更不挡目标 App |

---

## 7. 验收清单

### 7.1 设计稿自动验收（本次已跑通）

| 检查项 | 结果 |
|---|---|
| 17 张 PNG 尺寸全部 780×1688（390×844 @2x） | 通过 17/17 |
| 任何元素超出 390×844 手机框 | 通过 **0 个** |
| 最小字号 ≥ 10px | 通过 最小 10px（仅底部操作标签，brief 指定值）；其余 ≥ 11px |
| 每屏品牌色实心元素 ≤ 1 | 通过 最多 1 个（01–03 播放/暂停图标、13 添加按钮、14 完成按钮、15 主按钮） |
| 无 JS / console 报错 | 通过 0 |
| 简化版 3 屏：面板内除 4 个图标外无任何文本节点 | 通过 文本节点 0 个，按钮 4 个 |
| 全功能页宽度 = 236px | 通过 8 屏全部 236 |
| 左边距 = 8px（相对手机内容区） | 通过 全部 8 |
| 文本被容器裁切 | 通过 0 处 |
| 面板最大高度 ≤ 屏高 60%（506px） | 通过 最高 411px（08 步骤参数态） |
| 零 emoji / 零 Unicode 符号充当图标 | 通过 图标全部行内 SVG |
| 无 CDN / 外链 | 通过 仅 `http://www.w3.org/2000/svg` 命名空间 |

**品牌色实心元素的判定口径**（写清楚，避免歧义）：
元素被品牌色**不透明填充**（`background-color` 恰为品牌色，或品牌色实心填充的 SVG 图标），
且外接盒面积 ≥ 400px²（约 20×20 的色块）。描边图标、1–3px 指示线、开关旋钮（直径 10）、进度线（3px）都不计入。

### 7.2 落地到 App 后的人工验收

- [ ] 悬浮层在任意第三方 App 上都浮在最上层，且不遮挡目标操作区
- [ ] 简化条可整条拖动；拖到屏幕右侧也能用
- [ ] 运行中暂停后，准星变成"可拖动"，拖完松手坐标写回当前步骤
- [ ] 运行中切到别的 App，悬浮层仍可见且可操作
- [ ] 录制的步数徽标实时增长
- [ ] 准星取点 4 种模式都能落点；方向键每次微调 1%
- [ ] 悬浮层里点"重命名 / 精确输入 / 导入 / 导出"能正确跳回前台 Activity 弹原生框
- [ ] 删除流程走整块替换确认，**不崩溃**（无 `BadTokenException`）
- [ ] 深色系统 + 深色 App 下没有白闪
- [ ] 系统换浅色壁纸后，主操作按钮**仍然是品牌蓝**（动态取色已关）

---

## 8. 本地构建

```bash
# 依赖（playwright 未安装时）
npm i -D playwright && npx playwright install chromium

# 同步 token + 重出 17 张 PNG
bash docs/ui-redesign/build.sh

# 只同步 token，不开浏览器
bash docs/ui-redesign/build.sh --tokens-only

# 只渲染部分屏（按名字前缀过滤）
node docs/ui-redesign/render.mjs 04 13
```

- `tokens.css` 是唯一真源。`build.sh` 把它**全文替换**进 `screens.html` / `index.html` 的第一个 `<style>` 块，
  重复执行不会重复注入（第二次会输出「已是最新，跳过」）。
- 页面私有样式写在各自的第二个 `<style>` 块里，不要动第一个。
- `screens.html` 是 17 屏画板，元素 id 形如 `phone-01`；`render.mjs` 逐个显示并截图，文件名固定，不自动编号。
