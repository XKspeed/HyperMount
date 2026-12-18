# 模块说明（项目理解文档）

> 这份文档供**接手改这个仓库的人 / AI** 理解模块端的整体情况与关键改动的「改前 → 改后」。
> 同时保留对外文档站的锚点格式。**每次改动前后都要同步**：动手前读它了解现状，改完把「改前 → 改后」记到文末「改动记录」。

模块是挂载 apk 的工具<br>应用**只作为**基础工具测试 apk

## 模块做什么 {#what}

`模块` 负责把一份 `MiuiSystemUI.apk` 在开机时 将我们修改后的 SystemUI 放在系统分区：

- **放置**：把待测的 SystemUI 放到模块目录里约定的位置
- **接管**：开机阶段让系统加载这份替换后的界面
- **记录**：累计崩溃次数 判断是否需要救砖 记日志
- **回退**：把救砖界面装回去并重启 SystemUI

应用不做任何系统改动 它只做三件事：读状态 写配置 调 `bin/hm`

## 目录结构 {#layout}

```
/data/adb/modules/systemui_mount/
├── module.prop                    模块信息（应用读 author 判断是否配套）
├── system.prop                    自定义属性覆盖（自己放的 升级时保留）
├── MiuiSystemUI.apk               救砖界面：出事后换回的那一份（0 字节占位，用户覆盖后才允许安装）
├── system/system_ext/priv-app/MiuiSystemUI/
│   └── MiuiSystemUI.apk           待测界面：当前换进去的那一份
├── system_ext                      ← Magisk 挂载后建的软链接，指向 system/system_ext（不在仓库里手造）
├── config/settings.conf           运行参数（应用写的都在这）
├── language/                      安装时按系统语言裁剪后的文案表
├── bin/hm                         唯一的原生程序（守护 / 救砖 / 控制 / 打包全在里面）
├── bin/.work/                     运行时状态（pid / 日志 / 救砖次数，不随包下发，用前必须 mkdirs）
├── service.sh                     开机入口（exec bin/hm ctl boot-start）
├── action.sh                      管理器「操作」按钮入口（exec bin/hm actiond）
└── customize.sh                   安装入口（Magisk 要求 sh；业务转交 bin/hm install）
```

模块端没有业务 shell、也没有 `scripts/`：`bin/` 下只有 `hm` 一个文件，运行时状态统一写进 `bin/.work/`（**不随包下发**——音量校验 `check` 异步写结果、守护 pid、救砖次数都靠它，用前必须 `mkdirs`）。覆盖安装时 `install` 会把旧 `scripts/.work` 的状态搬到 `bin/.work`，救砖次数不丢。

日志默认不记录 需要先在设置页选一个日志目录

`system.prop` 是可选文件 想改系统属性就自己在模块目录里建一份（`KEY=VALUE` 一行一条）重启生效
包里不带这个文件 也不会生成空占位 没有就什么都不做 覆盖安装时已安装目录里那份会自动保留

## 单 ELF 与角色分发 {#elf}

- **只有一份原生程序**：`module/src/*.c` 链成 `bin/hm`，无业务 shell、无第二套实现。
- 角色（`actiond` / `ctl` / `logd` / `watchd` / `zip` / `install` / `repack`）在同一个 ELF 里按 `argv[0]` 或 `hm <角色>` 分发；内部拉子角色时 `exec bin/hm`，把 `argv[0]` 写成 `<模块根>/bin/<角色>`，cmdline 与旧版一致。
- 三个 sh 入口是 Magisk 硬约束，只几行 `exec`：`customize.sh`（被 `source`，不能 exec，逐行转发 `hm install` 输出）、`service.sh`、`action.sh`。
- **没有 shell 兜底**：hm 起不来安装阶段就失败，不在设备上留第二套实现。
- 源码：`hm_main.c`（分发）、`ctl.c`（控制/状态/音量校验）、`actiond.c`（守护/运行时救砖）、`logd.c`、`watchd.c`、`install.c`、`repack.c`（导出挂载包）、`zip.c`、`hm_keysel.c/.h`（读键）、`i18n.h`、`repack_templates.h`。
- 编译：`sh module/build-bin.sh`（NDK，API 21，动态链 bionic，`-Os` + strip + 16KB 页对齐 + 755）；打包：`sh module/打包.sh --keep`。
- 语言安装时定死；署名两行只在二进制里（`install.c` / `ctl.c`），不在任何 `.sh`。

