# 应用说明（项目理解文档）

> 这份文档供**接手改这个仓库的人 / AI** 理解 App 端的整体情况与关键改动的「改前 → 改后」。
> 面向用户的说明在 [index.md](index.md)；模块端在 [module.md](module.md)。
> **每次改动前后都要同步这份**：动手前读它了解现状，改完把「改前 → 改后」记到文末的「改动记录」。

应用**只做基础工具**：读状态、写配置、调 `bin/hm`。所有系统改动由模块端完成，应用本身不碰系统分区。

## 技术栈与入口 {#stack}

- Kotlin + Jetpack Compose + Miuix UI 库（`0.9.5-rc04`，含 `miuix-glass` / `miuix-blur` / `miuix-nav`），AGSL 液态玻璃引擎。
- JDK 21；离线构建：`JAVA_HOME=<jdk21> ./gradlew assembleDebug --offline --build-cache`。
- 入口链：`MountApplication` → `MainActivity`（`setContent` → `MiuixTheme` → 透明 `Scaffold`）→ `ui/App.kt` 的 `App()`。
- `App()` 开头若未完成引导则 early-return 到 `OobePage`；否则进 `MainScaffold`（底栏三页 + 二级页导航）。
- 底栏三页与文件对应（**先看清再改，别搞反**）：
  - 底栏「**界面**」= `ui/HomePage.kt`：救砖界面 / 待测界面 / 开始测试（有模块锁定态）。
  - 底栏「**主页**」= `ui/MainPage.kt`：自动替换 / 救砖 apk / 待测 apk / 配置项 / 开始测试。
  - 底栏「设置」= `ui/SettingsPage.kt` 及一系列二级设置页。

## core 层职责 {#core}

| 文件 | 职责 |
| --- | --- |
| `Root.kt` | libsu `Shell` 封装，所有 `hm` 命令经此执行 |
| `Module.kt` | 模块状态 `ModuleState`、`readState()`（调 `hm ctl boot`）、配置读写、音量校验 `checkProbe/checkResult` |
| `Logcat.kt` | 崩溃日志抓取脚本拼装、动态窗口（初始 30s / 每崩 +10 / 封顶 120s）、固定 10KB 上限、包名固定 `com.android.systemui` |
| `Snapshot.kt` | 界面 / 组件快照，`pinCopy` 防 `.part` ENOENT |
| `Update.kt` / `Mirrors.kt` / `Downloader.kt` / `DownloadCache.kt` / `Installer.kt` | 更新检查（国内优先 Gitee）、下载、安装（KSU 用 `file://`）、清旧内测包 |
| `McpService.kt` / `core/mcp/*` | MCP 服务（直接救砖等工具） |
| `DaemonService.kt` / `ConfigBus.kt` | 守护 / 配置总线 |
| `ModuleExport.kt` | 保存 / 导出挂载模块（调 `hm repack`） |
| `SystemVersion.kt` | 系统版本指纹（Android 版本 + ROM 版本） |
| `AppLog.kt` / `AppVersion.kt` / `BuildVariant.kt` | 应用日志 / 版本 / 构建变体 |

## 页面与组件 {#ui}

- `ui/App.kt`：`App()` 引导判定 + `MainScaffold`（底栏 + 导航）+ 全局状态（`state` / `rootOk` / `stateLoaded` / `busy`）。
- `ui/OobePage.kt`：引导流程，5 步（欢迎 / 权限 / 协议 / 基础设置 / 完成），`ONBOARD_VERSION` 控制老用户重走。
- `ui/HomePage.kt`：系统界面页 + 模块锁定态 `SystemUiLockedPage` + 顶栏胶囊 `SystemUiKillPill` + 操作守卫 `blockIfUnverified`。
- `ui/MainPage.kt`：主页（自动替换 / 选包 / 配置项 / 开始测试）+ 运行状态日志区（过滚动不带动整页）。
- `ui/VolumeTest.kt`：音量校验页（设置页入口保留，引导里已移除），走 `hm ctl check` 异步链路。
- 二级页：`SettingsPage` / `UiSettingsPage` / `InterfaceSettingsPage` / `ConfigPage`（内容已注释保留骨架）/ `McpPage` / `DebugPage` / `AboutPage` / `AppLogPage` / `CachePage` / `UpdateStage` 等。
- 弹层：官方 `GlassBottomSheet` 统一封装在 `ui/component/GlassSheet.kt`（`SnapshotSheet` / `RescuePickSheet` / `McpPage` 迁入）；顶栏自研按钮 / 胶囊在 `ui/component/glass/LiquidTopBarButton.kt`、`LiquidGlassPill.kt`，采样订阅靠 `samplingTick`。
- UI 规范见 `/workspace/.codebuddy/rules/UI.md`（文案 `t("中","英")`、不许死控件 / 硬切、二级页无副标题、玻璃顶栏等）。

## i18n 与约定 {#conv}

- 所有文案 `t("中文", "English")`；应用语言与模块语言不联动（模块语言安装时定死）。
- 日志 / 快照等运行时状态放 `bin/.work`（模块根 `Root.workDir()`，运行期目录，**不随包下发**，用之前要先确保目录存在——见 module.md 的坑）。
- 更新日志写 `update.md` 顶部 `## latest`，规则见 `dev-docs/改之前先看.md`。

## 改动记录（改前 → 改后） {#changes}

### 2026-12-09 批（提交 `edda81f`）

1. **弹层宿主**：改前自研 `SteppedSheet` 注册到项目自己的 `OverlayHostLayer`；改后换官方 `GlassBottomSheet`（依赖 miuix `Scaffold` 的 `dialogStates`），`MainActivity` 把 `Box` 换成透明 `Scaffold` 提供宿主 → 修复快照等面板「点入口没反应」。
2. **玻璃弹层统一**：改前 `ui/component/SteppedSheet.kt`（471 行自研）；改后新增 `GlassSheet.kt`（136 行，官方面板 + 自绘 scrim `ScrimBackdrop.kt`），删除 `SteppedSheet.kt`。
3. **系统界面页锁定态**：改前无锁定；改后无模块 / 作者非 XKspeed 时锁界面页（只锁这一页，底栏三页可切），后台校验、失败才弹锁、校验中不弹锁但拦截所有操作（`blockIfUnverified`）、通过才受理。锁图标带呼吸动画，居中偏上。
4. **进页不闪锁**：改前 `rootOk=true` 后异步读 state，中间空 state 触发闪锁；改后加 `stateLoaded` 信号，校验完成才判锁定。
5. **引导精简**：改前 6 步（含音量校验 + 模块校验）；改后 5 步，去掉音量校验 / 模块校验，`envReady` 只看 root，`ONBOARD_VERSION` 8→9，取消系统版本变化自动拉起重验。音量校验入口在设置页保留。
6. **日志策略**：包名固定 `com.android.systemui`，窗口动态（30s 起 / +10 / 封顶 120s），大小固定 10KB，配置页入口注释 + 内容清空。
7. **UI 细节**：锁图标 `align/offset` 从 `AnimatedVisibility` 的 content 移到它自身 modifier（BoxScope 内才生效）→ 修复图标贴顶被裁；玻璃按钮加 `samplingTick` 订阅滚动刷新采样。

### 2026-12-09 追加（未提交）

1. **界面页运行流水抄进 app.log**：改前 `Module.tailLog()` 只读 `action.out` 显示在状态卡、不写 app.log（`dbg_` 判定打点只能截图取）；改后 tailLog 返回前按「上次已写最后一行」做行级去重、只把新行 `AppLog.i("运行流水", …)` 抄进 app.log（INFO 级，默认可见），新一轮开始 `HomePage` 调 `resetTailLogCursor()` 重置游标。组件页仍走自己的 `drainToAppLog`（DEBUG 级）。
   - 之所以不照搬组件页的按字节 `drain`：`action.out` 在模块侧，App 只能经 `hm ctl output` 取回尾部文本，没有本地文件可读长度/偏移。

### 2026-12-12 批（未提交）

1. **UI 风格开关（先接骨架）**：改前只有 miuix 一套主题；改后 `ThemeState` 增加 `uiStyle`（`0=miuix` 默认 / `1=iOS`，持久化键 `ui_style`），`UiSettingsPage` 在「主题模式」上方加一行「UI 风格」下拉。`MainActivity` 在 iOS 时于 `MiuixTheme` 内再包一层 `GlasmioTheme`，miuix 作为基础主题始终保留 → 现有页面不受影响，逐页迁移的 iOS 页面读 Glasmio/Material 主题。
2. **接入 Glasmio**：按上游 README 走发布版 Maven 坐标 `io.github.neoruaa.glasmio:{scaffold,preference,icons}:0.1.6`（Maven Central 有制品），AAR 自带玻璃渲染 native → 宿主不需要 NDK `27.1`，也不用 `includeBuild` 源码。源码副本仍在 `source/Glasmio/` 供查 API。
3. **图标目录**：`DebugPage` 新增「图标目录」入口 → `IconsPage`。改前列出全量 8087 个符号（太杂，分不出哪个能用）；改后换成 `ui/ios/CuratedIcons.kt` 里挑过的 96 个，按导航 / 操作 / 文件 / 设备 / 状态 / 声音 / 外观 / 数据八组展示，4 列网格 + 名称搜索 + 点击复制名称。
   - 用 `SfIcon(systemName)`：无宿主字体时自动走 AAR 内置的 SFCompose assets，不需要打包 SF Pro。
   - 新增图标先去 `SfSymbolCatalog` 核名字，目录里没有的会渲染成空白（`bug` 就没有，用 `ladybug` 代替）。
4. **iOS 一级页外壳**：改前一级页只有 miuix 的玻璃顶栏 + 底栏；改后 `ui/ios/IosShell.kt` 提供 iOS 外壳——底部 `GlasmioNavigationBar`（`compactProgress` 由页面滚动累计位移驱动，向下滚收成 48dp 小胶囊，点胶囊或滚回顶部展开）、顶部 `GlasmioTopBar`（标题 + 右侧动作）。
   - `MainScaffold` 里按 `ThemeState.uiStyle` 分支：iOS 时内容层挂 Glasmio `layerBackdrop` 供两条 bar 采样，滚动位移经 `nestedScroll` 累计；顶栏垫 `progressiveBlurBackdrop`，页面从它底下滚过去。
   - 页面自己的大标题要收起，否则和外壳顶栏重复：`ScrollPage` 加 `showHeader`（false 时顶部留白 = 54dp 顶栏 + 状态栏，不画大标题与折叠顶栏），`HomePage` / `MainPage` / `SettingsPage` 透传。
   - 顶栏动作与页面右上角那颗胶囊同门槛：系统界面页放「强制重启 + 界面设置」，设置页放主题入口，模块未校验通过时提示并拦下。

### 2026-12-12 晚（iOS 外壳修正，未提交）

1. **底栏换回 Miuix 图标**：`GlasmioNavigationBar` 的 `GlasmioTabItem.symbol` 写死 `SfSymbol`，接不了项目图标资源。改前用它 + SF Symbols；改后 `IosTabBar` 自绘——材质仍走 Glasmio `GlassSurface`，图标用 `GlassNavItem.icon`，尺寸走 `NavIconTuning`。
2. **底栏宽度与收起位置**：改前铺满整行（100%），收起后居中；改后宽度 93%（与 Miuix 液态底栏一致）、展开高 58dp，收起 48dp 小胶囊贴 93% 容器左端。
3. **顶栏补展开态**：改前 `ScrollPage` 传 `showHeader=false`，大标题被整个去掉，只剩一条小标题且一直显示；改后新增 `showTopBar`（只关折叠顶栏、保留大标题）、`iosTitle`（iOS 大字排版）、`onCollapse`（回传 0→1 收起进度）——大标题随内容滚动淡出，外壳顶栏标题按进度淡入，按 compact large title 大字号左对齐显示；顶栏模糊也随进度淡入。
4. **顶栏重启键两段式确认**：改前 iOS 顶栏的刷新键直接 `killall`；改后第一次点图标变勾、3 秒不点自动退回、第二次点才执行，与页面右上角胶囊同一套门槛。
5. **顶栏图标**：SF Symbols 换回 Miuix（`Update/Ok/Settings/Theme`），按钮材质仍用 `GlasmioIconButton`。

### 2026-12-12 深夜（底栏/顶栏回归官方组件，未提交）

1. **底栏换回官方 `GlasmioNavigationBar`**：改前 `ui/ios/IosShell.kt` 自绘 `IosTabBar`（`GlassSurface` + `GlassNavItem` + `NavIconTuning`），折叠态只有 `GlassSurface.onClick` 一条命中路径 → 收成小胶囊后点不动；展开态的图标尺寸/间距也与官方不一致。改后直接调官方 `GlasmioNavigationBar(items, compactProgress, compactSize = 48.dp, onExpand)`，点击、折叠动效、材质全部跟示例一致；`UI.md` 里「收起贴左 / 93% 宽」靠外层 `fillMaxWidth(IosBarWidthFraction)` 保持。
2. **图标格式适配成 `SfSymbol` + 宿主 resolver**：`GlasmioTabItem.symbol` 只收 `SfSymbol`，改前因此放弃官方组件。改后按 README 的「宿主可以通过 `GlasmioIconResolver` 提供自己的矢量图标」新增 `ui/ios/HyperMountIcons.kt`：三个名字（`square.stack` / `square.3.layers.3d` / `gearshape`）指到 `ic_systemui_grid` / `ic_nav_component` / `ic_nav_settings_wrench`，其余名字返回 null 由库退回 Material 兜底。`App.kt` 用 `LocalGlasmioIconResolver` 提供它。
3. **不再打包 SF Symbols 资源**：改前 `glasmio-icons` AAR 自带 72MB `assets/glasmio/sfcompose/*.sfc`；改后 `build.gradle.kts` 的 `androidResources.ignoreAssetsPattern` 追加 `*.sfc`，这些资源整类不进 APK（库类型仍在，只是不画 SF 字形）。同时删掉 `IconsPage.kt` / `CuratedIcons.kt` 与调试页「图标目录」入口。
4. **顶栏两颗按钮合并**：改前自绘 `IosTopBar` 里并排两颗独立圆钮（`GlasmioIconButton` 各自一层 `GlassSurface`）→ 看起来是两个圆，不是一块胶囊。改后动作外包一层官方 `GlasmioToolbarActionGroup`（默认 `Merged`），两颗按钮共用一块可拉伸胶囊与同一套分离/合并动效。
   - 没有整条换成 `GlasmioTopBar(CompactLargeTitle)`：那一档标题常显，而页面自己还留着一份大标题，两份会叠在一起；标题继续走 `IosTopBar` 的进度淡入（展开只留按钮），只把动作组换掉。
5. **重启键图标**：改前用 `MiuixIcons.Symbol.Update`（和页面胶囊里的重启图标对不上）；改后换回自绘 `RebootIcon`（22dp），两段式确认的勾仍用 `MiuixIcons.Symbol.Ok`，两者之间用 `Crossfade` 过渡，不再硬切。
6. **顶栏模糊盖住状态栏**：改前模糊层铺在外层 `Box` 里、那个 Box 自己带 `statusBarsPadding()` → 只糊 54dp，状态栏那条露着没糊。改后外层 Box 不再吃 inset，模糊层 `matchParentSize` 铺满「状态栏 + 54dp」，标题行单独套 `statusBarsPadding()`。
7. **底栏回顶自动展开**：改前自己攒 `consumed.y` 判断折叠，滚到顶后再往下拉 `consumed.y` 恒为 0 → 永远收着回不来。改后三页的 `LazyListState` 提到 `MainScaffold`（`HomePage` / `MainPage` / `SettingsPage` 新增 `listState` 参数），改用官方 `rememberGlasmioNavigationScrollState(scrollState = 当前页)` 驱动 `compactProgress`，`atStart` 时下拉会直接展开；切页时 `navScroll.expand()` 也顺手展开。

### 2026-12-12 深夜追加（底栏固定展开 / 玻璃浓度 / 组件预览页，未提交）

1. **底栏取消收起**：改前 `compactProgress` 由 `rememberGlasmioNavigationScrollState` 驱动（向下滚收成小胶囊、回顶展开）；改后整套滚动驱动删掉（含 `nestedScroll` 连接、三页 `listState` 传参），`compactProgress` 恒为 0、`onExpand = {}` → 底栏一直保持撑开态，不再随滚动缩小。
2. **接上 iOS 玻璃浓度**：改前 `GlasmioTheme` 只用默认 `GlassAppearance`（`glassDiffusion = 0.5f`），主题页「玻璃效果」只有 Miuix 的模糊强度；改后 `GlassEffectState` 增加 `diffusion`（0 = Clear / 0.5 = 原生默认 / 1 = Tinted，键 `ios_diffusion`），`MainActivity` 传进 `GlasmioTheme(appearance = GlassAppearance(glassDiffusion = …))`，主题页「玻璃效果」新增「玻璃浓度」滑杆（只在 UI 风格 = iOS 时展开，miuix 下不显示，避免点了没反应）。「重置」改为同时复位模糊强度与浓度。
3. **基础组件预览页**：`DebugPage` 新增「组件」组 + 「基础组件预览」入口 → `Route.Components` / `ui/ios/GlasmioDemoPage.kt`。
   - 面板模板读 `LocalBlurBackdrop`，没宿主会直接抛 `Blur glass must be hosted by the app backdrop provider`。**第一次修法（错误）：**`GlasmioBackdropProvider(backdrop)` + 根节点 `Modifier.layerBackdrop` 把含玻璃控件的整页录进采样层 → 玻璃采样到自己、每帧递归重绘，表现是页面进不去 / 黑屏且**没有崩溃日志**（不是异常，崩溃处理器抓不到）。**改后：**按官方 `GlasmioBackdropHost(sampledColor = groupedBackground)`，采样层只放一块纯色，页面内容全部画在 `overlayContent` 里，玻璃件永远不在被采样的那一层。用 Glasmio 的 `GlasmioCard` / `GlasmioSlider` / `GlasmioAdaptiveSlider` / `GlasmioGroupedList` + `GlasmioListRow` + `GlasmioSwitch` / `GlasmioBottomSheet` 摆出四类基础件，壳暂时仍是 Miuix `ScrollPage`；只做观感验证，定了再往正式二级页铺。

### 2026-12-12 傍晚追加（滑杆形态 / 玻璃浓度 / 下拉组件）

1. **滑杆统一「标题在卡外、滑杆裸放」**：改前 `SliderInputPreference` 把标题和滑杆一起塞进 `SectionCard`（主题页玻璃效果、界面设置监控时长 / 崩溃次数 / 崩溃阈值、设置页导出压缩等级），一行标题加一条滑杆就把卡撑得很高。改后新增 `BareSliderPreference`（`ui/components/SliderInput.kt`）：标题行（左侧标题 + 右侧数值，28dp 缩进）画在卡片外，滑杆以 `showTitle = false`、`insideMargin = 16dp` 裸放，上述 5 处全部换用它，原来的 `SectionCard` 只留真正的列表行。
2. **玻璃浓度改成参考图形态**：改前是普通滑杆行；改后 `GlassDiffusionControl`（`UiSettingsPage.kt`）= 标题 + 一行「空心方块 · 滑杆 · 实心方块」+ 一句说明。滑杆用 `GlasmioSlider` 并局部包 `GlasmioTheme` 取它的配色；两个方块是自绘 `GlassGlyph`（空心 = 透明、实心 = 着色）。
   - `GlasmioSlider` 在 0.1.6 制品里直接读 `LocalGlassBackdrop`（不像本地源码那样有 `emptyBackdrop()` 回退），miuix 页面里没有宿主 → 一展开「玻璃浓度」就抛 `Glass controls must be hosted by GlasmioBackdropHost or GlasmioBackdropProvider`。**改后：**滑杆那一行外面包 `GlasmioBackdropHost(sampledColor = colors.groupedBackground)`（官方注释里专指「滚动内容里的控件」，采样固定纯色、不采页面内容，不会递归），并用 `Modifier.height(40.dp)` 把宿主钉死——`LazyColumn` 项的高度约束是无限的，采样层 `fillMaxSize` 会被量成 0 高、滑块取不到色。
3. **基础组件预览加下拉菜单**：`GlasmioDemoPage` 新增「下拉菜单」一组，`GlasmioMenu` + `GlasmioMenuItem(checked = …)`，点行从行上方弹出、选中项带勾。注意 Maven 上的 0.1.6 制品比本地源码旧，没有 `reserveCheckmarkSpace` 参数，按制品写。

### 2026-12-12 夜间追加（iOS 风格页面全面改造）

1. **基础层 `ui/ios/IosPage.kt`**：`IosPage`（官方 `GlasmioPinnedListPage`：折叠大标题 + 玻璃返回键 + 顶栏动作 + `LazyListScope` 内容）、`IosGroup`（可选小标题 + `GlasmioGroupedList` + 脚注）、`IosRow` / `IosSwitchRow` / `IosValueRow` / `IosActionRow`、`IosMenuRow`（`GlasmioMenu` 下拉）、`IosSliderRow`（卡外标题 + `GlasmioSlider`）、`IosGlassScope`（纯色 canvas backdrop 兜底）。
2. **关键坑**：`GlasmioSwitch` / `GlasmioSlider` / `GlasmioCard` / `GlasmioMenu` 都会读 `LocalGlassBackdrop`，默认实现直接 `error(...)`。官方 `GlasmioPinnedListPage` 自带页面级宿主；一级页与自绘区域没有，必须套 `IosGlassScope`（`rememberCanvasBackdrop(groupedBackground)`，纯色、不采页面内容，不会递归）。`IosGroup` 内部已自动包一层，所以组内控件无需再管。
3. **滑杆高度**：`GlasmioSlider` 自身 `.height(40.dp)`，但放在 `LazyColumn` 项里时宿主高度约束无限，采样层 `fillMaxSize` 会量成 0 高、滑块透明；`IosSliderRow` 固定 `height(40.dp)` 解决。
4. **已改造页面**：`SettingsPage`（语言/压缩等级/运行/接口/关于/开发者）、`DebugPage`（新文件 `IosDebugPage.kt`）、`McpPage`、`UiSettingsPage`（主题）、`InterfaceSettingsPage`（配置）、`AboutPage`、`ThirdPartyLicensesPage`、`ConfigPage`、`DonatePage`；一级页 `HomePage` / `MainPage` 的「文件 / 设备」组换成 `IosGroup`，状态卡与日志区保持原实现。
5. **模式**：miuix 风格一律走原分支（`if (主题 == iOS) { iOS 版; return }`），两套并存；原实现不动。
6. **暂未改造**：`CachePage`（底部删除条依赖 `ScrollPage.overlay`）、`AppLogPage`（纯日志文本）、`PortingReferencePage`、`VolumeTest` / `OobePage`（引导流程独立骨架）。

### 2026-12-12 夜间追加二（左右留白与持久化避让，未提交）

1. **一级页卡片左右贴边**：改前 iOS 一级页（系统界面 / 组件 / 设置）走项目 `ScrollPage`，它的 `LazyColumn` 没有横向 `contentPadding`；`IosGroup` 里只有 `GlasmioGroupedList` 的行内 16dp，卡片背景直接顶到屏幕左右边缘，只有文字缩进。二级页因为 `GlasmioPinnedListPage` 自带 `horizontalContentPadding = 16dp` 所以正常 → 一级页与二级页、以及与 16dp 的大标题都不齐。
   - **改后**：`IosPage.kt` 新增 `LocalIosPageHasHorizontalInset`（默认 `false`，`IosPage` 提供 `true`）。`IosGroup` / `IosSliderRow` / `IosFootnote` 读到 `false` 时自己补 16dp 横向留白，读到 `true` 时不再补（二级页不会变成 32dp）。组标题与脚注原本的 4dp 去掉，改成与卡片左沿对齐；滑杆标题的 4dp 同理。一级页共用的状态卡与 root 提示卡按 `iosStyle` 走 16dp（miuix 仍是 12dp）。
   - `GlassDiffusionControl` 原本固定 16dp，在二级页里叠加成 32dp、比卡片还窄；改后同样读这个 local，二级页里不再补。
2. **右上角按钮随状态栏上跳**：改前 iOS 外壳顶栏（`App.kt`）用 `Modifier.statusBarsPadding()`（可见性感知），进多任务 / 状态栏临时隐藏时顶部 inset 归零，界面页右上角的重启 + 设置按钮组整体上跳。改后换 `Modifier.stableStatusBarsPadding()`（`statusBarsIgnoringVisibility`），和底栏、大标题用同一套持久化口径，顶栏与模糊层高度都不再跟着系统栏显隐变。


### 2026-12-12 夜间追加三（分组标题 / 开发者标题 / 下拉菜单宽度，未提交）

1. **分组标题换成官方样式**：改前 `IosGroup` 的组标题是自写的 `IosTypography.footnote` + 次级灰，字号明显比基础组件页的 `GlasmioSectionTitle` 小一圈，设置页「运行 / 接口 / 关于」看着像一行小灰字而不是系统设置的组标题。改后直接用官方 `GlasmioSectionTitle`（body / 590 / 次级灰、自带 16dp 缩进、top 8 + bottom 6）；一级页外层已经补过 16dp，标题加 `offset(x = -16.dp)` 抵消，二级页（`LocalIosPageHasHorizontalInset = true`）不再抵消，两种页面都与卡片左沿对齐。
2. **开发者选项补标题**：设置页最下方原来是一个无标题分组，现在与其他三组一致，`IosGroup(title = 开发者选项)`。
3. **下拉菜单铺满整行**：改前 `GlasmioMenu` 默认 `PopupMenuWidth = 238.dp` 且贴锚点右沿展开，选择行本身是整卡宽，视觉上只有右边一截往下拉。改后 `IosMenuRow`（以及 `GlasmioDemoPage` 的示例）用 `onSizeChanged` 记录锚点行宽，`menuWidth = 行宽` + `alignToAnchorStart = true`，菜单与卡片同宽、从左沿展开。制品 0.1.6 里这两个参数都在（`javap` 核对过）。

### 2026-12-12 夜间追加四（一级页标题 / 下拉展开源 / 关于页 / 顶栏材质与调参，未提交）

