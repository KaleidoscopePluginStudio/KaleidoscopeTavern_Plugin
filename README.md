<div align="center">

<img src="docs/assets/banner.jpg" width="780" alt="森罗物语 · 酒馆 展示图" />

# 🍷 森罗物语 · 酒馆（Kaleidoscope Tavern）

**基于 [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) 的 Minecraft Java 服务端移植插件**

[![CI & Release](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/actions/workflows/ci-release.yml/badge.svg)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/actions/workflows/ci-release.yml)
[![Release](https://img.shields.io/github/v/release/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin?style=flat-square&label=Release)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/releases)
![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1--26.3-4CAF50?style=flat-square)
![Platform](https://img.shields.io/badge/Paper%20%7C%20Folia-Java%2021-EF6C00?style=flat-square)
![CraftEngine](https://img.shields.io/badge/CraftEngine-26.11-4C8BF5?style=flat-square)
![License](https://img.shields.io/badge/License-BSD--3--Clause%20%2F%20CC%20BY--NC--SA%204.0-blue?style=flat-square)
[![QQ 交流群](https://img.shields.io/badge/QQ%E4%BA%A4%E6%B5%81%E7%BE%A4-713747443-12B7F5?style=flat-square&logo=tencentqq&logoColor=white)](https://qun.qq.com/universal-share/share?ac=1&authKey=rzHoizd0h%2BAuWJN7lwcG3o2ieMDa9maHpgJz%2FdN%2FHTm4il746sC%2FbXaWkqIcxLhv&busi_data=eyJncm91cENvZGUiOiI3MTM3NDc0NDMiLCJ0b2tlbiI6IlpJUnY3aDJqZG5nQW1wb1dTQ0NRQ1ZzeFdWTU9ORTZxS0JmWXNKa0kveDh0a2JKc1Q4TjdnaE1UbjJkTHAyejgiLCJ1aW4iOiI0MzQ5NTAxNzkifQ%3D%3D&data=dQuaM0mZNOJwbKHC59aPMnwt1lSEKDOqkdczg9aPVj1FAbnVqHm-IXs5e0Lc6XUWayEUNTlsURh2ZSFG4_76NA&svctype=4&tempid=h5_group_info)
[![MineBBS](https://img.shields.io/badge/MineBBS-%E5%AE%98%E6%96%B9%E5%8F%91%E5%B8%83%E5%B8%96-FF8F00?style=flat-square)](https://www.minebbs.com/resources/kaleidoscope-tavern.19363/)
[![bStats Servers](https://img.shields.io/bstats/servers/36050?style=flat-square&label=Servers&color=1565C0)](https://bstats.org/plugin/bukkit/KaleidoscopeTavernPlugin/36050)
[![bStats Players](https://img.shields.io/bstats/players/36050?style=flat-square&label=Players&color=2E7D32)](https://bstats.org/plugin/bukkit/KaleidoscopeTavernPlugin/36050)

[📦 下载发布版](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/releases) · [🎨 外置资源包 (`external-pack`)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/tree/external-pack) · [📘 配置与开发手册](docs/CONFIGURATION_GUIDE.md) · [📊 bStats 统计](https://bstats.org/plugin/bukkit/KaleidoscopeTavernPlugin/36050) · [🟠 MineBBS](https://www.minebbs.com/resources/kaleidoscope-tavern.19363/) · [💬 QQ 交流群 (713747443)](https://qun.qq.com/universal-share/share?ac=1&authKey=rzHoizd0h%2BAuWJN7lwcG3o2ieMDa9maHpgJz%2FdN%2FHTm4il746sC%2FbXaWkqIcxLhv&busi_data=eyJncm91cENvZGUiOiI3MTM3NDc0NDMiLCJ0b2tlbiI6IlpJUnY3aDJqZG5nQW1wb1dTQ0NRQ1ZzeFdWTU9ORTZxS0JmWXNKa0kveDh0a2JKc1Q4TjdnaE1UbjJkTHAyejgiLCJ1aW4iOiI0MzQ5NTAxNzkifQ%3D%3D&data=dQuaM0mZNOJwbKHC59aPMnwt1lSEKDOqkdczg9aPVj1FAbnVqHm-IXs5e0Lc6XUWayEUNTlsURh2ZSFG4_76NA&svctype=4&tempid=h5_group_info) · [📖 MC百科](https://www.mcmod.cn/class/25200.html) · [🌐 Modrinth](https://modrinth.com/mod/kaleidoscopetavern)

</div>

---

## 简介

本项目将《森罗物语：酒馆（Kaleidoscope Tavern）》的葡萄栽培、压榨酿造、花式调酒与酒馆家具完整迁移至 **Paper / Folia + CraftEngine** 服务端。原版客户端通过服务端资源包即可游玩，无需强制安装客户端 Mod；如需原版风格状态效果 HUD、方块注视卡片与微醺视角倾斜/暖色暗角等体验，可选安装统一客户端增强模组。

## 核心特性

- **葡萄种植与橡木桶酿造**：完整还原葡萄架栽培、压榨桶榨汁与酿酒桶 6 级发酵陈酿工序，呈现 24 种酒桶酿造品与多瓶摆放机制。
- **调酒器配方与风味标签**：内置雪克杯混合体系、16 色风味组合标签、12 款经典鸡尾酒、招牌特调与 12 种酒馆状态效果。
- **酒杯陈列与交互装饰**：支持酒柜、窖藏酒柜、酒架与酒杯架自由展示各色酒器，搭配 16 色沙发/高脚凳、拼接桌、垂灯、熏香、可编辑黑板/立式招牌、小灯串与 14 幅画作。
- **开放式公共扩展 API**：提供面向第三方独立扩展的 `ict.minesunshineone.tavern.api.*` SPI、`CabinetItems` `extend:` 增量语法与 `kaleidoscope-tavern` Maven 坐标，支持保留同版本基础酒馆协同加载。
- **纯服务端开箱即玩**：模型、贴图、交互逻辑与配方数据由服务端统一分发，支持简中/英/日/俄 4 种语言，原版客户端零门槛即可体验。

## 依赖与安装

| 依赖项 | 类型 | 版本要求 | 说明 |
| --- | --- | --- | --- |
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | **必需前置** | `26.11` | 自定义方块、物品与资源包核心框架 |
| [KaleidoscopeCookery_Plugin](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin) | **必需前置** | **与本插件同版本** | 森罗物语厨房核心插件，提供共享库 `kaleidoscope-lib` |
| [KaleidoscopeGrilling_Plugin](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin) | 可选联动 | 同版本 | 软依赖，启用酒馆与烟火间的流体容器及农作物联动 |
| [KaleidoscopeClientEnhanced_Mod](https://github.com/KaleidoscopePluginStudio/KaleidoscopeClientEnhanced_Mod) | 可选增强 | MC `1.21–26.3` | 统一 Fabric 客户端增强模组（状态效果 HUD、方块注视卡片与微醺视角特效，无需 Fabric API） |

**安装方式（二选一）**：

1. **完整版（推荐，开箱即用）**：从 [Releases](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/releases) 下载 `KaleidoscopeTavernPlugin-<版本>.jar`（内置 CraftEngine 资源包），放入 `plugins/` 重启即可。
2. **精简版 + 外置资源包**：从 [Releases](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/releases) 下载 `KaleidoscopeTavernPlugin-<版本>-slim.jar` 与 `KaleidoscopeTavernPlugin-<版本>-resourcepack.zip`，将资源包直接解压至 `plugins/CraftEngine/resources/`（压缩包内已含 `kaleidoscope_tavern/resourcepack/` 顶层目录；源码构建亦可参考 [`external-pack`](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/tree/external-pack) 分支）。

> 多款森罗插件联装时，建议在 `plugins/CraftEngine/config.yml` 中将 `block.serverside-blocks` 调至 `16000` 及以上并冷启动（已有更高值请勿下调）。

**藤架渲染（可选）**：全局渲染档位 `rendering.profile` 可选 `compact`、`balanced` 或 `terrain`。`rendering.crops.trellis` 独立控制干态藤架：设为 `true` 启用地形渲染，设为 `false` 保留实体渲染。含水藤架始终使用原有实体渲染。

## 版本与构建

- **运行要求**：Minecraft **`1.21.1–26.3`**（Paper / Folia）、Java **21+**（构建使用 **JDK 25**，统一输出 Java 21 字节码）。
- **对标上游版本**：`Kaleidoscope Tavern` **`1.2.0`**（`1.2.0-neoforge+mc1.21.1` 官方正式版）。
- **本地构建**：
  ```sh
  ./gradlew build -PserverDir=/path/to/initialized-26.3-server
  ```
  - Windows 请使用 `gradlew.bat`，构建产物位于 `build/libs/`；传入 `-PincludeResourcePack=false` 可构建精简版 JAR。
  - 供依赖酒馆公共扩展 API 的独立扩展编译时，可执行 `./gradlew publishToMavenLocal -PserverDir=/path/to/initialized-26.3-server -Pversion=<版本> -PkaleidoscopeLibVersion=<版本>`，发布 Maven 坐标 `ict.minesunshineone:kaleidoscope-tavern:<版本>`。

## 进阶文档

- [配置与开发手册（`docs/CONFIGURATION_GUIDE.md`）](docs/CONFIGURATION_GUIDE.md) —— `config.yml`、指令与权限、目录结构、酿造/调酒/家具行为参数、`CabinetItems` 与公开扩展 API / SPI 完整参考

## 版权、许可与致谢

- **服务端移植维护**：[KaleidoscopePluginStudio](https://github.com/KaleidoscopePluginStudio)（`MineSunshineOne`）
- **原版模组与版权归属**：[**森罗物语：酒馆 (Kaleidoscope Tavern)**](https://modrinth.com/mod/kaleidoscopetavern) · 作者：`ysbbbbbb, tartaric_acid`（Kaleidoscope Official Production Team） · [上游源码](https://github.com/KaleidoscopeMods/KaleidoscopeTavern) · [MC百科](https://www.mcmod.cn/class/25200.html)
- **许可协议**：遵循上游双许可协议（代码 **`BSD-3-Clause`**，原版美术/文本/音效资源 **`CC BY-NC-SA 4.0`**），完整许可与移植声明见 [`pack/licenses/`](pack/licenses/) 及产物 JAR 内 `licenses/`。
