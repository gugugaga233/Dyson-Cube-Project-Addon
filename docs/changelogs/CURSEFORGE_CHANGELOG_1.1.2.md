# Dyson Cube Project Addon 1.1.2

## 中文

- 将宇宙采矿激光产出、目标剩余质量和采矿库存统一迁移到 BigNumber。
- 质量使用毫千克整数单位，岩石、土壤、冰和流体消耗改为大数乘法，不再执行超大 BigDecimal 除法。
- 保留 BigNumber 的精度吞没行为：当本次扣除量小到被总质量吸收时，产物仍正常进入库存，目标质量不被错误展开或崩溃。
- 目标在本次产出达到或超过剩余质量时直接耗尽，不再计算精确封顶产量。
- 物品管道、流体管道和 AE2 接口只提取有限的 int/long 批次，内部库存仍保留完整科学计数法数量。
- 增加采矿库存与目标质量的 BigNumber NBT 保存格式，并兼容旧的有限整数/旧目标数据。
- 修复超大激光产量转换为 AbsoluteInteger 时触发数组容量溢出的崩溃。
- 新增“戴森寰宇宝典”指导物品：右键打开按当前语言包显示的翻页指南，覆盖弹射器、采矿、矿物处理、大数存储、AE2 和卡顿排查。
- 宝典可在附属模组创造物品栏获取，也可用书、纸和红石合成；不依赖 GuideME。
- 修正采矿 GUI 中将 BigNumber 库存误写成 AbsoluteInteger/BigDecimal 的过时说明。
- 版本更新至 1.1.2。

## English

- Migrated cosmic mining laser output, target remaining mass, and mining inventories to BigNumber.
- Mass is represented in integer milli-kilogram units, so rock, soil, ice, and fluid consumption use big-number multiplication instead of oversized BigDecimal division.
- Preserved BigNumber precision absorption: when a consumption amount is too small to affect the total mass, the product is still returned and stored without expanding the huge number or crashing.
- A target is depleted directly when one production cycle reaches or exceeds its remaining mass; no exact capped-output division is performed.
- Item pipes, fluid pipes, and AE2 expose only finite int/long extraction batches while the internal ledger keeps the complete scientific-notation amount.
- Added BigNumber NBT storage for mining inventories and target mass, with compatibility for legacy finite-integer and legacy target data.
- Fixed the crash caused by converting oversized laser output into an AbsoluteInteger beyond its array capacity.
- Added the Dyson Cosmic Guidebook: right-click it to open a paged guide localized to the current language, covering the ejector, mining, ore processing, large-number storage, AE2, and lag troubleshooting.
- The guidebook is available in the addon creative tab and can be crafted with a book, paper, and redstone; GuideME is not required.
- Corrected outdated mining GUI text that described BigNumber buffers as AbsoluteInteger/BigDecimal storage.
- Updated the version to 1.1.2.
