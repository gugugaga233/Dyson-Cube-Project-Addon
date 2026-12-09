# Dyson Cube Project Addon 1.1.1

## 中文

### 存储元件拆分

- 原有 dyson_storage_cell 和 dyson_fluid_storage_cell 保留原 ID，并重新定位为戴森大宗物品/流体存储元件，以兼容已有存档。
- 新增戴森精确物品存储元件和戴森精确流体存储元件，用于需要精确、小数量安全处理的 AE2 存储流程。
- 大宗盘可安装于 ME 驱动器，并面向戴森 I/O 端口的大数批量传输；精确盘可用于戴森 I/O 端口以及兼容的普通/扩展 AE2 I/O 流程。
- 戴森 I/O 端口按自身的大数传输规则工作，不依赖 AE2 加速卡或 BetterAE 超速卡。
- 修复结构材料仅部分消耗、尚未完成整颗星体时可能未及时持久化的问题。
- 修复戴森 I/O 端口输出槽范围判断，避免已完成元件或被拒绝的加速卡无法正确移出。
- 为 BigNumber 能量输出端口新增低饱和度放置提示，明确需要紧贴终极能量存储器放置。
- 修正戴森 AE 终端配方的输出命名空间，配方现在会正确生成实际注册的终端物品。
- 补充戴森寰宇中枢的生存合成配方。
- 将尚未完成功能的黑洞增幅器明确标记为“未完成”，并继续保持无生存配方。

- 为所有新增生存配方补充配方书解锁 advancement，包括压缩物品、戴森寰宇中枢、三类输出/输入设备、矿产设备、戴森 I/O 端口、AE 终端和四种存储元件。
- 明确黑洞增幅器是当前唯一没有生存配方的功能方块；多方块结构是内部结构方块，不作为玩家配方。

### 寰宇之心结算

- 修复点击 MAX 时将超大科学计数值展开成数百万位整数造成的长时间卡顿。
- MAX 现在向服务端提交“整次精确分配”标记，直接使用本次完整 AbsoluteInteger 次数，不再受输入框长度、科学计数法精度或舍入误差影响。
- 修复 MAX 显示已分配但服务端仍判定“未覆盖全部命中”的问题。
- 明确区分结构材料需求、本次待分配奖励次数和后续奖励计划，避免中枢与弹射器数值含义混淆。

### 资源与本地化

- 补齐精确物品盘和精确流体盘的物品模型，避免缺失模型贴图。
- 更新大宗盘与精确盘的中文、英文、日文和土耳其文名称及 Tooltip。
- 大宗盘 Tooltip 现在会明确提示可安装于 ME 驱动器，但普通/扩展 I/O 端口仍拒绝其插入。
- 统一模组元数据版本号为 1.1.1。

## English

### Storage Cell Split

- The existing dyson_storage_cell and dyson_fluid_storage_cell IDs are retained for save compatibility and now represent Dyson Bulk Item/Fluid Storage Cells.
- Added Dyson Exact Item and Fluid Storage Cells for AE2 workflows that require exact handling of small quantities.
- Bulk cells can be installed in ME Drives and are intended for BigNumber transfers through the Dyson I/O Port. Exact cells can be used by the Dyson I/O Port and compatible standard/extended AE2 I/O workflows.
- The Dyson I/O Port uses its own large-transfer rules and does not rely on AE2 acceleration cards or BetterAE overclock cards.
- Fixed persistence when structure reserves are only partially consumed before a full star is completed.
- Fixed the Dyson I/O output-slot range so completed cells and rejected acceleration cards can be moved out correctly.
- Added a subdued placement tooltip to the BigNumber Energy Output Port, clarifying that it must be placed directly against an Ultimate Energy Storage.
- Fixed the Dyson AE Terminal recipe output namespace so it now creates the actually registered terminal item.
- Added a survival crafting recipe for the Dyson Hub.
- Marked the unfinished Black Hole Amplifier accordingly and intentionally kept it without a survival recipe.

- Added recipe-book advancements for every new survival recipe, including compressed items, the Dyson Hub, energy and mining devices, the Dyson I/O Port, the AE terminal, and all four storage cells.
- Clarified that the Black Hole Amplifier is the only functional block intentionally without a survival recipe; the Multiblock Structure is an internal structure block and is not a player recipe.

### Cosmic Heart Settlement

- Fixed long freezes caused by expanding a huge scientific-notation value into a multi-million-digit integer when MAX was clicked.
- MAX now submits an exact whole-settlement marker and uses the server's complete AbsoluteInteger count, bypassing text-field length, scientific-notation precision, and rounding limits.
- Fixed MAX appearing to allocate the reward while the server still rejected it for not covering every hit.
- Clarified the distinction between structure-material requirements, rewards awaiting allocation, and the future reward plan.

### Resources and Localization

- Added the missing item models for the exact item and fluid cells.
- Updated Chinese, English, Japanese, and Turkish names and tooltips for bulk and exact cells.
- Bulk-cell tooltips now state that the cells can be installed in ME Drives while standard/extended I/O ports still reject them.
- Unified the mod metadata version as 1.1.1.