## 音量键读键机制 {#keysel}

- `hm_keysel.c` 提供 `hm_key_wait(wantUp, wantDown, sec, cancelFile, ...)`：实时扫 `/dev/input/event*`，**打开全部设备多路监听**，只认 `EV_KEY + value==1（按下）+ 音量键 code`，其它事件丢弃；打不开设备才回退 `fork+execl getevent`。
- **不按 EVIOCGBIT 位图筛设备**：不同机型音量 +/− 可能落在不同 event（实测 + 在 event2 `gpio-keys`、− 在 event5 `pmic_resin`，各自位图只声明一个键），按位图筛会漏掉另一半 → 「只读到 +」。
- `wait_evdev` 用 100ms 分片 `select` 等键（为取消响应快），`r==0` 只表示这一片没事件，必须 `continue` 按 deadline 继续等，不能 `break`（否则立刻返回「未检测到」）。
- 校验链路：`ctl.c` 的 `probe_key` → `hm_key_wait`；App 走 `hm ctl check probe up/down`（fork 后台写 `bin/.work/check.out`）→ 轮询 `hm ctl check result`；同步版 `hm ctl check up/down` 直接打印、不写文件。
- 引导里已移除音量校验，设置页入口保留。

## 兼容与限制 {#compat}

| 项 | 说明 |
| --- | --- |
| 系统 | Android 15 及以上 SystemUI 包名为 `com.android.systemui` |
| 架构 | arm64-v8a |
| Root | 主流都适配 |

## 卸载与回滚 {#remove}

1. 在 Root 管理器里停用或删除模块 重启
2. 重启后系统会回到原始 SystemUI 若界面异常<br>千万不要用 Recovery 删除模块目录

只卸载应用不动模块也没问题 配置会留在模块里 下次装回应用仍然生效

## 异常处理方法 {#fatal}

在 Recovery 内将系统分区的系统界面替换进模块对应目录

## 改动记录（改前 → 改后） {#changes}

### 2026-12-09 批（提交 `edda81f`）

1. **去 shell 单 C 化**：改前部分逻辑靠 shell 脚本 / getevent 子命令；改后读键、守护、控制、打包全在单 ELF `hm`，三个 sh 入口只剩 exec 转发。
2. **读键内核换成 keysel**：改前 `EVIOCGBIT` 位图筛设备 + 写死 `VOL_*_DEV`；改后新增 `hm_keysel.c/.h` 全设备多路监听、只认按下，支持 +/− 落在不同设备 → 修复「读不到音量−」。
3. **evdev 等待修复**：改前 `wait_evdev` 里 `select` 返回 0 就 `break`（100ms 放弃）；改后改 `continue` 按 10s deadline 继续等 → 修复「校验直接返回、没等按键」。
4. **异步结果目录**：改前 `cmd_check` 不建 `scripts/.work`（安装又跳过该目录），后台 `fopen(check.out)` 静默失败却打印 STARTED，App 轮询永远 WAIT；改后 `cmd_check` 入口补 `mkdirs(workdir)` → 修复 App 端校验无反应。
5. **模块日志**：`## latest` 的「修复音量键校验读不到按键」覆盖上面 2–4 三项，「移除模块内的 shell 脚本」覆盖第 1 项。

### 2026-12-09 续批（未提交）