1. **一级页组标题对齐**：上一版给一级页的 `GlasmioSectionTitle` 加了 `offset(x = -16.dp)`，把它拉到卡片左沿（16dp），而二级页是 32dp（卡片左沿 + 16dp），两边不一致。iOS 的组标题本来就该和卡片内文字同一条竖线，改后删掉 offset，一级页 = 外层 16 + 标题自带 16 = 32dp，与二级页完全一致。
2. **下拉菜单展开源**：改前 `GlasmioMenu` 以整行作为 morph 源，展开/收起时整张卡被拉伸又压回；上一版误判成「菜单太窄」，把菜单改成整卡宽，方向反了。改后 `IosMenuRow` 自己画右侧值文本（`trailing`），用 `onGloballyPositioned` 拿它的窗口 `Rect` 传给 `externalAnchorBounds`，菜单只从「内测 / 正式版」这一截展开；`trailing` 非空时 `GlasmioListRow` 也不再画右侧箭头。`GlasmioDemoPage` 的示例同步。
3. **关于页两行**：开发者行 `subtitle = 开发者` → `detail = 开发者`（右侧，与「代码与文档协助」同列），`showDisclosure = false` 去箭头，仍可点开平台选择；应用版本行版本号同样挪到 `detail`、去箭头，并且去掉打开 GitHub 的点击——版本号是只读信息。`IosRow` 为此新增 `showDisclosure` 参数（默认值与官方一致：`onClick != null && trailing == null`）。
4. **顶栏按钮材质**：iOS 外壳顶栏 `IosTopBar` 原来直接把 `GlasmioToolbarActionGroup` 放进自绘 `Row`，没提供 `LocalGlassSurfaceStyle`，`GlasmioIconButton` 落到默认 `Standard` 材质，按压表现和 Miuix 液态钮一样。改后按官方 `GlasmioTopBar` 的做法包一层 `LocalGlassSurfaceBrightness = 1f` + `LocalGlassSurfaceStyle = Navigation` + `LocalContentColor`，按钮走导航玻璃材质，合并/分离与按压才是 Glasmio 那套。
5. **顶栏按钮调参（调试页）**：新增 `ui/ios/IosTopBarTuning.kt`（`buttonSize / iconSize / trailingPadding / verticalOffset`，Compose 状态、实时生效、不持久化）。`IosTopBar` 的右边距与上下偏移、`App.kt` 三个 `GlasmioIconButton` 的 `size`、四处图标的 `Modifier.size` 全部读这套值。`IosDebugPage` 新增「顶栏按钮」组：四个滑杆 + 「导出 JSON」（点一下复制到剪贴板并 toast 出 JSON）+「恢复默认值」。

### 2026-12-12 夜间追加五（滑杆回卡片 / 返回键换 miuix 资源，未提交）

1. **滑杆加回卡片（miuix）**：`BareSliderPreference`（标题在卡外、滑杆裸放）改名 `CardSliderPreference`，内部改为 `SectionCard { SliderInputPreference(...) }`——标题、当前值、滑杆重新落在同一张卡里。调用点（设置页压缩等级、界面设置页监控时长 / 崩溃次数 / 崩溃阈值、主题页模糊强度）只改函数名，行为参数不变。
2. **滑杆加回卡片（iOS）**：`IosSliderRow` 从「标题行 + 裸滑杆」改成 `IosGroup { Column(标题行 + 滑杆) }`，卡片圆角与底色由 `GlasmioGroupedList` 统一负责；卡内 16dp 内缩与 `GlasmioListRow` 的文字缩进一致。一级页（`LocalIosPageHasHorizontalInset = false`）由 `IosGroup` 自己补外层 16dp，二级页不重复补。
3. **玻璃浓度控件**：`GlassDiffusionControl` 原来是「SmallTitle + 裸滑杆 + 说明」，现在 iOS 下用 `GlasmioSectionTitle` + `IosGroup`、miuix 下用 `SmallTitle` + `SectionCard`，滑杆与说明进卡；说明文字在 iOS 下换成 `IosTypography.footnote` + Glasmio 次级色。
4. **返回键换 miuix 资源与尺寸**：改前 `IosPage` 直接用 `GlasmioPinnedListPage`，返回键是它内部写死的 `GlasmioIconButton` + `SfSymbol.ChevronBack`（细线、默认 44dp）。改后 `IosPage` 不再用 `GlasmioPinnedListPage`，改为用公开的 `GlasmioPageBody` + `GlasmioTopBar` 自己拼骨架（折叠曲线 `rememberGlasmioHeaderCollapseState`、滚动边缘 `rememberGlasmioHeaderScrollEdgeState`、`rememberLayerBackdrop`、大标题 item 与原来一致），`navigation` 换成新增的 `IosBackButton`：
   - 图标固定 `R.drawable.ic_back`（与 miuix `GlassBackButton` 同一份实心厚箭头），18dp，左移 2dp 光学居中
   - 圆钮 42dp（miuix 同值），顶栏 54dp 行内居中后再下移 2dp，落在 miuix 的 29dp 中心线
   - 左边距 `16dp（顶栏内边距）+ 0.5dp = 16.5dp`（miuix 同值）
   - 玻璃材质仍由 `GlasmioTopBar` 的 Navigation 样式提供，与右上角动作键同一套
5. **顶部避让口径**：新骨架的顶栏与内容 padding 用 `stableStatusBarHeight()` / `stableNavigationBarHeight()`（持久化），状态栏临时隐藏时返回键与标题不跟着跳。

### 2026-12-12 夜间追加六（iOS 弹层统一居中，未提交）

1. **新增统一弹窗 `AppDialog`（`ui/ios/IosDialogs.kt`）**：一处写「标题 + 说明 + 内容 + 按钮表」，两套风格各自渲染。iOS 走 Glasmio 官方 `GlasmioAlertDialog`——屏幕居中、300dp 定宽、34dp 连续圆角、缩放淡入，1～2 个按钮并排、3 个及以上竖排；内容自动 `heightIn(320dp)` + 纵向滚动，窄卡 + 键盘弹起时不会把按钮挤出屏幕。miuix 继续用 `WindowDialog` + 文字按钮行，观感与改动前一致。弹窗是独立窗口，采不到页面 backdrop，统一用 `rememberCanvasBackdrop(分组底色)` 兜底，避免 Glasmio 的默认参数抛「必须由宿主提供」。
2. **迁移的调用点**：关于页「选择平台」、缓存页「删除缓存」、系统界面页「音量键校验」与「开始测试」、组件页「开始测试」、设置页「日志目录」、界面设置页「增强救砖警告」、滑杆「数值输入」（重置 / 取消 / 保存三键竖排）、App 根层「保存为挂载模块」「上次崩溃」「这个包不能装」、快照面板「详情 / 重命名 / 删除」「打包中」。原来包在 `if (showXxx)` 里的弹窗改成常驻调用 + `visible`，iOS 的退出动画才不会被组合移除截断。
3. **`MiuixDialog` 与等待框**：根层「需要 ROOT 权限」在 iOS 下改走 `AppDialog`，miuix 仍用自绘玻璃；「复制 APK」等待框 iOS 下换成无按钮的居中弹窗（只有进度圈 + 文案），不可返回 / 不可点外关闭。
4. **底部面板两套并存**：`GlassSheet` 增加 `iosHeader` 与 iOS 分支，iOS 走 Glasmio 官方 `GlasmioBottomSheet`（grabber + 34dp 圆角 + 背景采样），miuix 仍是官方的 `GlassBottomSheet`（渐进模糊 + 液态玻璃标题行）。新增 `IosSheetHeader`（标题 + Glasmio 玻璃圆钮 + 常驻 `GlasmioSearchBar`），快照面板与救援选包面板各自传入；这两个面板按「列表型保留底部面板」处理，不做居中。

### 2026-12-12 夜间追加七（玻璃浓度去赘述 / 滑杆背景 / 莫奈取色，未提交）

1. **玻璃浓度去掉说明文本**：改前滑杆下面还有一句「“透明”更通透，“色调”可增加不透明度……」，卡里多一行解释，和同页的模糊强度卡也不对称。改后只留「玻璃浓度」标题行 + 滑杆（两端仍是空心 / 实心方块图示），标题按 `IosSliderRow` 的形态放进卡内。
2. **滑杆区域背景异常**：改前滑杆外面套了一个 40dp 高的 `GlasmioBackdropHost(sampledColor = groupedBackground)`，这个宿主会在自己范围内 `background()` 铺一层不透明页面底色，画在卡片（`elevatedBackground`）上就是一块颜色不同的矩形。改后删掉这层宿主，滑杆直接放进 `IosGroup`，采样源用分组自带的 `IosGlassScope`（`rememberCanvasBackdrop`，只做采样、不铺底色）——与 `GlasmioDemoPage` 的形态一致。顺带删掉 miuix 分支与 `pageInset` 判断：该控件只在 iOS 下渲染。
3. **iOS 色板接上莫奈取色**：改前 `GlasmioTheme` 只传 `isDark`，iOS 页面永远是固定的 `#F2F2F6` / 白，开了莫奈取色也只有 miuix 页面变色。改后新增 `ui/ios/IosGlassColors.kt` 的 `rememberIosGlassColors(isDark)`：莫奈关闭时返回 `defaultGlassColors(isDark)`（原样 iOS 灰白），莫奈开启时用 `MiuixTheme.colorScheme` 重建 `GlassColors`——页面底 `surface`、卡片 `surfaceContainer`、正文 `onSurface`、次级 `onSurfaceVariantSummary`、分隔线 `dividerLine`、强调色 `primary`、危险色 `error`。
   - `MainActivity` 把它传给 `GlasmioTheme(colors = …)`，同时用 accent 生成配套 `colorScheme`（`glasmioColorScheme(isDark, accent)`），Material 侧的 primary 与玻璃面的强调色一致。
   - `GlasmioDemoPage` 的内层 `GlasmioTheme` 同步传入同一份色板；主题页 `GlassDiffusionControl` 里那层只为取配色的内层 `GlasmioTheme` 一并删掉（外层已提供，且它会把莫奈色板重置回 iOS 默认）。

### 2026-12-12 夜间追加八（按钮材质 / 卡片合并 / 快照面板 / 下拉栏，未提交）

1. **开始测试按钮对齐底栏**：改前 `ActionCard` 走 miuix 的 `glassCapsule` / `frostedCapsule`（kyant 采样），iOS 底栏却是 `GlasmioNavigationBar`，两块玻璃不是同一套材质。改后 iOS 分支直接用 `GlasmioButton`（Large / 玻璃胶囊，文字强调色，「停止」用危险色），采样源用 `rememberCanvasBackdrop(groupedBackground)` 兜底（一级页没有页面级 Glasmio 宿主）。
2. **配置页「全局常驻救砖」四张卡合成一张**：`IosSliderRow` 新增 `grouped = false`（不再自己套 `IosGroup`）与 `showTopSeparator`（卡内顶部补 0.5dp 分隔线）；守护时长 / 监控时长 / 崩溃次数三条滑杆跟两个开关一起放进同一张 `IosGroup`。
3. **实时代码块背景对齐 iOS 卡片**：主页与组件页的状态卡（日志区就在里面）在 iOS 下用 `CardDefaults.defaultColors(color = LocalGlassColors.elevatedBackground)`，root 提示卡同样处理；miuix 仍是 `surfaceContainer`。
4. **一级页卡片间距**：`IosGroup` 在 `LocalIosPageHasHorizontalInset = false` 时上下各补 5dp（相邻卡 10dp），二级页（`IosPage` 的 `spacedBy(10.dp)`）不再重复补。
5. **主题页隐藏无效开关**：iOS 底栏固定是 `GlasmioNavigationBar`，「iOS 底栏」「底栏折射」两个开关没有实际效果，iOS 分支整组删除（miuix 分支保留）。
6. **弹窗输入框换 iOS 样式**：新增 `ui/ios/AppInputs.kt` 的 `AppFieldGroup` / `AppTextField`——iOS 下走 `GlasmioAlertFieldGroup` + `GlasmioAlertTextField`（26dp 圆角、半透明底、52dp 行高），miuix 仍是原 `TextField`。替换保存为挂载模块（5 个字段）、日志目录手填、滑杆数值输入、MCP 自定义端口 / 令牌。
7. **日志目录路径折叠**：`ui/util/PathLabel.kt` 的 `compactPathLabel` 只保留最后一级，前面用「…」，避免右侧文本把标题顶掉。
8. **下拉栏对齐示例**：`IosMenuRow` 从「自绘值文本 + 窗口坐标当锚点」改成官方 `GlasmioPopUpButton`（值 + 上下箭头，点它从这一截展开），与示例页 `Menus › Pop-up Button` 一致；行本身不再整行可点。
9. **快照面板标题行**：`IosSheetHeader` 改用官方 `GlasmioSheetTopToolbar`（标题 + 右侧圆钮，位置对齐示例 `Sheets › Sheet`），新增 `onClose`；快照面板只留「＋（记录快照）」和右上角的叉，搜索与长按加号入口收掉。进入多选改为长按列表任意一条（`SnapshotRow` 用 `combinedClickable`，长按后顺手选中该条）；关闭面板时一并退出多选。

### 2026-12-12 夜间追加九（玻璃采样 / 显隐动画 / 下拉箭头 / 风格命名，未提交）

1. **开始测试按钮接真采样源**：改前 `ActionCard` 的 iOS 分支用 `rememberCanvasBackdrop(groupedBackground)` 兜底——纯色画布模糊后还是纯色，看着是实心胶囊，「玻璃浓度」也看不出来。改后新增 `ui/ios/KyantBackdropAdapter.kt`，把 `ScrollPage` 传下来的 kyant `Backdrop`（录的是列表内容，操作条画在录制层之外，不会自采样）包成 Glasmio 的 `Backdrop`，`GlasmioButton` 直接采页面内容；拿不到时才退回画布。
2. **iOS 条件显隐统一补动画**：配置页（开机记录日志 / 开机启动救砖 / 全局常驻救砖整卡 / 每次重启记录日志 / 守护时长 / 屏蔽系统救援 / 崩溃阈值）、主题页（种子色 / 调色风格 / 色彩规范）、组件页与系统界面页的 root 提示卡、设备信息卡、MCP 的令牌组、关于页的 App / 模块更新卡，全部从裸 `if` 改成 `AnimatedVisibility`（fadeIn + expandVertically / fadeOut + shrinkVertically）；LazyColumn 里原本 `if (cond) { item { … } }` 的改成 item 常驻、内容做动画。
3. **iOS 重启确认动画复刻 HyperOS**：改前 `App.kt` 顶栏重启键用 `Crossfade` 切图标，两段式确认的勾只是原地淡入，像硬切。改后新增 `IosKillConfirmIcon`，照 `SystemUiKillPill` 的时序：图标缩小 + 糊掉淡出（0.55 / 9dp→11dp）、透明度降到 30% 时勾从 0.45 反相放大出现，退回时反向播放。
4. **UI 风格选项改名**：`listOf("miuix", "iOS")` → `listOf("HyperOS", "iOS")`（主题页菜单与 HyperOS 分支的下拉各一处），索引不动。
5. **iOS 下只留玻璃浓度**：iOS 主题页删掉「模糊强度」滑杆（该值只作用于 HyperOS 玻璃），保留「玻璃浓度」。
6. **去掉列表右侧箭头**：`IosRow` 的 `showDisclosure` 默认由 `onClick != null && trailing == null` 改为 `false`，整份 iOS 列表不再画「›」，点击行为不变。
7. **Pop-up Button 双箭头**：官方 `GlasmioPopUpButton` 用 SF Symbol 的 `chevron.up.chevron.down` 单字形，本项目字体只渲出一个。`IosMenuRow` 改为自绘 `UpDownChevrons`（10 × 14dp，两个 1.4dp 圆头 chevron），菜单仍走官方 `GlasmioMenu`，展开位置与动画不变。

### 2026-12-12 夜间追加十（缓存占用 / 下拉箭头 / 关于页 / 弹窗高度 / sheet，未提交）

1. **设置页显示缓存占用**：改前「缓存大小」只有标题，右侧空着。改后进页面扫一次 `Logcat.stageFiles()`，用 `Module.fmtSize` 折成 `12.3 MB` 挂在右侧（iOS 走 `IosRow.detail`，HyperOS 走 `ArrowPreference.summary`）。
2. **下拉栏双箭头的实现换回官方件**：上一版自绘 `UpDownChevrons` 与示例仍有偏差。改后 `IosMenuRow` 直接用 `GlasmioPopUpButton`，并在 `HyperMountIcons` 的 resolver 里补 `chevron.up.chevron.down` → 18×18dp 画布（内容宽 9.2dp，两枚 1.6dp 圆头 chevron）。`.sfc` 被剥离时不再退回 Material 单箭头，位置、间距与示例 `Menus › Pop-up Button` 一致。
3. **关于页 iOS 配色**：`AboutLogo` 新增 `iosStyle`——图标与「HyperMount」不再走 `textureBlur` 流光，直接取 `LocalGlassColors.content`（莫奈开启时就是主题正文色）；版本号取 `secondaryContent`。
4. **关于页开发者行点不开弹窗**：改前 `AppDialog` 写在 iOS 分支 `return` 之后，永远不会组合。改后把「选择平台」整块移到分支判断之前，两种风格都能弹（iOS 居中 alert，HyperOS 仍是 `WindowDialog`）。
5. **弹窗内容不再被高度截断**：`AppDialog` 的 iOS 正文去掉 `heightIn(max = 320.dp)`，只保留 `verticalScroll`。保存为挂载模块（5 个字段 + 保留 system.prop）最底部那行不再被切掉。
6. **iOS 底部面板对齐示例**：
   - `GlasmioBottomSheet` 补 `skipPartiallyExpanded = false`（两段式：先半屏、上滑撑满），`topBarBlurProgress` 按内容滚动 32dp 渐显，顶栏有模糊了；
   - `IosSheetHeader` 的主操作（记录快照 ＋）挪到 `navigation` 槽（左上角），关闭叉固定右上角；`RescuePickSheet` 的关闭也从左上改成右上；
   - 两颗圆钮加 `holdNoScroll()`（`detectDragGestures` 消费位移、不消费点击），按住拖动时面板不再跟着动。

### 2026-12-12 夜间追加十一（下拉箭头回退，未提交）

1. **下拉栏右侧又只剩一个箭头**：改前 `LocalGlasmioIconResolver` 只包在底栏的 `GlasmioNavigationBar` 外面，页面里的列表行不在作用域内，`GlasmioPopUpButton` 的 `chevron.up.chevron.down` 落到库自带的 Material 兜底（`startsWith("chevron.up")` → 单箭头 `KeyboardArrowUp`）。改后把 resolver 提到 `App.kt` 最外层的 `CompositionLocalProvider`（与 `LocalGlassBackdrop` 同级），底栏、列表行、下拉按钮、弹层共用一份；底栏那层只留 `IosGlassBackdrop`。
2. **矢量画布改成 14 × 18**：PopUpButton 给图标槽的约束是 `size(width = 14.dp, height = 18.dp)`，Icon 按内在尺寸等比缩放，18 方形画布会被压成 14 见方、内容只剩 7.2dp 宽。改后 `ChevronUpDown` 的 `defaultWidth/Height` 与 viewport 都取 14 × 18，内容宽 9.2dp 居中，1:1 落进槽里。
3. **双箭头中间留缝**：改前上 chevron 尾端 8.2、下 chevron 尾端 9.8，只差 1.6，正好被 1.6dp 的圆头描边吃掉，看着是一根连着的折线。改后上下尾端改到 7.2 / 10.8（相距 3.6，减掉两侧各 0.8 圆头，可见缝约 2dp），整组 2.6～15.4、中心仍在 18 高的正中。
4. **组件预览页的 sheet 对齐示例**：改前 `GlasmioDemoPage` 的底部面板只有标题 + 两行、`fitContent = true`，既没有顶栏工具栏也没有模糊，和官方 `Sheets › Sheet` 差一截。改后照示例铺：
   - `skipPartiallyExpanded = false`（两段式：半屏 → 上滑撑满）；
   - `topBar` 换成 `GlasmioSheetTopToolbar`，右上角 `GlasmioSheetToolbarButton` 关叉；
   - `topBarBlurProgress` 接 `rememberGlasmioHeaderScrollEdge(sheetListState)`，内容滚到标题行下面时模糊渐显；
   - 内容换成 `LazyColumn`（制品里没有示例的 `GlasmioSheetCardList`），两组卡片、20 行列表，`contentPadding` 用 `LocalGlasmioSheetContentPadding` 让首项避开顶栏。


### 2026-12-12 体积排查（未改产物逻辑）

1. **debug 从 50MB 涨到 94MB 的来源**：联网拉依赖后跑通 release（R8 + minify + shrinkResources），`app-release.apk` 只有 **9.13 MB**（dex 5.71 / lib 2.93 / res 0.24 / assets 0.02），debug 是 **94 MB**（dex 82.8 / lib 2.9 / res 2.6）。差额几乎全在 dex：debug 不跑 R8，且 dex 在 APK 里是 store（不压缩）。
2. **13.7MB 的 Material 图标不是我们引入的**：app 源码里 `material.icons` 0 处引用；是 `glasmio-icons:0.1.6` 的 `MaterialGlasmioIconResolver` 兜底 import 了 60 多个 `Icons.Default.*`（含只在 extended 里的 `AddToPhotos` / `ChevronLeft` / `SwapVert`），把整个 `material-icons-extended:1.7.8`（23,529 类）拖进 debug 包。直接 exclude 会让 Glasmio 里所有未接管的 SF Symbol 名字兜底时 `NoClassDefFoundError`，除非把它的图标名全部指到我们自己的 resolver。release 经 R8 + 混淆后这些类大部分被删，不影响正式包。
3. **167MB 是增量打包残留**：那次 APK 的条目数据只占 93.6MB，central directory 却落在 167MB 处，中间约 74MB 是上一次构建留下的旧条目。删掉 `app-debug.apk` 后重新 assemble 立刻回到 94MB。结论：每次打包前先删旧 APK，不要直接覆盖。

### 2026-12-12 夜间追加十二（iOS 关于页更新卡，未提交）

1. **iOS 风格下更新卡仍是 miuix 材质**：改前 iOS 分支（提前 `return` 那段）的两张更新卡直接复用 [UpdateCard]（`FrostedCard` + `MiuixText` + miuix `Button`），在 iOS 玻璃风格里显得突兀。改后新增 `IosUpdateCard`：`IosGlassScope` + `GlasmioCard` 做玻璃卡，按钮换 `GlasmioButtonSize.Large` 的 `GlasmioButton`，文字换 Material3 `Text` + `IosTypography` + `LocalGlassColors`（accent / content / secondaryContent）；状态机（说明→探测→下载进度→安装/打开）与失败/待安装/已保存整卡点击逻辑与原卡一一对应，进度填充动画保留。HyperOS 分支仍走原 `UpdateCard`，不改。

### 2026-12-12 CI：模块无更新时不再覆盖 Gitee 模块附件（未提交）

1. **改前**：内测 `build-internal.yml` 打完包后调用 `sync-gitee.yml`，后者固定「删掉 Gitee 同名 release 再重建」，把 GitHub release 上所有资产（含为保链接而保留的上一版模块包）无条件全量重传。模块端明明没更新，Gitee 上的模块附件也被删了又传，App 内测通道反复收到模块更新提示；且旧 release 删失败时同 tag 新建会撞车（之前那次 CI 失败的根因）。
2. **改后**：`build-internal.yml` 的 build job 暴露 `sync_module` output（`target != '1' && module_changed != '0'`），传给 sync-gitee。`sync-gitee.yml` 不再删整个 release，改为复用同名 release（存在 PATCH 元信息、不存在才 POST），附件按名覆盖：先拉现有附件列表，同名先删再传。`sync_module=false` 时模块包既不删也不传、Gitee 上那份原样保留；其余资产（APK）照常覆盖。`replace` 入参保留兼容调用方但已无删除逻辑。正式版调用不传该参数（默认 true），行为不变。

### 2026-12-12 夜间追加十三（iOS 更新卡进度态玻璃化）

1. **iOS 更新卡点击后进度条露馅**：改前 `IosUpdateCard` 的 idle / 安装 / 重试 / 打开态都是 `GlasmioButton` 玻璃胶囊，唯独 `Probing`/`Downloading` 态的 `IosUpdateProgress` 是自绘普通色块（`Box` + `g2Shape(16.dp)` + 半透明 accent），观感与 miuix 那套进度条一致，点「下载」后在 iOS 风格里突然变回 HyperOS 观感。改后 `IosUpdateProgress` 用 `GlassSurface(shape = Capsule())` 做外壳，高度取 `GlasmioButtonDefaults.LargeHeight`（50dp）与 idle 按钮精确一致，内部进度填充同样裁成 `Capsule`、按 `fillMaxWidth(progress)` 从左铺、百分比居中。进度态与按钮态共用同一套玻璃材质和形状，不再露馅。`Capsule` 来自 `com.kyant.shapes`（不是 glasmio.glass 包）。HyperOS 分支原样不动。

### 2026-12-12 CI：修复内测 Gitee 同步未触发

1. **改前**：`sync-gitee.yml` 的 `sync_module` 入参定义为 `type: boolean`，`build-internal.yml` 把 build job 的 `sync_module` output 传进去。只打 App 时该 output 求值为 `false`，GitHub 评估 reusable workflow 入参时报 `Unexpected value 'false'`，整个 `sync-gitee` job 在初始化阶段就失败、根本没创建，内测 release 附件/tag 没同步到 Gitee（但内测包本身已发到 GitHub，代码镜像 `Mirror main to Gitee` 不受影响仍是 success）。注意这和上传超时 `--max-time 720→1200` 无关——超时只在上传步骤内生效，job 都没起来时根本走不到。
2. **改后**：`sync_module` 入参改为 `type: string`、默认值 `'true'`；output 求值出的字符串 `'false'`/`'true'` 正常传入，脚本里 `$SYNC_MODULE != "true"` 的字符串比较原样兼容。正式版调用不传该参数走默认 `'true'`，行为不变。

### 2026-12-12 夜间追加十四（二级页下拉双箭头）

1. **二级页下拉仍只有一个箭头**：改前 `LocalGlasmioIconResolver` 的 `CompositionLocalProvider` 只包在 `MainScaffold`（主页）内部，二级页是 `NavDisplay` 的其他 entry、不在这层作用域里，`IosMenuRow` 的 `GlasmioPopUpButton` 拿不到 `chevron.up.chevron.down` 的自绘映射，退回 Material 单箭头（主页因在作用域内已是双箭头）。改后把 resolver 提升到 `App()` 顶层、包住整个 `Box { NavDisplay + OverlayHostLayer }`，主页与所有二级页共用同一份映射；删掉 `MainScaffold` 里重复的 resolver 注入（三个图标变量仍留给底栏 `navItems` 用）。映射逻辑与图标都没变，主页零回归。

### 2026-12-12 夜间追加十五（Gitee release 查询接口用错）

