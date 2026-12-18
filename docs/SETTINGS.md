# 酒馆 · 服主配置字段表

[返回首页](../README.md) · [默认 config.yml](../src/main/resources/config.yml) · [CE 内容、配方、权限与开发手册](CONFIGURATION_GUIDE.md)

编辑 **`plugins/KaleidoscopeTavernPlugin/config.yml`**。表中点号表示 YAML 层级，例如 `features.food-effects` 是 `features:` 下的 `food-effects:`，不是带点号的键。布尔值写 `true` 或 `false`，不要加引号。20 tick 约为 1 秒。

这份说明对应共享库 **API 14** 的 `26.12.20` 同版本更新（本模块要求共享库 `API >= 13`）。首次升级请停服备份，配套更换核心和所用附属，完整重启。旧版同名文件不保证包含种植配置。日常修改执行 `/ce reload all` 并等待工作流完成；表中注明重启的设置除外。只改本模块一般玩法参数也可用 `/kt reload`，它不能重新编译 CE 内容或厨房的全局规则。旧配置不会自动补齐所有新键；缺项可对照上方默认文件手动合并。

**只想调产量？** 请改厨房目录的 [crops.yml](#planting)，不是本模块的 CE 模型或配方文件。

## config.yml 逐项说明

### 玩法开关

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `features.barrel-brewing` | `true` | 布尔 | 酒桶酿造总开关。false 暂停所有新批次（包括附属配方），不影响果盆、雪克杯或龙头直接装瓶。 未开始的材料和液体保留；已开始的批次仍可陈酿、取回。重新开启后，满桶关盖可继续酿造。 |
| `features.molotov-brewing` | `true` | 布尔 | 允许制作莫洛托夫鸡尾酒（燃烧瓶）。只想禁这一种时，将下面一项改为 false 即可。 同时关闭酒桶新酿和龙头直接装瓶，隐藏对应配方；不删除已有物品，不影响其他酒品。 true 仍受厨房 gameplay.yml 的制作限制。修改这两个开关后执行 /kt reload 或 /ce reload all。 |
| `features.ardent-heat-block-breaking` | `true` | 布尔 | 允许醇热冲刺撞碎方块，仍需通过原有保护检查。 |
| `features.projectile-shatter` | `true` | 布尔 | 允许投射物击碎已放置的饮品并触发溅射，不影响手动取回。 |
| `features.food-effects` | `true` | 布尔 | 基础酒馆酒品、招牌特调的饮用和新溅射效果；不改旧酒品质、配方和退瓶。 |
| `features.incense-particles` | `true` | 布尔 | 香炉环境粒子，不关闭熏香机制。 |
| `features.rack-particles` | `true` | 布尔 | 圆形酒架环境粒子。 |
| `features.tap-particles` | `true` | 布尔 | 酒桶龙头的滴液、空转蒸汽粒子。 |
| `features.furniture-seating` | `true` | 布尔 | 酒馆凳子、沙发等座位；已入座者仍可离开。 |
| `features.wild-grape-worldgen` | `true` | 布尔 | 控制树木装饰阶段的野生葡萄，不清理已有葡萄。 |

### 基础设置与名单

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `bottled-drinks` | `内置 25 项` | 物品 ID 列表 | 没有专用饮品行为时判断瓶装饮品，并参与提示生成；专用行为的 `bottled` 优先。 |
| `pressing-tub-drop-contents-on-non-juiceable` | `true` | 布尔 | 果盆遇到无法榨汁的材料时是否弹出内容物。 |
| `infinite-lava-from-tap` | `true` | 布尔 | 允许符合条件的龙头无限供应熔岩，不影响其他液体。 |

### `vanilla-bottle-placement`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `vanilla-bottle-placement.water_bottle` | `true` | 布尔 | 允许放置原版水瓶。 |
| `vanilla-bottle-placement.potion_bottle` | `true` | 布尔 | 允许放置原版药水瓶。 |
| `vanilla-bottle-placement.honey_bottle` | `true` | 布尔 | 允许放置蜂蜜瓶。 |
| `vanilla-bottle-placement.dragon_breath_bottle` | `true` | 布尔 | 允许放置龙息瓶。 |
| `vanilla-bottle-placement.xp_bottle` | `true` | 布尔 | 允许放置附魔之瓶。 |

### 状态回退选择器名单

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `grass-stealth-plants` | `内置 15 项` | 方块选择器列表 | 草丛隐身可用植物的回退表；CE 已配置 `plants` 时以 CE 为准。 |
| `ardent-heat-breakable` | `内置 3 项` | 方块或标签列表 | 醇热可破坏方块的回退表；CE `breakable` 优先，仍受功能开关与保护规则限制。 |
| `tomb-raider-disarmable` | `内置 11 项` | 实体或标签列表 | 可被缴械生物的回退表；CE `disarmable` 优先。 |

### 统计与版本提示

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `metrics.enabled` | `true` | 布尔 | 是否在启用插件时启动 bStats 匿名统计。改后重启。 |
| `update-checker.enabled` | `true` | 布尔 | 是否参加异步版本检查；厨房关闭时所有模块停止统一检查，不会自动下载或安装。改后重启。 |
| `update-checker.notify-op` | `true` | 布尔 | 是否向 OP 或拥有 `kaleidoscope.update.notify` 权限的玩家提示更新；同时受厨房通知开关约束。改后重启。 |

### `brewing`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `brewing.capacity-mb` | `4000` | 整数 1000～64000 mB | 每批酒桶容量，只能取 1000 的整数倍。4000 是 4 桶。 |
| `brewing.max-quality` | `6` | 整数 1～6 | 新批次能够达到的最高品质。 |
| `brewing.check-interval-ticks` | `97` | 整数 1～1200 tick | 检查间隔，不是发酵时长。配方实际时间看 CE 的 `unit_time`。 |

### `shaker`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `shaker.minimum-quality` | `4` | 整数 0～6 | 替换标准 4 级基酒门槛；无门槛和其他自定义档位不变。 |
| `shaker.minimum-ingredients` | `3` | 整数 1～3 | 开始摇制要求的最少原料数，物理槽位上限仍是 3。 |
| `shaker.minimum-ticks` | `19` | 整数 tick | 有效摇制的最短时长。 |
| `shaker.signature-start-ticks` | `69` | 整数 tick | 招牌特调窗口起点。 |
| `shaker.recipe-start-ticks` | `89` | 整数 tick | 固定配方窗口起点。 |
| `shaker.recipe-end-ticks` | `99` | 整数 tick | 固定配方窗口终点。 |
| `shaker.auto-release-ticks` | `111` | 整数 tick | 持续摇制到这里自动松手。 |
| `shaker.signature-duration-multiplier` | `1.2` | 数值 0.1～10 | 招牌特调效果的时长倍率，1 为不加成。 |

### `long-reach`

| 字段路径 | 出厂值 | 类型或范围 | 作用与限制 |
|---|---|---|---|
| `long-reach.per-level` | `3.0` | 数值 0～64 | 长臂每级增加的方块与实体交互距离（格）；重载后同步更新已有状态与酒类提示。 |
| `long-reach.maximum` | `-1` | 数值 -1 或 0～64 | 长臂总交互距离增量上限；`-1` 表示不额外封顶。 |

## 命令与权限速查

| 命令 / 权限节点 | 默认归属 | 说明 |
|---|---|---|
| `/kt status`（别名 `/ktavern status`） | 所有玩家 / 控制台 | 查看本模块物品、酒桶/果盆配方、饮品方块、葡萄世界生成与作物状态。 |
| `/kt recipes [设备] [页码]` · `/ktrecipe [设备]` | OP | 打开酒馆配方中心（需 `kaleidoscope_tavern.recipe.browse` 或未显式拒绝时的 `kaleidoscopecookery.recipe.browse.all`）。 |
| `/kt reload` · `/kt give <玩家> <物品ID> [数量]` | OP | 重载 `config.yml`（即时刷新饮品提示）或发放本模块物品。 |
| `kaleidoscope_tavern.admin` | OP | 允许执行 `/kt reload`、`/kt give` 及查看缺失原料详情。 |
| `kaleidoscope_tavern.recipe.browse` | OP | 允许浏览本模块配方界面。 |
| `kaleidoscope.update.notify` | OP | 登录时接收本模块更新提醒。 |

## 酒桶和雪克杯的时间约束

首次注液后本批锁定容量、品质上限和检查间隔；旧批次没有快照时沿用 4000 mB、6 级、97 tick。关掉新酿不删除已有批次。若只想缩短发酵时间，改 CE 的 `unit_time`，不要把检查间隔当发酵时间。

同一次摇制使用开始时的参数。五个时间字段必须满足：`1 ≤ minimum-ticks < signature-start-ticks < recipe-start-ticks < recipe-end-ticks < auto-release-ticks ≤ 1200`。整组校验失败时先修正这些数值再重载。

```yaml
brewing:
  capacity-mb: 2000
  max-quality: 6
  check-interval-ticks: 97
```

`bottled-drinks`、`grass-stealth-plants` 等列表是整表配置。保留希望继续支持的旧条目；优先检查对应 CE 行为和效果表是否已经提供了更具体的规则。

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
kaleidoscope_tavern:wine:
  craftable: false
```

出现禁令时，模块、物品和全局中任一处的禁止都会生效，其他位置的 `true` 不能绕过。全局规则位于 `plugins/KaleidoscopeCookeryPlugin/gameplay.yml`，同一目标同一档位的全局效果覆盖优先。文件校验失败时保留该文件上次有效的规则，首次无历史时用默认值。

<a id="planting"></a>

## 种植与采收：厨房目录的 crops.yml

全服共用 `plugins/KaleidoscopeCookeryPlugin/crops.yml`。下表是本模块自动补齐的**方块 ID**。只需把已有行的 `{}` 替换为对应设置；不必复制整份默认值。详见[所有字段、计算顺序与数值范围](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin/blob/main/docs/CROPS.md)。

| 作物 | `crops` 下的键 | 成品 | 独立种子或返还物 | 可重置阶段 |
|---|---|---|---|---|
| 葡萄 | `kaleidoscope_tavern:grape_crop` | `kaleidoscope_tavern:grape`、`kaleidoscope_tavern:green_grape` | — | 不适用 |
| 冰葡萄 | `kaleidoscope_tavern:ice_grape_crop` | `kaleidoscope_tavern:ice_grape`、`kaleidoscope_tavern:green_grape` | — | 不适用 |
| 金葡萄 | `kaleidoscope_tavern:gold_grape_crop` | `kaleidoscope_tavern:gold_grape`、`kaleidoscope_tavern:green_grape` | — | 不适用 |
| 葡萄藤架 | `kaleidoscope_tavern:grapevine_trellis` | — | `kaleidoscope_tavern:grapevine` | 不适用 |
| 冰葡萄藤架 | `kaleidoscope_tavern:ice_grapevine_trellis` | — | `kaleidoscope_tavern:grapevine` | 不适用 |
| 金葡萄藤架 | `kaleidoscope_tavern:gold_grapevine_trellis` | — | `kaleidoscope_tavern:grapevine` | 不适用 |
| 野生葡萄藤 | `kaleidoscope_tavern:wild_grapevine`；同时管理 `kaleidoscope_tavern:wild_grapevine_plant` | — | `kaleidoscope_tavern:grapevine` | 不适用 |

藤架生长、果实成熟、剪下收获是不同阶段。藤架 ID 控制长藤和挂果，果实 ID 控制成熟和剪收。`fruit-chance` 是剪葡萄时额外青葡萄的几率，不是破坏概率。冰、金葡萄的温度阈值和加速概率仍由 CE `crop/crops.yml` 的 `cold_below`、`hot_above`、`boosted_chance` 和 `chance` 控制。

`defaults` 提供全局初值，单个 ID 逐字段覆盖。`growth-multiplier` 控制自然生长；`yield-multiplier`、`seed-multiplier` 分别控制成品与独立种子。`right-click`、`break`、`sickle` 可再分途径乘一次，默认倍率均为 1。小数部分按概率补 1；将数量调为 0 仍会完成采收。要阻止采收，请关 `right-click-harvest` 或 `sickle-harvest`。

例如，只让葡萄自然生长速度降为 80%，不改变单次收获量：

```yaml
crops:
  kaleidoscope_tavern:grape_crop:
    growth-multiplier: 0.8
```

跨模块制作与效果控制请查看[厨房全局参数说明](https://github.com/KaleidoscopePluginStudio/KaleidoscopeCookery_Plugin/blob/main/docs/SETTINGS.md)。

## 修改原料、配方和资源

CE 内容目录：`plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/`。常用入口：`recipe/barrel.yml`、`recipe/pressing_tub.yml`、`recipe/cocktail_ingredients.yml`、`crop/crops.yml`。

原料、产物和耗时改对应 CE 原表；只禁路线改 `recipes.yml`。先备份，保留 `$$` 版本条件。升级留下 `.new` 时应手动合并，尤其是作物行为和掉落池；修改模型、字体或语言资源还需重新生成并下发资源包。注册和数据包变更按开发手册冷启动。重载后查看控制台并使用新物品、新批次或新植株验收。

## 长臂（config.yml）

`long-reach.per-level` 默认 3 格（0～64），`long-reach.maximum` 默认 -1（不额外限制）。设为 0～64 格时限制总增量。两种交互距离使用相同增量；重载后同步更新已有状态和酒类提示，不改变基础属性。
