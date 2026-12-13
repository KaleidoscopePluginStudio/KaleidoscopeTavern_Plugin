# 森罗物语 · 酒馆（服务端插件）

将基础酒馆附属的葡萄、压榨、酿造、调酒及酒馆家具迁移到 Minecraft Java 服务端。使用依赖酒馆 API 的独立扩展时，须保留同版本 `KaleidoscopeTavernPlugin`。仅旧整合版会重复提供基础酒馆；请停服备份存档和 CraftEngine 配置，移出旧整合版后再部署。

面向 1.21.1–26.3 Paper/Folia、CraftEngine 26.11（需先安装提供共享库 `kaleidoscope-lib` 的 `KaleidoscopeCookeryPlugin`），输出 Java 21 字节码。使用 Java 25 构建：`./gradlew build -PserverDir=/path/to/initialized-server`，Windows 使用 `gradlew.bat`。产物在 `build/libs/`。

独立构建需要本地 Maven 仓库中的同版本 `net.kaleidoscope:kaleidoscope-lib`。供独立扩展编译时，执行 `./gradlew publishToMavenLocal -PserverDir=/path/to/initialized-server -Pversion="$VER" -PkaleidoscopeLibVersion="$VER"`，发布坐标为 `ict.minesunshineone:kaleidoscope-tavern:<版本>`（`VER` 为不带 `v` 的版本号）。正式发布前请先推送厨房仓同名的 `v<版本>` 标签。

原项目代码和素材的许可与来源见 `pack/licenses/` 和 JAR 内 `licenses/`。