1. **同步依旧失败，`Create or update Gitee release` 报 400「该标签已经存在发行版」**：改前 `sync-gitee.yml` 查同名 release 用 `GET /tags/${TAG}`——Gitee 这个接口返回 tag 对象、**没有 release 的 id**，且本项目仓库可能压根没打 git tag（实测 `/tags/internal` 返回 404 HTML），于是 `RID` 恒为空 → 误判「没有 release」走 POST 新建 → 撞标签已存在 → 400，`Upload assets` 被跳过。该 bug 是上一批把「删整个 release 重建」改成「复用 release + PATCH」时引入的，从 `Build Internal #47` 起同步从没成功过（#47 还叠了 `sync_module` 类型问题，#48/#49 纯是这个）。改后用 `GET /releases` 列表按 `tag_name` 精确匹配拿 id、带翻页：实测 `/releases` 返回 `internal` 的 id=1442989，匹配逻辑本地验证 `internal`→1442989、不存在→空（走新建）。YAML、bash 语法、`run` 块嵌入的 python（改单行避免顶格破坏 YAML）均已校验。
2. **模块日志**：CI 配置修复按规约不进 `update.md`。

### 2026-12-13 追加十六（Gitee 模块包落后致国内校验失败 + 内测发布流简化）

1. **Gitee 模块包落后，国内用户下载后校验失败**：实测两端 `update-internal.json` 一致（`moduleVersionName=1.6.1-debug.52`、`moduleSha256=fe9a959…`），GitHub release 上的模块包也是 debug.52/fe9a959（自洽），但 Gitee release 上的附件是 **debug.48/1c97d608**——国内用户从 Gitee 拉到清单（期望 fe9a959）、下载到旧包（实际 1c97d608），`Downloader.kt` 按 `moduleSha256` 校验必然失败、删包报错。
   - 根因：`sync-gitee.yml` 的 `Push code and tags` **无条件**推清单，而 `Upload assets` 在 `sync_module=false` 时**跳过**模块包；`sync_module` 只看「本次构建模块源码有没有变」，不看「Gitee 现有包是否匹配清单摘要」。之前 Gitee 同步失败那批（release 400）把包卡在 debug.48，之后每轮「模块无更新」都继续跳过 → 包永远追不上清单，且不会自愈。
   - 改后 `Upload assets` 不再读 `sync_module`：下载 Gitee 现有同名包算 sha256，与本次要传的比——一致就跳过（不重传、不触发更新提示），不一致就覆盖（自愈掉队）。下载走固定公开 URL `${gitee_dl}/${name}`（已验证可直接 curl、无需 token），不依赖 API 的 `browser_download_url` 字段。`sync_module` 入参保留定义但标注废弃（兼容 `release.yml` 调用方），`SYNC_MODULE` env 移除。
2. **内测发布流「删 release 重建」其实是伪需求**：代码注释声称删重建是为刷新 `created_at` 让 `internal` 排发布页最顶，但实测 `internal` 的 `created_at` 钉在 11-09（首次创建）、`published_at` 才是每轮重建时间，一直排第 3 被正式版压着。查 GitHub 官方文档确认：`created_at` 跟着 tag 指向的 commit 走、create/PATCH release 都不能设置它，release 列表无排序参数，`make_latest` 对 prerelease 无效——**删重建从来没实现置顶**。改后 `build-internal.yml` 的「发布内测 prerelease」步骤：release 存在就 `gh release edit` 更新标题/说明（不碰资产、不删 tag），不存在才 `create`；只 `upload --clobber` 本次真正打了的那一侧资产，另一侧原样留着。整段 KEEP 捞回逻辑（下载旧包→删 release→重建→传回）删除，省掉每轮 9.6MB 重传和删除到重建之间的 404 空窗。`has_apk`/`has_module` outputs 仍从 release 实际资产对账，写清单逻辑不变（模块无更新时保留旧摘要，与 release 上保留的包一致）。
3. **验证**：两个工作流 YAML + `run` 块 bash 语法均通过；用真实 debug.48/debug.52 包本地跑摘要比对，判定「不一致→覆盖」正确；确认 Gitee 公开下载 URL 可直接 curl、摘要吻合。CI 配置按规约不进 `update.md`，本地无法复现 Actions，需推上去看下一次 `Build Internal` 验证。

### 2026-12-13 追加十七（只改 CI 配置不再误打 App 包）

1. **只改 CI 配置仍打完整 App 包、刷构建号**：实测 `Build Internal #51` 触发提交 `edabe3f` 只改了 `.github/workflows/build-internal.yml`、`.github/workflows/sync-gitee.yml`、`docs/app.md`，零 App / 模块源码，但 detect 判定「改动在应用侧，只打 App」，打了完整 App 包并覆盖 Gitee App 包、刷构建号。
   - 根因：detect 把改动分三类——`module/` 归模块、纯文档归跳过、**其余一切归 App**；CI 配置（`.github/**`）落在「其余」，被当成 App 侧改动。`paths-ignore` 也只挡了 docs/dev-docs/README/LICENSE/pages.yml，没挡整个 `.github/**`。
   - 改后 `build-internal.yml` 三处：① `paths-ignore` 加 `.github/**`（纯 CI 改动 push 连 run 都不产生）；② detect 的 SITE_ONLY 跳过档加 `.github/*`（手动触发、CI+文档混合也跳过）；③ HAS 分类跳过档加 `.github/*`（CI+模块混合时只打模块、不误带 App）。注释里的「其它都归 App」改为「docs 与 CI 配置不算任何一侧」。
   - 保留边界：根 `update.md`（App 更新日志）仍算 App 侧，改它会打 App；手动触发且无任何可对比改动时仍两端都打（每夜版 `nightly` 兜底，超出本次范围）。用户选「push 和手动都跳过」指仅 CI / 文档改动这层。
2. **验证**：YAML + detect `run` 块 bash 语法通过；把判定主体抽成脚本喂 7 种改动清单模拟，只改 CI→跳过、只改 App→打 App、只改模块→打模块、CI+模块→只打模块、CI+App→打 App、两端都改→两端都打，全部符合预期。CI 配置按规约不进 `update.md`，需推上去看下一次 run 验证。

### 2026-12-13 追加十八（严格白名单判定 + 独立 detect 工作流）

> 本条覆盖追加十七的判定范围：追加十七里「根 update.md 仍算 App 侧」的边界在本批已改变——现在只有 App/模块源码改动才打，清单/日志一律不算。

1. **判定从黑名单翻成严格白名单**：用户要「改应用端才打应用端、改模块端才打模块端」。改前 detect 是「除文档/CI/模块外一律归 App」，改个 `update.json`、`scripts/`、`update.md` 都打完整 App 包。改后白名单：应用端 = `app/**` + 根级构建配置（`build.gradle.kts`/`settings.gradle.kts`/`gradle.properties`/`gradlew`/`gradlew.bat`/`gradle/**`），模块端 = `module/**`；清单、日志、脚本、CI、文档、其它根文件都不算任何一侧。`local.properties` 被 gitignore、`build/` 不跟踪，本就不会出现在 diff 里。
2. **判定逻辑抽成独立 reusable workflow `.github/workflows/detect-changes.yml`**：`workflow_call` inputs = `event`/`subject`/`force`，outputs = `should_build`/`target`/`scope`/`build_id`（构建号也从清单 +1 统一在这里算）。`build-internal.yml` 与 `nightly.yml` 都显式 `uses` 它，同一份标准。改前 nightly 有自己的 `check` job（只看「有没有新提交」的粗判断）+ build-internal 内部 detect 两层不同标准；改后 nightly 删掉 check，直接用 detect-changes 的 `should_build`/`build_id` 喂打包 job。
3. **force 穿透**：nightly 勾 force 时，顶层 detect 强制两端都打；再把 `force` 透传给 build-internal 的 workflow_call（新增 input），让 build-internal 内部的 detect 也强制两端都打——否则内层会二次判成跳过、白打一场。nightly 会判定两次但读同一份代码、同一套逻辑，结果一致；构建号以 nightly 传入的为准。
4. **验证**：三个 YAML + detect `run` 块 bash 语法通过；喂 12 种场景模拟：只改 CI/清单/脚本→跳过、只改 App/构建配置→打 App、只改模块→打模块、CI+模块→只打模块、两端都改→两端都打、force→两端都打、chore 自动提交→跳过、手动无改动→两端都打、每夜无改动→跳过，全部符合预期，build_id 统一从清单 +1。CI 配置按规约不进 `update.md`，本地无法复现 Actions，需推上去看真实 run。

### 2026-12-13 追加十九（修每夜构建 force 空串 + iOS 增强救砖不弹窗）

1. **每夜构建 schedule 触发直接失败**：上一批（追加十八）把 nightly 的 `force` 透传给 detect-changes（boolean 入参），但 schedule 事件没有 `inputs`，`$&#123;&#123; inputs.force &#125;&#125;` 求值为空串 `''`，GitHub 在「evaluate reusable workflow inputs」阶段报 `Unexpected value ''`，detect job 根本没起来（失败 run 49074955498，3 条 annotation 全指 `nightly.yml` 第 39 行）。改后两处 `force` 都写成 `$&#123;&#123; inputs.force || false &#125;&#125;`（detect 的 with 与 build-internal 的 with 各一处），空串兜底成 false；`subject` 是 string 类型、空串合法，不动。这是纯 CI 配置，不进 `update.md`。
2. **iOS 主题点增强救砖完全不弹窗**：`InterfaceSettingsPage` 是 early-return 结构——`if (uiStyle == iOS) { IosPage {…}; return }`，而警告 `AppDialog` 写在 return 之后（只在 miuix 执行路径上）。所以 iOS 下点开关 `askEnhance=true` 正常置位，但 dialog 那段代码因提前 return 从未被组合，表现为不弹窗、`enhanced` 不置位、重进就关、下面的「屏蔽系统救援」不收起 /「崩溃阈值」不展开。这一段排查先后误判过两次（「没补 dialog」「点外秒关」），靠应用内日志一锤定音：iOS 阶段（uiStyle=1）点开关有「回调 incoming=true」「已置 askEnhance=true」但零条「警告dialog组合」日志；切到澎湃OS（uiStyle=0）后 dialog 立刻组合、弹出、写入 `LOG_MODE=3`。改前 dialog 在 early return 之后；改后把 `AppDialog`（内部已按 uiStyle 分发）整体挪到主题分支之前组合，两条路径都会走到。开关回调恢复成与 miuix 一致的标准写法（日志证明回调本身没问题），临时诊断日志与 `AppLog` import 全部清理。
3. **教训**：这个页面是 early-return 而不是 if/else，找「共用代码是否在某主题下执行」不能只算括号找 else，要看 return 截断了哪段。以后往这个页面加跨主题共用的 dialog / 覆盖层，一律放在主题分支之前。
4. **验证**：`assembleDebug` BUILD SUCCESSFUL；打 debug 包交付用户实机验证 iOS 主题点增强救砖是否弹窗。`update.md` 修复段加「修复iOS增强救砖不弹窗」。

### 2026-12-13 追加二十（增强救砖弹窗收尾 + UI 规范重构）

1. **弹窗点外侧行为**：追加十九把 dialog 挪到主题分支之前后，iOS 下能弹窗了，但 `AppDialog` 默认 `dismissOnClickOutside=true`，点外侧就取消。用户要求这个警告框像澎湃OS 一样点外侧不响应、只能点「取消 / 继续开启」。改前用默认；改后只给 `InterfaceSettingsPage` 这一处警告 dialog 显式设 `dismissOnClickOutside = false`，**其余所有 dialog 保持默认点外取消，不动**（已核查全项目 17 处调用，只有这一处是二选一确认框）。`onDismissRequest`（返回键）也走复位。
2. **点取消后开关视觉仍显示开**：日志确认根因不在回调（回调 incoming=true 正常、askEnhance 正常置位），而在 `GlasmioSwitch` 是受控组件——thumb 靠点击动画滑到开位，但库内复位 `LaunchedEffect(checked, enabled, animation)` 只在 `checked` **值变化**时触发；确认前 `enhanced` 一直是 false，`checked` 没变，thumb 卡在开位，点取消后仍是开。miuix 的 `SwitchPreference` 自管复位所以没这问题。改后：新增 `enhanceResetKey` 计数，dialog 三处关闭（取消 / 确认 / dismiss）都 +1，用 `key(enhanceResetKey) { IosSwitchRow(...) }` 包住增强救砖开关强制重建，thumb 按当前 `checked` 重新初始化（取消→关、确认→开）。临时诊断日志与 `AppLog` import 全部清理。
3. **UI 规范重构**（`/workspace/.codebuddy/rules/UI.md`）：原文档通篇只讲 miuix（`ScrollPage`/`SwitchPreference`/`SteppedBottomSheet`），与"两套 UI 并存"的现状脱节。重构后：新增「两套 UI」总览与组件映射表（miuix ↔ iOS 的容器 / 行组件 / 顶栏 / 底栏 / 面板 / dialog）；修正过时内容——`SteppedBottomSheet` 全项目已不存在，统一面板是 `GlassSheet`（内部按 uiStyle 分发 miuix `GlassBottomSheet` / iOS `IosGlassSheet`），dialog 统一走 `AppDialog`（内部分发 `IosCenteredDialog` / `MiuixWindowDialog`）；新增两条硬约定——dialog 点外关闭默认 `true` 只有二选一确认框才禁、iOS 受控开关点了不改状态要用 key 重建处理 thumb 回弹；写明双实现页面 early-return 的坑（跨主题内容必须在主题分支之前组合）。自检清单同步扩成两套。文档改动不进 `update.md`。
4. **验证**：`assembleDebug` BUILD SUCCESSFUL；打 debug 包交付用户实机验证 iOS 主题点增强救砖（弹窗 / 点外不关 / 取消后开关关 / 确认后保持开且 UI 联动）。

### 2026-12-13 追加二十一（iOS顶栏按钮照demo对齐+返回键钉住+补Glasmio许可）

1. **iOS 顶栏按钮对齐 / 按压扩散**：用户要照 Glasmio demo 把二级页左上角返回键和右上角按钮对齐、按压效果一致。查证发现 `GlasmioTopBar`（`source/Glasmio/.../IosToolbars.kt:191`）**内部本来就把 navigation 与 actions 分别包进官方 `GlasmioToolbarActionGroup`**（220/287/343 行），并设 `LocalGlassSurfaceStyle = Navigation`（213 行）——官方天生左右对齐、共用按压物理与扩散高光，demo 就是这么做的。项目烂在 `IosBackButton` 自己套的 `padding(start=0.5,top=4)` + 图标 `offset(-2)` 魔数（当初为凑 miuix 坐标加的），破坏对齐还丢掉扩散。改后去掉这两个魔数，返回键做成干净的 `GlasmioIconButton`，位置和按压全交官方 group；图标仍保留 miuix 实心 `ic_back`。多数二级页没传 actions（右上角空），所以视觉上主要是返回键回归官方位。
2. **返回键不跟随预测返回右移**：MiuixDefault 转场（`source/miuix/.../NavTransitions.kt:43`）在 d≤0 时给整页施加 `translationX=(-d)*width`（往右滑出），返回键作为页面内容跟着跑。改前无抵消；改后从 miuix 的 `LocalNavTransitionScope`（NavDisplay 在 entry.Content 外层 provides，见 NavDisplay.kt:948）读 `relativeDepth`，在返回键自己的 `graphicsLayer` 里施加反向位移（d≤0 时 `d*width`，d>0 覆盖层时 `d*width*0.25`），屏幕坐标上 `页面位移 + 反向位移 = 0`，返回键钉在左上角、页面照常跟手。读取放在 graphicsLayer lambda 内逐帧生效、不触发重组。预测返回关闭时 relativeDepth 恒 0、反向位移也为 0，返回键自然不动。**此改动已在追加二十二撤回。**
3. **第三方许可证补 Glasmio**：清单 `ThirdPartyLicensesPage.kt` 的 `libraries` 加一条 Glasmio 0.1.6 / Apache-2.0 / github.com/neoruaa/Glasmio，排在 Miuix 之后（同属 UI 框架）。清单两套主题共用，一处改动两端生效。`update.md`「更改」段加「补充Glasmio开源许可」，UI 改动并入已有「改进应用UI」。
4. **验证**：`assembleDebug` BUILD SUCCESSFUL；打 debug 包交付实机验证——iOS 二级页返回键与右上角按钮对齐、按压有扩散、返回手势拖动时返回键留在左上角不跟页面跑、第三方许可证页出现 Glasmio 一条。
5. **第 2 点已撤回**：实机发现钉住返回键后，预测返回中途返回键会直接消失——返回键的视窗属于二级页，而预测返回手势进行中左上角已经交给一级页视窗，二级页上强行反向抵消位移等于把它推到已被一级页接管的区域，于是看不见了。用户判断这条"无所谓、改起来麻烦"，撤回。详见追加二十二。

### 2026-12-13 追加二十二（撤回 iOS 返回键钉住逻辑）

1. **撤回内容**：追加二十一的第 2 点（返回键不跟随预测返回右移）整段删除——`IosPage.kt` 的 `IosBackButton` 去掉 `val navScope = LocalNavTransitionScope.current` 与 `Modifier.graphicsLayer { translationX = … }` 反向位移，删 `LocalNavTransitionScope` import；`graphicsLayer` import 保留（`IosPage` 大标题折叠动画仍在用）。改前：返回键靠反向位移钉在左上角；改后：返回键作为页面内容正常跟手右移，与整页一起滑出。第 1 点「官方对齐 / 按压扩散」与第 3 点「Glasmio 许可」保留不动。
2. **规范同步**（`/workspace/.codebuddy/rules/UI.md`）：原「iOS 返回键不跟随预测返回右移」硬约定删除，改为反向提醒——返回键画在二级页视窗里，预测返回时左上角已交给一级页，反向抵消会让返回键中途消失，不要加位移；自检项同步改为「无凑坐标魔数、无反向抵消位移」。
3. **日志口径**：撤回的是本版刚引入、用户从没见到过有效态的改动，不构成用户可感知的变化，按约定不写进 `update.md`；「改进应用UI」一条已覆盖第 1 点的对齐 / 扩散改动。


### 2026-12-13 追加二十三（主页回退到有配置版，修自动回滚失效）

> 改前读 `docs/app.md` 底栏映射与追加八（edda81f）。涉及 App 端 Logcat / 主页 / 配置页 / MCP 四处。

1. **背景与定位**：用户实机发现主页（底栏「主页」= `MainPage.kt`，含配置项 / 待测组件 / 开始测试）开始测试后**自动回滚失效**，判断是「我们的增量循环」搞坏的，要求删掉增量循环、只留最基础脚本，并把参数和配置加回来。查证确认根因集中在提交 `edda81f`（12-9「界面页锁定与音量校验修复」）——那次一次性做了三件事：①引入动态延长循环（`extend_window` / `target_end` / `crash_events` / `do_recover`、`EXTEND_PER_CRASH` / `CAP_SECONDS` / `extFile` / `Poll.extended`），命中后不退出监控、崩溃一行会持续命中，靠「事件数增量 + FIRSTRC」才处理一次；②把抓取参数固定化（`DEFAULT_SECONDS` / 固定 10KB）、隐藏右上角配置入口、`pluginMode` 恒开；③**顺手修了 mksh 位置参数 bug**（裸 `@10` / `@11` 会被当成 `@{1}0` / `@{1}1`，导致 RAPK 指向错误文件、回滚永远落到预装组件）。`edda81f` 之后 `Logcat.kt` 再没被任何提交碰过。
2. **回退做法**：`Logcat.kt` 整文件 `git checkout edda81f^ --`，完整回到「配置版 + 命中即 recover 并退出的基础脚本（命中后 `return 0`、主流程 `sleep "@DUR"`）」；因后续无改动，不会丢东西。关键：**单独把第 ③ 点 mksh 修复补回**——脚本里 `FATAL_TH="@10"` → `"@{10}"`、`RAPK="@11"` → `"@{11}"` 并加注释。若连这个一起退掉，救砖包路径会读错、回滚就真的失效了。回退后 `Logcat.kt` 相对当前 HEAD 的净 diff 只有这 2 行 + 注释，等于撤销了 edda81f 对该文件的全部改动。
3. **主页 `MainPage.kt`**（后续有 b5cb01c iOS 重构，不能整文件退，手动改）：`Logcat.start` 参数 `seconds` / `sizeLimitKb` 改回 `LogConfig.seconds` / `LogConfig.sizeLimitKb`；恢复 `pluginMode` 按包名判断（补回 `tpkg` 补读 + `withContext(Dispatchers.IO)` + `packageNameOf` 调用与 `Dispatchers` / `withContext` import）；删掉 `extended` 状态字段、轮询赋值与 UI「已延长 N 秒」展示，时长行改回 `LogConfig.seconds`；恢复右上角齿轮配置入口（`onTopAction = onOpenConfig` 等四行）。
4. **配置页 `ConfigPage.kt`**：edda81f 后曾被 b5cb01c 加过 iOS 分支，整页内容被清空。恢复两条可调项——miuix 分支照旧版 `SliderInputPreference`（抓取时长 5~60 秒、日志大小判定 1~10 KB），iOS 分支新增 `IosGroup` + 两条 `IosSliderRow`（中英文文案齐）。两套主题都覆盖。`LogConfig` 的 `size_kb` 键与 coerce 随 Logcat.kt 回退自动恢复。
5. **MCP `McpTools.kt`**：`Logcat.start` 的 `sizeLimitKb` 从固定 `DEFAULT_SIZE_KB` 改回 `LogConfig.sizeLimitKb`，与主页口径一致。
6. **`update.md`**：latest「更改」段删掉被撤销的三条——`组件页增强判定改为恒开`、`抓取窗口随崩溃次数自动延长`、`日志大小判定固定 10KB`（都只在 latest、尚未发版，行为已回退）；换成 `抓取时长改为配置页可调`、`日志大小判定恢复可调`。「修复」段加 `修复组件自动回滚失效`。UI 层配置页恢复并入已有「改进应用UI」。
7. **验证**：`assembleDebug` BUILD SUCCESSFUL；全项目搜索确认无 `extended` / `EXTEND_*` / `CAP_SECONDS` / `extendPerCrash` 残留，两个 `Logcat.start` 调用点参数与新签名匹配。打 debug 包交付实机验证——主页开始测试崩溃后能自动回滚、配置页两条滑杆可调、右上角齿轮入口回来。

### 2026-12-13 追加二十四（iOS主页配置入口 + 救砖先停日志再恢复）

1. **iOS 主页配置入口缺失**：追加二十三恢复了 `MainPage` 的 `onTopAction = onOpenConfig`，但只在 `ScrollPage` 自带顶栏渲染。查证 `App.kt` 外壳对三个底栏页都传 `showTopBar = !iosStyle`（1730/1751/1765 行）——iOS 下 `ScrollPage` 自带 `GlassTopBar` 整个不组合，齿轮够不着。真正的顶栏是外壳的 `IosTopBar`（1866 行），其 `when (selected)` 里 `0`（系统界面）两颗键、`2`（设置）主题键，`1`（主页/组件）落到 `else -> Unit` 什么都没有。改后给 `1` 分支补一个 `GlasmioToolbarActionGroup` + `GlasmioIconButton`（Settings 图标，`onClick = onOpenConfig`），走外壳顶栏官方 group，与其余两页一致。配置页是纯 App 本地设置，不涉及模块操作，不加 `iosGuard()`。
2. **救砖先停日志再恢复**（`Logcat.kt` 脚本 `watch_crash`）：改前命中崩溃后直接 `recover`，此时 `logcat -b crash -f` 仍在抓，装包/回滚引发的 SystemUI 反复重启和装包流水会被继续写进日志。改后命中先 `kill "@LPID"` 停掉抓取进程，再 `recover`；文案改「先停日志再装回/回滚」「日志抓取已停止」「恢复流程结束 日志不再抓取」。App 端只依赖「结果:」关键字（MainPage:175），文案改动安全；主流程末尾的 kill 重复执行无害；RESULT_FILE 仍由脚本主进程写，不受影响。
3. **救砖包复制到不受限目录再装**（`recover()`）：救砖包来自 `LogConfig.componentRescue`，常在 `/storage` 的 fuse 目录，`pm install` 读不到会失败（和待测 apk 当初 `stageTarget` 的原因同源，但救砖包没走 stage）。改后装前 `cp -f "$RAPK" /data/local/tmp/hm_rescue.apk`，`[ -s ]` 校验非空再 `install_apk`，装完 `rm -f` 临时副本；复制失败记一行并当失败处理。
4. **验证**：替换 `@`→`$` 后 `bash -n` 脚本语法通过；`assembleDebug` BUILD SUCCESSFUL；打 debug 包实机验证——iOS 主页右上角出现齿轮且能进配置页、触发救砖时日志停在崩溃那一刻且救砖包从受限目录也能装回。

### 2026-12-13 追加二十五（开测前校验救砖包是否存在）

> 改前读 `docs/app.md` 底栏映射（主页 = MainPage 组件 / 界面页 = HomePage 界面）。涉及 App 端两页。

1. **背景**：用户实机发现救砖包（主页 = 用户指定的组件 apk / 界面页 = 模块内 MiuiSystemUI.apk）可能在选完后被删或被清，开测后崩溃才发现装不回去、白测一场。要求开始测试前先校验救砖包还在，不存在就直接结束测试。按用户确认：**系统预装跳过只在主页（组件页）生效**——那页救砖包为空即回滚系统预装版、无用户文件可查；界面页只是加存在性校验，不涉及系统预装概念。
2. **主页 `MainPage.startTest()`**：在待测组件存在性检查之后、补读包名之前加一道——`LogConfig.componentRescue` 非空时用 `Logcat.exists()`（走 root）实时查文件，不在则 `starting = false` + toast「救砖组件不见了，重新选一次」+ 结束。为空（系统预装）跳过。主页救砖行没有独立的 `LocateTarget`（只有 `MAIN_TARGET` 待测），故只 toast 不跳转。
3. **界面页 `App.kt` 的 `HomePage.onStart`**：在真正启动的 `scope.launch` 开头加一道——`Logcat.exists(Root.RESCUE_APK)`（`/data/adb/modules/systemui_mount/MiuiSystemUI.apk`）实时查文件，不在则复位 busy、弹提示并用 `LocateTarget.HOME_RESCUE` 带用户去救砖界面行。`state.rescueReady` 是上次刷新读到的 `rescueSize > 0`、不实时，不能用它代替现查。busy 遮罩必须先置 true（校验在协程里，UI 立即可见），失败时复位。
4. **文案**：两处中英文都补全（`t("...", "...")`），两套 UI 共用同一段逻辑（主页 startTest 与 App.kt onStart 都在主题分支前，iOS 也覆盖）。
5. **`update.md`**：新增段加「新增开测前救砖包校验」。
6. **验证**：`assembleDebug` BUILD SUCCESSFUL；打 debug 包实机验证——删掉救砖包后点开始测试，两页都能当场拦下并提示、不进入测试；主页指定系统预装（不设救砖组件）时不被误拦。

