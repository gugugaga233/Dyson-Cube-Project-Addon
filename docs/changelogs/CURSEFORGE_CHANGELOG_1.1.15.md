# Dyson Cube Project Addon 1.1.15

> This changelog compares `1.1.15` with `1.1.5`. Features already introduced in `1.1.5`, such as the BigNumber mining system, manual Cosmic Heart settlement, large inventories, ore processing, and the guidebook foundation, are not repeated here.

## 中文

### 启动与兼容性

- 修复 Titanium 在 NeoForge 配置尚未完成加载时读取 AE2 开关，导致 `Cannot get config value before config is loaded` 的启动崩溃。
- 启动注册阶段使用安全默认值，配置加载完成后再读取实际设置。
- 保持 AE2 和 LDLib2 为可选联动；未安装时仍保留对应的基础回退界面和非 AE2 功能。

### 界面框架与自适应

- 寰宇中枢、戴森寰宇宝典和设置页改用 LDLib2 内置 `Button` 组件，替换原版灰色按钮。
- 统一按钮的普通、悬停、按下、选中、禁用和强调色状态，保持深色 AE 风格。
- LDLib2 页面增加不透明背景和面板层，修复世界背景穿透、卡片透明和控件消失问题。
- 中枢、宝典和设置页按照可用 GUI 区域等比例缩放，并同步命中检测区域，兼容高 GUI 缩放和较矮窗口。
- 宝典的章节导航拥有独立的垂直视口，可用鼠标滚轮或滚动条浏览全部章节。
- 去除中文章节标题的“一、”“二、”等大写数字前缀，以及英文标题的罗马数字前缀。

### 寰宇之心结算

- 奖励界面支持自适应缩放，避免高 GUI 缩放下左侧说明和底部控件被裁切。
- 当前奖励批次统一使用一个“统一结算”按钮提交；打开界面、关闭界面或切换选项都不会自动发放奖励。
- 结算后的重复奖励计划保留正确的剩余次数，下一批仍需玩家主动结算。

### 数据同步与订阅

- 修复戴森寰宇中枢与电磁轨道弹射器、射线接收站之间使用旧快照导致的显示不同步。
- 中枢打开后接收全量实时戴森球数据，客户端界面在收到同步包后刷新。
- 修复取消订阅后服务端仍保留订阅的问题。
- 保留取消聊天框进度提示与取消界面实时数据同步的区分，取消聊天提示不会冻结界面数值。

### 大数显示与单位切换

- 导航增加单位切换，可在 Flux 英文后缀和科学计数法之间切换。
- Flux 模式将 `9E9` 显示为 `9B`，将 `1E24` 显示为 `1Sp`；后缀表之外使用有界科学计数法。
- 显示只读取必要的有效数字和数量级，不为显示而展开完整的超大十进制字符串。
- 短显示与内部 BigNumber 存储分离，缩短有效位数不会截断真实数值。

### 设备信息面板

- 修复信息面板误用 Titanium 前景层鼠标坐标，导致面板跟随鼠标、跑到最右侧或超出界面的问题。
- 改用 Titanium 背景附加层获取真实 GUI 原点。
- 重新校准弹射器和射线接收站的位置与尺寸；面板现在位于原版 GUI 的空白红框区域内，不遮挡按钮、能量槽和物品槽。
- 两种设备使用相同的锚点和布局，避免同一功能在不同设备中错位。

## English

### Startup and Compatibility

- Fixed a startup crash caused by Titanium reading the AE2 setting before NeoForge finished loading the configuration: `Cannot get config value before config is loaded`.
- Startup registration now uses a safe default and reads the actual setting after configuration loading completes.
- AE2 and LDLib2 remain optional integrations; the basic and non-AE2 features continue to work without them.

### UI Framework and Responsive Layout

- Replaced vanilla gray buttons in the Dyson Hub, Dyson Cosmic Guidebook, and settings page with LDLib2's built-in `Button` component.
- Unified normal, hover, pressed, selected, disabled, and accent states with the dark AE-inspired theme.
- Added opaque backgrounds and panel layers to LDLib2 screens, fixing transparent cards, disappearing controls, and world-background bleed-through.
- The Hub, guidebook, and settings page now scale proportionally to the available GUI viewport and keep hit testing synchronized at high GUI scales and in short windows.
- The guidebook chapter navigation now has its own bounded vertical viewport and can be browsed with the mouse wheel or scrollbar.
- Removed Chinese uppercase-number prefixes such as `一、` and `二、`, as well as Roman-numeral prefixes from English chapter titles.

### Cosmic Heart Settlement

- Added responsive scaling to the reward screen so its description and bottom controls remain visible at high GUI scales.
- The current reward batch uses one “Settle All” button; opening, closing, or changing options never grants rewards automatically.
- Repeated reward plans keep their remaining count correctly, and each later batch still requires an explicit settlement.

### Data Synchronization and Subscriptions

- Fixed stale snapshots causing the Dyson Hub, EM-Rail Ejector, and Ray Receiver to show different values.
- The Hub now receives a full live Dyson-sphere snapshot after opening, and the client UI refreshes when synchronization packets arrive.
- Fixed server-side subscriptions remaining active after the player cancels.
- Kept chat progress notifications separate from live UI data synchronization, so canceling chat updates no longer freezes the values shown in the UI.

### Large-Number Display and Unit Toggle

- Added a navigation unit switch between Flux English suffixes and scientific notation.
- Flux mode displays `9E9` as `9B` and `1E24` as `1Sp`; values beyond the suffix table use bounded scientific notation.
- Large-number display reads only the required significant digits and magnitude instead of expanding a complete huge decimal string.
- Compact display precision is separate from internal BigNumber storage, so shortening the visible value never truncates the real amount.

### Device Information Panel

- Fixed the information panel from using Titanium foreground mouse coordinates, which made it follow the mouse, move to the far right, or leave the screen.
- Moved the addon rendering to Titanium's background layer so it receives the real GUI origin.
- Recalibrated the position and size for the Ejector and Ray Receiver; the panel now stays inside the empty red-box area of the vanilla GUI without covering buttons, energy bars, or item slots.
- Both devices use the same anchor and layout to prevent inconsistent positioning.

## 版本信息 / Version

- Minecraft `1.21.1`
- NeoForge `21.1.64` or newer
- Dyson Cube Project `1.0.5` or newer within `1.x`
- Titanium `4.0.45` or newer within `4.x`
- Flux Networks compatible with the `8.0.x` API
- AE2 optional, compatible with `19.2.x`
- LDLib2 optional, compatible with `2.2.x` or newer

## 安装 / Installation

1. 完全关闭 Minecraft 后替换 JAR。 / Fully close Minecraft before replacing the JAR.
2. 备份世界存档。 / Back up the world save.
3. `mods` 文件夹中只保留一个 `dysoncubeproject-addon` 版本。 / Keep only one `dysoncubeproject-addon` version in `mods`.
4. 如果出现问题，请提供 `latest.log`、`debug.log`、崩溃报告、模组列表和复现步骤。 / When reporting an issue, provide `latest.log`, `debug.log`, the crash report, the mod list, and reproduction steps.
