# 烟火 · 服主配置字段表

[返回首页](../README.md) · [默认 config.yml](../src/main/resources/config.yml) · [CE 内容、配方、权限与开发手册](CONFIGURATION_GUIDE.md)

编辑 **`plugins/KaleidoscopeGrillingPlugin/config.yml`**。表中点号表示 YAML 层级，例如 `features.food-effects` 是 `features:` 下的 `food-effects:`，不是带点号的键。布尔值写 `true` 或 `false`，不要加引号。20 tick 约为 1 秒。

这份说明对应共享库 **API 14** 的 `26.12.20` 同版本更新（本模块要求共享库 `API >= 14`）。首次升级请停服备份，配套更换核心和所用附属，完整重启。旧版同名文件不保证包含种植配置。日常修改执行 `/ce reload all` 并等待工作流完成；表中注明重启的设置除外。只改本模块一般玩法参数也可用 `/kg reload`，它不能重新编译 CE 内容或厨房的全局规则。旧配置不会自动补齐所有新键；缺项可对照上方默认文件手动合并。

**只想调产量？** 请改厨房目录的 [crops.yml](#planting)，不是本模块的 CE 模型或配方文件。

## config.yml 逐项说明

### 玩法开关

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `features.grass-seed-drops` | `true` | 布尔 | 打草额外掉落油菜籽、红薯和洋葱，不影响原版掉落。 |
| `features.food-effects` | `true` | 布尔 | 烧烤食品的效果表和特殊烤串被动。秘制串内部食材分别由原提供方控制。 |
| `features.chest-loot` | `true` | 布尔 | 向村庄箱子和下界要塞箱子追加烧烤战利品。 |
| `features.grill-particles` | `true` | 布尔 | 烤架的烟雾与火焰，不影响烤制和音效。 |
| `features.oil-particles` | `true` | 布尔 | 油液的熔岩和火焰粒子，不影响流动和碰撞。 |
| `features.pepper-tree-worldgen` | `true` | 布尔 | 新区域自然生成花椒树，不影响已种下的树苗和骨粉催生。 |
| `features.fortress-wart-replacement` | `true` | 布尔 | 下界要塞自然生成时替换疣田植株。 |

### 基础设置与名单

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `skewer-ingredients` | `内置 35 项` | 物品 ID 列表 | 为可串制食材补充白名单，不会自动创建烤制配方。 |
| `seasoning-ingredients` | `内置 8 项` | 旧列表 | 兼容保留。当前调料属性和识别由 CE `recipe/seasoning.yml` 的 `kaleidoscope_grilling:seasoning_ingredients` 决定，仅改此列表不会注册调料。 |
| `press-stones` | `#kaleidoscope_grilling:press_stones` | 物品或标签列表 | 榨油机可用压石。标签要带 `#` 并加引号，否则 YAML 会把它当注释。 |

### `hot-food`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `hot-food.resource-pack-badge` | `true` | 布尔 | 热食角标资源；改后重新生成并下发资源包，不会停止热食计时或关闭客户端模组角标。 |
| `hot-food.extra-models` | `[]` | 模型 ID 列表 | 补充使用独立模型的自定义热食，如 `["example:noodles"]`。不能把原版非食品作为额外模型。改后重发包。 |
| `hot-food.cookery-integration` | `true` | 布尔 | 联动厨房锅具，让符合条件的新出锅食品获得热食标记。 |
| `hot-food.saturation-percent` | `125` | 整数百分数 | 对本次新增饱和度加成。125 表示原增量的 125%；≤100 不加成，最高按 200 算，不超过食物值。 |
| `hot-food.extend-invincibility` | `true` | 布尔 | 热食是否延长无敌效果时长（如黄金烤串默认冷食 10 秒、热食 20 秒）；`false` 仅按基础时长结算。 |
| `hot-food.smelted-food` | `false` | 布尔 | 是否将从熔炉等取出的合格熟食标为热食。 |
| `hot-food.smelted-seconds` | `30` | 整数 1～86400 秒 | 上一项开启时，熔炉熟食的保温时间。这里不是 tick。 |

### `skewers`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `skewers.ordinary.damage` | `3.4028234663852886E+38` | 数值 0～Float.MAX_VALUE | 普通烤串触发的伤害值；默认极高，0 关闭该伤害，例 `6.0` 表示 6 点。 |
| `skewers.ordinary.invincible-block-chance` | `0.5` | 概率 0～1 | 无敌效果拦截普通烤串伤害的概率，0.5 为一半。 |
| `skewers.golden.spark-count` | `18` | 整数 0～256 | 金色烤串火花数量；0 关闭该粒子。 |
| `skewers.eating-animations` | `true` | 布尔 | 烤串分段食用动画及相关进度表现。 |
| `skewers.allow-full-hunger` | `true` | 布尔 | 是否允许满饥饿值时食用烤串。 |
| `skewers.intercept-kitchen-table` | `true` | 布尔 | 是否接管厨房餐桌交互以摆放烤串盘。 |

### 统计与版本提示

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `metrics.enabled` | `true` | 布尔 | 是否在启用插件时启动 bStats 匿名统计。改后重启。 |
| `update-checker.enabled` | `true` | 布尔 | 是否参加异步版本检查；厨房关闭时所有模块停止统一检查，不会自动下载或安装。改后重启。 |
| `update-checker.notify-op` | `true` | 布尔 | 是否向 OP 或拥有 `kaleidoscope.update.notify` 权限的玩家提示更新；同时受厨房通知开关约束。改后重启。 |

### `seasoning`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `seasoning.effect-ticks` | `3600` | 整数 1～1000000 tick | 调料效果持续时间。 |
| `seasoning.numb-ticks` | `900` | 整数 1～1000000 tick | 麻木状态持续时间。 |
| `seasoning.numb-threshold` | `4` | 整数 1～8 | 触发麻木所需的 `numbness` 类调料数。 |

### `passives`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `passives.dragon-health` | `6` | 数值 0～1024 | 龙血 I 额外最大生命值，单位为点。 |
| `passives.dragon-health-strong` | `10` | 数值 0～1024 | 龙血 II 及以上的额外最大生命值。 |
| `passives.revive-health` | `1` | 数值 0.01～1024 | 复活后的生命值，受实际最大生命值限制。 |
| `passives.poisoning-ticks` | `12000` | 整数 1～4000000 tick | 重金属中毒免死冷却持续时间。 |
| `passives.protect-revive-cooldown` | `true` | 布尔 | 将重金属中毒归为中性免死冷却，阻止奶茶等普通净化或负面免疫绕过；`false` 恢复有害状态分类。 |

## 命令与权限速查

| 命令 / 权限节点 | 默认归属 | 说明 |
|---|---|---|
| `/kg status`（别名 `/kgrilling status`） | 所有玩家 / 控制台 | 查看本模块物品、设备配方、世界油流体、花椒树生成与作物注册状态。 |
| `/kg recipes [设备] [页码]` · `/kgrecipe [设备]` | OP | 打开烟火配方中心（需 `kaleidoscope_grilling.recipe.browse` 或未显式拒绝时的 `kaleidoscopecookery.recipe.browse.all`）。 |
| `/kgrack` · `/kg hud <on\|off>` · `/kg grill unlock` | 所有玩家 | 快捷打开附近高级厨具架（校验领地）、开关原版 BossBar 机器 HUD、解除准星烤架自动化租约。 |
| `/kg reload` · `/kg give <玩家> <物品ID> [数量]` · `/kg grill unlockall` | OP | 重载 `config.yml`、发放本模块物品或解除全服已加载烤架租约。 |
| `kaleidoscope_grilling.admin` | OP | 允许执行 `/kg reload`、`/kg give`、`/kg grill unlockall` 及查看缺失原料详情。 |
| `kaleidoscope_grilling.recipe.browse` | OP | 允许浏览本模块配方界面。 |
| `kaleidoscope.update.notify` | OP | 登录时接收本模块更新提醒。 |

## 热食与调料的边界

- 只想隐藏角标时关闭 `hot-food.resource-pack-badge`，不要关闭 `cookery-integration`。若客户端另有模组角标，玩家还需在客户端关闭 `hotFoodBadgeEnabled`。
- `skewer-ingredients` 是补充名单，原料能上签不等于存在烤制配方。`press-stones` 支持如 `['#kaleidoscope_grilling:press_stones']` 的标签列表。
- 新调料在 CE `recipe/seasoning.yml` 下登记完整物品 ID。`kind` 取 `none`、`speed`、`strength`、`duration`、`totem`、`vitality` 或 `numbness`；`base` 指定基础原料；`colors` 必须恰好两个 0～16777215 的 RGB 整数。麻木门槛统计 `numbness` 类原料，不是所有调料总数。

## 逐件调整：三个自动生成的文件

首次加载 CraftEngine 后在本插件目录生成。顶层直接写完整 ID，不要加 `items:`、`recipes:` 或 `effects:`。改完执行 `/ce reload all`。新条目会补齐，原有值、注释和退役 ID 保留；本地存在旧结构 `recipes.yml` 时，开关表改用 `recipe-switches.yml`。不要重复声明同名键。

| 文件 / 字段 | 默认 | 改动范围 |
|---|---|---|
| `items.yml` → `enabled` | `true` | 单件总开关。关闭会限制制作、主动使用及表内效果，不清理库存、不注销物品。 |
| `craftable` | `true` | 是否允许新制作该产物，不改变管理员发放、既有库存或取回已完成的产物。 |
| `usable` | `true` | 右键使用的上级开关，关闭时也禁止食用、放置及已接入的主动能力。 |
| `consumable` | `true` | 只开关食用或饮用。 |
| `placeable` | `true` | 只开关放置方块、家具和已接入的摆盘。 |
| `food-effects` | `true` | 控制插件发放的食物效果，不移除基础营养、容器返还或原版物品组件。 |
| `special-effects` | `true` | 已接入的额外能力；没有此能力的物品不会因此新增能力。 |
| `recipes.yml` → `<配方ID>` | `true` | 布尔值。`false` 仅禁一条制作路线，不是禁整个产物。 |
| `effects.yml` → `<物品ID>` | `[]` | 效果覆盖列表；空列表沿用原表，并非禁用。 |

`effects.yml` 的每行覆盖写在目标物品下面：`effect` 是必填的已有状态 ID；`quality` 可选，仅分档表使用 1～6。`duration-ticks`（1～20000000）、`amplifier`（0～255，0 为 I 级）、`probability`（0～1）至少填一个。这里**不写** `item`。同一物品、效果和档位不要重复；精确档整条优先于无档项。修改已有表项不会新增状态机制。

```yaml
# items.yml：只禁制作，保留已有物品的使用；保留同 ID 下其他现有字段。
kaleidoscope_grilling:onion:
  craftable: false
```

出现禁令时，模块、物品和全局中任一处的禁止都会生效，其他位置的 `true` 不能绕过。全局规则位于 `plugins/KaleidoscopeCookeryPlugin/gameplay.yml`，同一目标同一档位的全局效果覆盖优先。文件校验失败时保留该文件上次有效的规则，首次无历史时用默认值。

<a id="planting"></a>

## 种植与采收：厨房目录的 crops.yml

全服共用 `plugins/KaleidoscopeCookeryPlugin/crops.yml`。下表是本模块自动补齐的**方块 ID**。只需把已有行的 `{}` 替换为对应设置；不必复制整份默认值。详见[所有字段、计算顺序与数值范围](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin/blob/main/docs/CROPS.md)。

| 作物 | `crops` 下的键 | 成品 | 独立种子或返还物 | 可重置阶段 |
|---|---|---|---|---|
| 油菜 | `kaleidoscope_grilling:canola_crop` | `kaleidoscope_grilling:canola_seeds` | — | 0～6 |
| 鱼腥草 | `kaleidoscope_grilling:houttuynia_crop` | `kaleidoscope_grilling:houttuynia` | — | 0～6 |
| 洋葱 | `kaleidoscope_grilling:onion_crop` | `kaleidoscope_grilling:onion` | — | 0～6 |
| 红薯 | `kaleidoscope_grilling:sweet_potato_crop` | `kaleidoscope_grilling:sweet_potato` | — | 0～6 |
| 花椒树苗 | `kaleidoscope_grilling:pepper_sapling` | — | `kaleidoscope_grilling:pepper_sapling` | 不适用 |
| 花椒树叶 | `kaleidoscope_grilling:pepper_leaves` | `kaleidoscope_grilling:sichuan_pepper` | `kaleidoscope_grilling:pepper_sapling` | 不适用 |

油菜籽、洋葱、红薯和鱼腥草既是产物又可种植，按 `yield-multiplier` 计算，不再叠乘种子倍率。鱼腥草的 `fruit-chance` 调整随机红色变种率，灵魂沙强制变种仍优先。花椒的生长和骨粉成功率调树苗，结果和采摘量调树叶。

`defaults` 提供全局初值，单个 ID 逐字段覆盖。`growth-multiplier` 控制自然生长；`yield-multiplier`、`seed-multiplier` 分别控制成品与独立种子。`right-click`、`break`、`sickle` 可再分途径乘一次，默认倍率均为 1。小数部分按概率补 1；将数量调为 0 仍会完成采收。要阻止采收，请关 `right-click-harvest` 或 `sickle-harvest`。

例如，只让洋葱自然生长速度降为 80%，不改变单次收获量：

```yaml
crops:
  kaleidoscope_grilling:onion_crop:
    growth-multiplier: 0.8
```

跨模块制作与效果控制请查看[厨房全局参数说明](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin/blob/main/docs/SETTINGS.md)。

## 修改原料、配方和资源

CE 内容目录：`plugins/CraftEngine/resources/kaleidoscope_grilling/configuration/`。常用入口：`recipe/skewers.yml`、`recipe/seasoning.yml`、`recipe/workstations.yml`、`crop/`。

原料、产物和耗时改对应 CE 原表；只禁路线改 `recipes.yml`。先备份，保留 `$$` 版本条件。升级留下 `.new` 时应手动合并，尤其是作物行为和掉落池；修改模型、字体或语言资源还需重新生成并下发资源包。注册和数据包变更按开发手册冷启动。重载后查看控制台并使用新物品、新批次或新植株验收。

## 热食结算与免死冷却

`features.food-effects`、全局及单件 `food-effects` 关闭时，不额外延长状态、不加热食饱和度奖励，也不发放调料增益。单件 `special-effects: false` 只关闭这部分加成和特殊被动，不会关掉原有的食物效果表。普通营养、容器返还及秘制串内食材各自的结算不变。`disabled-effects` 同样适用于调料发放的速度、力量、龙血、重金属、麻木。

`hot-food.extend-invincibility: true` 默认保留无敌的热食延长，默认黄金烤串冷食 10 秒、热食 20 秒。设为 `false` 则只用基础时长。

重金属中毒沿用原 ID 和存档，不受热食延长。`passives.protect-revive-cooldown: true` 默认按中性免死冷却处理（`passives.poisoning-ticks` 默认 12000 tick）。普通净化和负面免疫不能绕过，管理员仍可全清。设为 `false` 恢复旧版有害状态分类，奶茶或负面免疫可以解除或阻止冷却，牛奶仍无效。