### 2026-12-13 追加二十六（两端救砖次数同步，防清数据归零）

> 改前读 `docs/app.md` 底栏映射与模块文档 PROTECT_COUNT。涉及 App 端 Logcat.kt / MainPage.kt。

1. **背景与对齐**：App 侧主页「已回滚 N 次」读脚本写的 `files/test/rescue_count`，模块侧 `PROTECT_COUNT`（`config/settings.conf`）由 actiond 救砖时 +1、在 `/data/adb` 不受清应用数据影响。用户要防清数据导致次数归零：App 侧每次救砖次数增长时看一遍模块侧，取大同步两侧。三轮对齐定死：**触发仅 App 测试结束那一刻**；**算法 `base = max(appCount, moduleCount+1)`**——脚本在救砖成功时已给 App 侧 +1，本次 App 测试救的砖模块没记，所以给模块侧补 +1 再取大。这样两侧原本相等时结果正好 +1，清数据后 App 归零靠模块侧兜住。用户明确否决「同步再 +1」的字面算法（正常情况会多算一次）。
2. **写通道 `Logcat.kt`**：新增 `setRescuedCount(n)`（覆写 `rescue_count`，走 root，读回确认）。新增 `syncRescuedCount()`：`appCount=rescuedCount()`（已含本次 +1）、`moduleCount=Module.readConf()["PROTECT_COUNT"]`、算 `base=maxOf(appCount, moduleCount+1)`，两侧不等时分别写回（模块走 `Module.setConf("PROTECT_COUNT", …)`），返回 base 供界面显示。同 package 直接用 `Module`，无循环依赖。
3. **触发点 `MainPage.kt`**：测试会话轮询结束的 `if (!p.running)` 块内、`if (wasRunning)`（跑着→停下那一刻，重进页面不重复）里加判断——只有当脚本结果 token `r` 是 `rescued` / `rolled_back` 时才同步（把 `MainUiState.rescued` 赋成 `syncRescuedCount()` 返回值）。**用结果 token 而非计数差判断**：脚本只在 `recover` 成功（rescue→rescued / 回滚预装→rolled_back）时给 `rescue_count` +1（Logcat.kt 326/367 行），crash / rollback_failed / no_crash 都不 +1、不同步，避免虚涨。已验证脚本开头 `echo no_crash > RESULT_FILE`（447 行）每次重置，命中才写 rescued/rolled_back，所以本次结果可靠、不会读到上次残留。
4. **未动**：模块端 actiond 的 PROTECT_COUNT 自增逻辑保持原样（那是模块守护独立救砖的路径）；MCP 的 protect_delta 不改。同步只在 App 测试结束时单向触发，不碰模块侧运行期逻辑。
5. **`update.md`**：新增段加「新增两端救砖次数同步」。
6. **验证**：`assembleDebug` BUILD SUCCESSFUL；打 debug 包实机验证——正常救砖两侧都 +1、清应用数据后再救砖靠模块侧把 App 计数兜回来、没崩溃的测试不计入。

### 2026-12-13 追加二十七（主题色自定义 + 移除组件预览/顶栏调参）

> 改前读 `docs/app.md` 底栏映射与主题色体系（ThemeState / KeyColors / MainActivity / IosGlassColors）。涉及 App 端多文件；模块端无改动。

1. **需求与三轮对齐**：两套 UI 各有一个默认强调色（miuix 蓝 `0xFF3482FF` = `lightColorScheme` 默认 primary，iOS 红 `0xFFFF3B30` = `defaultGlassColors` 默认 accent），要能自定义。对齐定死：①**只改强调色**（背景/卡片不动，不做莫奈整套染色）；②**仅非莫奈模式显示**主题色入口，显隐走和种子色同款 `AnimatedVisibility(fadeIn+expandVertically / fadeOut+shrinkVertically)`；③调色盘用两套示例各自的官方实现——miuix `ColorPalette`（12列×7行色块+灰阶+透明条，用户参考图即是它）、iOS `GlasmioColorPicker` 的 grid；④删除组件预览与顶栏按钮调参**连底层一起删干净**。
2. **状态 `ThemeState.kt`**：新增 `miuixAccent` / `iosAccent`（ARGB Int，走 `Color.toArgb()`），两套各存一份，SharedPreferences 新增 `miuix_accent` / `ios_accent` 键，`load/save` 带上；`accentColor` getter 按 uiStyle 取色，`setAccent(color)` 写当前这套。默认值分别是两套原默认色。用 Int 而非 Long 存 ARGB，避免符号扩展坑。
3. **注入色板 `MainActivity.kt` + `KeyColors.kt` + `IosGlassColors.kt`**：非莫奈三模式（LIGHT/DARK/SYSTEM）给 `ThemeController` 传 `lightColors/darkColors`，由 `accentLightColorScheme/accentDarkColorScheme` 生成——只覆盖 `primary/primaryVariant/onPrimary/onPrimaryVariant`，其余角色全用 miuix 默认，确保背景卡片不变；`onPrimary` 按强调色亮度选黑/白保可读。莫奈模式不动，仍 `keyColorFor(seedIndex)`。iOS 非莫奈分支 `defaultGlassColors(isDark, accent = ThemeState.accentColor)`，莫奈分支仍读 miuix primary。controller 的 remember key 加了 `miuixAccent`。
4. **入口与调色盘 `UiSettingsPage.kt`**：两套主题页都在「主题模式」行下面、`!monet` 时显示主题色行（带颜色圆点预览）——miuix `ArrowPreference(endActions=色点)` / iOS `IosRow(trailing=色点)`。点击弹官方调色盘：miuix 用 `AppDialog` 包 `ColorPalette`，iOS 直接用自带 BottomSheet 的 `GlasmioColorPicker`（中英文 labels 齐）。选色实时 `setAccent` 触发重组，弹层关闭时 `ThemeState.save` 落盘。
5. **移除组件预览 / 顶栏调参（连底层）**：删 `DebugPage` / `IosDebugPage` 两组入口与 `onOpenComponents` 参数；删 `Route.Components` 与对应 entry；删文件 `GlasmioDemoPage.kt`、`IosTopBarTuning.kt`。`App.kt` / `IosShell.kt` 里所有 `IosTopBarTuning` 引用换成定稿固定值（buttonSize 44dp / iconSize 22dp / trailingPadding 16dp / verticalOffset 0 直接去掉 offset），并清 import。**保留** `PortingReferencePage`（移植参考，独立功能，不是组件预览）。
6. **`update.md`**：新增段加「新增主题色自定义」；删掉「新增顶栏按钮调试」（本批加又删、用户没见过有效态，不算用户可见新增）。
7. **验证**：`assembleDebug` BUILD SUCCESSFUL；全项目搜索确认无 `IosTopBarTuning` / `GlasmioDemoPage` / `Route.Components` / `onOpenComponents` 残留。打 debug 包实机验证——主题页非莫奈下出现主题色行、两套调色盘能改强调色且背景不变、开莫奈后主题色行收起且以种子色为准、开发者选项不再有组件预览与顶栏按钮两组。

### 2026-12-13 追加二十八（修复 iOS 主题色调色盘崩溃）

> 改前读 `docs/app.md` 的 `IosGlassScope` 与 `AppDialog` backdrop 兜底约定。仅 App 端；模块端无改动。

1. **崩溃**：iOS 主题页点「主题色」打开 `GlasmioColorPicker` 直接崩 `Blur glass must be hosted by the app backdrop provider`（堆栈 `UiSettingsPage.kt:412` → `GlasmioBottomSheet` → `LocalBlurBackdrop`）。
2. **根因**：调色盘写在 `IosPage { }` lambda **外**、`return` 前，吃不到 `IosPage` 内部提供的 `LocalBlurBackdrop`；`GlasmioColorPicker` 没有 backdrop 参数，内部 `GlasmioBottomSheet` 只能读 `LocalBlurBackdrop.current` 默认值，该值无宿主就抛异常。
3. **修复**：给 `GlasmioColorPicker` 套一层 `IosGlassScope`（`ios/IosPage.kt:221`，内部用 `rememberCanvasBackdrop(groupedBackground)` 同时提供 `LocalGlassBackdrop` + `LocalBlurBackdrop`），与 `AppDialog` → `GlasmioAlertDialog` 的兜底同一套做法。加 `import ...ios.IosGlassScope`。
4. **`update.md`**：`## latest` 的 `### 修复` 加「修复iOS主题色调色盘崩溃」。
5. **验证**：`assembleDebug` BUILD SUCCESSFUL。待实机确认——iOS 主题页非莫奈下点主题色能正常弹出调色盘、改色即时生效、关闭不崩。

### 2026-12-13 追加二十九（根布局统一 backdrop 采样 + 调色盘自建 + miuix 弹窗玻璃化）

> 改前读 Glasmio 官方源码（`GlassBackdrop.kt` / `IosOverlays.kt` / `MainActivity.kt` 的 `navigationBackdrop` / `GlasmioNavigationScaffold.kt`），确认官方「根部提供共享 backdrop、弹层跨窗口采样」机制。仅 App 端；模块端无改动。**本节推翻追加二十八的纯色兜底方案**——用户明确要求「不要套纯色 backdrop，要真正采样背景」。

1. **先分析官方行为**：`GlasmioColorPicker` 不传 backdrop 是因为官方 demo 在根部 `GlasmioBackdropHost` 里 provide `LocalBlurBackdrop`（同一份 backdrop 由 `layerBackdrop + trackBackdropPosition` 持续录制 sampledContent 并登记位置）；弹层在独立 Dialog 窗口，`IosOverlays.kt:172` 内部 `rememberCrossWindowBackdrop(backdrop)` 把它转成 `CrossWindowBackdrop` 按屏幕坐标跨窗口采样。所以「不传 backdrop」的前提是根部有宿主，而不是不采样。
2. **根布局统一注入（替换主页登记 + 纯色兜底）**：
   - 改前：`App.kt` 根部 `iosBlurBackdrop = OverlayHost.iosBackdrop ?: rememberCanvasBackdrop(...)`，`OverlayHost.iosBackdrop` 只在主页 `MainScaffold` 用 `SideEffect` 登记、`DisposableEffect` 清空——主题色调色盘在设置页（`Route.UiSettings` 独立 entry）打开，此时主页已 dispose，`iosBackdrop` 为 null，退化为**纯色画布**，违背真实采样。
   - 改后：根部创建 `rootBlurBackdrop = rememberIosBackdrop()`，在同一棵树上用 `Modifier.iosLayerBackdrop(rootBlurBackdrop).trackBackdropPosition(rootBlurBackdrop)` 包住整个 `NavDisplay`（持续录制所有页面 + 登记位置），`IosBlurBackdrop provides rootBlurBackdrop`。所有 Glasmio 弹层统一读这一份、跨窗口采真实背景；主页不再登记弹层源，只保留自己的 `iosBackdrop` 喂 iOS 底栏玻璃（职责分离）。删 `OverlayHost.iosBackdrop` 字段与 `GlasmioBackdrop` import，删根部 `rememberCanvasBackdrop`/`LocalGlassColors` import，KDoc 同步改写。
3. **调色盘自建（只留色块 + 读统一 backdrop）**：删官方 `GlasmioColorPicker`（它写死 grid/spectrum/sliders 三态且无 backdrop 参数）；`UiSettingsPage.kt` 新增 `AccentColorSheet`（`GlasmioBottomSheet` + 官方同款 `ACCENT_SWATCH_GRID` 10色阶×12列，选中白描边，`backdrop = LocalBlurBackdrop.current`），只保留色块一种模式。主题色行去副标题（iOS `IosRow` / miuix `ArrowPreference` 都不写 summary）。iOS 分支 `IosPage` 之后、`return` 前独立调用 `AccentColorSheet`（放主题分支内是因为它只在 iOS 用；读根 local 不依赖 `IosPage` 的 overlay 槽）。
4. **iOS dialog / sheet 去纯色**：`IosDialogs.kt` 的 `IosCenteredDialog`、`GlassSheet.kt` 的 `IosGlassSheet` 删掉各自的 `rememberCanvasBackdrop(groupedBackground)`，改为读根注入的 `LocalBlurBackdrop.current` 传给官方弹层（官方内部跨窗口包装）。
5. **miuix dialog 改玻璃**：`AppDialog` 的 miuix 分支从官方纯色 `WindowDialog`（`MiuixWindowDialog`）改走项目已有的根层玻璃 `MiuixDialog`（`Common.kt`，`glassPanel` + 页面 backdrop + scrim）。扩展 `MiuixDialog` 支持 `visible` / `message` / `buttons` / `dismissOnBackPress` / `dismissOnClickOutside`（都给默认值，`App.kt:1499` 的现有调用不破坏）；`DialogWindow` 相应加 message 文本、按钮行（沿用「取消次级色/其余主色」规则）、返回与点外的开关。删 `MiuixWindowDialog` 及其 import（`WindowDialog` / `TextButton` / `ButtonDefaults` / `Spacer` / `width` / `height` / `dp` / `Row`）。
6. **保留的纯色兜底**：`IosPage.kt` 的 `IosGlassScope` 与 `Common.kt` 的 iOS 底栏按钮仍用 `rememberCanvasBackdrop`——那是 Glasmio **控件宿主**必需的兜底（开关/滑杆进组合会抛「Glass controls must be hosted」），不是弹层采样源，按 UI.md 约定保留。
7. **`update.md`**：`### 修复` 加「修复iOS主题色调色盘崩溃」「修复弹层窗口玻璃采不到真实背景」；新增 `### 更改` 写「改进应用UI」，覆盖调色盘只留色块、去副标题、miuix dialog 玻璃化。
8. **验证**：`assembleDebug` BUILD SUCCESSFUL；待实机确认——iOS 主题页点主题色弹出只剩色块的调色盘、采到真实背景且改色即时生效不崩；iOS dialog/sheet 玻璃采到背后内容；miuix dialog 变玻璃且按钮/点外/返回规则不变。

### 2026-12-13 追加三十（miuix 调色盘改回 BottomSheet + 默认色统一）

> 仅 App 端；模块端无改动。用户要求：miuix 侧主题色从对话框改回底部面板；两侧默认主题色统一为 miuix 默认色。

1. **miuix 调色盘改回 BottomSheet**：
   - 改前：`UiSettingsPage.kt` 的 miuix 分支用 `AppDialog`（当时已改成玻璃 `MiuixDialog`）包 `ColorPalette`，从中间弹出的对话框选色。
   - 改后：改用项目统一玻璃底部面板 `GlassSheet`（`ui/component/GlassSheet.kt`，miuix 下走官方 `GlassBottomSheet` + 渐进模糊 + 玻璃标题行），`contentPadding = 16/16/4/28`；删 `AppDialog` import，新增 `GlassSheet` import。iOS 侧自建 `AccentColorSheet` 不动。
2. **默认主题色统一为 miuix 蓝**：`ThemeState.kt` 把 `DEFAULT_IOS_ACCENT` 从 `0xFFFF3B30`（iOS 红）改为引用 `DEFAULT_MIUIX_ACCENT`（`0xFF3482FF`），两侧默认色统一。用「只改默认值」方案——不改存储键、无迁移，已手动选过色的旧用户保留自己的选择（SharedPreferences 里已有值），只有没选过的新用户拿新默认值。
3. **`update.md`**：未新增条目——本批属「新增主题色自定义」这版新增功能内部的形态/默认值打磨，UI 形态变化已由既有「改进应用UI」覆盖，按「新增的东西不拆内部细节 / UI 改动并进一条」规范不单列。
4. **验证**：`assembleDebug` BUILD SUCCESSFUL（46s）。待实机确认——miuix 主题页点主题色从底部弹出玻璃面板选色；全新用户两侧默认色都是 miuix 蓝；已选过色的旧用户颜色不变。

### 2026-12-13 追加三十一（iOS 顶栏图标对齐 miuix 光学处理）

> 仅 App 端；模块端无改动。用户反馈 iOS 顶栏图标没像 miuix 一样做光学处理（左移 / 大小），要求照搬并覆盖二级页 + 一级页。

1. **先对齐口径**：miuix 侧顶栏图标的处理是——返回键 `iconOffset = DpOffset(-2, 0)`（实心箭头重心偏右，左移 2dp 视觉居中，`ScrollPage.kt` 的 `GlassBackButton`）；一级页右上角按 tab 分尺寸（系统界面胶囊 `PILL_ICON=25dp`、组件齿轮 `MENU_ICON_SIZE=24dp`、设置主题 `TopBarTuning.actionIconSize=26dp` + `DpOffset(actionOffsetX, actionOffsetY)`）。iOS 侧之前返回键无偏移、一级页右上角全 22dp。
2. **二级页返回键**（`ios/IosPage.kt`）：新增 `IosBackIconOffsetX = (-2).dp`，`IosBackButton` 的 Icon 加 `.offset(x = IosBackIconOffsetX)`，尺寸 18dp 不变。更新 KDoc 说明这是图标级光学偏移，不碰官方 `GlasmioToolbarActionGroup` 的按钮摆位与按压扩散（不违反 UI.md「别凑坐标」——那条针对按钮位置）。
3. **一级页右上角**（`App.kt`）：新增三个尺寸常量——`IosTopBarPillIconSize=25dp`（重启+界面设置）、`IosTopBarConfigIconSize=TopBarTuning.MENU_ICON_SIZE.dp`、`IosTopBarThemeIconSize=TopBarTuning.actionIconSize.dp`（读同一份调参，跟 miuix 联动）；三组 `GlasmioIconButton` 的图标从固定 22dp 改为对应常量，主题入口额外加 `.offset(actionOffsetX, actionOffsetY)`。加 import `offset` / `TopBarTuning`。
4. **二级页右上角**：核实所有 `IosPage` 调用均未传 `actions`，二级页右上角本就无图标，故本次无可改，只改返回键。
5. **`update.md`**：UI 改动并入既有「改进应用UI」条目，不单列。
6. **验证**：`assembleDebug` BUILD SUCCESSFUL；待实机确认——二级页返回箭头视觉居中、一级页右上角三颗图标尺寸与 miuix 观感一致、主题入口偏移正确、按钮位置/按压未受影响。

### 2026-12-13 追加三十二（移除每夜构建 nightly）

> 仅 CI；App / 模块源码无改动。用户问「每次内测推送都会构建，为何每夜还在构建」——查明 nightly 是独立于 push 的 `schedule` 定时触发（每天 UTC 15:45 / 北京 23:45），与内测推送构建是两套触发、互不替代，属于多出来的那次；用户要求删除。

1. **删除** `.github/workflows/nightly.yml`：每夜定时构建（含 `schedule` + `workflow_dispatch` 的 force 入口）整体移除。
2. **保留入口**：按用户选择，保留 `build-internal.yml` 的 `workflow_call` 入口（含 `build_id` / `force` 入参）作为备用，不删逻辑——它只是失去当前唯一调用方（nightly），将来要恢复每夜构建可低成本接回。
3. **注释同步**：把 `build-internal.yml` / `detect-changes.yml` 里指向「每夜版 nightly」的注释改成通用描述（workflow_call 备用入口、构建号所有入口共用一条单调序列、detect 唯一判定源等）；构建逻辑一行未动，仅一处日志文本「每夜版入参」→「调用方入参」。`nightly`/`每夜` 在 `.github/workflows/` 下已清零。
4. **触发方式变化**：现在内测构建只剩 push（推 main，docs/CI 改动被 paths-ignore 挡掉）+ 手动 `workflow_dispatch` 两种；不再有每夜兜底。用户确认方案即可，无需重新打 debug 包（改动全在 CI）。
5. **`update.md`**：未新增条目——纯 CI 配置改动，按「只改 CI 配置的提交可以不加」规范跳过。

### 2026-12-13 追加三十三（官网改版：引导 + 快速开始替换使用教程）

> 仅官网（VitePress）；App / 模块源码无改动。用户要清理过时内容、新增「引导」「快速开始」两页且只搭框架（内容自己填）。按约定确认：保留 docs/app.md 与 docs/module.md（项目理解文档，改前读改后同步）、保留 var.css 残留样式、清首页旧文案。

1. **页面结构**：`docs/guide/index.md` 旧教程（写死 1.5.5 版本号、「懒得写了」等过时内容）整体改为「引导」页框架——9 个章节骨架（认识/准备/装模块/装应用/运行模式/音量键校验/开始测试/救砖/反馈），每节一句「待补充」占位 + HTML 注释写清该填什么。新建 `docs/quickstart.md`「快速开始」页框架（前置条件/最短流程/下一步 3 节）。沿用 `/guide/` 路径使旧链接不断。
2. **导航**（`.vitepress/config.ts`）：nav 与 sidebar 的「使用教程」替换为「引导」+「快速开始」两项；首页 hero 第二按钮「使用教程」→「快速开始」(`/quickstart`)。
3. **首页文案**（`docs/index.md`）：hero `text` 与三个 features 的 title/details 改为「待补充」占位（保留 SVG 图标与下载卡动态版本逻辑）。下载卡里「AGPL-3.0」与 config footer「GPL-3.0」许可证标注不一致，未擅自定，留用户决定。
4. **构建修复**：`docs/app.md` 追加十九里 GitHub 表达式 `&#36;&#123;&#123; inputs.force &#125;&#125;` 被 VitePress 当 Vue 插值解析，SSR 渲染报 `Cannot read properties of undefined (reading 'force')`——把两处花括号转成 HTML 实体 `&#123;`/`&#125;` 后构建通过。这是历史遗留 bug（内部文档写了 GitHub 表达式），本次一并修掉。
5. **验证**：`npm run build` BUILD SUCCESSFUL，`dist/guide/index.html` 与 `dist/quickstart.html` 均生成，导航无「使用教程」残留。未提交未推送。

### 2026-12-14 批（运行时状态目录改到 bin/.work）

> 改前读 `docs/module.md` 目录结构。模块端把 `scripts/.work` 收进 `bin/.work`、彻底去掉 `scripts/` 路径；App 侧跟着切状态读取路径。两端都动，详见 module.md 同批记录。

1. **`Root.kt`**：`workDir()` 从 `$MODULE_DIR/scripts/.work` 改为 `$MODULE_DIR/bin/.work`，删掉无人调用的 `scriptDir()`。
2. **`Module.kt`**：`daemonStatus()` 读 watch/action 的 pid、state、limit 全走 `Root.workDir()`，无需改调用，自动跟着切到新目录。
3. **配套**：模块端 `install` 覆盖安装会把旧 `scripts/.work` 状态迁移过来，救砖次数不丢；详见 module.md。App 端无需额外兼容。未提交未推送。

### 2026-12-15 批（配置页全局常驻救砖 UI 对齐）

> 改前读 `docs/app.md` UI 约定与 `InterfaceSettingsPage.kt` 双实现。用户反馈 miuix 下守护时长用自绘滑条、和下面两条不一致（下面两条显短），且守护开启后的隐藏逻辑只藏了守护时长一条。仅 App 端 UI。

1. **miuix 守护时长**：那一大段自绘滑条（节点文字 + 拖动胶囊 + "X 秒内重启 Y 次进入守护"判定说明）整体换成普通 `CardSliderPreference`，与监控/触发两条样式宽度统一；吸附仍走 `snapWatch`，说明文字随之去掉。`dragging` / `sliderWidthPx` 及 20 条专属 import 一并清理。
2. **两套改名**：监控时长→监控范围（Monitor range）、崩溃次数→触发条件（Trigger condition），滑条右侧值"N 次"→"崩溃 N 次"（N crashes）。iOS 与 miuix 都改。
3. **隐藏逻辑**：守护运行时（status.running）守护时长 / 监控范围 / 触发条件三条统一收起（与守护时长原条件 `loaded && supported && !running` 一致），显示"每次 SystemUI 重启都记录日志"；此前监控/触发两条没有隐藏条件。两套都改。
4. **更新日志**：纯 UI 改动并入 `update.md` 已有的「改进应用UI」，不新增条目。未提交未推送。

### 2026-12-15 批二（miuix 底部 dialog + 滑条全宽 + 空格规范）

> 改前读 `docs/app.md`、`Common.kt` 的 `DialogWindow`/`MiuixDialog`、`InterfaceSettingsPage.kt` 双实现、`SettingsPage.kt` 的「导出包压缩等级」滑条及 UI.md 文案节。用户反馈：miuix 该用底部 dialog 而非自写居中 dialog；全局常驻救砖两条滑条太窄/间距不一致、少显示一条；中文数字间没空格。仅 App 端 UI。

1. **`Common.kt` `DialogWindow`**：miuix 的 `AppDialog` 从屏幕居中卡片改为**底部弹窗**——`Alignment.BottomCenter`、左右 16dp + 底部导航条避让、入场从下方滑入（appear 驱动 translationY，48dp，220ms）。一处改动覆盖全项目 17 个 AppDialog 调用点；玻璃材质 / 按钮行 / 点外取消逻辑不变。iOS 分支仍走官方 `GlasmioAlertDialog` 居中，不受影响。
2. **`InterfaceSettingsPage.kt` miuix**：全局常驻救砖的三条滑条从外层 `SectionCard` 里拆出来，各自独占一张全宽卡（对齐设置页「导出包压缩等级」）——解决嵌套卡挤压导致显窄/少显示一条；三条 visibility 补上 `modeIndex >= 2`（拆出后不再被外层 AnimatedVisibility 挡着）。
3. **空格规范**：`崩溃N次`→`崩溃 N 次`、`每次SystemUI重启`→`每次 SystemUI 重启`（两套 UI 都改）；`/workspace/.codebuddy/rules/UI.md` 文案节新增「中英文数字之间补空格（硬性）」条款（含例外：标点/百分号、英文文案不约束）。
4. **更新日志**：纯 UI 改动并入 `update.md` 已有的「改进应用UI」，不新增条目。未提交未推送。

### 2026-12-15 批三（4 卡合一 + 移除压缩等级 + AGENTS 路径）

> 改前读 `docs/app.md`、`InterfaceSettingsPage.kt` 的 miuix 常驻状态段、`SettingsPage.kt` 两处压缩等级滑条、`Snapshot.kt` 的 `SnapshotConfig` 及 `MainActivity.kt` 的 load 调用。用户要求：miuix 全局常驻救砖 4 张卡合成 1 张；删除设置页导出包压缩等级、固定 1；修正 AGENTS.md 里 UI.md 的错误路径。仅 App 端 + 规则文档。