1. **开机日志从单实例锁排除**：改前 `do_capture()`（开机抓 60 秒）用 `take_lock(0)` 占住 `logd.lock`，救砖 stream 的 `do_stream()` 要 `take_lock(5000)` 抢同一把锁；开机 capture 占锁期间 stream 抢不到就直接退出、`fatal_cnt` 恒为 0。改后 `do_capture()` 不再取锁，照旧靠 `logd.preempt` 标记让位（stream 写标记、capture 提前收尾），dump/stream 之间仍用锁互斥。此为独立修正，**非 Magisk 救砖不触发的根因**（同一份 C 在 KSU 能救）。
2. **模块日志**：`## latest` 新增「修复开机日志挤占救砖抓取」覆盖第 1 项。

### 2026-12-12 批（未提交）

1. **占位 APK 从 0 字节换成 112 字节空壳**：改前 `module/main/system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk` 是 0 字节，部分安装器会跳过 0 字节文件、导致 `step_ui_apk()` 的捞旧分支（`fsize(p)==0`）失效；改后换成一份 112 字节、含空 `assets/` 的最小 zip 结构占位 APK。
2. **占位判定阈值跟着换**：改前 `install.c` 的 `step_ui_apk()` 把 0 字节当「没放真界面」，只有 `fsize(p)==0` 才去 `live` 目录捞回旧真界面、`fsize(p)>0` 即放行；改后定义 `PLACEHOLDER_APK_SIZE 112`，`fsize(p)<=112` 视为占位（捞旧 / 仍占位则 abort），`>112` 才算真界面。关键：不能让 112 字节被当成合格界面放行，否则挂空壳上去会黑屏。
3. **实测三场景本地通过**（host gcc 编译 `hm install`）：占位+无旧 → abort(2)；占位+旧有真 APK(5023B) → 捞回、返回 0、内容一致；用户真 APK(8014B) → 直接通过。`/data/adb/modules/systemui_mount` 为模拟路径，测后已清理。
4. **模块日志**：`## latest` 的「优化模块升级保留界面」覆盖第 1–2 项。

### 2026-12-13 批（安装机制大改：免占位、全新装拉系统界面）

> 改前读 `docs/module.md` 安装判定与 12-12 批占位说明。涉及 `module/src/install.c`、语言表、打包产物结构。

1. **需求**：全新安装（设备上无 `/data/adb/modules/systemui_mount`）时不再靠"包里有没有真界面 apk"拒绝——改为自动去拉系统分区的系统界面当挂载界面，拉失败才 abort。用户指定的系统界面路径只认 `/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk`。覆盖装（有已装模块）仍走原来的"从已装目录捞回旧界面"。包里自带真界面的 repack 挂载包仍以自带界面为准。
2. **安装判定 `install.c`**：删掉 `PLACEHOLDER_APK_SIZE 112` 占位语义（不再有"占位/真界面"之分，改为"存在且非空即有效"）。新增 `SYS_UI_APK` 绝对路径与 `UI_APK_REL` 模块内相对路径常量；抽出 `ui_apk_ready()`（存在 + `fsize>0`）。`step_ui_apk()` 改为三段：①包里已有界面直接用（repack 包）→ ②`modid` 非空（覆盖装）从 `live/UI_APK_REL` 捞回 → ③都没有则从 `SYS_UI_APK` 拉到模块内目标路径。拉完再判一次 `ui_apk_ready()`，仍未就位才返回失败。失败文案从"换掉 0 字节文件后重刷"改为"已尝试从旧模块与系统分区获取仍读不到 `<SYS_UI_APK>`"，中英文表都改。
3. **产物结构**：删掉 `module/main/system/` 整棵目录树（连同里面的 112 字节占位 `MiuiSystemUI.apk`）；占位 apk 移到模块根、改名 `XKspeed.apk`——它只是给某些安装器识别"这是模块包"的空壳，不是界面。`install_main()` 在设好 `moddir` 后的第一步就 `unlink` 掉它，不让它留在装好的模块里。`repack.c` 生成挂载包时仍自建 `system/...` 并放真界面，属独立链路，不受影响。
4. **四场景 host 仿真全通过**（`unshare -m` bind mount 伪造 `/system_ext`）：①全新装+系统有界面 → 返回 0、拉到系统界面、`XKspeed.apk` 已删；②全新装+系统无界面 → abort(2)、文案正确、`XKspeed.apk` 已删；③覆盖装(live 有旧界面)+系统无界面 → 返回 0、捞回内容一致；④repack 包自带真界面 → 返回 0、原样保留不被覆盖。仿真用 `/tmp/hmtest/hm_install_sim`，测后清理 `/data/adb/modules/systemui_mount`。
5. **arm64 编译**：`build-bin.sh` 用 NDK 29 API21 编出 `bin/hm`（94872 字节）成功。
6. **模块日志**：`## latest` 更改段加「全新安装自动挂载系统界面」。

