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
[![QQ 交流群](https://img.shields.io/badge/QQ%E4%BA%A4%E6%B5%81%E7%BE%A4-713747443-12B7F5?style=flat-square&logo=tencentqq&logoColor=white)](https://qun.qq.com/universal-share/share?ac=1&authKey=rzHoizd0h%2BAuWJN7lwcG3o2ieMDa9maHpgJz%2FdN%2FHTm4il746sC%2FbXaWkqIcxLhv&busi_data=eyJncm91cENvZGUiOiI3MTM3NDc0NDMiLCJ0b2tlbiI6IlpJUnY3aDJqZG5nQW1wb1dTQ0NRQ1ZzeFdWTU9ORTZxS0JmWXNKa0kveDh0a2JKc1Q4TjdnaE1UbjJkTHAyejgiLCJ1aW4iOiI0MzQ5NTAxNzkifQ%3D%3D&data=dQuaM0mZNOJwbKHC59aPMnwt1lSEKDOqkdczg9aPVj1FAbnVqHm-IXs5e0Lc6XUWayEUNTlsURh2ZSFG4_76NA&svctype=4&tempid=h5_group_info)
[![MineBBS](https://img.shields.io/badge/MineBBS-%E5%AE%98%E6%96%B9%E5%8F%91%E5%B8%83%E5%B8%96-FF8F00?style=flat-square)](https://www.minebbs.com/resources/kaleidoscope-grilling.19362/)
[![bStats Servers](https://img.shields.io/bstats/servers/36044?style=flat-square&label=Servers&color=1565C0)](https://bstats.org/plugin/bukkit/KaleidoscopeGrillingPlugin/36044)
[![bStats Players](https://img.shields.io/bstats/players/36044?style=flat-square&label=Players&color=2E7D32)](https://bstats.org/plugin/bukkit/KaleidoscopeGrillingPlugin/36044)

[📦 下载发布版](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/releases) · [🎨 外置资源包 (`external-pack`)](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/tree/external-pack) · [📘 配置与开发手册](docs/CONFIGURATION_GUIDE.md) · [📊 bStats 统计](https://bstats.org/plugin/bukkit/KaleidoscopeGrillingPlugin/36044) · [🟠 MineBBS](https://www.minebbs.com/resources/kaleidoscope-grilling.19362/) · [💬 QQ 交流群 (713747443)](https://qun.qq.com/universal-share/share?ac=1&authKey=rzHoizd0h%2BAuWJN7lwcG3o2ieMDa9maHpgJz%2FdN%2FHTm4il746sC%2FbXaWkqIcxLhv&busi_data=eyJncm91cENvZGUiOiI3MTM3NDc0NDMiLCJ0b2tlbiI6IlpJUnY3aDJqZG5nQW1wb1dTQ0NRQ1ZzeFdWTU9ORTZxS0JmWXNKa0kveDh0a2JKc1Q4TjdnaE1UbjJkTHAyejgiLCJ1aW4iOiI0MzQ5NTAxNzkifQ%3D%3D&data=dQuaM0mZNOJwbKHC59aPMnwt1lSEKDOqkdczg9aPVj1FAbnVqHm-IXs5e0Lc6XUWayEUNTlsURh2ZSFG4_76NA&svctype=4&tempid=h5_group_info) · [📖 MC百科](https://www.mcmod.cn/class/29020.html) · [🌐 Modrinth](https://modrinth.com/mod/kaleidoscope-grilling)

</div>

---

## 简介

本项目将《森罗物语：烟火（Kaleidoscope Grilling）》的烧烤、油炸、榨油、大缸储液与烤串玩法完整迁移至 **Paper / Folia + CraftEngine** 服务端。原版客户端通过服务端资源包即可直接游玩，无需强制安装客户端 Mod；如需原版风格状态效果 HUD、方块注视卡片与更顺滑的客户端表现，可选安装统一客户端增强模组。

## 核心特性

- **烟火烧烤与烤串体系**：完整还原烧烤架、高级厨具架、烤串盘、挂墙串谱与自由串签食谱，支持实时烤制、翻面、刷油撒料与分段食用交互。
- **榨油工序与食用油系统**：内置榨油器、油壶、大缸与 3 种世界油流体，支持油菜籽磨粉压榨、风味食用油调制与热食趁热吃增益。
- **调料瓶与香料作物**：引入可摇制 8 槽调料瓶、花椒树自然生成以及油菜、红薯、洋葱、折耳根作物与下界要塞替换生成。
- **专属料理与状态进度**：收录全套烤串、炒菜、喜糖与 5 种烟火状态效果及 21 项进度，与森罗厨房菜刀、砧板、石磨及锅具无缝联动。
- **纯服务端开箱即玩**：模型、贴图、配方提示与工作台交互均由服务端统一托管，原版客户端零门槛直连体验。

## 依赖与安装

| 依赖项 | 类型 | 版本要求 | 说明 |
| --- | --- | --- | --- |
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | **必需前置** | `26.11` | 自定义方块、物品与资源包核心框架 |
| [KaleidoscopeCookery_Plugin](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin) | **必需前置** | **与本插件同版本** | 森罗物语厨房核心插件，提供共享库 `kaleidoscope-lib` 与厨具联动 |
| [KaleidoscopeClientEnhanced_Mod](https://github.com/KaleidoscopePluginStudio/KaleidoscopeClientEnhanced_Mod) | 可选增强 | MC `1.21–26.3` | 统一 Fabric 客户端增强模组（状态效果 HUD、方块注视卡片与表现预测，无需 Fabric API） |

**安装方式（二选一）**：

1. **完整版（推荐，开箱即用）**：从 [Releases](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/releases) 下载 `KaleidoscopeGrillingPlugin-<版本>.jar`（内置 CraftEngine 资源包），放入 `plugins/` 重启即可。
2. **精简版 + 外置资源包**：从 [Releases](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/releases) 下载 `KaleidoscopeGrillingPlugin-<版本>-slim.jar` 与 `KaleidoscopeGrillingPlugin-<版本>-resourcepack.zip`，将资源包直接解压至 `plugins/CraftEngine/resources/`（压缩包内已含 `kaleidoscope_grilling/resourcepack/` 顶层目录；源码构建亦可参考 [`external-pack`](https://github.com/KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin/tree/external-pack) 分支）。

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

## 进阶文档

- [配置与开发手册（`docs/CONFIGURATION_GUIDE.md`）](docs/CONFIGURATION_GUIDE.md) —— `config.yml`、指令与权限、目录结构、设备行为参数、烤串/调料/油液/效果配置、常见改动指南与自动化 API

## 版权、许可与致谢

- **服务端移植维护**：[KaleidoscopePluginStudio](https://github.com/KaleidoscopePluginStudio)（`MineSunshineOne`）
- **原版模组与版权归属**：[**森罗物语：烟火 (Kaleidoscope Grilling)**](https://modrinth.com/mod/kaleidoscope-grilling) · 作者：`breezeth`（美术 `Ao2333`、策划 `猫猫子` / `一年`） · [上游源码](https://github.com/breezeth-CN/KaleidoscopeGrilling) · [MC百科](https://www.mcmod.cn/class/29020.html)
- **许可协议**：遵循上游双许可协议（代码 **`BSD-3-Clause`**，原版美术/文本/音效资源 **`CC BY-NC-SA 4.0`**），完整许可与移植声明见 [`pack/licenses/`](pack/licenses/) 及产物 JAR 内 `licenses/`。