1. **`InterfaceSettingsPage.kt` miuix**：「全局常驻救砖」从 4 张卡（开关卡 + 守护时长 + 监控范围 + 触发条件）合并为**同一张 `SectionCard`**——一个 item 内先放全局守护开关、守护运行时展开的「每次 SystemUI 重启都记录日志」、守护未运行时展开的三条参数滑条（包在一列里），互斥收起逻辑不变。iOS 分支本就是一个 `IosGroup`，未动。
2. **移除导出包压缩等级（连底层）**：删 `SettingsPage.kt` 两处滑条（iOS + miuix）及相关 import；删 `Snapshot.kt` 的 `SnapshotConfig` 对象（`level` / `zip_level` 持久化键 / `load` / `save` / `updateLevel`）；压缩调用 `lib.setLevel(SnapshotConfig.level)` → `lib.setLevel(1)`；删 `MainActivity.kt` 的 `SnapshotConfig.load(this)` 和 import。老用户存过的非 1 值不再生效，统一固定 1。
3. **AGENTS.md 路径**：`/workspace/.codebuddy/rules/AGENTS.md` 第 35 行 `UI 规范在 /workspace/UI.md` → `/workspace/.codebuddy/rules/UI.md`（`/workspace/AGENTS.md` 路牌里本来就是对的，未动）。
4. **更新日志**：删压缩等级是功能改动，`update.md` 更改段加「移除导出包压缩等级」；4 卡合一属 UI，并入已有「改进应用UI」不新增。未提交未推送。

### 2026-12-15 批四（常驻救砖三条滑杆改裸控件）

> 改前读 `docs/app.md`、`SliderInput.kt` 的 `SliderInputPreference`/`CardSliderPreference`、`Common.kt` 的 `SectionCard`、`UiSettingsPage.kt` 主题页滑条标准写法。用户反馈：批三把三条滑杆塞进外层 `SectionCard` 后宽度变窄难看。根因是 `CardSliderPreference` 自带 `SectionCard`，套进大卡成了「卡中卡」、内边距吃掉滑轨宽度。仅 App 端 UI。

1. **`InterfaceSettingsPage.kt` miuix**：常驻状态大卡内三条滑杆（守护时长 / 监控范围 / 触发条件）从 `CardSliderPreference` 换成裸控件 `SliderInputPreference`——后者不含卡壳，直接铺满外层大卡宽度（自带 16dp insideMargin 与卡内 SwitchPreference 对齐）。仍保持一张卡 + 互斥收起逻辑；790 行崩溃阈值那处 `CardSliderPreference` 不动。加 `SliderInputPreference` import。
2. **更新日志**：纯 UI 微调，并入已有「改进应用UI」，不新增条目。未提交未推送。

### 2026-12-15 批五（补回全局常驻救砖标题）

> 改前读 `docs/app.md`、`InterfaceSettingsPage.kt` 双实现。用户反馈：批三「4 卡合一」时把 miuix 卡片外的 `SmallTitle`「全局常驻救砖」弄丢了，而 iOS 分支的 `IosGroup(title=...)` 一直在。仅 App 端 UI。

1. **`InterfaceSettingsPage.kt` miuix**：常驻状态段在外层 `AnimatedVisibility` 内、`SectionCard` 外补一层 `Column`，首行放 `SmallTitle(t("全局常驻救砖", "Always-on rescue"))`——标题回到卡片上方，与 iOS 分支一致。括号深度已脚本核对平衡，`SmallTitle` import 本就在。
2. **更新日志**：纯 UI 补漏，并入已有「改进应用UI」，不新增条目。未提交未推送。

### 2026-12-15 批六（守护时长滑条回归一般滑条）

> 改前读 `docs/app.md`、`InterfaceSettingsPage.kt` 双实现守护时长段、`SliderInput.kt` 的 `SliderInputPreference`（21 参数）、`ios/IosPage.kt` 的 `IosSliderRow`。背景：探讨双 UI 自动适配的统一封装方案时发现，`SliderInputPreference` 大部分专属参数（showKeyPoints/keyPoints/hapticEffect/inputEnabled）只被守护时长一条用到，是统一封装的主要障碍。用户决定把 miuix 守护时长也整成与配置页一般滑条同形态。仅 App 端 UI。

1. **`InterfaceSettingsPage.kt` miuix 守护时长**：删 `showKeyPoints` / `keyPoints = WATCH_NODES` / `hapticEffect = Step` / `inputEnabled = false` 四个参数——刻度点绘制、Step 震动、关点击输入全部去掉，变成与 `ConfigPage` 两条一般滑条同形态（点击可弹输入框手输）。`snapWatch` 吸附（在 `onValueChange` 里）和 `WATCH_NODES`（`snapWatch` 内部仍用）保留，最右「无限制」档位不变——与 iOS 侧守护时长行为对齐（iOS 的 `IosSliderRow` 本就只拖不画刻度、但吸附走同一个 `snapWatch`）。`SliderDefaults` import 随 hapticEffect 删除一并清理。
2. **统一封装探索结论（未落地）**：确认两条路线——严格数据驱动 DSL 无法表达主题特有的行为差异（分割线只在 iOS、滑条点击输入只在 miuix）与状态联动，否决；组件级 `AdaptiveRow` 封装可行但需胖签名，收益有限（全项目仅 7 处滑条调用）。本次先把特殊滑条抹平，后续若要统一封装阻力已大幅降低。**本次未写任何封装代码。**
3. **更新日志**：纯 UI 微调，并入已有「改进应用UI」，不新增条目。未提交未推送。

### 2026-12-15 批七（面板顶部按钮改官方插槽 + iOS 全屏搜索）

> 改前读 `docs/app.md`、`GlassSheet.kt`（miuix/iOS 双分支）、`SnapshotSheet.kt`、`RescuePickSheet.kt`、`SheetHeader.kt`（自绘 `GlassSheetHeader`）、`ios/IosSheetHeader.kt`、`LiquidTopBarButton.kt`，以及本地 miuix 源码 `GlassBottomSheet.kt`（官方 `startAction`/`endAction` 仅包一层 `LocalGlassHeaderContext`、不套官方材质）与 Glasmio 源码 `GlasmioFloatingSearch.kt`（全屏包裹式、搜索框贴底、空 query 时只显示工具栏）。用户诉求：「插销也改成官方插销」= 官方 bottomSheet 左上/右上两个 button 位换成我们的自绘圆钮。仅 App 端 UI。

1. **`GlassSheet.kt`**：`GlassSheet` 新增 `leadingAction`/`trailingAction` 两个 `@Composable` 插槽参数。miuix 分支把它们传给官方 `GlassBottomSheet(startAction=, endAction=)`，官方 header 显示；`title` 走官方、`headerBottomContent` 自绘整行仅在两个插槽都没传时兜底（老调用方 `UiSettingsPage`/`McpPage` 不受影响）。iOS 分支不动。
2. **`SnapshotSheet.kt` / `RescuePickSheet.kt` miuix**：原自绘 `GlassSheetHeader`（含搜索胶囊、长按转叉、滚动玻璃）整块删掉，改用官方插槽 + 我们自己的 `LiquidTopBarButton`——快照页左上加号（多选态旋转 45° 变叉）/右上关闭，救砖选择页只有右上关闭。进多选靠列表项 `onLongClick`（本就在），miuix 侧搜索入口收掉。`samplingTick = LocalSheetScrollOffset.current` 保持滚动重采样。
3. **`ios/IosSheetHeader.kt`**：新增 `onSearch`（左上加号旁加一颗搜索钮，用官方 `GlasmioSheetToolbarButton` + `MiuixIcons.Symbol.Search`）、`iconScale`（图标长宽倍率）两个参数；navigation 改 `Row` 容纳两颗钮；关闭仍在右上。
4. **`SnapshotSheet.kt` iOS**：`IosSheetHeader` 传 `onSearch = { searching = true }`、`iconScale = 1.5f`（图标放大 1.5 倍）。新增全屏浮动搜索——函数末尾在全屏透明 `Dialog`（`usePlatformDefaultWidth=false`）里调官方 `GlasmioFloatingSearch`，`backdrop = IosBlurBackdrop.current`（App 根部统一注入的跨窗口采样层）、`handleBack = true`、content 空、results 画筛选后的 `SnapshotRow`（点一条进详情）。搜索框从底部浮起、输入即出结果。
5. **运行时风险静态复查**：子代理逐项确认 Glasmio 各 CompositionLocal 有默认值、backdrop 显式传值绕开 error、miuix 插槽不套第二层玻璃、provide 链完整——四项均安全，无必然崩溃点。空 query 下除搜索框外无落地内容是官方组件设计。
6. **更新日志**：新增全屏搜索写一条「新增快照全屏搜索」；面板按钮改官方插槽与图标放大属 UI，并入已有「改进应用UI」。未提交未推送。

### 2026-12-15 批八（缓存页删除条钉底 + iOS 去冗余上限行）

> 改前读 `docs/app.md`、`CachePage.kt`、`IosPage.kt`（`overlay` 槽传的是 Glasmio `Backdrop`）、`components/Common.kt`（`BottomActions` / `GlasmioButton` 用法与 destructive 取色）、`KyantBackdropAdapter.kt`。用户诉求：勾选缓存项后删除条「飘到天上」、文案只见「删除」无数量；iOS 下删除条在页面最下方不悬浮、「占用」组里的「上限」行多余（下拉栏已显示当前档位）。仅 App 端 UI。

1. **`CachePage.kt` miuix**：`MiuixDeleteBar` 缺钉底对齐，`overlay` 调用处补 `Modifier.align(Alignment.BottomCenter)`（函数新增 `modifier` 参数传给 `AnimatedVisibility`），从顶部改钉页面底部；文案按用户确认从 `删除 N 项 / Delete N` 简化为 `删除 / Delete`。
2. **`CachePage.kt` iOS**：`IosPage` 接 `overlay` 槽，新增 `IosDeleteBar`（BoxScope 内 `align(BottomCenter)` + 距底导航条 16dp），勾选后从底部升起——删除入口从列表末尾 `IosGroup/IosRow` 移出，改用 `GlasmioButton`(Large) + `colors.destructive` 玻璃胶囊，与底栏同料；`overlay` 传下来的 Glasmio `Backdrop` 直接喂按钮（IosPage 的 overlay 是 glasmio 类型，不经 `KyantBackdropAdapter`）。
3. **`CachePage.kt` iOS**：删掉「占用」组里的 `IosRow(上限)`——`IosMenuRow(缓存上限)` 自身已回显当前档位，静态行冗余；列表末尾勾选时补 `Spacer(72.dp)` 给悬浮条让位。
4. **更新日志**：纯 UI 改动并入 `update.md` 已有的「改进应用UI」，不新增条目。未提交未推送。

### 2026-12-16 批九（iOS 主题色分隔线 + 标准底栏操作条遮罩）

> 改前读 `docs/app.md`、`UiSettingsPage.kt`（iOS 主题设置组）、`components/Common.kt`（`BottomActions` / `ActionCard` 三分支材质）、`CachePage.kt`（`MiuixDeleteBar` 渐变遮罩做法）、`BottomBarMetrics.kt`（`bottomBarTopOffset`）。用户诉求：iOS 下「主题模式」和「主题色」中间的分隔线被吃掉；标准底栏下界面页/组件页的「开始测试」是卡片式，列表内容拖到它旁边时分不清是列表卡还是操作卡，要求照缓存页处理。仅 App 端 UI。

1. **`UiSettingsPage.kt` iOS**：「主题色」`IosRow` 原先写了 `showTopSeparator = false`，把它和上方「主题模式」之间的分隔线去掉了——删掉该参数恢复默认（画线）。该行包在 `AnimatedVisibility` 里、隐藏时靠下方「莫奈取色」的默认 separator 兜底，恢复后不重复画线。
2. **`components/Common.kt` `BottomActions`**：标准底栏（`ThemeState.uiStyle != IOS && !UiConfigState.iosBottomBar`，即操作卡走 `surfaceContainer` 实心卡的分支）下，给操作卡外层垫一层 `Brush.verticalGradient(Transparent → pageBackgroundColor())` 遮罩 + 上方 20dp 渐变段，把滚上来的列表卡片压进背景，和缓存页删除条同一套做法。骨架改为 `Column(让开底栏) → Box(渐变背景, top 20dp) → Row(93%, blur) → ActionCard`；液态胶囊底栏与 iOS 主题走玻璃胶囊、材质与列表卡不同，不加遮罩（`standardBar=false` 时渐变与 top padding 均不生效）。`blur` 仍只作用于内层 Row，不糊到遮罩。
3. **批内回归修复**：上一步套了全宽渐变 Box 后 Row 默认靠左上，导致操作卡不居中——给 Row 补 `align(Alignment.Center)`（BoxScope 内水平+垂直居中），渐变仍铺满整宽遮内容卡、卡片本体保持居中。属本版自造自修，`update.md` 不记。
4. **更新日志**：纯 UI 改动并入 `update.md` 已有的「改进应用UI」，不新增条目。未提交未推送。

### 2026-12-16 批十（官网镜像改 Gitee 国内源 + 正式版强制同步）

> 改前读 `docs/app.md`、`docs/.vitepress/theme/index.ts`（下载链接注入）、`docs/index.md`（hero actions + 下载卡）、`.github/workflows/sync-gitee.yml`（同步脚本全文）、`.github/workflows/release.yml`、`core/Mirrors.kt`（GitHub→Gitee 映射规则）。用户诉求：官网「走镜像下载」改国内源 Gitee、首页顶部像 GitHub 那样加 Gitee 入口、发布版也同步到 Gitee；但本轮不同步当前资产，等下次发正式版自动同步。

0. **动手前验证（用户硬性要求）**：线上 GitHub Pages 的 `update.json` 可达，当前正式版 `v1.5.0-hotfix1` 的 `url`/`moduleUrl` 仍指 GitHub；实测 Gitee 上 `v1.5.0-hotfix1` 两资产 **404**，Gitee 仓库只有 `internal` 一个 release（tags 仅 `internal/netdisk-*/probe`）。结论：Gitee 下载链路本身通（内测 apk HTTP 200），但**正式版资产从未同步**——根因是 `release.yml` 的 `if: vars.GITEE_ENABLED == 'true'` 开关未开，正式版从没走过 `sync-gitee`。评估 `sync-gitee.yml` 脚本本身可靠（复用 release + 按名覆盖附件 + 模块按 sha256 自愈掉队 + 1200s 超时重试 + 资产没传上去 exit 1 硬失败），历史上多次 bug 均已修，只差开关。用户提供 Gitee token（xzj3212，已验证有效）但未用于本轮写操作。
1. **`theme/index.ts`**：删掉 gh-proxy/ghproxy/ghfast 代理池 `MIRRORS`，新增 `toGitee(url)`——按 App `Mirrors.kt` 同形映射把 `github.com/XKspeed/HyperMount/` 换成 `gitee.com/xzj3212/HyperMount/`，非本项目地址原样返回。`data-mirror`/`data-module-mirror` 的 href 从 `MIRRORS[0]+url` 改为 `toGitee(url)`；主下载按钮 `data-download`/`data-module-download` 保持 GitHub 直链不动。
2. **`docs/index.md`**：hero actions 在 GitHub 后新增 `Gitee` 按钮（`https://gitee.com/xzj3212/HyperMount`）；两张下载卡的镜像按钮兜底 href 从 gh-proxy 改成 `https://gitee.com/xzj3212/HyperMount/releases`（JS 未执行时不指向代理）。
3. **`.github/workflows/release.yml`**：`sync-gitee` job 去掉 `if: vars.GITEE_ENABLED == 'true'`，正式版每次发版强制同步 Gitee，不依赖仓库变量开关。YAML 校验通过（`sync-gitee` job 已无 `if`）。
4. **过渡期说明**：当前 `update.json` 仍是 GitHub 直链，映射出的 Gitee 正式版直链在下次发版同步前为 404；按用户选择本轮不手动传资产，等下次正式版发布自动同步后生效。官网本地 `pnpm build` 通过，dist 未交付（CI 用 DOCS_BASE 重建）。未提交未推送。

### 2026-12-16 批十一（iOS 底栏面板滚动卡顿优化）

> 用户反馈 iOS 主题 bottomsheet 太卡、官方示例流畅。动手前用子代理对照 `source/Glasmio` 的 `GlasmioBottomSheet`（`IosSheets.kt`）+ 官方示例 `SheetsDemo`（`MainActivity.kt:2016`），定位三处根因：①项目 sheet content 用普通 `Column + verticalScroll(rememberScrollState())` 全量组合，官方用 `LazyColumn` 只组合可见项；②滚动进度 `derivedStateOf { scrollState.value }` 在组合期读，每帧把整表拉进重组，官方 `rememberGlasmioHeaderScrollEdgeState` 只在首项偏移越界时变；③content 外层 `.layerBackdrop(backdrop)` 把整棵列表录成采样层，官方只对顶栏录 `headerHeight + 48dp`。

0. **不变的部分**：miuix 分支（`GlassBottomSheet`）与所有短面板（MCP 端口/令牌、miuix 调色盘）的 content 路径完全不动；App 根部共享 backdrop（`App.kt:1004` 的 `rememberIosBackdrop` + `trackBackdropPosition`）是官方 sample 同款全局注入，不是卡顿源，保留。
1. **`component/GlassSheet.kt`**：新增可选 `lazyContent: (LazyListScope.() -> Unit)?` 参数，只 iOS 生效。iOS 分发拆两条私密实现：传了 `lazyContent` 走 `IosLazySheet`——`rememberLazyListState()` + 官方 `rememberGlasmioHeaderScrollEdgeState(listState)` + 标准 `LazyColumn`（0.1.6 aar 无 `GlasmioSheetCardList`，故直接用 LazyColumn），顶栏让位与调用方 contentPadding 合并成单一 `lazyPadding`，滚动复位 `scrollToItem(0)`；没传走原 `IosScrollSheet`（旧 `Column + verticalScroll` + 32dp 手写进度），短面板零改动。`Backdrop` 类型从 `glass.render.Backdrop` 正确导入。
2. **`SnapshotSheet.kt` / `RescuePickSheet.kt`**：两张长列表面板给 `GlassSheet` 传 `lazyContent`——快照页 `shown.forEach { item { SnapshotRow(...) } }`、救砖页 `shown.forEachIndexed { item { SheetAction(...) } }`，空态各自 `item {}` 包裹；iOS 侧不再套 `.layerBackdrop(backdrop)`（标题栏玻璃读 App 根采样源）。**原 `content`（带 layerBackdrop）保留**给 miuix 分支消费，两套各走各的，互不影响。
3. **主题色面板（`UiSettingsPage.kt:284 AccentColorSheet`）核查后不改**：本就是官方 `GlasmioBottomSheet` + `fitContent = true` + 固定色块网格、不滚动、无整棵列表 backdrop，已是官方最优形态；强行改 lazy 会因固定高度网格引入输入法/高度风险。用户「一起改」的诉求以「核查确认已最优、无需改」落地。
4. **编译与打包**：`compileDebugKotlin` 与 `打App包.sh` 均通过，debug 包已交付。`update.md` **基于正式版**，而模糊特性、iOS 主题分支都是测试版引入——正式版用户感知不到针对它们的修复。故本批卡顿**不写任何条目**；并按用户纠正，把 latest 里所有 iOS 主题相关的「修复」条目一并清除（曾误加的「修复iOS面板滚动卡顿」，以及历史的「修复iOS主题色调色盘崩溃」「修复iOS增强救砖不弹窗」，共三处）。iOS 主题作为新特性仍保留在「新增」段的「新增 iOS 风格界面外壳」；另删「补充Glasmio开源许可」——Glasmio 即 iOS 主题原名称，同属测试版引入，用户判定无需写。未提交未推送。

### 2026-12-16 批十二（iOS 快照页搜索按钮挪到右上并合进关闭胶囊）

> 用户诉求：iOS 快照页的搜索按钮放到右上角关闭的左边，并像界面页右上角两按钮一样「组合成一个按钮」（一个胶囊里两个图标）。用子代理并行查了参考实现与官方约束。

0. **改前**：`IosSheetHeader` 左上角 `navigation` 放「加号 + 搜索」两颗独立圆钮，右上角 `actions` 只有关闭。界面页右上角那个「两图标一胶囊」实为项目自绘 `SystemUiKillPill`（HomePage.kt:766，kyant `LiquidGlassPill` + `InteractiveHighlight` 落点分发）。
1. **关键约束（子代理 javap 核实 0.1.6）**：`GlasmioSheetTopToolbar` 的 `actions` 是通用 `@Composable RowScope.() -> Unit`，且其内部委托 `GlasmioTopBar` 已把 actions 整体包进 `GlasmioToolbarActionGroup`（默认 `Merged`）——放两颗官方 `GlasmioSheetToolbarButton` 会自动融成一块胶囊。符合 UI.md「iOS 顶栏用官方 group、别自己凑坐标」，故**舍弃自绘胶囊方案，复用官方 Merged group**。
2. **`ui/ios/IosSheetHeader.kt`**：搜索从 `navigation` 移到 `actions`、排在关闭左边；两颗都是 `GlasmioSheetToolbarButton`，由官方 group 融成一颗。搜索图标 20dp→18dp 与关闭对齐（同一胶囊内等大）。`navigation` 仅留加号。删无用 `Row`/`Text` import，同步 KDoc（标注搜索在右上、关闭左边）。`onSearch=null` 时（救砖页）actions 仅关闭一颗，仍为正常圆钮，无回归。
3. **`SnapshotSheet.kt` 调用处未改**：仍传 `onSearch`/`onClose`，只是 header 内部改了摆放位置。
4. **波及面**：仅 `IosSheetHeader` 一个组件、两个调用方（快照页传 onSearch、救砖页不传），miuix 分支完全不动。编译通过；纯 iOS 主题（测试版特性）UI 调整，`update.md` 不写条目。未提交未推送。

### 2026-12-16 批十三（iOS 一级页顶栏抽成官方全局组件）

> 用户诉求：上一批手搓的按钮合并 spring 动画不要了，直接对齐官方；且 iOS 顶栏收起成「小顶栏」的样式也没对齐官方；把顶栏抽成全局统一的一个，而非每页各写。

0. **关键结论（子代理 javap 核实 0.1.6）**：项目导航是 miuix `NavDisplay`，不是官方 `GlasmioNavigationScaffold`，完整迁移官方导航会牵动预测返回/弹层/十几个二级页且 miuix 需分叉，风险大 → 与用户确认后选「外壳顶栏换官方组件」：保留 miuix 导航，只把底栏三页那份全局顶栏换成官方 `GlasmioTopBar`。二级页 `IosPage` 本就用官方顶栏，不动。
1. **改前**：`ui/ios/IosShell.kt` 的 `IosTopBar` 是自绘 `Row + Text + graphicsLayer`（largeTitle 字号、alpha/scale 折叠、无 blur），与二级页官方顶栏样式不一致，即「小顶栏没对齐官方」；`App.kt` 的 `when(selected)` 三个分支各包一个 `GlasmioToolbarActionGroup`，切页时 group 实例重建、无成员增减动画，上一批手搓 `separationProgress` spring（参数恰与官方相同）试图补但方向错。
2. **官方动画机制**：官方 `GlasmioTopBar` 的 `Default` 档内部自带常驻 `GlasmioToolbarActionGroup`，裸按钮通过 `LocalToolbarActionSeparation` 自动注册成员；切页只增减成员 → 官方 `calculateRuns()` 用 spring（damping .75 / stiffness 228.1，等同 UIKit `Spring(duration:.416,bounce:.25)`）自动做合并/分离。手搓纯属多余。
3. **`ui/ios/IosShell.kt`**：`IosTopBar` 改为委托官方 `GlasmioTopBar`（`collapseProgressProvider` 驱动折叠），删掉全部自绘 Row/Text/graphicsLayer 与相关 import，参数 `titleProgress` 更名 `collapseProgress`。折叠样式（headline 标题淡入+blur 8dp+scale 0.92→1）与二级页 `IosPage` 完全一致。
4. **`App.kt`**：删除手搓 `separationProgress`/`animateFloatAsState`/`spring` 全部代码；`titleProgress=` 改 `collapseProgress=`；`when(selected)` 三分支去掉自定义 `GlasmioToolbarActionGroup`，改为裸 `GlasmioIconButton` 直接放进官方顶栏 actions 槽；清理无用 import（`spring`/`animateFloatAsState`/`GlasmioToolbarActionGroup`）。
5. **效果**：底栏三页与二级页顶栏统一到同一个官方组件；切页时按钮数量变化走官方合并动画，不再瞬现+延迟连接。编译通过。纯 iOS 主题（测试版特性）UI 调整，`update.md` 不写条目。未提交未推送。

### 2026-12-16 批十四（修 iOS 快照进详情崩溃）

> 改前读 `docs/app.md`、`GlassSheet.kt` 的 iOS 长列表面板、Glasmio 官方 `IosSheets.kt`（`SheetBodyColumn` 的 measurePolicy）与示例 `SheetsDemo`（`MainActivity.kt:2047`）。用户实机崩溃：`Vertically scrollable component was measured with an infinity maximum height constraints`（主界面 tab=组件，点快照列表 / 搜索结果进详情时崩）。仅 App 端 iOS 分支；模块端无改动。

1. **根因**：`IosLazySheet`（`GlassSheet.kt`）的列表容器只写了 `Box(Modifier.fillMaxWidth())` + `LazyColumn(Modifier.fillMaxWidth())`，没锚定有界高度。官方 `SheetBodyColumn` 的 measurePolicy 对非 `weight` 子项在无界高度约束下直接传 `Constraints.Infinity`（`SheetBodyColumn.kt:84`）；进详情切 `view` → `scrollResetKey` 变化触发 `scrollToItem(0)` 重测时，LazyColumn 收到无穷高 → 抛异常。列表与搜索两条路都进同一详情、背后都是这块面板，故一起崩。
2. **修复**：对齐官方 sheet 示例（`MainActivity.kt:2047-2049` 的 `Box(weight(1f)) + GlasmioSheetCardList(fillMaxSize())`）——`Box` 改 `Modifier.fillMaxWidth().weight(1f)`，`LazyColumn` 改 `Modifier.fillMaxSize()`。`weight` 让它作为 sheet body 的加权子项领到面板确定高度，LazyColumn 不再收到 Infinity。
3. **日志口径**：崩溃源于 iOS 测试版引入的长列表面板（批十一卡顿优化），正式版用户看不到，按既定约定 `update.md` 不写条目。
4. **验证**：`compileDebugKotlin` 与 `打App包.sh` 均通过，debug 包已交付实机验证——iOS 快照页点列表项 / 搜索结果进详情不再崩。未提交未推送。

### 2026-12-16 批十五（iOS 一级页上官方导航脚手架，拿 1→2 按钮 morph）

