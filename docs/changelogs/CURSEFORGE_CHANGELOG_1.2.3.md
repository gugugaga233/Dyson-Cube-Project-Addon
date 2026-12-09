# Dyson Cube Project Addon 1.2.3

## 中文

### 多人服务器中枢所有权

- 修复多人服务器中同一种中枢无论放置多少都只由全服一个中枢生效的问题。
- 戴森寰宇中枢、矿产中心和矿产处理中枢现在绑定放置玩家的 UUID。
- 每种中枢对每个玩家只启用一个实例；同一玩家放置的第二个同类中枢会保持停用。
- 首个有效中枢拆除后，同一玩家的备用中枢会自动接管。
- 不同玩家的同类中枢互不占用有效名额。
- 非拥有者不能打开中枢界面、修改设置或抽取中枢产物。

## English

### Multiplayer Hub Ownership

- Fixed multiplayer servers where only one hub of each type worked globally, regardless of how many were placed.
- The Dyson Hub, Cosmic Mining Hub, and Ore Processing Hub are now bound to the UUID of the player who placed them.
- Each player can have one active instance of each hub type; additional hubs of the same type placed by that player remain inactive.
- When the active hub is removed, that player's next hub of the same type automatically takes over.
- Hubs owned by different players no longer compete for the same active slot.
- Non-owners cannot open hub screens, change settings, or extract hub output.

## Version

- Current version: `1.2.3`
- Minecraft `1.21.1` NeoForge.
