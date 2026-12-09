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

Run `./gradlew build` (Windows: `.\gradlew.bat build`) from the root.
Output: `build/libs/`.

用 JDK 21，在根目录 `libs/` 放入上表两个构建依赖，再运行 Gradle。
使用含大数接口的 Flux API 构建件，不要用未经核对的通用 JAR 替代。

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