> 用户指出官方进出 lists 页右上角按钮 1↔2 有动画。改前读 `docs/app.md`、`App.kt` 的 `MainScaffold`、Glasmio 官方源码（`GlasmioNavigationScaffold.kt` / `navigation/GlasmioNavDisplay.kt` / `GlasmioNavHeaderMotion.kt`）与 demo `MainActivity.kt:380-720`，并用两个子代理并行核实 API 签名 + 一个子代理独立审查运行时正确性。仅 App 端 iOS 一级页；miuix 分支与所有二级页不动；模块端无改动。

0. **关键结论**：之前（批十一）判断 `GlasmioToolbarActionGroup` 对成员增减无动画——对，但官方 lists 页看到的动画其实来自 `GlasmioNavigationScaffold` + `GlasmioNavHeaderMotion` + `GlasmioDecoratedNavDisplay` 的**跨页 header morph**（`GlasmioNavigationHeader` 按 source/target 的 `GlasmioHeaderAction.key/visualKey` 做 presence alpha + scale pulse + position kick）。当前项目的 `HorizontalPager` 不是导航栈，拿不到这个动画。用户明知要重构一级页导航主干仍确认「继续上脚手架」，按最小路径：只迁 iOS 一级页三 tab。
1. **`App.kt` 状态层**：新增 `iosTabKeys/iosTabStacks/retainedIosTabKeys`（三 tab 各一条单元素栈，key 就是 0/1/2）、`iosHeaderMotion = GlasmioNavHeaderMotion(startTab){ (from,to)∈0..2 且不等→Tab }`、`selectIosTab`。切页 / jumpTab / Locate / 系统返回键的副作用按 `iosStyle` 分流：iOS 改 `selected`（activeEntries 跟着换），miuix 仍 `animateScrollToPage`。**外层 `NavigationBackHandler` 保留**（miuix 依赖；iOS 下 from 非主页 tab 回主页，与 NavDisplay 的 onBack 逻辑一致）；NavDisplay 传 `swipeBackEnabled=false`（一级页无 push/pop）。
2. **`App.kt` 渲染层**：`pageContent(page)` 抽成局部 composable 供两分支复用。`iosStyle` 分支用 `GlasmioNavigationScaffold(motion, contentBackdrop=iosBackdrop, header=iosHeader)` + `GlasmioDecoratedNavDisplay<Int>(entries=tabEntries.getValue(selected), retainedTabKeys={0,1,2})`；每个 NavEntry 里 `pageContent(k) + GlasmioPageTitle(k)`。scaffold 给的 top padding 不叠加（展开态大标题从状态栏自排）；`contentBackdrop` 复用 `iosBackdrop`，外层 Kyant/miuix 两份 backdrop 留给弹层，不重复录制。删除旧独立 `IosTopBar` 顶栏块。
3. **`iosHeader(tab)`**：三页 header spec——tab0 两颗（重启两段式 + 界面设置）、tab1/tab2 各一颗（配置 / 主题），每颗给稳定 `key` + `visualKey`；`scrollState = GlasmioHeaderScrollState(collapseProgress={iosTitleProgress})`。收起态 compact 标题交给 `GlasmioPageTitle`（alpha 走 `iosTitleProgress`：0 展开隐藏 / 1 收起显示），展开态大标题仍是各页 `ScrollPage.LargeTitle`，两者互补不重复。一级页无 leading → 官方默认左对齐，二级页有返回键自然居中（满足早前「一级小标题左对齐」诉求）。
4. **独立审查结论（子代理）**：morph 不依赖 entries 共享元素（NavDisplay 靠 `motion.frame` 的 from/to + `operationFor` 驱动，`[0]→[1]` 无共享也判 Tab）；`retainedTabKeys={0,1,2}` 与 contentKey 语义一致、滚动位置可恢复；backdrop 无自采样递归；无死控件。低危提示：双返回处理器（已分析保留外层）、单份 `iosTitleProgress` 驱动所有 tab 标题（仅活动页可见，暂不致命）。
5. **日志口径**：iOS 主题与 Glasmio 相关均为测试版引入，正式版用户感知不到，`update.md` 不写条目。
6. **验证**：`compileDebugKotlin` 通过。需用户实机确认：①切 tab 时右上角按钮 1↔2 有官方 morph 动画；②返回键（非主页 tab 回主页、主页返回退出应用）正常；③弹层采样与快照页进详情不崩。未提交未推送。

### 2026-12-17 批十六（修脚手架顶栏观感回归）

> 用户实机反馈批十五两个问题：①顶栏效果不对、大标题→小标题动画不正常、顶栏模糊丢了；②界面页卡「正在校验模块 稍后再试」，只有进过音量键校验页后才开始校验。改前派子代理核对官方 demo 的标题/模糊机制与校验触发链，并核对本版层级/采样是否致命。仅 App 端；模块端不动。

0. **顶栏回归根因**：批十五把标题拆成"页面 `ScrollPage.LargeTitle` 淡出 + entry 内 `GlasmioPageTitle` 淡入"两套——但 `GlasmioPageTitle` 只有 alpha 淡入、没有原 `IosTopBar`(`GlasmioTopBar`) 的 alpha+scale+blur 形变，且进度走 `iosTitleProgress` 外部异步转发，观感断裂；同时删掉旧 `progressiveBlurBackdrop` 后，自绘 ScrollPage 不补模糊、scaffold 也不自动画（官方模糊由页面的 `GlasmioPageBody(topBarBlurProgress)` 画），故模糊全丢。
1. **顶栏修复（保住 morph）**：撤销 entry 内 `GlasmioPageTitle`；scaffold 的 `header` 仍只提供按钮（`iosHeader` 去掉 scrollState，title 仅占位不绘制）。在 scaffold 的 `content` lambda 内、NavDisplay 之后恢复批十四那套全局自绘顶栏：`progressiveBlurBackdrop(iosBackdrop, alpha={iosTitleProgress})` + `IosTopBar(title, collapseProgress=iosTitleProgress, actions={})`。actions 传空——按钮由 scaffold header 画，两者左右不重叠；层级在按钮 overlay 之下。子代理核对：标题形变/模糊/morph 三者可并存，不崩溃、不重复、无空采样；已记两个非阻塞点（模糊采样整屏 content 慢一帧；标题实际居中而非居左，长标题留意右侧按钮）。
2. **校验卡住根因**：`stateLoaded` 由 App() 根部启动 effect 设置，git 对比确认本次迁移未改这段；"正在校验"=`!stateLoaded`。真正脆弱点：`Root.available()` 首次弹 su 授权会阻塞挂起，`stateLoaded=true` 排在它之后，授权没点/被挤后台时永远到不了，只能靠音量校验页 `onPassed→refresh()` 兜底——与用户现象吻合。
3. **校验修复（已撤回，见批十七）**：当时给启动 effect 的 root 探测 + refresh 套了 `withTimeout(4000L)` + `runCatching` 兜底。用户随后自行定位到根因（澎湃OS主题正常、仅 iOS 主题复现，进音量校验页再返回才触发刷新），明确要求撤回——批十七已删除 `withTimeout` 及 import，启动校验逻辑恢复原样。此条仅作历史留档，代码已不含。
4. **验证**：`compileDebugKotlin` 通过。需用户实机确认：①大标题→小标题形变过渡 + 顶栏滚动模糊恢复；②1↔2 按钮 morph 仍在。未提交未推送。

### 2026-12-17 批十七（修 iOS 主题启动闪退：backdrop 自引用）

> 用户实机反馈批十六那版（含校验 withTimeout）在 iOS 主题下启动直接闪退、无法打开应用，删 theme config 才进得去；贴出 native 日志 `Fatal signal 11 (SIGSEGV), code 2 (SEGV_ACCERR), in tid (RenderThread)`——是图形渲染线程 native 崩溃，Java 崩溃记录抓不到。改前派两个子代理分别核实 Glasmio backdrop 的 host/sample 机制与官方 demo 写法、以及回滚/最小改动可行性。仅 App 端；模块端不动。

0. **撤回校验修改**：按用户要求删除批十六的 `withTimeout` 兜底及 import，启动 effect 恢复为 `rootOk=Root.available() → runCatching{refresh()} → stateLoaded=true`。用户已自定位校验根因，本批不再碰校验逻辑。
1. **闪退根因**：批十六为恢复顶栏模糊，在 scaffold 的 `content` lambda 内画 `progressiveBlurBackdrop(iosBackdrop, alpha={iosTitleProgress})`——而 `iosBackdrop` 正是 scaffold 的 `contentBackdrop`，scaffold 内部正把整块 content（含这层模糊）录进 `iosBackdrop`。被录内容里的控件采样正在录自己的 backdrop → 官方明令禁止的 feedback loop（`docs/backdrop.md`：「Place glass outside the layer it samples」）→ RenderThread SIGSEGV。批十五能开、批十六采 `iosBackdrop` 即崩，时间线强佐证。
2. **修复（独立 backdrop 隔离）**：新增 `iosTopBlurBackdrop = rememberIosBackdrop()`，专供顶栏模糊/标题玻璃采样；NavDisplay 用 `Box(Modifier.fillMaxSize().iosLayerBackdrop(iosTopBlurBackdrop))` 单独录页面内容，顶栏模糊层作为该宿主的**兄弟节点**采样 `iosTopBlurBackdrop`（`progressiveBlurBackdrop` + `IosTopBar` 不变）。这样采样源与被采样内容彻底分离，不再形成自引用；scaffold 仍用 `iosBackdrop` 录 content 供 header 按钮 morph 与底栏采样。`IosTopBar` 形变不依赖 backdrop、morph 不受影响。
3. **子代理核对结论**：当前方案在机制上等同于官方 demo 的「glass 在采样层之外」，可止血；属可用但脆弱——`App.kt:1918` 那层 `IosGlassBackdrop provides iosBackdrop` 笼罩整块 content，若 NavDisplay 内有未覆盖该 Local 的 glasmio 玻璃控件会在 `iosTopBlurBackdrop` 录制树内回采 `iosBackdrop` 成环；当前三个一级页 iOS 下均用自有 backdrop（ScrollPage `showTopBar=false` 不画玻璃），暂不成环，故本批不动它以控制变量。真正官方解是把模糊移回各页 `GlasmioPageBody(topBarBlurProgress)`、去掉第二层全屏 backdrop，留待实机稳定后再评估。
4. **验证**：`compileDebugKotlin` 通过。**尚未实机验证**——需用户确认：①iOS 主题能正常启动、不再闪退；②大标题→小标题形变 + 顶栏滚动模糊恢复；③1↔2 按钮 morph 仍在；④快照页进详情不崩。若仍闪退，优先回退批十五（能开、有 morph、顶栏观感回归），不再叠加图形层改动。未提交未推送。

### 2026-12-17 批十八（修 iOS 校验卡住 + 移除 iOS 风格底栏 + 锁页官网入口）

> 用户反馈三件事：①iOS 主题刚进主页一直卡「正在校验模块」，澎湃OS 正常；②已有完整 iOS 主题，删除澎湃OS 主题下的「iOS 底栏」及底栏模糊；③界面页锁定页锁图标下方加官网入口。改前派三个子代理分别核实校验卡住根因、iOS 底栏删除面、锁页与官网入口落点；用户确认「去掉 tab 缓存」+「彻底删除」。仅 App 端；模块端不动。

0. **校验卡住根因**：不在 Root/校验逻辑（根部启动 effect `App.kt:745` 正常把 `stateLoaded` 置 true），而在 iOS 一级页传了 `retainedTabKeys`（`GlasmioNavDisplay.kt:637-658/917-920` 缓存 tab Scene，保留首次组合捕获 `stateLoaded=false` 的页面 lambda，状态翻转不刷新；进二级页把 MainScaffold 整体 dispose、返回重建缓存才恢复——正是「进音量校验页再返回才校验」的现象）。此前误判 Root 阻塞加的 `withTimeout` 已按用户要求撤回（批十七）。
1. **修校验（去 tab 缓存）**：删 `retainedIosTabKeys` 定义、`GlasmioDecoratedNavDisplay` 的 `retainedTabKeys` 参数及相关注释；保留 `rememberDecoratedNavEntries` + `rememberSaveableStateHolderNavEntryDecorator`（官方默认空集走普通分支，saveable 状态仍托管）。代价：切 tab 后各页滚动位置不再保留（用户已知悉接受）。`stateLoaded/rootOk/state` 走正常重组读取最新值，不再被缓存 Scene 冻结。
2. **移除澎湃OS 的 iOS 风格底栏（彻底删）**：`UiSettingsPage.kt` 删 `UiConfigState.iosBottomBar`/`enableBlur` 两字段及 KDoc、load/save 的 `ios_bottom_bar`/`enable_blur` 两个键、整个「底栏」设置块（iOS 底栏开关 + 底栏折射 AnimatedVisibility）；`App.kt` insets 条件 `iosStyle || iosBottomBar`→`iosStyle`、删 `else if (iosBottomBar) GlassBottomNav(...)` 分支与 import；`components/Common.kt` `standardBar` 判定去掉 `!iosBottomBar`、删 `iosBottomBar ->` 的 glass/frosted 分支与对应 import；`BottomBarMetrics.kt` 底栏高度固定为 `StandardBottomNavHeight`。`GlassBottomNav.kt` 的 `GlassBottomNav()` 组合函数删除（enableBlur 引用随之消失），但 `GlassNavItem` 数据类被 `App.kt`/`StandardBottomNav.kt` 使用而保留——文件精简到只剩 `GlassNavItem`。`LiquidBottomTabs`/`LiquidBottomTab`/`FrostedCapsule` 遂成无调用方孤儿，因在 `NOTICE.md` 标注为「移植中代码」且不影响用户可见功能，本批不删，留独立决定。三份采样源（kyant `backdrop` 给弹层、`standardBarBackdrop` 给标准底栏、`iosBackdrop`/`iosTopBlurBackdrop` 给 iOS 主题）均保留。
3. **锁页官网入口**：`HomePage.kt` 的 `SystemUiLockedPage`（miuix/iOS 共用一套，在主题分支之前）在原因文案下加一行 primary 色可点文字 `t("访问官网了解更多","Visit our website")`，`Modifier.clickable` + `LocalUriHandler` + `runCatching { openUri("https://xkspeed.github.io/HyperMount/") }`，复用关于页官网地址与打开方式（无现成 URL 常量）。
4. **日志口径**：校验属 iOS 主题（测试版特性）→`update.md` 不写；移除 iOS 底栏开关与锁页官网入口属正式版可见变化→`update.md` 分别记「移除 iOS 风格底栏选项」「新增锁定页官网入口」。
5. **验证**：`compileDebugKotlin` 通过（编译期曾因 `GlassBottomNav.kt:47` 残留 `enableBlur` 引用失败，精简该文件后通过）。**尚未实机验证**——需用户确认：①iOS 刚进主页不再卡校验；②澎湃OS 设置页无 iOS 底栏/底栏折射两项、底栏为标准条；③锁页官网入口可点开官网；④批十七的 iOS 主题启动/顶栏/morph/快照详情无回归。未提交未推送。

### 2026-12-17 批十九（修校验卡住真因 + 面板 Infinity 崩溃 + 删底栏孤儿组件）

> 用户实机反馈批十八三个回归：①iOS 仍卡校验、必须进出音量校验页才恢复；②底栏三栏切换变右滑 Push、快切丢半截；③tab=组件时快照面板 `LazyColumn` 仍报 Infinity 高度崩溃。用户另确认删除底栏孤儿组件与移植参考。改前派三个子代理分别核实校验/动画取舍、崩溃面板、删除清单，并逐项读 Glasmio 源码（`GlasmioNavDisplay.kt` / `SheetBodyColumn.kt` / `IosSheets.kt`）确认机制。仅 App 端；模块端不动。

0. **纠正批十八校验方案**：批十八去掉 `retainedTabKeys` 无效且引入动画回归。真因是 `stateLoaded`/`rootOk`/`state` 等是 `MainScaffold` 的**值参数**，被 NavEntry content lambda 捕获成快照值；无论 retained 还是 AnimatedContent 路径，缓存 Scene 都持有旧 lambda → 永久停在 `stateLoaded=false`，只有 push 二级页整体 dispose MainScaffold 再重建才刷新（=进出音量页恢复）。去掉 retained 不改变捕获问题。
1. **校验修复（稳定状态注入）**：恢复 `retainedIosTabKeys`（三页 Scene 常驻、Tab 淡入淡出、快切不丢帧、header morph 保留）；在 `MainScaffold` 用 `rememberUpdatedState` 把 `state/stateLoaded/rootOk/busy/moduleLatest/latest/checkingUpdate` 包成稳定 State 引用（对象身份不变、`.value` 每次重组更新），`pageContent` 读 `.value`。缓存 Scene 是活跃组合，读 `.value` 订阅快照 → 状态翻转时重组读到最新值 → 彻底修掉卡校验。`onCollapse` 里的 `selected` 是 `by` 委托状态、读的是 `.value`，不受缓存影响，未包。
2. **面板 Infinity 崩溃修复（三次定位，以字节码为准）**：真凶是**旧版把 LazyColumn 塞进 `Column(verticalScroll)`**——`verticalScroll` 给子项传 `Constraints.Infinity` → LazyColumn 崩，崩溃栈里的 `ScrollNode.measure` 就是它（不是 AAR sheet body）。前两次按本地 prerelease 源码的 `SheetBodyColumn` 推断「祖先传 Infinity、weight 失效、heightIn 兜底」全是错的前提：**线上依赖 `glasmio-ui:0.1.6` AAR 与本地源码不一致**（AAR 无 `SheetBodyColumn`、body 是标准 Column、无 verticalScroll），且 AAR sheet body 其实**有界**（measurePolicy 给 `maxHeight=surfaceHeight` 有限值）。最终修法：长列表已拆到独立的 `IosLazySheet`（content 是 `Box(fillMaxWidth().weight(1f)) { LazyColumn(fillMaxSize()) }`，对齐官方 demo SheetsDemo 的验证写法），全程不碰 verticalScroll。三种方案（原 weight / 中间 heightIn / BoxWithConstraints+height）在 AAR 有界 body 下都能 work，关键是**不能把 LazyColumn 放回 verticalScroll**。MIUIX 分支 content 普通 Column、`IosScrollSheet` 短面板均无 LazyColumn，未改。
3. **删除底栏孤儿组件**：彻底删除无调用方的 `LiquidBottomTabs.kt`/`LiquidBottomTab.kt`/`FrostedCapsule.kt`/`DampedDragAnimation.kt` 及连锁孤儿 `WrapHighlightStyle.kt`/`BackdropAdaptiveLuminance.kt`/`LiquidBackdropLuminance.kt`（逐个核实零引用）；保留仍在用的 `NavIconTuning`/`GlassBlurStrength`/`DragGestureInspector`/`InteractiveHighlight`/`LiquidTopBarButton`/`LiquidGlassPill`。同步更新 `NOTICE.md` 的血缘/重写进度/文件对应表。
4. **移植参考页未动**：用户提「第三方许可证也去掉」，但 `ThirdPartyLicensesPage` 的 12 条全是仍在用的真实依赖、无底栏组件条目；带 AndroidLiquidGlass 字样的是 `PortingReferencePage`，其血缘仍被在用的顶栏玻璃组件使用，删除会违反 Apache/AGPL 署名要求。已向用户说明、待其确认，本批不删。
5. **日志口径**：三项均为 iOS 测试版特性或底层清理，正式版用户无新增可见变化 →`update.md` 不写条目（批十八已记的两条保留）。
6. **验证**：`compileDebugKotlin` 全程通过。**尚未实机验证**——需用户确认：①iOS 刚进主页直接完成校验、不再需要进出音量页；②三栏切换恢复 Tab 淡入淡出、快切不丢帧、1↔2 按钮 morph 仍在；③快照面板不再 Infinity 崩溃；④锁页官网入口、澎湃OS 标准底栏无回归。未提交未推送。

### 2026-12-17 批二十（iOS 锁定隐藏右上角按钮 + 松绑组件/设置页按钮 + 对齐返回键动画）

> 用户反馈 iOS 主题三点：①界面页锁定时右上角按钮应隐藏；②组件页/设置页按钮不该被校验拦截；③按钮"无→有/有→无"要对齐 demo 左上角返回键的出现/消失动画。改前派两个子代理核实 header 显隐机制、presence 动画源码与纯状态切换触发链。仅 App 端 iOS header；模块端不动。

0. **隐藏条件**：新增 `iosLocked = stateLoaded && rootOk==true && !iosModuleVerified`（`App.kt:1756`），严格等价 `HomePage.kt:171-177` 的 `lockReason != null`；校验中（`!stateLoaded`/无 root）不算锁定，按钮仍在场，避免「出现→消失→出现」。
1. **隐藏写法（关键）**：`iosHeader` 的 `trailing` 改为 `if (tab==0 && iosLocked) emptyList() else listOf(GlasmioHeaderGroup(...))`（`App.kt:1855`）。必须整组移除 `emptyList()`——官方 `GlasmioNavigationScaffold` 的 group presence + layer visibility 动画认 `LayerKey`/group key；「保留 group 但清空 actions/content 或改 visualKey」会留下 visibility 在插值但 content 为空的层，正是用户说的「只有动画没有按钮」。子代理核实：`emptyList()` 走 group presence 淡出（spring ~0.416s），切到组件/设置页时整组淡入，与 demo 返回键（`MainActivity.kt:558-565`）同一套动画。
2. **纯状态切换也有动画**：header lambda 在 overlay 每次重组都重算 spec（`GlasmioNavigationScaffold.kt:374-375`），`iosLocked` 是 `mutableStateOf` 派生值，锁定瞬间 signature 变化 → spring 淡出，无需额外触发导航。无需 beginNavigation（会干扰 body 转场）或写法 b（残留空玻璃层）。
3. **松绑校验门槛**：组件页 `component-config`、设置页 `settings-theme` 的 onClick 去掉 `iosGuard()`，直接 `onOpenConfig()`/`onOpenUiSettings()`（`App.kt:1812/1826`）；界面页 `sysui-kill`/`sysui-interface` 保留 `iosGuard()`。校验门槛现在只约束界面页操作。
4. **日志口径**：iOS 主题（测试版特性）UI 调整 →`update.md` 不写。
5. **验证**：`compileDebugKotlin` 通过。动画机制已做源码级双重确认。**尚未实机验证**——需用户确认：①界面页锁定时右上角按钮淡出消失、切到组件/设置页淡入出现（对齐返回键动画）；②组件页配置 / 设置页主题按钮可点、不再被校验拦截；③锁定中出现按钮空转动画的问题消失。未提交未推送。

### 2026-12-17 批二十一（修 iOS 快照详情弹窗 Infinity 崩溃：SnackbarHost 移出滚动列）

> 用户实机反馈：iOS 主题下快照页点开二级界面（详情弹窗）直接崩溃，搜索结果进详情同样崩；贴出 02:28 新包当场 logcat，栈为 `IllegalStateException: Vertically scrollable component was measured with an infinity maximum height constraints`，落点在 `LazyList.measure`，外层 `DialogLayout → BoxWithConstraints → DrawBackdrop → Column(verticalScroll) → Box → Box → LazyColumn`。仅 App 端；模块端不动。

0. **根因**：按栈逐帧还原——`DialogLayout → AlertSurface(玻璃) → Padding(8,8,8,24) → Column` 是 `GlasmioAlertDialog`；其内 `Column(fillMaxWidth + verticalScroll)` 是 `IosDialogs.kt` 的 `IosCenteredDialog`；再内 `Box(fillMaxWidth) → Box(padding×2, fillMaxWidth) → LazyColumn` 是 `SnapshotSheet` 详情弹窗 content 里的 `SheetFeedback` → miuix `SnackbarHost`（源码 `Snackbar.kt:272`：`Box { LazyColumn(reverseLayout=true) }`，即使没有提示也始终组合/测量）。`Column(verticalScroll)` 会给子项传 `Constraints.Infinity`，`SnackbarHost` 的 `LazyColumn` 一测就抛异常。此前误判的「旧包/缓存」「IosLazySheet 字节码」均已排除（新包 md5 一致、`IosLazySheet` 无 verticalScroll）。
1. **改前**：`AppDialog` 只有 `content`；`IosCenteredDialog` 把 `content()` 整块包进 `Column(fillMaxWidth.verticalScroll)`，`SnapshotSheet` 详情对话框把 `SheetFeedback` 写在 content 最内层 `Box` 里，随 content 一起落进滚动列 → `SnackbarHost` 内 `LazyColumn` 拿无限高崩溃。提示条也无法在弹窗窗口内正常显示。
2. **改后**：`AppDialog` / `IosCenteredDialog` / `MiuixDialog` 增加 `overlay: @Composable BoxScope.() -> Unit = {}` 插槽；iOS 分支渲染为 `Box(fillMaxWidth) { Column(fillMaxWidth.verticalScroll) { content() }; overlay() }`——浮层在滚动列**外面**，拿到弹窗有界高度；miuix 分支同样用 `Box` 包住原 `Column` 并把 `overlay()` 叠在最后。`SnapshotSheet` 详情对话框把 `SheetFeedback` 从 content 的 `Box` 里挪到 `overlay = { … }`，位置/内边距不变（`align(BottomCenter).padding(horizontal=16).padding(bottom=12)`）。
3. **影响面**：只有 `SnapshotSheet` 用到了 `overlay`；`GlassSheet` 三处 `SheetFeedback` 本来就在滚动容器之外，未动。iOS 与澎湃OS 详情弹窗的提示条宿主均在各自窗口内、且在滚动列外，避免同类问题复发。
4. **日志口径**：iOS 主题与相关弹窗重构均为测试版引入，正式版用户无感知 →`update.md` 不写条目。
5. **验证**：`assembleDebug --offline` 通过。**尚未实机验证**——需用户确认：①iOS 主题快照页点列表项进详情不再崩溃、二级视图切换正常；②搜索弹窗点结果进详情同样不崩；③详情里「设为救砖 / 导出」提示条仍在弹窗底部显示。未提交未推送。

### 2026-12-17 批二十二（iOS 一级页切 tab 保留小顶栏状态与顶部模糊）

> 用户反馈：iOS 主题下设置页（一级页）往下拉进入小顶栏状态，切到组件页或界面页再回来，小顶栏状态和顶部模糊都丢了。仅 App 端；模块端不动。