### 2026-12-14 批（修复全局常驻救砖起不来：单层 mkdir 建不出 scripts/.work）

> 改前读 `docs/module.md` 单 ELF 角色分发与 watch 状态机制。用户反馈 App 开全局常驻救砖提示「常驻救砖未能启动」，判断与之前音量键「没有目录导致失败」同源。仅模块端。

1. **根因**：全局守护的工作目录是 `<模块根>/scripts/.work`。`ctl.c`（音量键/日志）、`logd.c`、`actiond.c` 都用递归 `mkdirs(workdir)` 建它，唯独 `watchd.c` 用单层 `mkdir(workdir, 0755)`（`watchd.c:709`）。新版安装机制（`step_drop_legacy` 删掉 `scripts/webctl.sh` 等旧脚本）后，全新装 / 热同步可能没有 `scripts/` 父目录，单层 mkdir 因父目录不存在返回 ENOENT → `write_pid_file(watch.pid)` 失败 → 守护起不来 → `ctl watch start` 等 3 秒拿不到 pid → 返回 `fail_watch_start` → App 显示「常驻救砖没能启动」。有时能用有时不能用，取决于 `scripts/` 是否被别的操作顺带建出来。
2. **修复**：`watchd.c` 新增与 `ctl.c`/`logd.c` 同款的递归 `mkdirs()`，`main()` 里 `mkdir(workdir,0755)` → `mkdirs(workdir)`；guard 与主进程共用入口，一并覆盖。`ctl.c` 的 `cmd_watch start` 开头也补 `mkdirs(workdir)`，保证 `watch.limit`（用户设的时长）与 `watch.out`（诊断）写得进去——否则时长会丢、失败无诊断输出。
3. **重新编译**：`build-bin.sh` 用 NDK 29 API21 编出 `bin/hm`（94872 → 94968 字节）。
4. **模块日志**：`## latest` 修复段加「修复全局常驻救砖无法开启」。
5. **待实机验证**：全新装 / 覆盖装后 App 开全局常驻救砖不再报 fail、守护正常起、时长生效；二级页与 miuix 一致。App 端未改。未提交未推送。

### 2026-12-14 批（运行时目录 scripts/.work 收进 bin/.work，去掉 scripts）

> 改前读 `docs/module.md` 目录结构与状态机制。用户嫌 `scripts/` 这个空壳路径多余（包里早无实体目录，只剩路径前缀），要求临时文件并入 `bin/`、结构简洁。按确认：用 `bin/.work` 隐藏目录 + 覆盖安装时迁移旧状态（救砖次数不丢）。两端都动。

