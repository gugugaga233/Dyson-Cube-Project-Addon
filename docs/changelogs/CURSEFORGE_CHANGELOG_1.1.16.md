# Dyson Cube Project Addon 1.1.16

## 中文

- 修复 AE2 存储单元读取失效物品 ID 时生成 `null` 的 `AEItemKey`，随后触发 AE2 `KeyCounter` 空键崩溃的问题。
- 修复寰宇采矿输出端和矿物处理中枢的同类失效物品键路径。
- 对物品和流体输出统一执行 `AEKey` 非空检查；有效物品、流体和原有大数批次行为不变。
- 兼容 Data Energistics `3.2.2` 的饱和计数 Mixin，避免 `saturatingAdd -> KeyCounter.get(null)` 在服务器 tick 中触发 NPE。

## English

- Fixed invalid item IDs producing a `null` `AEItemKey` while an AE2 storage cell was reporting its contents, which could crash `KeyCounter`.
- Fixed the same invalid-item-key path in the cosmic mining output port and ore-processing hub.
- Added non-null `AEKey` checks for item and fluid output without changing valid resources or existing large-number batch behavior.
- Compatible with the Data Energistics `3.2.2` saturating-counter Mixin, preventing `saturatingAdd -> KeyCounter.get(null)` from crashing the server tick.

## 版本 / Version

- Minecraft `1.21.1`
- NeoForge `21.1.64` or newer
- AE2 `19.2.17`
- Data Energistics `3.2.2` compatible
