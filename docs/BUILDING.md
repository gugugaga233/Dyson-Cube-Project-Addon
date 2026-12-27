# Build from source / 源码构建

The repository root is **NeoForge 1.21.1**. The separate **Forge 1.20.1**
project is in [`forge-1.20.1/`](../forge-1.20.1/). They have different
build and run dependencies. Do not combine the two JARs in one instance.

仓库根目录是 **NeoForge 1.21.1**；[`forge-1.20.1/`](../forge-1.20.1/)
是独立的 **Forge 1.20.1** 工程。两边的构建和运行前置不同，不要混装。

## NeoForge 1.21.1

Use JDK 21. Obtain these local dependencies separately and put them in the
root `libs/` directory:

| File | Purpose |
| --- | --- |
| `dysoncubeproject-1.0.5.jar` | Dyson Cube Project 1.0.5, NeoForge |
| `fluxnetworks-api-8.0.0.jar` | Flux Networks API build with the exact-number types |

The Flux API JAR is for compilation and tests only. For a development game,
put stock Flux Networks 8.0.0 and its matching Ultimate Addon in the run's
`mods` directory, not the API build.

Flux API 包仅用于编译和测试。开发环境启动游戏时，请在运行目录的 `mods`
中放入原版 Flux Networks 8.0.0 和匹配的 Ultimate Addon，不要放 API 包。

Run `./gradlew build` (Windows: `.\gradlew.bat build`) from the root.
Output: `build/libs/`.

用 JDK 21，在根目录 `libs/` 放入上表两个构建依赖，再运行 Gradle。
使用含大数接口的 Flux API 构建件，不要用未经核对的通用 JAR 替代。

If the NeoForge Maven host resets connections, run
`./gradlew -I gradle/neoforge-cdn.init.gradle build` from the root. This uses
the NeoForge CDN for that invocation only, without changing plugin versions.

若默认 NeoForge Maven 站点连接被重置，在仓库根目录运行
`.\gradlew.bat -I gradle/neoforge-cdn.init.gradle build`。仅本次构建走备用源，
无需改全局 Gradle 设置或降低插件版本。

The unit tests run under `test`. The declared runs keep `runClient`, `runServer`,
`runData` and `runGameTestServer` available without making `build` download game
assets for an empty NeoForge JUnit run. To restore automatic run creation, pass
`"-Pneogradle.subsystems.conventions.runs.create-default-run-per-type=true"`.

单元测试仍由 `test` 执行。项目显式保留客户端、服务端、数据生成和游戏测试服入口，
避免普通构建为空的 NeoForge JUnit 运行配置下载游戏资源。需要恢复自动创建的
`testJunit` 时可追加上面的参数。

### Optional integration tests / 可选联动测试

Pass absolute paths as JVM properties to `gradlew test` to run checks that
need local mod files. These are test inputs, not runtime dependencies.

运行 `gradlew test` 时可追加以下参数，使用本地模组文件验证联动。
请将示例路径替换成实际绝对路径。这些文件不是新增的运行前置。

- `-Ddyson.aelis.compatJar=/path/to/appliedenhancements-1.1.2.jar`
- `-Ddyson.mekanism.audit.jar=/path/to/Mekanism-1.21.1-10.7.19.85.jar`
- `-Ddcp.resourceAudit.modsDir=/path/to/mods`

## Forge 1.20.1

Use JDK 17. Put the following exact development dependencies in
`forge-1.20.1/libs/` (keep the filenames so ForgeGradle can resolve them):

| File | Purpose |
| --- | --- |
| `dysoncubeproject-1.20.1+1.0.5.1.jar` | Dyson Cube Project, Forge port |
| `FluxNetworks-1.20.1-7.2.1.15.jar` | Flux Networks, Forge |
| `FluxNetworks-Ultimate-Addon-1.20.1-Forge-1.20.1-1.0.21-forge.jar` | Flux Networks Ultimate Addon, Forge |
| `guideme-20.1.7.jar` | GuideME development dependency |

Run the same command from `forge-1.20.1/`. Output: `forge-1.20.1/build/libs/`.

用 JDK 17，将上述 JAR 放入 Forge 工程的 `libs/`（文件名不变），再进入该工程执行 Gradle。
其余 Maven 依赖和版本见各工程的 `build.gradle`。

Build output is not the archived release: for the exact CurseForge binary,
download the original JAR in the [release archive](RELEASES.md).
编译产物不等同于历史发行包；需要原包请到[发布归档](RELEASES.md)下载。

## API documentation and game resources

Run `./gradlew javadoc` with the same JDK and local dependencies as the build.
The generated HTML starts at `build/docs/javadoc/index.html` in the selected
loader project. On Windows, use `gradlew.bat javadoc`.

Use the block registry namespace for loot table paths. Minecraft 1.21.1 uses
`data/<namespace>/loot_table/blocks/` and Minecraft 1.20.1 uses
`data/<namespace>/loot_tables/blocks/`. See the
[NeoForge loot table documentation](https://docs.neoforged.net/docs/1.21.1/resources/server/loottables/)
and the [Forge loot table provider documentation](https://docs.minecraftforge.net/en/1.20.1/datagen/server/loottables/).

### Single JAR with Flux

Build the sibling Flux addon, then run `./gradlew jar jarWithFlux` from the
Dyson project. Both files are written to `build/libs/`. Install the
`-with-flux.jar` variant by itself in place of the separate Dyson and Flux addon
files. Stock Flux Networks 8.0.0, Dyson Cube Project, and Titanium are still
required.

The outer JAR registers early NeoForge discovery services and contains both
addon JARs. This allows the Flux reader to run before stock Flux Networks is
discovered. To select a specific Flux build, use `-PfluxAddonJar=<path>`.