1. **模块端路径**：`watchd.c` / `actiond.c` / `ctl.c` / `logd.c` 的 `workdir` 由 `join(..., "scripts/.work")` 统一改为 `"bin/.work"`（含注释）；`bin` 是包内目录必存在，`mkdirs` 兜底。
2. **安装迁移**：`install.c` 新增 `step_migrate_workdir()`，覆盖安装时把 `live/scripts/.work/*` 原子 `rename` 到 `live/bin/.work/`（同名不覆盖），再 `rmdir` 掉空的旧 `.work` 与 `scripts` 目录——老用户救砖次数 / 时长 / 日志不丢；全新装与已迁移则无旧目录直接跳过。调用挂在 `install_main` 的 `step_hotsync()` 之后。`step_hotsync` 删掉无意义的 `sync_dir("scripts")`。
3. **App 端路径**：`Root.kt` 的 `workDir()` 从 `$MODULE_DIR/scripts/.work` 改为 `$MODULE_DIR/bin/.work`，顺手删掉无人调用的 `scriptDir()`。`Module.kt` 的 `daemonStatus()` 读 watch/action pid、state、limit 全走 `Root.workDir()`，自动跟着切。
4. **文档**：`docs/module.md` 目录树加 `bin/.work/`、去掉「有 scripts」的说法、校验链路路径更新；`docs/app.md` 临时文件说明同步为 `bin/.work`。历史改动记录中的 `scripts/.work` 是史实，不改。
5. **模块日志**：`## latest` 更改段加「统一运行时状态目录」。
6. **待实机验证**：新装守护正常起；覆盖装老用户救砖次数沿用；App 状态读取正常。未提交未推送。

### 2026-12-15 批（安装日志三大展示块排序）

> 改前读 `install.c` 的 `install_main`。用户要求安装时先显示更新说明、再安装信息、最后安装完成信息。按确认：只在三个展示块之间排序，业务步骤（语言裁剪 / 捞回界面 / 合并配置）的输出保持在原位，不动。

1. **排序**：`install_main()` 里 `print_changelog()` 与 `print_summary()` 对调——更新说明在前、安装信息居中、安装完成（`inst_done` + 署名）继续在最后收尾。
2. **不挪业务输出**：`step_language` / `step_ui_apk` / `step_merge_conf` 的输出仍在原位，避免 `print_changelog()` 挪到 `i18n_init()` 之前读不到正确文案。
3. **验证**：arm64 编译过（95288→95320 字节）；host 仿真两种 update.md（无内容 / 有 v1.6.1 内容）均确认输出顺序为 更新说明 → 安装信息 → 安装完成。
4. **模块日志**：`## latest` 更改段加「调整安装日志展示顺序」。未提交未推送。

### 2026-12-17 批（移除模块端 AMS 崩溃上限写读与 ctl rescue / DeviceConfig 代码）

> 背景：屏蔽系统救援改由 App 直接写 AMS 并自读状态（见 `docs/app.md` 批二十六）。模块端不再需要读写 AMS 上限，删掉 `ctl rescue` 子命令与整套 DeviceConfig 读写辅助函数，精简 `hm` 体积。

1. **`ctl.c` 删除**：`dc_put/dc_get`、`read_limit_dumpsys`、`ams_read_limit`、`ams_apply_limit`、`diag_limit`、`limit_cached/limit_store`、`cmd_rescue`、`p_limit_cache` 声明与 `limit.cache` 初始化、`ctl boot` 的 `##RESCUE` 段、`rescue` 子命令分发；`usage()` 改打 `ctl_usage_watch`（只留 watch/boot 说明）。
2. **语言表**：中英文 `language/*.json` 删除 `ok_rescue_on`、`fail_rescue_on_limit/noread`、`ok_rescue_off`、`fail_rescue_off_limit/noread`、`diag_dc_fail`、`diag_global_fail`、死文案 `webctl_usage`；`ctl_usage_rescue` → `ctl_usage_watch`（文案去掉 `rescue`）。
3. **兼容性**：旧版 App 配新模块将无法开关屏蔽系统救援（旧 App 仍调 `hm ctl rescue`）；新版 App 配旧模块正常。按两端同步升级接受。
4. **验证**：`sh module/build-bin.sh` arm64 编译通过，`hm` 95320 → 92072 字节（-3248）。App 端 `assemblyDebug` 同步通过。未实机验证、未提交未推送。

### 2026-12-17 批（清理废弃配置键）

> 配合 App 端批二十七「删无用配置」：配置模板去掉无人读取的旧键，老设备升级合并时也要清掉。

