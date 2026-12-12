# 森罗物语 · 酒馆（服务端插件）

将基础酒馆附属的葡萄、压榨、酿造、调酒及酒馆家具迁移到 Minecraft Java 服务端。本插件与其它基于相同命名空间（`kaleidoscope_tavern`）的扩展整合版互斥，请勿直接覆盖已有扩展整合版的存档或 CraftEngine 配置。

面向 1.21.1–26.3 Paper/Folia、CraftEngine 26.11（需先安装提供共享库 `kaleidoscope-lib` 的 `KaleidoscopeCookeryPlugin`），输出 Java 21 字节码。使用 Java 25 构建：`./gradlew build -PserverDir=/path/to/initialized-server`，Windows 使用 `gradlew.bat`。产物在 `build/libs/`。

原项目代码和素材的许可与来源见 `pack/licenses/` 和 JAR 内 `licenses/`。