0. **根因**：三个一级页的滚动位置由 `retainedTabKeys` 保留，切回来时列表仍停在下方；但 `App.kt` 里 `iosTitleProgress`（0=展开 / 1=收起）是单一变量，且 `LaunchedEffect(selected) { iosTitleProgress = 0f }` 每次切 tab 都清零。同时 `onCollapse` 回调带 `if (page == selected)` 过滤，后台页进度被丢弃；回切时页面是 retained 的，`ScrollPage` 的 `LaunchedEffect(collapse)` 不会重新 emit，顶栏进度永远停在 0 → 大标题已滚走、小标题不出现、模糊不生效。
1. **改前**：`iosTitleProgress` 单变量，切 tab 清零；`onCollapse` 仅当前页写入；顶栏标题/模糊读这个全局值。
2. **改后**：`App.kt` 用 `iosTitleProgresses = remember { List(3) { mutableFloatStateOf(0f) } }` 按 tab 各存一份进度；`iosTitleProgress` 直接取 `iosTitleProgresses[selected].floatValue`；三个页面 `onCollapse = { p -> iosTitleProgresses[page].floatValue = p }` 不再按 selected 过滤（各写自己的槽位，互不干扰）；`LaunchedEffect(selected)` 只重置重启键确认（`iosKillArmed`），不再清顶栏进度。切页时取目标 tab 自己的进度：设置页收起态切到组件页（组件页未滚动）仍为展开态，切回设置页则按保存值恢复小顶栏与模糊。
3. **日志口径**：iOS 主题为测试版特性，正式版用户无感知，`update.md` 不写条目。
4. **验证**：`assembleDebug --offline` 通过。**尚未实机验证**——需用户确认：①设置页滚到小顶栏 → 切组件/界面页 → 切回，小顶栏与顶部模糊保留；②组件页未滚动时从设置页切过去，顶栏仍是展开态、无残留模糊。未提交未推送。

### 2026-12-17 批二十三（修 iOS 开始测试读旧 logMode 被拦 + 拦截跳转改到界面设置）

> 用户反馈：iOS 主题下系统界面页点「开始测试」被日志模式拦截，HyperOS 主题正常；且拦截提示的跳转点错位置（运行模式早先已从「设置」挪到「界面 → 界面设置」）。仅 App 端；模块端不动。

0. **根因（缓存）**：iOS 一级页走官方 NavDisplay + `retainedTabKeys` 缓存 Scene，`pageContent(page)` 闭包被缓存，闭包里的普通 lambda 参数（`onStart` 等）是首次组合那份，它又闭包捕获了首次 `uiState`（模块状态尚未加载，`logMode` 默认 `"0"`）。之后状态加载为实际档位，回调仍是旧闭包 → 判定 `uiState.logMode == "0"` 为真被拦。此前批十八/十九只给 `state / stateLoaded / rootOk / busy / moduleLatest / latest / checkingUpdate` 包了 `rememberUpdatedState`，回调与 `pagePadding` 漏包。HyperOS 走 HorizontalPager 每次用新 `pageContent`，所以不复现。
1. **改前**：`pageContent` 里 `onStart = onStart`、`onOpenAbout = onOpenAbout`、`onSetConf = onSetConf`、`padding = pagePadding` 等直接引用首次闭包；日志模式拦截跳转 `jumpTab = 2`（切到设置 tab，但「运行模式」已不在设置页），按钮文案「去设置」。
2. **改后**：`MainScaffold` 内给所有跨缓存回调补 `rememberUpdatedState`（`onStart / onStop / onPickRescue / onPickTarget / onPickMainTarget / onOpenInterfaceSettings / onOpenVolumeCheck / onExportModule / onOpenConfig / onOpenUiSettings / onOpenDebug / onOpenCache / onOpenMcp / onOpenAbout / onCheckUpdate / onSetConf`）以及 `pagePaddingLive`；`pageContent` 传给三页的参数全部改成 `{ xxxLive.value() }` 包装（缓存里只留 UI 状态，回调取最新）。App 端 `onStart` 的日志模式拦截改为 `push(Route.InterfaceSettings)`，按钮文案改「去界面设置 / Interface settings」。
3. **日志口径**：iOS 主题与界面调整为测试版特性，正式版无感知，`update.md` 不写条目。
4. **验证**：`assembleDebug --offline` 通过。**尚未实机验证**——需用户确认：①iOS 下运行模式为「日志 + 救砖」时，系统界面页点开始测试能正常启动，不再被拦；②运行模式为「完全禁用」时仍被拦截，点「去界面设置」直接打开界面设置二级页（不是切到设置 tab）；③HyperOS 主题行为不变。未提交未推送。

### 2026-12-17 批二十四（iOS 配置页崩溃阈值并入救砖逻辑卡 + 二级页状态实时化）

> 用户反馈：iOS 端界面配置页（InterfaceSettingsPage）「增强救砖」和下面的「崩溃阈值」进度条卡没合成一个卡；并且增强救砖开启后的 UI 更新没了、像功能失效。仅 App 端；模块端不动。

0. **根因**：iOS 分支的崩溃阈值是独立 `item { AnimatedVisibility(enhanced) { IosSliderRow(...) } }`，`IosSliderRow` 默认 `grouped=true` 自己套 `IosGroup`，所以永远另起一张卡；miuix 侧阈值（`CardSliderPreference`）虽然也单列，但 iOS 要求是同一张卡。另外 `entry<Route.InterfaceSettings> { InterfaceSettingsPage(state = uiState, ...) }` 的 entry content lambda 只建一次、捕获首次 `uiState`——页面停留期间 App 状态更新（增强救砖开启写盘/回读、老配置兜底修正等）传不进页面，`state.volumeAssessed`、`state.logMode` 等一直是进入时的旧值，UI 不跟着更新。
1. **改前**：iOS 崩溃阈值单独一张卡（`grouped=true`）；二级页（界面配置）state 是首次快照，停留期间状态变化不更新界面。
2. **改后**：iOS 分支把崩溃阈值 `IosSliderRow` 移进「救砖逻辑」`IosGroup` 内、放在「屏蔽系统救援」之后，`grouped = false`（卡内行，补分隔线），删掉独立的 item；`App()` 新增 `uiStateLive = rememberUpdatedState(uiState)`，`entry<Route.InterfaceSettings>` 传 `state = uiStateLive.value`，页面停留期间也能拿到最新状态刷新 UI。
3. **日志口径**：iOS 主题为测试版特性，正式版无感知，`update.md` 不写条目。
4. **验证**：`assembleDebug --offline` 通过。**尚未实机验证**——需用户确认：①iOS 配置页开启增强救砖后，崩溃阈值滑条出现在「救砖逻辑」同一张卡里（不再独立一张卡），「屏蔽系统救援」收起；②关闭增强后阈值收起、屏蔽行回来；③增强救砖开启/回读后页面状态正常刷新。未提交未推送。

### 2026-12-17 批二十五（miuix 崩溃阈值合卡 + 一级页状态实时刷新）

> 用户反馈：miuix 主题下界面配置页「增强救砖」和「崩溃阈值」仍不是一张卡；开启/关闭相关开关后「界面页」状态没有及时显示或消失，澎湃OS 同样不刷新（不是 iOS Scene 缓存问题）。仅 App 端；模块端不动。

0. **根因**：
   - miuix 分支的崩溃阈值仍是独立 `item { AnimatedVisibility(enhanced) { CardSliderPreference(...) } }`，不在「救砖逻辑」`SectionCard` 里，所以另起一张卡。
   - `entry<Route.Main> { MainScaffold(state = uiState, ...) }` 传的是当前 composition 的普通 val `uiState`（非 State 引用），入口内容被保留时捕获到的是旧对象；`MainScaffold` 内 `stateLive` 也只在参数更新时才变，导致界面页状态卡（守护中 / 系统救援已屏蔽 / PID / 救砖次数）不随配置操作及时刷新，两条主题共用同一入口所以都中招。
   - `toggleWatch` 起停守护后只更新了页面内局部 `status`，没有通知 App 重新 `readState()`，`state.daemonRunning` 一直停在旧值；HomePage 的定时轮询又只在 `daemonRunning == true` 时才跑，开启后永远不会主动刷新。
1. **改前**：miuix 崩溃阈值单独 `CardSliderPreference` 一张卡；`Route.Main` 收普通 `uiState` 快照；起停守护不触发全局状态刷新。
2. **改后**：`InterfaceSettingsPage` miuix 分支把阈值 `AnimatedVisibility` 移进「救砖逻辑」`SectionCard`（屏蔽系统救援之后），控件换 `SliderInputPreference`（裸控件，不自带卡壳），删掉独立 item 与 `CardSliderPreference` 引用；`App.kt` 的 `entry<Route.Main>` 改传 `state = uiStateLive.value`（`Route.VolumeCheck` 的 `alreadyPassed` 同步改读 `uiStateLive.value`）；`toggleWatch` 起停守护并读回状态后调 `ConfigBus.bump()`，让 App 立刻 `refresh()` 同步 `daemonRunning` 等字段，界面页状态卡随之刷新；`HomePage` 的「系统救援已屏蔽」随 `rescueOff` 乐观值/回读值实时变化。
3. **日志口径**：iOS 主题与配置页调整为测试版特性，正式版无感知，`update.md` 不写条目。
4. **验证**：`assembleDebug --offline` 通过。**尚未实机验证**——需用户确认：①澎湃OS 配置页开启增强救砖后，崩溃阈值滑条出现在「救砖逻辑」同一张卡内，关闭后收起；②iOS 同样正常；③在配置页开/关守护或屏蔽系统救援后，回到界面页状态卡的「守护中 / 系统救援已屏蔽」立即更新，断开再开也同步。未提交未推送。

### 2026-12-17 批二十六（屏蔽系统救援改由 App 直接写 AMS + 按屏蔽值判定状态 + 模块端移除 AMS/DeviceConfig 代码）

> 起因：误判「屏蔽系统救援在模块端开不了」——用户后确认功能没坏，此前一直点开的是「增强救砖」。经评估 App 直接写 AMS 的方案仍更优（少一次进程往返、状态即时、判定不漏），决定保留；并顺势把模块端整套 AMS/DeviceConfig/`ctl rescue` 代码删掉以精简模块体积。两端都动。

0. **背景更正**：原排查把「屏蔽开关打不开」归因于模块 `ctl rescue` / `limit.cache` 写入失败，实为误操作（开启的是增强救砖）。屏蔽功能本身一直可用；真正值得修的是「已屏蔽」判定沿用模块 `ctl boot` 的 `state=off`（按 `limit > 100` 判），与 App 实际写入值耦合且带 30 秒缓存。
1. **改前**：`Module.setRescueOff` 走 `Root.ctl("rescue off/on 30")`；`readState()` 里 `rescueOff = rs["state"] == "off"`、`crashLimit = rs["limit"]`；`setCrashLimit` 只写 `settings put global` 并用 dumpsys 回读。模块端 `ctl.c` 带整套 `dc_get/dc_put`、`ams_read_limit/ams_apply_limit`、`diag_limit`、`limit_cached/limit_store`、`cmd_rescue`、`ctl boot` 的 `##RESCUE` 段及 `limit.cache`。
2. **改后（App 端）**：
   - `Module.kt` 新增 `RESCUE_BLOCK_LIMIT = 999999`；`ModuleState.rescueOff` 改为派生属性：`crashLimit` 解析后 `>= RESCUE_BLOCK_LIMIT` 才算已屏蔽（30 只是「日志 + 救砖」的抬升值，不算屏蔽）；`withConf("RESCUE_OFF")` 映射成写入对应上限。
   - `setRescueOff(off)` 改调 `setCrashLimit(off ? 999999 : 30)`；`setCrashLimit` 同时写 `settings put global activity_manager_constants` 与 `cmd device_config put activity_manager`（三个键，失败退回 `device_config` 二进制），等 0.3 秒后按 DeviceConfig → global → dumpsys 顺序回读，回读值写入 App 自己的 `amsLimitCached` 并刷新时间戳。
   - `readState()` 每 5 秒（写入时立即刷新）在同一命令链里追加 `##::LIMIT::` 段用同一段 shell 读 AMS 上限并覆盖 `crashLimit`；**不再解析模块 `##RESCUE` 段**（模块已不输出）。
   - `App.kt` 的 `rescueToggleCb` 改以 `CRASH_LIMIT` 作 pendingConf 键，成功后按回读确认值乐观更新 `state.crashLimit`；失败才重新 `readState()` 还原。
3. **改后（模块端）**：`ctl.c` 删除 `dc_put/dc_get`、`read_limit_dumpsys`、`ams_read_limit`、`ams_apply_limit`、`diag_limit`、`limit_cached/limit_store`、`cmd_rescue`、`p_limit_cache` 与 `limit.cache` 初始化、`##RESCUE` 段、`rescue` 子命令分发；`usage` 只留 watch/boot 说明。中英文语言表删掉 `ok/fail_rescue_*`、`diag_dc_fail/diag_global_fail`、已无引用的 `webctl_usage`，`ctl_usage_rescue` 改为 `ctl_usage_watch`（文案去掉 `rescue`）。`hm` 由 95320 → 92072 字节（-3248）。
4. **兼容性**：旧版 App 配新模块将无法开/关屏蔽系统救援（旧 App 仍调 `hm ctl rescue`）；新 App 配旧模块正常（App 自己读写 AMS 并忽略模块 `##RESCUE` 段）。按「App 与模块同步升级」前提接受。
5. **日志口径**：功能未坏，不算修复；`update.md` 不写条目（`修复屏蔽系统救援无法开启且状态错判` 已撤回）。模块端为内部精简、用户无感知，`module/main/update.md` 不写。
6. **验证**：`assembleDebug --offline` 通过；`sh module/build-bin.sh` arm64 编译通过。**尚未实机验证**——需用户确认：①界面配置页开关「屏蔽系统救援」立即成功、开关不弹回；②界面页状态卡「系统救援已屏蔽」随开/关即时出现和消失（上限 30 时不显示）；③增强救砖开启自动屏蔽、关闭后保持屏蔽，手动关屏蔽后上限回到 30。未提交未推送。

### 2026-12-17 批二十七（补旧版兼容 + 清理无用配置 + apk.1 选择与导入 + 日志保留设置）

> 用户要求：补齐旧版兼容的小缺口并删无用配置；选择 APK 支持 `.apk.1`；组件（主页待测apk）开测时直接安装、界面（待测界面）先放临时目录改名再放；设置页「日志目录」下新增「日志保留」下拉（默认 1 天，可选 1 / 3 / 7）。用户确认：保留 `rescuePath/rescueSize` 旧迁移，日志保留只管 `LOG_DIR` 下的日志。两端都动。

0. **旧版兼容补齐**：
   - `Logcat.kt` 的 `LastRun.text()` 补 `rolled_back`（已回滚到预装版）/ `rollback_failed`（回滚失败）映射；`rescue_failed` 保留兜底旧数据。
   - `Logcat.install()` 启动时整块删掉旧版 `files/apk/` 目录（`ApkStore.LEGACY_DIR` 由 `private` 改为 `const` 供引用），兑现原注释里「换目录后顺手清掉」的承诺。
1. **清理无用配置**：
   - `LogConfig` 删掉只写不读的 `targetSize`（字段 / load / save 及 `App.kt`、`McpTools.kt` 写入点）；旧迁移用的 `rescuePath` / `rescueSize` 与 `ApkStore.ensureRescue()` 保留。
   - `module/main/config/settings.conf` 删掉无引用的 `RESCUE_APK_PATH` 以及只写不读的 `CHECK_ANDROID_SDK`、`CHECK_DEVICE`；`ctl.c` 的 `check save` / `check verify` 不再 `conf_set` 后两项（打印环境信息仍保留）；`install.c` 新增 `legacy_conf_key()`，合并旧配置时把这三个已废弃键过滤掉，老设备升级后也清干净。
2. **apk.1 选择与导入**：
   - `Picker.kt` 的 `buildSourcePickIntent` 在 `EXTRA_MIME_TYPES` 里补 `application/zip`、`application/x-zip-compressed`，提高 `.apk.1` 在 MT 管理器里的可见性（仍以 `APK_MIME` 为主类型，避免通配类型把 MT 带进选文件夹模式）。
   - 改前：界面页「待测界面」只取真实路径不复制，`.apk.1` 原样写进 `TARGET_APK_PATH`，开测时被模块端 `ctl.c` 的 `is_apk()` 拒掉。改后：`App.kt` 的 `TARGET` 分支改走 `copyPickedFile()`（复制到 `files/picked/`，`normalizeName` 把 `.apk.1` 还原成 `.apk`），校验包名通过后把副本路径写入 `TARGET_APK_PATH`；失败时删除副本。救砖界面原本就走这条链路。
   - 主页「待测apk」（组件）保持开测时 `stageTarget()` 复制到 `cache/stage` 后直接 `pm install`（stdin 喂包，不依赖后缀），选包校验仍按包名 `miui.systemui.plugin`。
3. **日志保留设置**：
   - 模块端早已有 `LOG_RETENTION_DAYS`（默认 1，`logd` / `actiond` / `ctl` 清理 `LOG_DIR` 下 `.log`），缺 App 入口。`ModuleState` 新增 `logRetentionDays`（`withConf` / `confValue` / `readState` 同步），写配置走通用 `writeConf`。
   - `SettingsPage.kt` 在「日志目录」下方新增「日志保留」：iOS 用 `IosMenuRow`、miuix 用 `LiquidSelectPreference`（复用页面现有 `select` Host），四个选项为 `1 天 / 3 天 / 7 天`，写入 `LOG_RETENTION_DAYS`。
4. **日志口径**：`update.md` 新增「新增日志保留时长设置」「修复 apk.1 安装包无法选择」；`module/main/update.md` 更改段加「清理旧版残留配置项」。
5. **验证**：`compileDebugKotlin --offline` 通过；`sh module/build-bin.sh` arm64 编译通过（`hm` 92072 → 91992 字节）。**尚未实机验证**——需用户确认：①MT 管理器里能看到并选中 `.apk.1`，界面待测选择后包名校验通过、开测正常，组件 `.apk.1` 开测能装；②设置页「日志保留」两套主题都显示在日志目录下方，改 1 / 3 / 7 写入生效；③老设备升级模块后 `settings.conf` 不再出现 `RESCUE_APK_PATH` / `CHECK_ANDROID_SDK` / `CHECK_DEVICE`。未提交未推送。

## 批二十八（b7def48 之后，未提交）：组件全局常驻救砖

1. **需求**：组件配置页（主页右上角）新增「全局常驻救砖」，与界面设置页那套全局常驻守护（模块 watchd）互斥；检测到系统界面组件 `miui.systemui.plugin`（装在 `/data/app`）被更新时，进入可自定义秒数的观察期，抓日志，流程直接复刻主页「开始测试」安装完成后的那段。
2. **新增 `core/ComponentWatch.kt`**：App 本地状态（SharedPreferences `component_watch`），存开关 `enabled` 与观察秒数 `observeSeconds`（默认 60，范围 10~180）。事件源是 Android 包替换广播，不写模块 settings.conf。
3. **新增 `core/ComponentWatchService.kt`**：前台服务保活 + 动态注册 `ACTION_PACKAGE_REPLACED`（`addDataScheme("package")`，targetSdk 37 用 `Context.RECEIVER_EXPORTED`。只认 `schemeSpecificPart == miui.systemui.plugin`；命中后以 `Logcat.start(targetApk = "")` 跳过安装、直接复刻安装后流程：抓宿主 `com.android.systemui` 的 crash 日志 + pluginMode 三路判定 + 回滚/装回救砖组件 + 写 LastRun + 同步救砖计数。观察期重复命中时取消上一轮，避免两轮日志互踩。`AndroidManifest.xml` 声明该服务（`specialUse`）。
4. **互斥**：`ConfigPage` 开组件常驻时现读 `Module.watchStatus()`，watchd 在跑就 `watchStop()`；`InterfaceSettingsPage.toggleWatch` 开界面守护成功时，把 `ComponentWatch.enabled` 置 false、停组件服务。两处都 `ConfigBus.bump()` 刷新跨页状态。`MountApplication.onCreate` 里 `ComponentWatch.load()`，开着就重拉服务，进程重启后恢复监听。
5. **UI**：`ConfigPage` 的「抓取」卡下方新增「组件守护」卡（iOS `IosGroup` / miuix `SmallTitle+SectionCard`），开关 `全局常驻救砖` + 副标题；观察时长滑条随开关用 `AnimatedVisibility` 收起/展开，两套主题各自写全 `t()` 文案。
6. **更新日志**：`update.md` latest 新增「新增组件全局常驻救砖」。模块端无改动，未动 `module/main/update.md`。
7. **验证**：`compileDebugKotlin --offline` 通过。**尚未实机验证**——需用户确认：①开组件常驻后更新 miui.systemui.plugin，是否在观察期抓到宿主日志并提交砖/回滚、LastRun 是否落盘；②两套主题开关与观察时长显示、互斥（开一个另一个自动关）是否正常；③进程被杀/重启后常驻监听是否恢复。未提交未推送。

## 批二十九（批二十八之后，未提交）：右上角按钮持久位置 + 观察期卡修正

1. **需求**：① iOS 一级页右上角按钮未设置持久位置，切到隐藏状态栏的界面时跳动（小标题走 `stableStatusBarsPadding`、底栏走 `stableNavigationBarHeight` 都不跳，唯独按钮跳）；② 组件配置页观察时长显示条件写反，且不该单独开一个分区，要和「全局常驻救砖」同一张卡。
2. **跳动根因**：右上角按钮由官方 `GlasmioNavigationScaffold` 的 header 绘制（App.kt `iosHeader`，约 1809 / 1979 行），顶部间距走 aar 内部 `glasmioPageHeaderInsets`（`statusBars` 感知可见性，`GlasmioPageSafeArea.kt:60`），状态栏隐藏时归零，按钮上跳一个状态栏高度。小标题/底栏走 `*IgnoringVisibility` 稳定高度不跳。
3. **改法（保 morph）**：不把按钮挪回自绘顶栏（那会丢官方 group 的切页 morph），改为给每个 `GlasmioHeaderAction` 的 content 套一层 `StableTopButton`（App.kt 新增 @Composable，约 2165 行）：`offset(y = stableStatusBarHeight() - statusBars)`，实时为 0 时补满稳定高度，使按钮绝对位置恒定。offset 不改测量，官方 group 的 presence/scale/位移 morph 照常跑。四个按钮（重启 / 界面设置 / 配置 / 主题）的 content 都包了。
4. **观察期修正（ConfigPage.kt）**：iOS 与 miuix 都把「观察时长」滑条并进「组件守护」同一张卡，删掉原来独立的 `IosGroup("观察期")` / `SectionCard` 分区；显示条件由 `visible = ComponentWatch.enabled` 反转为 `visible = !ComponentWatch.enabled`（开关关闭时才露出给人调，开着时收起）。
5. **更新日志**：`update.md` latest 修复段加「修复 iOS 右上角按钮切换页面时跳动」；观察期合卡属 UI 改动，并入已有「改进应用UI」。模块端无改动，`module/main/update.md` 未动。
6. **验证**：`compileDebugKotlin --offline` 通过。**尚未实机验证**——需用户确认：①切到隐藏状态栏的界面再回来，右上角按钮不再跳；②切页时 1↔2 按钮 morph 动画正常；③组件配置页观察时长与开关同卡、开关关闭时显示、开启时收起。未提交未推送。

## 批三十（批二十九之后，未提交）：右上角按钮跳动改由 Glasmio 库源头修复

1. **背景**：批二十九用 `StableTopButton` 给每个 `GlasmioHeaderAction` 的图标 content 套 `offset(y=稳定−实时)`，实测「按钮**背景**仍上跳、没吃到持久化」。根因：aar 里按钮分两层画——图标 `layer.content()`（GlasmioNavigationScaffold.kt:1071）和玻璃背景 `GlassSurface`（`:1083` hitActions），两层在同一 Layout 里 `placeRelative(x,0)`（`:1174/:1177`）叠放，整体由 header 的 `padding(top=headerTop)`（`:399`）定位；`headerTop` 取 `glasmioPageHeaderInsets`（`statusBars` 感知可见性），状态栏隐藏时归零。只补图标 content → 图标稳、背景跳且错位。
2. **为什么改源码**：Glasmio 是编译好的 aar 依赖（`io.github.neoruaa.glasmio:glasmio-scaffold:0.1.6`），本地 `source/Glasmio` 那份源码改了不生效；`GlasmioHeaderSpec`/`HeaderAction` 都没暴露 header 垂直间距参数（`:73-103`），App 侧无法从外部推动背景层。用户拍板：拉源码、联网编、替换 AAR。`source/Glasmio` 本地仓库与 origin/main 同步（0 0，VERSION_NAME=0.1.6），ghfast.top 代理 DNS 不通不影响（本地已是最新）。
3. **改法（源头）**：`glasmio-scaffold/.../GlasmioNavigationScaffold.kt` 的 `headerTop` 由 `glasmioPageHeaderInsets` 改为 `maxOf(headerInsets, statusBarsIgnoringVisibility)`——状态栏显示时两者相等（行为不变），隐藏时用持久化高度兜底，header 整体（图标+玻璃背景+morph）钉在稳定位置。给 `GlasmioNavigationScaffold` 加 `@OptIn(ExperimentalLayoutApi::class)`（`statusBarsIgnoringVisibility` 是实验 API）。`GlasmioPageSafeArea.kt` 的 `glasmioPageHeaderInsets` 未动（避免波及横屏 12dp margin 逻辑）；第二处 headerTop（`:595` 滚动渐隐）未动。
4. **编译**：`source/Glasmio` 联网 `./gradlew :glasmio-scaffold:assembleRelease`。为对齐本机 NDK 临时把 `glasmio-glass/build.gradle.kts` 的 `ndkVersion` 由 27.1.12297006 改为本地有的 27.2.12479018（仅本地编译用，不随 AAR 下发）；`local.properties` 指向 /opt/android-sdk + /tmp/ndk/android-ndk-r27c。新 AAR 726889 字节（旧 699650），classes.jar 已含 `getStatusBarsIgnoringVisibility`。
5. **接入**：备份旧 AAR 到 `/tmp/glasmio-scaffold-0.1.6.aar.bak`，用新 AAR 覆盖 `~/.gradle/local-m2/io/github/neoruaa/glasmio/glasmio-scaffold/0.1.6/glasmio-scaffold-0.1.6.aar`，清掉 `modules-2` 与 `transforms` 里 scaffold 的旧缓存。App 侧 `build.gradle.kts` 零改动。
6. **App 侧回退**：删掉批二十九加的 `StableTopButton`（@Composable + 4 处 content 包裹）及其 import（`WindowInsets`/`statusBars`/`asPaddingValues`/`navigationBars`/`stableStatusBarHeight`），避免图标在库已修复后再被补一次。ConfigPage 的开关 toast 去掉（用户要求开启常驻救砖不弹 toast）。
7. **验证**：`compileDebugKotlin --offline` 通过；核对 App 编译产物里的 scaffold classes.jar 含 `getStatusBarsIgnoringVisibility`，确认吃到新 AAR。更新日志 `update.md` 已有「修复 iOS 右上角按钮切换页面时跳动」条目（批二十九加，同一问题），本轮换实现不需要新条目；两份 update.md 未改。模块端无改动。
8. **注意**：本次 AAR 替换只改了本地 `~/.gradle/local-m2` 与 `source/Glasmio` 源码，**未进 suiapp 仓库**。CI 或换机器编译会从 Maven 拉回官方 0.1.6（无此修复），需把改好的 scaffold AAR 一并纳入发布/本地镜像才持久。未提交未推送。

