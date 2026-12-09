# Dyson Cube Project Addon 1.1.5

## 中文

- 检查并适配戴森立方计划上游最新 GUI 变化。
- 在电磁轨道弹射器和射线接收站界面加入独立的“取消订阅”按钮，避免只能关闭界面才能停止实时同步。
- 保留关闭界面时自动取消订阅的安全处理，避免服务器持续推送戴森球快照。
- 修正 NeoForge 模组元数据仍显示 `1.1.2` 的问题，统一为 `1.1.5`。
- 未强制替换 Flux Networks：上游 8.1 分支没有本附属模组使用的 `BigNumber/AbsoluteInteger` API；继续使用当前兼容的 8.0.x 构建。

## English

- Checked and adapted the latest upstream Dyson Cube Project GUI changes.
- Added a dedicated “Unsubscribe” button to the EM-Rail Ejector and Ray Receiver screens, so live synchronization can be stopped without closing the screen.
- Kept the automatic unsubscribe-on-close safeguard to prevent continued server-side Dyson snapshot delivery.
- Fixed stale NeoForge mod metadata that still reported `1.1.2`; all addon metadata now reports `1.1.5`.
- Did not force Flux Networks 8.1: its upstream branch does not expose the `BigNumber/AbsoluteInteger` API used by this addon. The compatible 8.0.x build remains in use.

## Additional Fixes

### 中文

- 寰宇之心完成后不再由服务器 tick 自动领取奖励。
- 玩家必须在戴森寰宇中枢点击“结算奖励”，并在奖励界面再次点击“点击结算”后才应用奖励。
- 奖励计划剩余次数不再自动领取，后续批次仍需手动点击结算。
- 紧凑数值改为 5 位有效数字，通常保留小数点后 4 位，避免聊天框出现过长尾数。
- 修复“取消订阅”按钮错误停止实时 UI 数值同步的问题；它现在只取消聊天框进度提示订阅。

### English

- Cosmic Heart rewards are no longer claimed automatically from the server tick.
- Players must click “Settle Rewards” in the Dyson Hub and then click “Settle” in the reward screen before rewards apply.
- Remaining planned choices are no longer claimed automatically; later batches still require a manual settlement click.
- Compact numbers now use 5 significant digits, normally keeping four fractional places, to prevent excessively long chat values.
- Fixed “Unsubscribe” from incorrectly stopping live UI value synchronization; it now only cancels chat progress-update subscriptions.

## UI and Guidebook Refresh

### 中文

- 重做戴森寰宇中枢界面：增加侧边导航、总览卡片、能量/进度/寰宇之心状态卡片和悬浮详细数值。
- 缩短弹射器、射线接收站和中枢信息面板的有效显示位数，使用 Flux 千进位英文后缀；完整计算式仍可通过详情查看。
- 戴森寰宇宝典扩展为 18 个章节，增加大数单位对照、科学计数法、吞没规则、有限批次输出、AE2 开关、VMP 性能采样、手动结算和故障排查说明。
- 中文与英文宝典分别显示对应语言，不再强制混排双语；宝典支持侧边章节导航、滚轮阅读和左右键翻页。
- 增加控制台设置页：可切换 AE2 网络联动，并在安装 VMP 时启用低频性能检测日志；两项设置保持显式开关。
- 如果安装 LDLib2，宝典会优先使用 LDLib2 组件界面；未安装或组件不可用时自动回退到内置界面，不把 LDLib2 变成硬前置。

### English

- Reworked the Dyson Universe Hub with side navigation, overview cards, energy/progress/Cosmic Heart cards, and hover details for full calculations.
- Shortened the effective precision in the ejector, ray receiver, and hub information panels with Flux thousand-based suffixes; the full calculation remains available in details.
- Expanded the Dyson Cosmic Guidebook to 18 chapters covering unit tables, scientific notation, absorption rules, finite boundary batches, AE2 settings, VMP samples, manual settlement, and troubleshooting.
- Chinese and English guidebooks now show their own language instead of forcing mixed bilingual text; the guide supports chapter navigation, scrolling, and left/right page keys.
- Added a console settings page for AE2 network integration and optional low-frequency VMP performance samples.
- When LDLib2 is installed, the guide prefers the LDLib2 component UI; if it is absent or unavailable, the built-in UI is used automatically and LDLib2 is not a hard dependency.

## Startup Fix

### 中文

- 修复 Titanium 在 NeoForge 配置加载前初始化模组时读取 AE2 开关，导致 `Cannot get config value before config is loaded` 启动崩溃的问题。

### English

- Fixed a startup crash where Titanium initialized the addon before NeoForge loaded the AE2 setting, causing `Cannot get config value before config is loaded`.