1. **模板**：`module/main/config/settings.conf` 删除无引用的 `RESCUE_APK_PATH=` 与只写不读的 `CHECK_ANDROID_SDK=`、`CHECK_DEVICE=`。
2. **写入端**：`ctl.c` 的 `check save` / `check verify` 删掉对 `CHECK_ANDROID_SDK` / `CHECK_DEVICE` 的 `conf_set`（`check env` 打印仍保留 SDK、设备号输出；`save` 分支顺带删掉不再需要的 sdk / device 属性读取）。
3. **升级合并**：`install.c` 新增 `legacy_conf_key()`，`step_merge_conf()` 把旧配置里未使用的 `RESCUE_APK_PATH` / `CHECK_ANDROID_SDK` / `CHECK_DEVICE` 直接丢弃，不再追加进新配置。
4. **日志口径**：用户无可见变化，`module/main/update.md` 更改段加「清理旧版残留配置项」。
5. **验证**：`sh module/build-bin.sh` arm64 编译通过，`hm` 92072 → 91992 字节。未实机验证、未提交未推送。

### 2026-12-18 批（配合 App 批三十四，未提交）：新增观察期持续等音量键命令

> 背景：组件全局常驻救砖从「重装组件凑 fatal 判定」改为「像界面页那样按键决定救不救」。App 端 check 系列只能单键等 10 秒，需要模块端提供「观察期内同时盯 up/down、超时可配」的等键命令。

1. **`ctl.c` 新增 `check watch <sec>`**：`cmd_check` 加分支 + `check_watch_bg()`，后台 `setsid` 后调 `hm_key_wait(1,1,sec,p_check_cancel,...)`，结果 UP/DOWN/TIMEOUT/CANCELLED 原子写 check.out（tmp+rename），和 probe 共用 pid/out/cancel 三件套、同一时刻只跑一条。sec 缺省 300、钳在 1~3600。
2. **复用现有协议**：App 走 `hm ctl check watch` → `check result` 取一次性结果 → `check cancel` 掐掉；无需新增文件。
3. **底层能力**：`hm_key_wait(1,1,...)` 本就支持同时盯两键、谁先按返回谁，本次只是把它通过 check 子命令暴露给 App，keysel 内核未改。
4. **验证**：`sh module/build-bin.sh` arm64 编译通过，`hm` 92328 字节。未实机验证、未提交未推送。

### 2026-12-19 批（配合 App 批三十七，未提交）：新增应用常驻防误杀守护 keepalive

> 需求：全局常驻救砖要能在 App 被杀后把应用拉回、恢复通知防误杀。选「只盯 App 进程 + 跟随常驻开关」，不做组件事件检测下沉。

1. **`ctl.c` 新增 keepalive 子命令**（`hm ctl keepalive start|stop|status|daemon|guard`）：全部实现在 ctl.c，复用 spawn_daemon / find_by_cmdline / proc_alive / read_pidfile / detach_self，不改 hm_main.c 分发、不加新 ELF。
2. **`app_pid()`**：读 /proc/*/cmdline 首段比 `com.xkspeed.HyperMount`（不用 comm，15 字符会截断）。`keep_start_app()` fork 后 root `am start -n .../.MainActivity --user 0`，解除强停冻结（等同用户点图标）。
3. **双进程互保**：`keep_daemon_main` 每 2 秒查 App + 补 guard；`keep_guard_main` 用 flock 唯一锁，主进程被 kill -9 后重 exec 拉回。状态文件 `bin/.work/keepalive.{pid,guard,enable,stop,out}`。
4. **stop 协议**：先写 enable=0 + 建 stop 标记，再 kill guard/主进程 + find_by_cmdline("ctl keepalive daemon") 扫残留，防 guard 反复拉回。
5. **开关持久化在模块侧**：enable 文件清 App 数据不丢；`cmd_boot_start` 开机等 boot_completed 后读 enable 决定是否拉起，跟随 App 端 `Module.syncKeepAlive()` 对账。
6. **验证**：`build-bin.sh` arm64 编译通过，hm 94960 字节。未实机验证、未提交未推送。