## 批三十一（批三十之后，未提交）：修复 Glasmio AAR 版本混杂导致的启动崩溃

1. **现象**：装机启动即崩，`NoClassDefFoundError: io/github/neoruaa/glasmio/ui/GlasmioNavigationBarStyle`，调用链 `GlasmioPageSafeAreaKt.getGlasmioPageHeaderInsets:62 → GlasmioAdaptiveNavigationKt.usesHorizontalNavigationBar:149 → glasmioNavigationBarStyle:142 → adaptiveNavigationBarStyle:153`，最终 ClassNotFound。
2. **根因**：批三十只把 HEAD 源码（6a9b620，12-12）编的 scaffold AAR 替换进本地 maven，ui/core/glass/icons/preference 仍是官方 0.1.6。而 HEAD scaffold 相对官方 0.1.6 新增了横屏导航逻辑，引用了 HEAD ui 才有的 `GlasmioNavigationBarStyle`（定义在 `glasmio-ui/.../GlassBottomBar.kt:140`）等一批类；官方 0.1.6 ui AAR（381 类）没有这些 → 运行时缺类。本地 Glasmio 是浅克隆（depth=1，仅 HEAD），拿不到官方 0.1.6 对应的旧源码。
3. **修法**：不再混搭，把 HEAD 源码全量 `./gradlew assembleRelease` 编出的 6 个 AAR（core/glass/icons/ui/scaffold/preference）全部覆盖本地 maven 的 0.1.6，清掉 `modules-2`/`transforms` 缓存。修前已将官方 AAR 备份到 `/tmp/glasmio-official-aar/`。
4. **验证**：`compileDebugKotlin --offline --refresh-dependencies` BUILD SUCCESSFUL（App 代码按官方 0.1.6 写，HEAD 全套 API 兼容，未改 App 源码）。核对 App 编译产物：ui classes.jar 含 `GlasmioNavigationBarStyle.class`，scaffold classes.jar 含 `getStatusBarsIgnoringVisibility`（批三十的持久位置修复）。打 debug 包 `HyperMount-debug-20.00.10.zip`。**尚未实机验证**。
5. **注意**：批三十末提到的「AAR 替换未进仓库、CI/换机器会拉回官方 0.1.6」问题依旧——本次是本机 full-glasmio 源码版本统一，换机器仍会崩，除非把这套 AAR 纳入仓库/本地镜像。未提交未推送。

## 批三十二（批三十一之后，未提交）：修复组件常驻后台启动前台服务导致的启动崩溃

1. **现象**：装机启动即崩，`ForegroundServiceStartNotAllowedException: startForegroundService() not allowed: service .../.core.ComponentWatchService`，调用链 `ComponentWatchService$Companion.start:176 → MountApplication.onCreate:35`。
2. **根因**：批二十八加的「进程重启恢复监听」把 `ComponentWatchService.start()` 放进了 `MountApplication.onCreate`。Application 创建时进程仍在后台，Android 12+ 禁止从后台 `startForegroundService()`，直接抛异常把整个 App 启动打挂。MCP 服务（McpService）正确做法是放在 `MainActivity.onCreate` 前台时机恢复。
3. **修法**：`MountApplication.kt` 只保留 `ComponentWatch.load(this)`，删掉 `if (enabled) start()` 与 import；`MainActivity.kt` 仿照 MCP，在 `McpService.start` 旁加 `if (ComponentWatch.enabled) ComponentWatchService.start(this)`（前台时机）；`ComponentWatchService.start()` 加 `runCatching` 兜底，后台被拒只记日志不崩，下次 Activity 冷启动会再试。
4. **验证**：`compileDebugKotlin --offline` 通过；打 debug 包 `HyperMount-debug-23.19.45.zip`。**尚未实机验证**——需用户确认能正常启动不再崩、组件常驻开关仍能在冷启动后恢复监听。未提交未推送。

## 批三十三（批三十二之后，未提交）：app.log 只留一天 + 组件常驻救砖复刻完整测试流程

1. **需求**：① 应用日志 app.log 只保留最近一天内容（用户选连 crash 文件一起清）；② 组件全局常驻救砖「监控启动了但救不回来」，用户要求「按原本的测试逻辑」——不改判定口径、沿用现有 recover。
2. **app.log 清理（core/AppLog.kt）**：新增 `RETAIN_MS=24h` 常量；`install()` 里调 `pruneOldLogs()`（一次性、持有 writeLock）。app.log 是单文件持续追加，过期不能删文件（会连今天的也没了），改为 mtime 早于 cutoff 就 `writeText("")` 清空重建，内部 files/logs 与外部副本都处理；crash-*.log 在内部 files/logs 与 cache/logs 两处按 mtime 删超一天的，全过期时保留最新一份给 pendingCrash 弹窗现场；外部 crash-latest.log 是最新一份镜像不动。判断口径统一用 lastModified（项目惯例），不解析文件名日期（无年份、跨年有歧义）。
3. **组件救砖根因**：调查确认 ComponentWatchService 本就走组件页同一份 SCRIPT_BODY（同一 Logcat.start / watch_crash / recover），并非「没用组件页的 SH」。真正问题是旧实现传 `targetApk=""` 跳过安装，只被动等一次自然崩溃：脚本开头 `logcat -c -b crash`（Logcat.kt:451）把更新瞬间崩溃抹掉，且 fatalThreshold=3 要求累计 3 次 SystemUI fatal，单次自然崩溃够不着 → 判定永不命中 → 从不执行 pm install/uninstall。组件页测试之所以能救，是因为「装包」会让 SystemUI 反复重启凑够判定。
4. **修法（core/ComponentWatchService.kt observe）**：广播命中后改走完整组件页测试流程——`pm path miui.systemui.plugin` 拿刚更新生效的 apk（挂载时即挂载点）→ `Logcat.stageTarget` 暂存 → 以非空 `targetApk` 调 `Logcat.start`，让脚本真正 install_apk 重装一遍触发判定，后面 watch_crash → recover → LastRun 全部沿用原本逻辑。补救砖包存在性预检（比照 MainPage.kt:266-271，配了却读不到就跳过）。判定口径、fatalThreshold、recover 一律不动，符合用户「按原本测试逻辑」。
5. **更新日志**：`update.md` latest 修复段补「修复组件常驻救砖不生效」「修复组件常驻开机启动崩溃」（后者是批三十二的启动崩溃修复，迟记于此）；更改段补「应用日志只保留一天」。模块端无改动，`module/main/update.md` 未动。
6. **验证**：`compileDebugKotlin --offline --rerun-tasks` BUILD SUCCESSFUL。打 debug 包 `HyperMount-debug-23.27.07.zip`。**尚未实机验证**——需用户确认：①更新组件后观察期是否重装组件、命中崩溃并提交砖/回滚、LastRun 落盘；②app.log 隔天启动后是否清空重建、crash 文件超一天是否被清（保留最新一份）。未提交未推送。

## 批三十四（批三十三之后，未提交）：组件常驻撤销重装、改按键决定救砖 + 观察时长范围调整

1. **需求**：用户否掉批三十三的「重装组件 apk 凑 fatal 判定」，要求「不要重装一遍」，改为「像界面页那样由音量键决定救不救」；观察时长下限改 90 秒、上限 300 秒、默认 180 秒。
2. **观察时长（core/ComponentWatch.kt）**：MIN 10→90、MAX 180→300、DEFAULT 60→180；`load()` 的 coerceIn 自动把老设备旧值抬进新区间。配置页两套 UI 的滑块范围都读这俩常量，无需改 UI。
3. **关键调查**：组件这套（MainPage + Logcat 脚本）本来没有音量环节，全自动判定；真正「按音量+救砖、音量−取消」在模块端 `actiond.c:1262-1453`（覆盖 SystemUI 挂载点，服务界面页）。App 端 `check` 系列只能单键等 10 秒，脚本无外部触发钩子。底层 `hm_key_wait(1,1,sec)` 已支持同时盯 up/down 且超时可配——这是复刻按键语义的正解。
4. **模块端（module/src/ctl.c）**：`cmd_check` 新增 `watch <sec>` 子命令 + `check_watch_bg()`，后台调 `hm_key_wait(1,1,sec,p_check_cancel,...)`，把 UP/DOWN/TIMEOUT/CANCELLED 原子写 check.out，复用 probe/result/cancel 那套 pid/out/cancel 文件协议。
5. **App 端接口（core/Module.kt）**：新增 `checkWatch(seconds)`（调 `hm ctl check watch`）；新增 `rescueComponent(rescueApk)`——有救砖包就 cp 到 /data/local/tmp 再 pm install 装回（和脚本 recover 一致），没有就走 `rollbackComponent()` 回滚预装版。
6. **组件守护（core/ComponentWatchService.kt observe）**：撤销重装——去掉 `pm path` + `stageTarget` + 非空 targetApk，`targetApk=""`、`autoRollback=false` 只抓日志；起 `Logcat.start` 后立即 `checkWatch(seconds)` 持续等键，轮询 `checkResult`：UP→`rescueComponent` 写 rescued/rolled_back、DOWN→写 kept、TIMEOUT/CANCELLED→保留现状；收尾 `checkCancel`，没按键决定时读脚本结论兜底。类注释同步更新。
7. **更新日志**：`update.md` latest 修复段加「修复组件常驻救砖重装问题」；UI 范围变化并入已有「改进应用UI」。模块端 `module/main/update.md` 新增段加「新增观察期持续等音量键命令」。
8. **验证**：`compileDebugKotlin --offline --rerun-tasks` BUILD SUCCESSFUL；`module/build-bin.sh` arm64 编译 hm 通过（92328 字节）。**尚未实机验证**，未提交未推送。

## 批三十五（未提交）：组件音量键救砖开关 + logcat 单文件复用与残留清理

1. **需求**：用户反馈设备上有一个 logcat 跑一小时不停；要求配置页顶部新增独立开关「启用音量键救砖」，给组件两条路径（组件页手动测试 + 组件全局常驻）同时加上音量键逻辑（界面页那套是模块端 actiond，保持原样）；按键与脚本自动判定**并存**；界面崩溃导致 PID 变化时重新 logcat 要先杀旧进程、复用同一文件，一次测试最多一个 log 文件。用户强调"换单文件应该就不会（泄漏）"——但单文件不解决孤儿进程，另做了清理兜底。
2. **音量键开关（core/VolumeRescue.kt 新建）**：独立 SharedPreferences `volume_rescue`，`enabled` Compose 状态；`watchAndDecide(ctx, sessionFile, seconds, rescueApk)` 封装 `checkWatch`→轮询 `checkResult`→UP 救砖 / DOWN 取消 / 脚本先结束返回 false，`settle()` 写 LastRun + 同步计数 + `Logcat.writeResult` 同步脚本 RESULT_FILE，避免按键结果被脚本 no_crash 覆盖。`finally` 里 `checkCancel`。
3. **配置页（ui/ConfigPage.kt）**：两套主题都在最顶部新增独立 card，toggle 只改 `VolumeRescue.enabled` + save，独立于常驻开关。`MountApplication.kt` 启动时 `VolumeRescue.load`。
4. **组件手动测试（ui/MainPage.kt）**：`LaunchedEffect(session?.file)` 日志轮询期间，开关打开时并行 `launch(IO) watchAndDecide`；`finally` 里 cancel keyJob + `Module.checkCancel`，测试结束/离开/停止都收掉等键后台。测试仍走 autoReplace 自动判定，两路并存。
5. **组件守护（core/ComponentWatchService.kt）**：`autoRollback` 恢复 true、`pluginMode` 恢复 true、fatalThreshold 读模块状态（恢复自动判定）；只有 `VolumeRescue.enabled` 时才起 `watchAndDecide`，按键决定则不读脚本结论、否则 `pollUntilEnd` 兜底。类注释同步。
6. **logcat 脚本（core/Logcat.kt SCRIPT_BODY）**：
   - 新增第 12 个参数 `LPIDF`（`logcatPidFile()`，files 目录 `sui_test.logcat.pid`），两处启动分支（setsid/nohup）都传。
   - 抽 `start_logcat()`：先按 LPIDF 杀旧 logcat，再 `logcat -b crash -v threadtime >> "$OUT"`（**append 不截断**，一次测试全程一个 OUT 文件），把新 PID 写 LPIDF。
   - 主抓取从 `sleep DUR` 改为按秒 `_T` 循环：`pidof PKG | awk '{print $1}'` 与 `_LAST_PID` 比较，变化即 `start_logcat()` 复用文件重抓；`RESULT_FILE != no_crash` 时 break。
   - `watch_crash` 命中瞬间先 `echo recovering > RESULT_FILE` 占位，避免 recover 里 killall 引起的 PID 变化触发误重抓、灌进装包流水；真结果 recover 后覆盖。
   - trap / 正常收尾 / App `start()` / `stop()` 都按 LPIDF 杀当前 logcat 并删文件，修孤儿进程泄漏。
   - 新增 `Logcat.writeResult(result)` 供音量键外部决定同步进 RESULT_FILE。
7. **更新日志**：`update.md` latest 新增段加「新增组件音量键救砖开关」，修复段加「修复日志进程残留不停」「修复界面重启产生多个日志」，UI 变化并入已有「改进应用UI」。模块端 C 代码未改，`module/main/update.md` 未动，本批只打 App 包。
8. **验证**：`compileDebugKotlin --offline --rerun-tasks` BUILD SUCCESSFUL（仅无关 deprecation 警告）；导出生成脚本 `sh -n` 通过，参数顺序 $11=救砖包 / $12=LPIDF 核对无误。**尚未实机验证**，未提交未推送。待确认：①配置页顶部开关出现、两主题都在；②手动测试/组件守护观察期按音量+救砖、音量−取消，与自动判定并存；③界面重启 PID 变化时日志仍是一个文件、旧 logcat 被杀；④不再有跑一小时不停的 logcat。

## 批三十六（未提交）：按键救砖时不再重启 logcat + 结果占位防覆盖

1. **需求**：用户指出「救砖那次安装不需要启动 logcat，因为是已经验证过的组件」。上一批加的「PID 变化重抓 logcat」把按键救砖 `killall com.android.systemui` 引起的 PID 变化也当成待测组件崩溃，重抓一路 logcat，把装包流水灌进日志。
2. **两条救砖路径对照**：自动路径（脚本内 `watch_crash → recover`）命中时先 `echo recovering > RESULT_FILE` 再 kill logcat，主循环见非 no_crash 就 break，**本就不会重抓**；只有按键路径（`VolumeRescue → Module.rescueComponent`，手动测试 + 组件守护共用）是 App 端直接 pm install、脚本不知情，主循环仍在跑，漏了占位——这才是要补的。
3. **core/VolumeRescue.kt**：UP 分支在 `rescueComponent` 前先 `Logcat.writeResult("recovering")` 落占位，脚本主循环下轮读到即 break、收尾 kill logcat，救砖安装期间不再有 logcat；真结果由 settle 装完后覆盖。
4. **结果竞态**：改为「脚本立刻退出」后暴露一个竞态——脚本收尾把 `recovering` 占位 `log "结果:"` 写进 `$RUN`，而手动页主轮询从 `$RUN` 读"结果:"行写 LastRun，会用占位覆盖 settle 写的真结果。修法：`VolumeRescue.decided`（@Volatile）在 `settle()` 写 LastRun **之前**置位，手动页 `MainPage.kt` 主轮询 `!p.running` 分支加 `!VolumeRescue.decided` 守卫跳过；每轮 effect 开头无条件 `decided=false`（覆盖开关关闭、watchAndDecide 不跑的情况）。守护页按键决定后直接 return，不走 pollUntilEnd，不受影响。
5. **脚本收尾那行 `log "结果:"` 保留**：自动路径无按键时靠它写 LastRun，删了会丢结论；只在 App 侧挡住占位覆盖。
6. **更新日志**：`update.md` latest 修复段加「修复按键救砖时日志重复抓取」。模块端 C 代码未动，`module/main/update.md` 未动，本批只打 App 包。
7. **验证**：`compileDebugKotlin --offline --rerun-tasks` BUILD SUCCESSFUL（仅无关 deprecation 警告）。**尚未实机验证**，未提交未推送。待确认：按键救砖期间不再重抓 logcat、日志里没有装包流水，且 LastRun/救砖次数仍是真实结果。

## 批三十七（未提交）：模块看门狗拉活 App + 音量键开关去副标题 + native 崩溃漏判修复

1. **需求**：①配置页顶部开关标题「启用音量键救砖」改「音量键救砖」、去掉副标题（两主题）。②全局常驻救砖新增存活逻辑，App 被杀也能拉回显示通知防误杀。③反馈「有时能记录日志但 60KB 不触发救砖」。
2. **需求对齐**：用两轮 AskUserQuestion 定死——存活选「模块 root 看门狗盯 App 进程、被杀 am start 拉 MainActivity」（非重写组件常驻到模块）；范围「跟随常驻开关」；明确告知界面端 watchd 本就不会拉 App、Android 强停后只有 root am start 能拉回 Activity。看门狗取"任一常驻开则 enable"（两开关互斥，统一对账）。
3. **60KB bug 调查结论**：`crash_hit` 按大小阈值 5KB 判定健康、60KB crash 日志必触发；`autoReplace`/组件守护 `autoRollback` 恒 true（watch_crash 必启动）。用户上传日志是 `beginning of events` 装包流水、零崩溃特征——真因是抓错缓冲或旧包（批三十四 autoRollback=false）。最小修复：`crash_hit` 把漏判的 `name: PKG` 换成 tombstone 的 `>>> PKG <<<` 匹配（和 fatal_lines 一致）。
4. **UI（ConfigPage.kt）**：两主题顶部开关标题改「音量键救砖」，iOS 删 subtitle、miuix 删 summary，整行删除。
5. **模块端（module/src/ctl.c）**：新增 keepalive 机制（单 ELF `hm ctl keepalive start|stop|status|daemon|guard`）：
   - `app_pid()` 按 cmdline 首段找 `com.xkspeed.HyperMount`；`keep_start_app()` fork 后 root `/system/bin/am start -n com.xkspeed.HyperMount/.MainActivity --user 0`。
   - 主进程 `keep_daemon_main()` 每 2 秒查 App，不在就拉起；guard 双进程互保（flock + pid 探活 + 重 exec，照搬 watchd）。
   - 状态落 `bin/.work/keepalive.enable`（跟随开关、清数据不丢），stop 先关 enable + 打 stop 标记防 guard 拉回，再 kill 两进程 + cmdline 扫残留。
   - 加 `#include <sys/file.h>`；`cmd_boot_start` 读 enable 开机自启；usage 加一行。
   - 编译 hm 94960 字节（原 92328）。
6. **App 端**：`Module.kt` 新增 `keepAliveStart/Stop/Status` + `syncKeepAlive()`（读 `watchStatus().running || ComponentWatch.enabled` 决定 start/stop）。`ConfigPage.toggleComponentWatch` 与 `InterfaceSettingsPage.toggleWatch` 末尾都调 `syncKeepAlive()` 对账。
7. **闭环**：看门狗是 root 进程、开机由 service.sh → cmd_boot_start 拉起、状态在模块侧；App 被杀 → am start 拉 MainActivity → onCreate 现有逻辑按 enabled 拉 ComponentWatchService / App.kt LaunchedEffect 拉 DaemonService，通知恢复。
8. **更新日志**：`update.md` 新增「新增常驻服务防误杀拉活」、修复「修复原生崩溃救砖漏判」，UI 并入已有「改进应用UI」；`module/main/update.md` 新增「新增应用常驻防误杀守护」。
9. **验证**：`compileDebugKotlin --offline --rerun-tasks` BUILD SUCCESSFUL；生成脚本 `sh -n` 通过、tombstone 匹配行确认在脚本中；模块 C `build-bin.sh` arm64 编译 hm 通过。**尚未实机验证**，未提交未推送。待确认：①开关文案；②开任一常驻后杀 App 能被拉回、通知恢复；③关常驻后不再拉；④开机自启；⑤root am start 在该机型/系统能成功（后台启动限制风险）。

## 批三十八（未提交）：组件守护最大时长拉到 10 分钟 + 音量键窗口缩到开头 1 分钟

1. **需求**：用户实测那份 60KB crash 日志是延迟崩溃——组件更新后约 4 分钟才连崩 10 次，而守护默认 180 秒观察期在崩溃发生前就关了判定窗口，日志抓到了却没人判。澄清「回滚肯定开着、开始测试能救回」后定位为窗口错配，非判定逻辑坏。用户定：观察时长改名「最大时长」、内置默认 600 秒（10 分钟），音量键只在开头 1 分钟有效，超时交回脚本自动判定。
2. **根因链（对比两路径）**：开始测试 `targetApk=staged` 装包当场制造崩溃，落进判定窗口内 → 第一秒命中 `Process: com.android.systemui` 救回；组件守护 `targetApk=""` 不装包，靠自然崩溃，默认 180 秒窗口在 01:05 就关（`watch_crash` 被收尾 kill），而崩溃 01:06:15 才起，60KB 全是判定停了之后孤儿 logcat 续写的——所以「有日志、没救砖」。判定脚本本身健康（crash_hit 包名+5KB 大小双路必然命中）。
3. **core/ComponentWatch.kt**：`DEFAULT_OBSERVE_SECONDS` 180→600、范围 MIN 90→60 / MAX 300→900，新增 `KEY_WINDOW_SECONDS=60`（音量键窗口）。旧设备存的 180 经 `coerceIn(60,900)` 保留原值不变——**要注意**：这版是默认值改 600，但已有设备若存过旧值不会自动跳到 600，需实机确认清空偏好或用户手动调。注释同步。
4. **core/ComponentWatchService.kt**：守护 `seconds=observeSeconds`（最长 600）不变；音量键等键改传 `KEY_WINDOW_SECONDS`（60），超时后 `watchAndDecide` 返回 false，走 `pollUntilEnd` 读脚本结论，脚本仍盯满 600 秒。日志文案「观察期」→「最长守护」。
5. **core/VolumeRescue.kt**：`watchAndDecide` 的 `seconds` 明确为等键窗口（非守护总时长）；循环新增 `TIMEOUT`/`CANCELLED` 分支——等键窗口结束就 break 交回脚本，否则会每秒空转 checkResult 白耗 su 调用。返回 false 由调用方读脚本自动判定结论。
6. **ui/ConfigPage.kt**：两主题滑块标题「观察时长 / Observe for」→「最大时长 / Max duration」，读的还是 `ComponentWatch.MIN/MAX_OBSERVE_SECONDS`（范围随常量变 60~900）。注释同步。
7. **am start 认知纠正**：用户指出 root 的 `am start` 是前台启动语义、uid 0 在后台启动白名单，不受后台限制约束——上一批把它列为「唯一风险点」是多虑，撤回。真正拉不起只有 force-stop 状态。代码无需改。
8. **更新日志**：`update.md` 修复段加「修复组件守护错过延迟崩溃」，UI 标题改名并入已有「改进应用UI」。模块端 C 未动，`module/main/update.md` 不动，本批只打 App 包（版本号截断修复另记，见下）。

待补：版本号截断修复的子代理调查结论。


## 批三十八续：组件页版本号有更新时被截断

1. **需求**：用户反馈「组件页的版本号有时会被截断，在界面页有更新的情况下」。
2. **调查结论**：版本号文本本身不含更新标记，不会变长。真因在 `ui/component/glass/ScrollPage.kt:276-288` 的 `LargeTitle`——版本号 `Text` 和更新胶囊 `subtitleExtra()` 塞进同一个无约束 `Row`（无 weight/maxLines/overflow）。平时胶囊不占位，版本号正常；有更新时胶囊进入布局占固定宽度，把版本号挤窄/挤出，即「截断」。两个一级页共用这段：主页(MainPage) 版本号 `v${AppVersion.name}` + App 更新胶囊，界面页(HomePage) 模块版本 + 模块更新胶囊。英文文案更长、版本名更长时更易触发，解释「有时」。
3. **修复（ScrollPage.kt 一处，覆盖两套主题）**：版本号 `Text` 加 `maxLines=1` + `overflow=TextOverflow.Ellipsis` + `Modifier.weight(1f, fill=false)`——版本号先按自身内容占宽、胶囊保持完整贴后，空间不足时才省略版本号。`TextOverflow`/`RowScope` 早已 import，无新增依赖；一级页版本号副标题保留，符合 UI 规范。
4. **偏好 key 迁移（core/ComponentWatch.kt）**：`load/save` 的秒数 key 从 `seconds` 换成 `max_seconds`——真机上 toggle 常驻时已把旧 180 写进 `seconds`，若仍用 `coerceIn(60,900)` 会保留 180、升级后盖不住延迟崩溃；换新 key 让旧值读不到、落到新默认 600。

## 批三十九（未提交）：配置页 miuix 卡片对齐设置页风格

1. **需求**：用户反馈「MIUI X 主题下组件配置页太夸张，请看设置页，开关 card 有点难看」。
2. **差异定位**：设置页 `SectionCard { SwitchPreference(...) }` 直接放 preference，用控件自带内边距；配置页每个 `SectionCard` 里多套了一层 `Column(Modifier.padding(horizontal=16.dp, vertical=8.dp))`，滑杆还传 `insideMargin(horizontal=0.dp, vertical=14.dp)` 去抵消这层 padding——双重补偿，缩进更深、卡片被撑高，所以显得夸张。iOS 分支的 `IosGroup` 本来就直接放 row、无此问题，不动。
3. **修复（ui/ConfigPage.kt miuix 分支）**：三张卡（音量键救砖 / 抓取 / 组件守护）统一去掉外层 `Column(padding)`，preference 直接放 `SectionCard`，滑杆去掉自定义 `insideMargin` 改用默认（BasicComponentDefaults.InsideMargin）。三张卡是同一问题，全改避免风格割裂。
4. **清理**：删掉不再用的 `Column` / `PaddingValues` / `padding` / `Modifier` 四个 import（`dp` 仍用于 bottomPadding 保留）。
5. **更新日志**：属 UI 改动，并入已有「改进应用UI」，不单列。模块端未动，只打 App 包。
6. **验证**：`compileDebugKotlin --offline --rerun-tasks` BUILD SUCCESSFUL。**尚未实机验证**，未提交未推送。待确认：miuix 配置页三张卡与设置页观感一致、不再夸张，滑杆内边距正常。
