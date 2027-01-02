# 📘 森罗物语 · 烟火 配置与开发手册

> **服主入口**：[配置字段表、默认值、范围与重载方式](SETTINGS.md) · [本模块作物 ID 与产量设置](SETTINGS.md#planting)。下文保留 CE 行为与配方的详细写法。

> 返回主说明文档：[README.md](../README.md)

## 基本标识与前置

| 项目 | 说明 |
| --- | --- |
| **包名** | `ict.minesunshineone.grilling` |
| **主类** | `ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin` |
| **引导类（Bootstrapper）** | `ict.minesunshineone.grilling.plugin.GrillingBootstrap` |
| **主命名空间** | `kaleidoscope_grilling:`（物品、方块、家具、行为、配方与效果） |
| **纯展示模型命名空间** | `show:kaleidoscope_grilling/...` |
| **必需前置** | **CraftEngine `26.11`** + **同版本 `KaleidoscopeCookeryPlugin`**（提供共享核心库 `net.kaleidoscope:kaleidoscope-lib` API Level `>= 14` 与厨具联动） |
| **可选联动** | **同版本 `KaleidoscopeTavernPlugin`**（启用酸辣粉使用酒馆米醋的可选配方模板与联动） |
| **运行平台** | Paper / Folia `1.21.1–26.3`，Java `21+`（需完整冷启动以注册原生油流体与花椒树世界生成） |

> ⚠️ **冷启动与数据包要求**：
> - `KaleidoscopeGrillingPlugin` 会在 `onLoad()` 阶段注册世界油流体（`NativeOilWorld`）与花椒树世界生成类型（`NativePepperTypes`），**禁止使用热重载插件动态加载**，请通过正常重启启用。
> - 插件内嵌服务端数据包 `grilling-datapack.zip`（包含 `kaleidoscope_grilling:ordinary_skewer` 伤害类型、21 项进度 JSON、花椒树世界生成特征以及物品/方块标签）。若数据包尚未安装生效，食用 `ordinary_skewer` 会被安全拦截并提示安装数据包后重启。
> - 多款森罗插件联装时，建议在 `plugins/CraftEngine/config.yml` 的 `block` 节将 `serverside-blocks` 调至 `16000` 及以上（已有更高值请勿下调），停服备份后修改并冷启动。

### 📦 完整版与精简版（`-slim.jar` + `*-resourcepack.zip`）部署

| 发行文件 | 说明与适用场景 |
| --- | --- |
| `KaleidoscopeGrillingPlugin-<版本>.jar` | **完整版（推荐）**：内置 CraftEngine 配置与 `resourcepack/` 资源包，放入 `plugins/` 后由托管安装器自动释放至 `plugins/CraftEngine/resources/kaleidoscope_grilling/`。 |
| `KaleidoscopeGrillingPlugin-<版本>-slim.jar` | **精简版**：仅含插件代码、服务端配置 YAML 与托管默认校验信息，不含 `resourcepack/` 美术与音频资产。 |
| `KaleidoscopeGrillingPlugin-<版本>-resourcepack.zip` | **外置资源包**：与 `-slim.jar` 配套使用，从 GitHub Releases 下载并直接解压至 `plugins/CraftEngine/resources/`（压缩包已自带 `kaleidoscope_grilling/resourcepack/` 顶层目录，请勿再套一层子目录；亦可合并至服主统一托管资源包）；本地源码构建精简版可传入 `-PincludeResourcePack=false`。 |

> 升级插件时，托管安装器会对比 `managed-defaults.properties` 自动更新未修改的官方配置；**已被本地修改的文件会被保留**，并将新版写为同目录 `.new` 文件供人工核对合并。

---

## ⚙️ `config.yml`、指令与权限

### 主配置文件 `plugins/KaleidoscopeGrillingPlugin/config.yml`

如已自定义过 `loot/pepper_sources.yml`、`loot/crop_sources.yml`，请合并 `.new` 中的 `feature_enabled` 条件，否则旧的掉落表不会检查 `chest-loot`。

`features` 是运行时玩法开关，旧配置缺项保持开启，不会改写已有配置文件。修改后执行 `/ce reload all` 或仅重载本插件 `/kg reload`。

```yaml
features:
  grass-seed-drops: true  # 打草额外掉落油菜籽、红薯和洋葱，不影响原版掉落。
  food-effects: true  # 烧烤食品的效果表和特殊烤串被动。秘制串内部食材分别由原提供方控制。
  chest-loot: true  # 向村庄箱子和下界要塞箱子追加烧烤战利品。
  grill-particles: true  # 烤架的烟雾与火焰，不影响烤制和音效。
  oil-particles: true  # 油液的熔岩和火焰粒子，不影响流动和碰撞。
  pepper-tree-worldgen: true  # 新区域自然生成花椒树，不影响已种下的树苗和骨粉催生。
  fortress-wart-replacement: true  # 下界要塞自然生成时替换疣田植株。

# 除带食物组件或 #kaleidoscope_grilling:skewerable_ingredients 标签外的额外允许穿串食材白名单
skewer-ingredients:
  - kaleidoscope_grilling:beef_chunks
  - kaleidoscope_grilling:carrot_dice
  - kaleidoscope_grilling:chicken_skin
  - kaleidoscope_grilling:chicken_wing
  - kaleidoscope_grilling:houttuynia
  - kaleidoscope_grilling:minced_houttuynia
  - kaleidoscope_grilling:potato_slice
  - kaleidoscope_grilling:raw_mantou_slice
  - kaleidoscope_grilling:raw_sweet_potato_sheet
  - kaleidoscope_grilling:squid_tentacle
  - kaleidoscopecookery:caterpillar
  - kaleidoscopecookery:fried_egg
  - kaleidoscopecookery:green_chili
  - kaleidoscopecookery:oil
  - kaleidoscopecookery:raw_cut_small_meats
  - kaleidoscopecookery:raw_dough
  - kaleidoscopecookery:raw_lamb_chops
  - kaleidoscopecookery:raw_meatball
  - kaleidoscopecookery:raw_pork_belly
  - kaleidoscopecookery:red_chili
  - minecraft:beetroot
  - minecraft:bone
  - minecraft:brown_mushroom
  - minecraft:cod
  - minecraft:ender_pearl
  - minecraft:golden_apple
  - minecraft:golden_carrot
  - minecraft:poisonous_potato
  - minecraft:pufferfish
  - minecraft:red_mushroom
  - minecraft:salmon
  - minecraft:slime_ball
  - minecraft:spider_eye
  - minecraft:totem_of_undying
  - minecraft:tropical_fish

# 旧版清单，仅兼容保留。新增或修改调料请改 CE 的 configuration/recipe/seasoning.yml。
seasoning-ingredients:
  - minecraft:redstone
  - minecraft:gunpowder
  - kaleidoscope_grilling:houttuynia_powder
  - kaleidoscope_grilling:totem_powder
  - kaleidoscope_grilling:dragon_egg_powder
  - kaleidoscope_grilling:sichuan_pepper
  - kaleidoscope_grilling:onion_powder
  - kaleidoscope_grilling:green_chili_powder

# 榨油机压榨用的压石物品或标签
press-stones:
  - '#kaleidoscope_grilling:press_stones'

# 热食趁热吃增益配置
hot-food:
  cookery-integration: true    # 是否与森罗厨房的锅具出菜联动赋予热食标记
  saturation-percent: 125      # 趁热吃时的饱和度倍率（默认 125%）
  extend-invincibility: true   # 热食是否延长无敌效果时长（如黄金烤串冷食 10s / 热食 20s）
  smelted-food: false          # 是否为熔炉/烟熏炉烤出的原版熟食赋予热食倒计时
  smelted-seconds: 30          # 熔炉熟食的热食持续秒数

# 烤串食用与交互选项
skewers:
  eating-animations: true      # 是否启用烤串分段咀嚼动画与 HUD 进度图标
  allow-full-hunger: true      # 饱食度满时是否仍允许食用烤串
  intercept-kitchen-table: true # 是否拦截森罗厨房餐桌交互以兼容烤串盘摆放
```

### 指令与权限一览

| 指令 | 别名 | 权限节点 | 说明 |
| --- | --- | --- | --- |
| `/kg recipes [设备] [页码]` | `/kgrilling recipes` | `kaleidoscope_grilling.recipe.browse`（默认 `op`） | 打开烟火配方中心（或文本分页列出设备配方） |
| `/kgrecipe [设备]` | — | `kaleidoscope_grilling.recipe.browse`（默认 `op`） | 快捷打开烟火烧烤配方指南 GUI |
| `/kgrack` | — | 所有玩家可用（自动校验领地交互权限） | 快捷打开附近高级厨具架的仓格面板并借还物品 |
| `/kg hud <on\|off>` | `/kgrilling hud` | 所有玩家可用 | 为未安装客户端增强模组的原版玩家开关 BossBar 机器状态 HUD |
| `/kg grill unlock` | `/kgrilling grill unlock` | 玩家可用（需对应方块的领地交互权限） | 强制解除准星所指烧烤架的自动化租约占用 |
| `/kg grill unlockall` | `/kgrilling grill unlockall` | `kaleidoscope_grilling.admin`（默认 `op`） | 跨区域强制解除所有已加载烧烤架的自动化租约 |
| `/kg status` | `/kgrilling status` | 所有玩家 / 控制台 | 输出 CE 物品、设备配方、世界油物理、花椒树世界生成与效果自检状态 |
| `/kg give <玩家> <物品ID> [数量]` | `/kgrilling give` | `kaleidoscope_grilling.admin`（默认 `op`） | 发放 `kaleidoscope_grilling:` 物品（支持省略命名空间） |
| `/kg reload` | `/kgrilling reload` | `kaleidoscope_grilling.admin`（默认 `op`） | 重载 `config.yml`；CraftEngine 侧配方、设备与效果配置请执行 `/ce reload all` |

**厨房菜单联动：** `/kcfood`（`/kcrecipe`）支持 `kaleidoscopecookery.recipe.browse.all` 一次开放全部配方。也可只授予厨房 `kaleidoscopecookery.recipe.browse` 和本模块 `kaleidoscope_grilling.recipe.browse`。`/kgrecipe` 支持全局或本模块浏览权限；显式拒绝 `kaleidoscope_grilling.recipe.browse` 时，本模块不继承全局授权。

---

## 📁 配置目录结构

CraftEngine 玩法配置与资产统一释放至 `plugins/CraftEngine/resources/kaleidoscope_grilling/`，包根 `pack.yml` 固定声明命名空间：

```yaml
namespace: kaleidoscope_grilling
version: 26.12.14
```

```
plugins/CraftEngine/resources/kaleidoscope_grilling/
├── pack.yml                                固定 namespace，插件依赖它识别内容包
├── compat/                                 检测存在森罗厨房时自动拷贝进 configuration/compat/
│   ├── cookery.yml                         串谱记录/清除、厨房砧板切配与石磨磨粉配方
│   ├── grilling_bowls.yml                  9 道碗装菜 dish_carrier 与凉拌折耳根配方
│   └── source_cooking.yml                  炒锅/高汤锅精准配方、模糊配方及酒馆米醋条件模板
├── configuration/                          ← 所有 CraftEngine YAML 配置
│   ├── appliance/                          设备与核心功能方块
│   │   ├── workstations.yml                烧烤架（grill）与展示模型工厂
│   │   ├── advanced_rack.yml               高级厨具架（advanced_rack）与可存物品表 rack_items
│   │   ├── oil_press.yml                   榨油器（oil_press）
│   │   ├── oil_pot.yml                     油壶方块（oil_pot，支持油脂与 3 种液体油）
│   │   ├── big_vat.yml                     大缸（big_vat）
│   │   ├── seasoning.yml                   调料瓶方块（seasoning_bottle，单状态）
│   │   ├── skewer_plate.yml                烤串盘（skewer_plate）
│   │   └── skewer_recipe.yml               挂墙串谱物品与家具（skewer_recipe_book）
│   ├── crop/
│   │   ├── crops.yml                       油菜、折耳根、洋葱、红薯物品与作物方块
│   │   └── pepper_tree.yml                 花椒原木、花椒树叶、花椒树苗
│   ├── effect/
│   │   ├── food_effects.yml                烤串与烟火料理状态效果表（kaleidoscope_grilling:effects）
│   │   └── render_helpers.yml              效果图标/渲染辅助模型
│   ├── event/
│   │   ├── advancements.yml                进度触发物品、烟火盛宴清单与摇料进度
│   │   ├── knife_sources.yml               菜刀切龙蛋与击杀生物额外掉落（鸡翅/牛杂/鱿鱼须）
│   │   └── wedding_candy.yml               喜糖节日活动日期窗口配置
│   ├── fluid/
│   │   ├── oils.yml                        3 种液体食用油属性与热食持续时长（kaleidoscope_grilling:oils）
│   │   ├── vat.yml                         大缸可盛装的 5 种流体桶配置（kaleidoscope_grilling:vat_fluids）
│   │   └── world_oils.yml                  3 种世界油流体方块（canola/secret_chili/premium_chili_oil）
│   ├── font/                               高级厨具架界面、机器 HUD、效果图标与配方悬浮图集
│   ├── furniture/decorations.yml           高级厨具架物品及历史家具回退定义
│   ├── gui/categories.yml                  CraftEngine 物品浏览器分类目录
│   ├── item/                               主物品、烤串模型、食用 HUD 帧、烤串盘、菜醋、油体渲染模型
│   ├── loot/
│   │   ├── crop_sources.yml                草帽割草掉落种子与下界要塞宝箱折耳根
│   │   └── pepper_sources.yml              村庄宝箱花椒与花椒树苗
│   ├── recipe/
│   │   ├── crafting.yml                    工作台合成与熔炉/烟熏炉配方
│   │   ├── kitchen_chopping_overrides.yml  厨房牛肉砧板配方覆盖（牛肉→牛肉块）
│   │   ├── seasoning.yml                   调料原料属性与粒子色值（kaleidoscope_grilling:seasoning_ingredients）
│   │   ├── skewers.yml                     20 种固定有序烤串配方（kaleidoscope_grilling:skewers）
│   │   └── workstations.yml                烧烤架（20 条）与榨油器（1 条）通用工作台配方
│   ├── tag/source_raw_meats.yml            贡献至 c:raw_meats 物品标签的生肉食材
│   ├── template/skewer_models.yml          烤串模型染色模板（kaleidoscope_grilling:skewer_food_model）
│   └── worldgen/
│       ├── fortress_houttuynia.yml         下界要塞地狱疣按比例替换为折耳根
│       └── pepper.yml                      森林生物群系花椒树自然生成配置
└── resourcepack/                           模型、贴图、字体与多语言（assets/kaleidoscope_grilling/）
```

修改任何 YAML 后，在游戏内执行 `/ce reload all` 即可热重载生效。

---

## 📛 命名规范

| 命名空间 / 前缀 | 用途 | 示例 |
| --- | --- | --- |
| `kaleidoscope_grilling:` | 烟火主物品、方块、家具、行为、自定义配置段与状态效果 | `kaleidoscope_grilling:grill`、`kaleidoscope_grilling:numb` |
| `show:kaleidoscope_grilling/...` | 纯展示模型物品（供 `entity_renderer` 与动态槽位渲染使用，玩家不可直接获取） | `show:kaleidoscope_grilling/visual/grill_flat_lit` |
| `kaleidoscopecookery:` | 引用森罗厨房前置物品、标签与效果 | `kaleidoscopecookery:oil_pot`、`#kaleidoscopecookery:kitchen_knife` |
| `craftengine:<ns>:<id>` | 在 `item_tags` 中声明 CraftEngine 自定义物品成员 | `craftengine:kaleidoscope_grilling:beef_chunks` |
| `#<ns>:<tag>` | 引用物品标签或方块标签 | `#kaleidoscope_grilling:ingredients/beef_chunks` |

> 所有 ID 严格使用 `[a-z0-9_.-/]` 小写字符；自定义配置段（如 `kaleidoscope_grilling:skewers`、`kaleidoscope_grilling:oils`）的顶层键均以 `kaleidoscope_grilling:` 为前缀。

---

## 🧩 模板与工厂

烟火配置使用 CraftEngine 的 `templates:`、`config_factory#` 以及插件自注册的条件模板参数：

- **模板 `templates:`**：
  - `template/skewer_models.yml` 定义 `kaleidoscope_grilling:skewer_food_model`，通过 `custom_model_data` 染色槽位驱动秘制烤串的动态配色。
  - `compat/source_cooking.yml` 定义 `kaleidoscope_grilling:tavern_exact_sour_spicy_noodles` 与 `kaleidoscope_grilling:tavern_fuzzy_recipes`，并配合插件在 `onLoad()` 注册的两个自定义模板参数：
    - `type: kaleidoscope_grilling:tavern_enabled` —— 当服务器安装并启用 `KaleidoscopeTavernPlugin` 时返回 `true`，否则返回 `false`。
    - `type: kaleidoscope_grilling:tavern_vinegar` —— 启用酒馆时返回 `kaleidoscope_tavern:vinegar|kaleidoscope_grilling:vinegar_ingredient`，未启用时返回 `minecraft:air` 使条件配方静默跳过。
- **工厂 `config_factory#`**：
  - `appliance/workstations.yml` 中的 `config_factory#workstations_visuals` 批量生成 4 个烧烤架展示模型（`grill_flat` / `grill_flat_lit` / `grill_legged` / `grill_legged_lit`）。
  - `appliance/advanced_rack.yml` 中的 `config_factory#advanced_rack_visuals` 批量生成 5 级调料槽展示模型（`advanced_rack_0`–`4`）。
- **MC 版本组件门控（`$$>=26.3` / `$$<26.3` / `$$>=1.21.9`）**：
  - 燃料与堆肥组件（如 `pepper_log`、`pepper_sapling`、`canola_seeds` 等）在 MC 26.3+ 使用 `minecraft:cooking_fuel` / `minecraft:compostable`，旧版通过 `$$<26.3` 回退 `fuel_time` 与 `compost_probability`。
  - `oil_pot` 各方向、各档油量共用厨房已有的透明熄灭灵魂营火载体。壶本身不发光；服务端与增强端的选取轮廓为 6×10×6，行走碰撞仍与原版载体一致。

---

## 🏷️ 物品与方块标签

### CraftEngine 配置标签

| 标签 | 定义位置 | 说明 |
| --- | --- | --- |
| `c:raw_meats` | `configuration/tag/source_raw_meats.yml` | 贡献 `beef_chunks`、`chicken_skin`、`chicken_wing` |
| `kaleidoscope_grilling:ingredients/*` | `configuration/item/items.yml` & `crop/crops.yml` | 按食材分类（如 `beef_chunks`、`carrot_dice`、`chicken_skin`、`chicken_wings`、`squid_tentacles`、`raw_sweet_potato_sheets`、`minced_houttuynia`、`potato_slices`、`raw_mantou_slices`、`houttuynia`），供 `skewers.yml` 引用 |
| `kaleidoscope_grilling:raw_skewers` / `grilled_skewers` | `configuration/item/items.yml` | 生烤串与熟烤串物品标签，供串谱记录与 `SkewerCompatApi` 识别 |

### 服务端数据包标签（`grilling-datapack.zip`）

| 标签 | 类型 | 作用 |
| --- | --- | --- |
| `#kaleidoscope_grilling:skewerable_ingredients` | 物品标签 | 强制允许穿串的食材（高于默认非食物判断） |
| `#kaleidoscope_grilling:unskewerable_ingredients` | 物品标签 | 禁止穿串黑名单（优先级最高，在 `SkewerCompatApi` 中最先拦截） |
| `#kaleidoscope_grilling:press_stones` | 物品标签 | 榨油器允许使用的压石（与 `config.yml` 的 `press-stones` 联动） |
| `#kaleidoscope_grilling:pepper_tree_soil` | 方块标签 | 花椒树苗可种植的土壤方块（`pepper_sapling` 的 `bush_block` 底部检测） |

---

## 🎛️ 设备与行为（behaviors）配置参考

### 🧱 方块与家具行为一览

| 设备 / 方块 | 行为 Key | 类型 | 当前状态属性 | 行为参数 / 关键说明 |
| --- | --- | --- | --- | --- |
| 🔥 **烧烤架** `grill` | `kaleidoscope_grilling:grill` | 方块 | `facing`(4-dir), `legged`(bool), `lit`(bool) | `extinguish_tags`（熄火工具标签列表，默认含 `kaleidoscopecookery:extinguish_stove`、`minecraft:shovels`、`kaleidoscopecookery:kitchen_shovel`）。最多放 3 串，4 次翻面 + 撒料后熟透（每阶段 800 ticks，焦化 400 ticks），支持漏斗容器与 `GrillAutomationApi`。 |
| 🗄️ **高级厨具架** `advanced_rack` | `kaleidoscope_grilling:advanced_rack` | 方块 / 物品 | `facing`(4-dir), `spice_level`(int `0..4`) | 共 9 槽位（顶部调料槽与工具挂架），白名单由 `kaleidoscope_grilling:rack_items` 配置段声明 `seasonings` 与 `tools`；支持 `/kgrack` 快捷界面与 `AdvancedRackApi`。 |
| 🪵 **榨油器** `oil_press` | `kaleidoscope_grilling:oil_appliance` | 方块 / 物品 | `facing`(4-dir), `phase`(`empty`, `cake_1..4`, `press_1..4`) | 方块参数 `station: oil_press`；物品参数 `block: kaleidoscope_grilling:oil_press`。装入 4 块油饼，累积压榨进度 `16`（冷却 10 ticks），自动将菜籽油写入 9×5×9 范围内的大缸或已注册容器，并产出油渣。 |
| 🏺 **大缸** `big_vat` | `kaleidoscope_grilling:oil_appliance` | 方块 / 物品 | 单状态（`weathered_copper_grate` 透明载体 + 实体渲染） | 方块参数 `station: big_vat`；物品参数 `block: kaleidoscope_grilling:big_vat`。容量 `8000 mB`，单一流体不可混装，可承接榨油器出油与油壶快速灌装。 |
| 🛢️ **油壶** `oil_pot` | `kaleidoscope_grilling:oil_pot` | 方块 | `facing`(4-dir), `oil`(int `0..4`) | `oil` 映射 `0=空, 1=油脂(上限256点), 2=菜籽油(64点), 3=辣椒油(64点), 4=熔岩辣椒油(64点)`；方块物品保留容器内油种与点数。 |
| 🧂 **调料瓶** `seasoning_bottle` | `kaleidoscope_grilling:seasoning_bottle` | 方块 / 物品 | **单状态**（`minecraft:barrier`，无状态属性） | 物品参数 `block: kaleidoscope_grilling:seasoning_bottle`。右键方块即可在有支撑的位置放瓶，待摇匀的瓶子对空气长按右键摇匀。同格最多堆叠 4 瓶，视觉和朝向由 BlockEntity 展示实体驱动。 |
| 🍽️ **烤串盘** `skewer_plate` | `kaleidoscope_grilling:skewer_plate` | 方块 / 物品 | `facing`(4-dir) | 物品参数 `packed: true\|false`（烤串物品设为 `packed: false` 以支持右键摆盘）。右键方块即可在有支撑的位置摆盘，右键已有的盘子追加烤串，空手取回最后一串时移除盘子。对空气长按右键食用，保留热食与调味状态。 |
| 📜 **挂墙串谱** `skewer_recipe_book` | `kaleidoscope_grilling:skewer_book` | 家具 / 物品 | `wall` 墙面家具变体（5 条交互碰撞箱） | 搭配 `FurnitureItemBehavior` 规则，记录有序穿串或秘制烤串；手持木棍右键挂墙串谱可快速按谱穿串。 |
| 🌊 **世界油流体** `canola_oil` / `secret_chili_oil` / `premium_chili_oil` | `kaleidoscope_grilling:world_oil` | 方块 | `level`(int `0..15`) | 必选参数 `bucket: <对应油桶ID>`；`premium_chili_oil` 具备 `luminance: 15`。配套物品行为 `kaleidoscope_grilling:world_oil_bucket`（参数 `block: <油方块ID>`）。 |
| 🌱 **烟火农作物** `canola_crop` / `onion_crop` / `sweet_potato_crop` / `houttuynia_crop` | `kaleidoscope_grilling:crop` | 方块 | `canola`/`onion`/`sweet_potato`：`age`(int `0..7`)；**`houttuynia_crop`：`stage`(string `0..4`, `5`, `5_red`, `6`, `6_red`, `7`, `7_red`)** | 参数 `light_requirement`（默认 `9`）与 `bone_meal_age_bonus`（`type: uniform, min: 2, max: 5`）。折耳根在成熟后期（5–7 阶段）含普通与 `_red` 红叶双态。 |
| 🌳 **花椒树系列** `pepper_sapling` / `pepper_log` / `pepper_leaves` | `kaleidoscope_grilling:pepper_sapling` / `pepper_log` / `pepper_leaves` | 方块 | `sapling`: `stage`(`0..1`)；`log`: `axis`(`x/y/z`)；`leaves`: `distance`(`1..7`), `persistent`, `waterlogged`, `has_pepper` | `pepper_log` 同时挂接 `strippable_block`（去皮得 `minecraft:stripped_oak_log`）；`pepper_leaves` 在 `has_pepper=true` 时可收获花椒。 |

### 🎒 其它物品行为与战利品函数

- `kaleidoscope_grilling:oil_residue`（物品行为）：油渣物品专属使用/堆肥与交互逻辑。
- `kaleidoscope_grilling:grass_seed`（战利品函数，参数 `chance`，默认 `0.125`）：用于 `loot/crop_sources.yml`，戴森罗厨房草帽割草时按概率掉落油菜籽、红薯、洋葱。

---

## 🍳 烤串、调料、榨油、热食与效果系统配置参考

### 1. 有序烤串配方 `kaleidoscope_grilling:skewers`（`recipe/skewers.yml`）

```yaml
kaleidoscope_grilling:skewers:
  kaleidoscope_grilling:raw_beef_skewer:
    ingredients:                                      # 严格按穿串顺序匹配（最多 3 格）
      - '#kaleidoscope_grilling:ingredients/beef_chunks'
      - kaleidoscopecookery:red_chili
      - '#kaleidoscope_grilling:ingredients/beef_chunks'
    cooked_result: kaleidoscope_grilling:grilled_beef_skewer  # 省略时不可继续烤熟（如 ordinary_skewer）
```

- 同一槽位可用 `|` 表示多选一（例如 `minecraft:brown_mushroom|minecraft:red_mushroom`）。
- 任意合法可穿食材未命中固定配方时，会生成携带原料 NBT 的自由组合串（`raw_secret_skewer` → `secret_skewer`），或黑暗/神秘串，并由 `skewer_eating.yml` 控制分段食用模型与动作栏进度。

### 2. 调料原料 `kaleidoscope_grilling:seasoning_ingredients`（`recipe/seasoning.yml`）

每瓶调料容量 `8` 份原料、摇匀后可用 `16` 次（`SeasoningRules.CAPACITY = 8`, `MAX_USES = 16`），必须至少包含全部 `base: true` 的基础基料（花椒、绿辣椒粉、洋葱粉）方可摇匀生效：

| 原料 ID | `kind` | `base` | 效果机制 |
| --- | --- | --- | --- |
| `minecraft:redstone` | `speed` | `false` | 赋予迅捷（`>=4` 份升至 II 级） |
| `minecraft:gunpowder` | `strength` | `false` | 赋予力量（`>=4` 份升至 II 级） |
| `kaleidoscope_grilling:houttuynia_powder` | `duration` | `false` | 延长调料效果时长（`1–3` 份 ×2，`>=4` 份 ×4） |
| `kaleidoscope_grilling:totem_powder` | `totem` | `false` | 赋予 `kaleidoscope_grilling:heavy_metal`（抵挡一次致死伤害后进入 10 分钟 `heavy_metal_poisoning` 冷却） |
| `kaleidoscope_grilling:dragon_egg_powder` | `vitality` | `false` | 赋予 `kaleidoscope_grilling:dragon_blood`（`+6` 或 `+10` 最大生命值） |
| `kaleidoscope_grilling:sichuan_pepper` | `numbness` | `true` | 基础辅材；投入 `>=4` 份额外触发 `kaleidoscope_grilling:numb`（麻了） |
| `kaleidoscope_grilling:green_chili_powder` | `none` | `true` | 基础辅材 |
| `kaleidoscope_grilling:onion_powder` | `none` | `true` | 基础辅材 |

### 3. 液体食用油与热食系统 `kaleidoscope_grilling:oils`（`fluid/oils.yml`）

```yaml
kaleidoscope_grilling:oils:
  kaleidoscope_grilling:canola:
    oil_type: canola                                  # canola / secret_chili / premium_chili
    bucket: kaleidoscope_grilling:canola_oil_bucket
    bucket_points: 8                                  # 每桶注入油壶的点数（油壶液体上限 64 点）
    heat_ticks: 1200                                  # 刷该油烤出的食物保持「趁热」的刻数（1200/12000/24000）
    held_model: kaleidoscope_grilling:oil_pot_canola
```

- **趁热吃增益**：在热食倒计时结束前食用食物，会按 `config.yml` 的 `hot-food.saturation-percent`（默认 `125%`）提升本次获得的饱和度，按 `HotFoodRules` 延长新获得的状态效果时长（默认延长无敌，不延长免死冷却，不清除较弱的隐藏层），并触发附着在该烤串上的调料瓶效果。
- **大缸流体 `kaleidoscope_grilling:vat_fluids`**（`fluid/vat.yml`）：以桶物品 ID 为键，声明 `fluid`、`empty`、`amount`（默认 `1000` mB）、`oil_type`、`surface`（液面展示模型）、`glowing`、`lava_sound`。
- **通用工作台配方 `kaleidoscope_grilling:recipes`**（`recipe/workstations.yml`）：包含 `station: grill`（20 条烤串，`ticks: 800`）与 `station: oil_press`（4 个 `oil_cake` → 4 桶 `canola_oil_bucket`，`ticks: 160`，`remainder: kaleidoscope_grilling:oil_residue`）。

### 4. 内置 5 种烟火状态效果与菜品效果表（`effect/food_effects.yml`）

| 效果 ID | 类型 | 牛奶可解 | 机制说明 |
| --- | --- | --- | --- |
| `kaleidoscope_grilling:heavy_metal` | 有益 | 是 | 受到致死伤害时免死并保留 1 点生命（播放图腾特效），同时施加 12000 ticks 的 `heavy_metal_poisoning` |
| `kaleidoscope_grilling:heavy_metal_poisoning` | 中性冷却 | **否** | 重金属免死冷却；默认普通净化、负面免疫与热食加成都不改变冷却，管理员全清可移除 |
| `kaleidoscope_grilling:dragon_blood` | 有益 | 是 | 增加最大生命值（I 级 `+6`，II 级及以上 `+10`）并自动补满差额血量，跨重启/下线保留实际生命快照 |
| `kaleidoscope_grilling:numb` | 有害 | 是 | 「麻了」效果，同步至客户端增强模组驱动抖动表现 |
| `kaleidoscope_grilling:invincible` | 有益 | 是 | 免疫除 `GENERIC_KILL` 外的常规伤害并环绕电火花粒子；与 `ordinary_skewer` 相遇时触发 50% 矛与盾对决判定 |

### 5. 机器 HUD 与菜谱提示

- **方块注视 HUD（`GrillingBlockHud`）**：对准烧烤架、榨油器、大缸、油壶、调料瓶、高级厨具架、烤串盘、挂墙串谱时，自动向安装了统一客户端增强模组的玩家推送 `ict_kaleidoscope:block_hud/v1` 卡片。
- **原版 BossBar 机器 HUD（`MachineHud`）**：原版玩家可执行 `/kg hud on` 开启双行 BossBar 机器状态显示（安装增强模组后自动隐藏以避免重复）。
- **配方悬浮提示（`font/recipe_tooltips.yml`）**：`kaleidoscope_grilling:recipe_tooltips` 提供挂墙串谱与配方浏览器的物品微缩图集字形。

---

## 🧩 开发者公开 API（`ict.minesunshineone.grilling.api.*`）

所有 API 均遵循 **Folia 区域线程安全**约定（须在目标方块/实体所属区域线程调用，且永不强制加载未加载区块）：

| API 类 | 核心能力 |
| --- | --- |
| `GrillAutomationApi` | 烧烤架自动化控制：`acquire`/`heartbeat`/`release`/`forceUnlock`/`forceUnlockAll` 租约管理，`snapshot`，以及 `insertSkewer`、`brushOil`、`flip`、`season`、`extract`、`ignite`、`extinguish`（均支持 `simulate` 与 `consume` 参数）。 |
| `OilPressApi` | 查询榨油器需求进度 `requiredProgress()`（`16`）、推进压榨 `addProgress(location, amount)`、检测等待容器状态 `inspectForContainer(location)` 及泛型获取已加载控制器 `controller(location, type)`。 |
| `OilPressContainerApi` | 注册自定义接油容器 `register(NamespacedKey, Handler)` / `unregister`（实现 `probe` 与原子 `insert`），以及 `probeNearby` / `inspectNearby` / `insertNearby`。在榨油器周围 9 × 5 × 9 范围内优先查找可接收整批的大缸，再按 Z、Y、X 坐标从小到大逐格检查：同一位置先按注册顺序尝试外部处理器，再尝试 `FluidPort.Storage`。处理器的 `probe` 必须无副作用，`insert` 必须整批成功或完全不写入；每桶 1,000 mB。跳过未加载区块，范围内已加载区块不归当前区域线程时返回 `REGION_UNAVAILABLE`。 |
| `AdvancedRackApi` | `borrow(location, predicate, simulate)` 与 `returnBorrowed(world, receipt, returned, simulate)`，允许外部自动化/插件向高级厨具架安全借出与归还调料瓶或厨具。 |
| `SkewerCompatApi` | 注册自定义穿串判定规则 `registerIngredientRule(Key, IngredientRule)`（返回 `ALLOW`/`DENY`/`PASS`）与自定义烤熟映射 `registerCookingRule(Key, CookingRule)`；导出内置标签常量 `SKEWERABLE_INGREDIENTS`、`UNSKEWERABLE_INGREDIENTS`、`RAW_SKEWERS`、`GRILLED_SKEWERS`。 |

---

## 🛠️ 常见改动怎么做

### 加一种自定义烤串食材或固定烤串配方

1. **仅允许自由穿串（秘制串）**：把物品 ID 加入 `plugins/KaleidoscopeGrillingPlugin/config.yml` 的 `skewer-ingredients:` 列表（或加入数据包标签 `#kaleidoscope_grilling:skewerable_ingredients`），执行 `/kg reload` 即可。
2. **新增固定有序烤串**：
   - 在 `configuration/item/items.yml` 定义生串与熟串物品（分别打上 `kaleidoscope_grilling:raw_skewers` / `grilled_skewers` 标签，并挂接 `kaleidoscope_grilling:skewer_plate` `packed: false`）。
   - 在 `configuration/recipe/skewers.yml` 新增一条 `kaleidoscope_grilling:skewers` 映射（1–3 个按顺序排列的原料与 `cooked_result`）。
   - 在 `configuration/recipe/workstations.yml` 新增对应的 `station: grill` 烤制条目（`ticks: 800`）。
   - 如需食物效果，在 `configuration/effect/food_effects.yml` 的 `kaleidoscope_grilling:effects` 中追加，然后 `/ce reload all`。

### 调整调料原料属性或颜色

编辑 `configuration/recipe/seasoning.yml` 中的 `kaleidoscope_grilling:seasoning_ingredients`（旧 `config.yml` 的 `seasoning-ingredients` 列表不注册调料）：
- 修改 `kind`（`speed` / `strength` / `duration` / `totem` / `vitality` / `numbness` / `none`）、`base: true|false` 以及粒子 `colors`（十进制 RGB），保存后执行 `/kg reload` 与 `/ce reload all`。

### 调整油温（热食持续时间）或榨油/油壶参数

- **调整热食时长与单桶灌装点数**：修改 `configuration/fluid/oils.yml` 中 `canola` / `secret_chili` / `premium_chili` 的 `heat_ticks`（刻数，20 ticks = 1 秒）与 `bucket_points`。
- **调整热食饱和度倍率或开启熔炉热食**：修改 `plugins/KaleidoscopeGrillingPlugin/config.yml` 的 `hot-food.saturation-percent`、`hot-food.smelted-food` 与 `hot-food.smelted-seconds`，执行 `/kg reload`。
- **调整榨油配方产物或耗时**：修改 `configuration/recipe/workstations.yml` 中 `kaleidoscope_grilling:press_oil` 的 `ingredients`、`count`、`ticks`、`remainder`。

### 调整作物掉落、草帽割草概率与世界生成

- **作物成熟掉落**：直接修改 `configuration/crop/crops.yml`（或 `crop/pepper_tree.yml`）中对应方块的 `loot.pools`。
- **草帽割草概率 / 要塞与村庄箱子**：修改 `configuration/loot/crop_sources.yml`（调整 `kaleidoscope_grilling:grass_seed` 的 `chance`）与 `configuration/loot/pepper_sources.yml`。
- **世界生成参数**：修改 `configuration/worldgen/pepper.yml`（`rarity`、`biome_tag`）或 `configuration/worldgen/fortress_houttuynia.yml`（`percentage` 替换比例、`age_mapping`）。
- **菜刀生物掉落 / 切龙蛋**：修改 `configuration/event/knife_sources.yml` 的 `dragon_egg` 与 `mob_drops`。

---

## 🌐 多语言与客户端增强

- **内置语言**：资源包 `resourcepack/assets/kaleidoscope_grilling/lang/` 内置 **`zh_cn.json`（简体中文）** 与 **`en_us.json`（English）**，与 CraftEngine 多语言管线无缝联动。
- **统一客户端增强模组（可选）**：安装开源 MIT 模组 [KaleidoscopeClientEnhanced_Mod](https://github.com/KaleidoscopePluginStudio/KaleidoscopeClientEnhanced_Mod)（支持 MC `1.21–26.3`，无需 Fabric API）可获得：
  - 原版右上角 24×24 自定义状态效果 HUD 图标与物品栏状态面板（覆盖全部 5 种烟火效果）；
  - 截图风格注视方块 HUD 卡片（`ict_kaleidoscope:block_hud/v1`，实时显示烧烤架翻面/撒料状态、榨油器进度、大缸容量、油壶余量、调料瓶成分、烤串盘与挂墙串谱）；
  - 「麻了」效果表现与流畅客户端渲染体验。

## 分模块物品、配方和效果开关

CE 加载后，本插件目录自动生成三份文件。**优先在本插件目录改，执行 `/ce reload all`**。单独重载本插件的 `config.yml` 不会重新编译 CE 配方或食物表。

| 文件 | 改法 |
| --- | --- |
| `items.yml` | 找到完整物品 ID，把 `craftable` 改为 `false` 禁止新制作；`food-effects: false` 禁用插件食用效果。不会创建原本不存在的配方，不回收库存。 |
| `recipes.yml` | 找到完整配方 ID，把 `true` 改为 `false`，仅限制这条路线。若已有旧版 `recipes:` 工作站配置，原文件保留，开关写入 `recipe-switches.yml`。 |
| `effects.yml` | 每个食品 ID 默认是 `[]`，沿用 CE。需要覆盖时替换成列表，字段为 `effect` 和 `duration-ticks`、`amplifier`、`probability` 中的至少一项；分档表可指定 `quality: 1..6`。支持的状态看条目前注释与原表。 |

本地文件顶层直接写完整 ID，不要加 `items:` 等外层节点。新增 ID 在 CE 重新加载后自动追加，不重排旧项，不清除退役 ID。`items.yml` 旧条目会补齐缺少的开关（默认 `true`），保留原有值和注释。重载遇到非法字段或值时，只保留出错文件上次有效的规则；首次启动没有有效历史时按默认规则处理。删除整份文件会恢复该文件的默认值。不要把旧的全局列表格式直接复制到模块文件。

### 单件物品的七个开关

以下为格式示例，实际使用时修改已生成的对应 ID，不要重复添加同名条目：

```yaml
example:food:
  enabled: true          # 整件物品的插件功能总开关
  craftable: true        # 新制作，不影响库存
  usable: true           # 手持右键使用，也控制下面的食用、放置、主动能力
  consumable: true       # 允许食用或饮用
  placeable: true        # 允许玩家放置方块、家具和已接入的摆盘
  food-effects: true     # 插件食用效果，不改原版食物组件
  special-effects: true  # 已接入的额外能力，不等同于食用效果表
```

所有字段默认 `true`。只禁制作时改 `craftable`；允许摆放但不准食用时只关 `consumable`；保留饮食和摆放、仅关闭额外能力时改 `special-effects`。`enabled: false` 同时关闭制作、右键、食用、摆放和插件效果，**不会**注销 CE 的 ID、清空库存、删除世界内已有方块或移除玩家已有状态。取回已有成品不属于新制作。通用开关不拦截第三方直接改世界、命令发放、原版装备属性、普通近战或全部自动化；没有对应能力的物品不会因为 `true` 得到新玩法。

`special-effects` 只对使用了共享判定的特殊机制生效，例如包子投掷、烤串特殊被动、酒品溅射、玩偶投掷。已放置的容器与设备继续按各自规则处理库存与取回。`usable: false` 不会自动禁止新制作；不需要两个功能时请同时关闭 `craftable` 或使用 `enabled: false`。全局 `gameplay.yml` 的 `items` 列表也支持相同七项，但仍使用 `- id: ...` 列表格式。修改后执行 `/ce reload all`。

厨房 `gameplay.yml` 中已有的全局配置不需要迁移。任一禁令都生效，`true` 不会重新开启另一个文件已禁止的功能。效果先匹配精确品质，再匹配无档位；完全相同的目标以全局覆盖为准。原料、产量、加工时间、原版食用组件和新增状态仍在 CE 修改。

## 单件物品能否制作、效果与本模块参数

在厨房插件的 `plugins/KaleidoscopeCookeryPlugin/gameplay.yml` 中，`items` 按完整物品 ID 设置 `craftable: false` 或 `food-effects: false`。只关某条路线用 `crafting.disabled-recipes`，按产物禁用用 `crafting.disabled-results`。`effects.overrides` 可按物品和已有状态覆盖时长、等级、概率，详见厨房配置手册。禁用制作不删除已有物品，也不限制管理员发放。修改后执行 `/ce reload all`。

以下是本插件 `config.yml` 中的默认参数。已有文件缺项时使用默认值；请合并到原有同名段，不要重复顶层键。一般修改后执行 `/ce reload all`。

```yaml
skewers:
  ordinary:
    # 保留原版致命伤害。0 关闭；可改成常规伤害值，如 6.0。
    damage: 3.4028234663852886E+38
    invincible-block-chance: 0.5
  golden:
    spark-count: 18
seasoning:
  effect-ticks: 3600
  numb-ticks: 900
  numb-threshold: 4
passives:
  dragon-health: 6
  dragon-health-strong: 10
  revive-health: 1
  poisoning-ticks: 12000
  protect-revive-cooldown: true
hot-food:
  resource-pack-badge: true
  extra-models: []
  extend-invincibility: true
```

角标只处理原版食品、烤串、炒锅与汤锅出菜、CE 的 `category: food` 烧制结果，以及 `extra-models` 中已有的非原版模型。若自定义食物的模型 ID 不同于物品 ID，填实际模型 ID，例如 `["example:hot_dish"]`。`resource-pack-badge: false` 关闭资源包角标，不关闭热食加成、网络标记、增强客户端独立显示或调料与油壶动作。修改后重新生成并下发资源包，不能只改服务端配置后继续沿用旧 ZIP。
