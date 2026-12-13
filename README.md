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

[📦 下载发布版](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/releases) · [🎨 外置资源包 (`external-pack`)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/tree/external-pack) · [📖 MC百科](https://www.mcmod.cn/class/25200.html) · [🌐 Modrinth](https://modrinth.com/mod/kaleidoscopetavern)

</div>

---

## 简介

本项目将《森罗物语：酒馆（Kaleidoscope Tavern）》的葡萄栽培、压榨酿造、花式调酒与酒馆家具完整迁移至 **Paper / Folia + CraftEngine** 服务端。原版客户端通过服务端资源包即可游玩，无需强制安装客户端 Mod；如需原版风格状态效果 HUD、方块注视卡片与微醺视角倾斜/暖色暗角等体验，可选安装统一客户端增强模组。

## 核心特性

- **葡萄种植与橡木桶酿造**：完整还原葡萄架栽培、压榨桶榨汁与酿酒桶发酵陈酿工序，呈现多风味酒品与饮品机制。
- **调酒器配方与风味标签**：内置调酒器混合体系、风味组合标签与微醺状态效果，还原丰富的鸡尾酒调制体验。
- **酒杯陈列与交互装饰**：支持酒杯架自由展示各色酒器，搭配可坐沙发、高脚凳、可编辑文字黑板、串灯与壁画装饰。
- **开放式公共扩展 API**：提供面向第三方独立扩展的公共酿造与调酒注册接口，支持保留同版本基础酒馆协同加载。
- **纯服务端开箱即玩**：模型、贴图、交互逻辑与配方数据由服务端统一分发，原版客户端零门槛即可体验。

## 依赖与安装

| 依赖项 | 类型 | 版本要求 | 说明 |
| --- | --- | --- | --- |
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | **必需前置** | `26.11` | 自定义方块、物品与资源包核心框架 |
| [KaleidoscopeCookery_Plugin](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin) | **必需前置** | **与本插件同版本** | 森罗物语厨房核心插件，提供共享库 `kaleidoscope-lib` |
| [KaleidoscopeGrilling_Plugin](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin) | 可选联动 | 同版本 | 软依赖，启用酒馆与烟火间的可选食谱联动 |
| [KaleidoscopeClientEnhanced_Mod](https://github.com/KaleidoscopePluginStudio/KaleidoscopeClientEnhanced_Mod) | 可选增强 | MC `1.21–26.3` | 统一 Fabric 客户端增强模组（状态效果 HUD、方块注视卡片与微醺视角特效，无需 Fabric API） |

**安装方式（二选一）**：

1. **完整版（推荐，开箱即用）**：从 [Releases](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/releases) 下载 `KaleidoscopeTavernPlugin-<版本>.jar`（内置 CraftEngine 资源包），放入 `plugins/` 重启即可。
2. **精简版 + 外置资源包**：下载 `KaleidoscopeTavernPlugin-<版本>-slim.jar`，并从 [`external-pack`](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/tree/external-pack) 分支获取对应版本资源包合入 CraftEngine 资源目录。

> 多款森罗插件联装时，建议在 `plugins/CraftEngine/config.yml` 中将 `block.serverside-blocks` 调至 `16000` 及以上并冷启动（已有更高值请勿下调）。

## 版本与构建

- **运行要求**：Minecraft **`1.21.1–26.3`**（Paper / Folia）、Java **21+**（构建使用 **JDK 25**，统一输出 Java 21 字节码）。
- **对标上游版本**：`Kaleidoscope Tavern` **`1.2.0`**（`1.2.0-neoforge+mc1.21.1` 官方正式版）。
- **本地构建**：
  ```sh
  ./gradlew build -PserverDir=/path/to/initialized-26.3-server
  ```
  - Windows 请使用 `gradlew.bat`，构建产物位于 `build/libs/`；传入 `-PincludeResourcePack=false` 可构建精简版 JAR。
  - 供依赖酒馆公共扩展 API 的独立扩展编译时，可执行 `./gradlew publishToMavenLocal -PserverDir=/path/to/initialized-26.3-server -Pversion=<版本> -PkaleidoscopeLibVersion=<版本>`，发布 Maven 坐标 `ict.minesunshineone:kaleidoscope-tavern:<版本>`。

## 版权、许可与致谢

- **服务端移植维护**：[KaleidoscopePluginStudio](https://github.com/KaleidoscopePluginStudio)（`MineSunshineOne`）
- **原版模组与版权归属**：[**森罗物语：酒馆 (Kaleidoscope Tavern)**](https://modrinth.com/mod/kaleidoscopetavern) · 作者：`ysbbbbbb, tartaric_acid`（Kaleidoscope Official Production Team） · [上游源码](https://github.com/KaleidoscopeMods/KaleidoscopeTavern) · [MC百科](https://www.mcmod.cn/class/25200.html)
- **许可协议**：遵循上游双许可协议（代码 **`BSD-3-Clause`**，原版美术/文本/音效资源 **`CC BY-NC-SA 4.0`**），完整许可与移植声明见 [`pack/licenses/`](pack/licenses/) 及产物 JAR 内 `licenses/`。
