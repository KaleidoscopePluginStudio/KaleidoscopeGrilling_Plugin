<div align="center">

<img src="docs/assets/banner.jpg" width="780" alt="森罗物语 · 烟火 展示图" />

# 🔥 森罗物语 · 烟火（Kaleidoscope Grilling）

**基于 [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) 的 Minecraft Java 服务端移植插件**

[![CI & Release](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/actions/workflows/ci-release.yml/badge.svg)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/actions/workflows/ci-release.yml)
[![Release](https://img.shields.io/github/v/release/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin?style=flat-square&label=Release)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/releases)
![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1--26.3-4CAF50?style=flat-square)
![Platform](https://img.shields.io/badge/Paper%20%7C%20Folia-Java%2021-EF6C00?style=flat-square)
![CraftEngine](https://img.shields.io/badge/CraftEngine-26.11-4C8BF5?style=flat-square)
![License](https://img.shields.io/badge/License-BSD--3--Clause%20%2F%20CC%20BY--NC--SA%204.0-blue?style=flat-square)

[📦 下载发布版](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/releases) · [🎨 外置资源包 (`external-pack`)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/tree/external-pack) · [📖 MC百科](https://www.mcmod.cn/class/29020.html) · [🌐 Modrinth](https://modrinth.com/mod/kaleidoscope-grilling)

</div>

---

## 简介

本项目将《森罗物语：烟火（Kaleidoscope Grilling）》的烧烤、油炸、榨油、大缸酿造与烤串玩法完整迁移至 **Paper / Folia + CraftEngine** 服务端。原版客户端通过服务端资源包即可直接游玩，无需强制安装客户端 Mod；如需原版风格状态效果 HUD、方块注视卡片与更顺滑的客户端表现，可选安装统一客户端增强模组。

## 核心特性

- **烟火烧烤与烤串体系**：完整还原烤炉、进阶烤架、烤串盘与自由串签食谱，支持实时烤制、翻面与分段食用交互。
- **油炸与榨油工序**：内置油锅与榨油机工作台，支持多种食材榨油、油温炸制与风味食用油制作。
- **大缸酿造与香料作物**：引入大缸工作台、花椒树与特色作物，搭配多款调味料拓展风味料理。
- **专属料理与状态进度**：收录全套烤串、油炸与喜糖等烟火美食，附带对应状态效果与进度成就，与森罗厨房菜刀及厨具无缝联动。
- **纯服务端开箱即玩**：模型、贴图、配方提示与工作台交互均由服务端统一托管，原版客户端零门槛直连体验。

## 依赖与安装

| 依赖项 | 类型 | 版本要求 | 说明 |
| --- | --- | --- | --- |
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | **必需前置** | `26.11` | 自定义方块、物品与资源包核心框架 |
| [KaleidoscopeCookery_Plugin](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin) | **必需前置** | **与本插件同版本** | 森罗物语厨房核心插件，提供共享库 `kaleidoscope-lib` 与厨具联动 |
| [KaleidoscopeClientEnhanced_Mod](https://github.com/KaleidoscopePluginStudio/KaleidoscopeClientEnhanced_Mod) | 可选增强 | MC `1.21–26.3` | 统一 Fabric 客户端增强模组（状态效果 HUD、方块注视卡片与表现预测，无需 Fabric API） |

**安装方式（二选一）**：

1. **完整版（推荐，开箱即用）**：从 [Releases](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/releases) 下载 `KaleidoscopeGrillingPlugin-<版本>.jar`（内置 CraftEngine 资源包），放入 `plugins/` 重启即可。
2. **精简版 + 外置资源包**：下载 `KaleidoscopeGrillingPlugin-<版本>-slim.jar`，并从 [`external-pack`](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/tree/external-pack) 分支获取对应版本资源包合入 CraftEngine 资源目录。

> 多款森罗插件联装时，建议在 `plugins/CraftEngine/config.yml` 中将 `block.serverside-blocks` 调至 `16000` 及以上并冷启动（已有更高值请勿下调）。

## 版本与构建

- **运行要求**：Minecraft **`1.21.1–26.3`**（Paper / Folia）、Java **21+**（构建使用 **JDK 25**，统一输出 Java 21 字节码）。
- **对标上游版本**：`Kaleidoscope Grilling` **`1.1.1`**（`neoforge1.21.1` 官方正式版）。
- **本地构建**：
  ```sh
  ./gradlew build -PserverDir=/path/to/initialized-26.3-server
  ```
  - Windows 请使用 `gradlew.bat`，构建产物位于 `build/libs/`；传入 `-PincludeResourcePack=false` 可构建不含资源包的精简版 JAR。
  - 独立构建前需在本地 Maven 仓库安装同版本 `net.kaleidoscope:kaleidoscope-lib` 与 `net.kaleidoscope:kaleidoscope-cookery`。

## 版权、许可与致谢

- **服务端移植维护**：[KaleidoscopePluginStudio](https://github.com/KaleidoscopePluginStudio)（`MineSunshineOne`）
- **原版模组与版权归属**：[**森罗物语：烟火 (Kaleidoscope Grilling)**](https://modrinth.com/mod/kaleidoscope-grilling) · 作者：`breezeth`（美术 `Ao2333`、策划 `猫猫子` / `一年`） · [上游源码](https://github.com/breezeth-CN/KaleidoscopeGrilling) · [MC百科](https://www.mcmod.cn/class/29020.html)
- **许可协议**：遵循上游双许可协议（代码 **`BSD-3-Clause`**，原版美术/文本/音效资源 **`CC BY-NC-SA 4.0`**），完整许可与移植声明见 [`pack/licenses/`](pack/licenses/) 及产物 JAR 内 `licenses/`。
