# 📘 森罗物语 · 酒馆 配置与开发手册

> **服主入口**：[配置字段表、默认值、范围与重载方式](SETTINGS.md) · [本模块作物 ID 与产量设置](SETTINGS.md#planting)。下文保留 CE 行为与配方的详细写法。

> 返回主说明文档：[README.md](../README.md)

## 基本标识与前置

| 项目 | 说明 |
| --- | --- |
| **包名** | `ict.minesunshineone.tavern` |
| **主类** | `ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin` |
| **引导类（Bootstrapper）** | `ict.minesunshineone.tavern.plugin.TavernBootstrap` |
| **主命名空间** | `kaleidoscope_tavern:`（物品、方块、家具、行为、配方、酒柜规则与效果） |
| **纯展示模型命名空间** | `show:kaleidoscope_tavern/...` |
| **必需前置** | **CraftEngine `26.11`** + **同版本 `KaleidoscopeCookeryPlugin`**（提供共享核心库 `net.kaleidoscope:kaleidoscope-lib` API Level `>= 13`） |
| **可选软依赖** | **同版本 `KaleidoscopeGrillingPlugin`**（启用酒桶油类流体容器映射、草丛隐匿联动烟火农作物等可选联动） |
| **运行平台** | Paper / Folia `1.21.1–26.3`，Java `21+` |

> ⚠️ **安装与联装注意事项**：
> - `plugins/` 目录中严禁同时放入两个声明 `name: KaleidoscopeTavernPlugin` 的同命名空间插件 JAR，启动时 `checkDuplicatePluginJars()` 会打印严重告警；第三方独立扩展插件应通过公共扩展 API 与同版本基础酒馆协同加载。
> - 插件内嵌服务端数据包 `source-data.zip`（包含葡萄生长土壤标签 `#kaleidoscope_tavern:can_grow_grape`、17 组调酒色系原料标签与配方进度）。
> - 多款森罗插件联装时，建议在 `plugins/CraftEngine/config.yml` 的 `block` 节将 `serverside-blocks` 调至 `16000` 及以上（已有更高值请勿下调），停服备份后修改并冷启动。

### 📦 完整版与精简版（`-slim.jar` + `*-resourcepack.zip`）部署

| 发行文件 | 说明与适用场景 |
| --- | --- |
| `KaleidoscopeTavernPlugin-<版本>.jar` | **完整版（推荐）**：内置 CraftEngine 配置与 `resourcepack/` 资源包，放入 `plugins/` 后由托管安装器自动释放至 `plugins/CraftEngine/resources/kaleidoscope_tavern/`。 |
| `KaleidoscopeTavernPlugin-<版本>-slim.jar` | **精简版**：仅含插件代码、服务端配置 YAML 与托管校验文件，不含 `resourcepack/` 美术与音频资产。 |
| `KaleidoscopeTavernPlugin-<版本>-resourcepack.zip` | **外置资源包**：与 `-slim.jar` 配套使用，从 GitHub Releases 下载并直接解压至 `plugins/CraftEngine/resources/`（压缩包已自带 `kaleidoscope_tavern/resourcepack/` 顶层目录，请勿再套一层子目录；亦可合并至服主统一托管资源包）；源码仓库的 [`external-pack`](https://github.com/KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin/tree/external-pack) 分支亦同步维护完整源目录。 |

> 升级插件时，托管安装器依据 `managed-defaults.properties` 自动更新未修改的官方配置，并按 `retired-assets.list` 清理已退役旧资源；**本地修改过的文件会被完整保留**，并将新版写为同目录 `.new` 文件供人工对比合并。

---

## ⚙️ `config.yml`、指令与权限

### 主配置文件 `plugins/KaleidoscopeTavernPlugin/config.yml`

`features` 是运行时玩法开关，旧配置缺项保持开启，不会改写已有配置文件。修改后执行 `/ce reload all` 或仅重载本插件 `/kt reload`。

```yaml
features:
  # 酒桶酿造总开关。false 暂停所有新批次（包括附属配方），不影响果盆、雪克杯或龙头直接装瓶。
  # 未开始的材料和液体保留；已开始的批次仍可陈酿、取回。重新开启后，满桶关盖可继续酿造。
  barrel-brewing: true
  # 允许制作莫洛托夫鸡尾酒（燃烧瓶）。只想禁这一种时，将下面一项改为 false 即可。
  # 同时关闭酒桶新酿和龙头直接装瓶，隐藏对应配方；不删除已有物品，不影响其他酒品。
  # true 仍受厨房 gameplay.yml 的制作限制。修改这两个开关后执行 /kt reload 或 /ce reload all。
  molotov-brewing: true
  ardent-heat-block-breaking: true  # 允许醇热冲刺撞碎方块，仍需通过原有保护检查。
  projectile-shatter: true  # 允许投射物击碎已放置的饮品并触发溅射，不影响手动取回。
  food-effects: true  # 基础酒馆酒品、招牌特调的饮用和新溅射效果；不改旧酒品质、配方和退瓶。
  incense-particles: true  # 香炉环境粒子，不关闭熏香机制。
  rack-particles: true  # 圆形酒架环境粒子。
  tap-particles: true  # 酒桶龙头的滴液、空转蒸汽粒子。
  furniture-seating: true  # 酒馆凳子、沙发等座位；已入座者仍可离开。
  wild-grape-worldgen: true  # 控制树木装饰阶段的野生葡萄，不清理已有葡萄。

# 识别为瓶装酒（拥有 0~6 级酿造品质与酒品悬浮提示）的物品回退清单
bottled-drinks:
  - kaleidoscope_tavern:brandy
  - kaleidoscope_tavern:carignan
  - kaleidoscope_tavern:champagne
  - kaleidoscope_tavern:glowflower_brew
  - kaleidoscope_tavern:honey_wine
  - kaleidoscope_tavern:ice_wine
  - kaleidoscope_tavern:luminous_bride
  - kaleidoscope_tavern:madame_shexiang
  - kaleidoscope_tavern:miners_star
  - kaleidoscope_tavern:mother_snow
  - kaleidoscope_tavern:plum_wine
  - kaleidoscope_tavern:polaris_sweet_white
  - kaleidoscope_tavern:red_queen
  - kaleidoscope_tavern:riesling_dry_white
  - kaleidoscope_tavern:rum
  - kaleidoscope_tavern:sakura_wine
  - kaleidoscope_tavern:sauvignon_blanc_dry_white
  - kaleidoscope_tavern:sherry
  - kaleidoscope_tavern:sunset_glow
  - kaleidoscope_tavern:sweet_berry_wine
  - kaleidoscope_tavern:vinegar
  - kaleidoscope_tavern:vodka
  - kaleidoscope_tavern:watermelon_juice
  - kaleidoscope_tavern:whiskey
  - kaleidoscope_tavern:wine

# 果盆（压榨桶）投入不可榨汁物品时是否回弹/掉落已有内容物
pressing-tub-drop-contents-on-non-juiceable: true

# 龙头接在熔岩源上方时是否允许无限接取熔岩
infinite-lava-from-tap: true

# 原版瓶子潜行放置开关（开启后会同步在物品 Tooltip 附加「潜行右键可放置」提示）
vanilla-bottle-placement:
  water_bottle: true
  potion_bottle: true
  honey_bottle: true
  dragon_breath_bottle: true
  xp_bottle: true

# 「草丛隐匿（grass_stealth）」生效的植物白名单（可在 configuration/effect/grass_stealth.yml 覆写）
grass-stealth-plants:
  - minecraft:short_grass
  - minecraft:tall_grass
  - minecraft:fern
  - minecraft:large_fern
  - minecraft:dead_bush
  - minecraft:nether_sprouts
  - minecraft:crimson_roots
  - minecraft:warped_roots
  - minecraft:lilac
  - minecraft:rose_bush
  - minecraft:peony
  - minecraft:pitcher_plant
  - minecraft:sugar_cane
  - minecraft:sweet_berry_bush
  - minecraft:sunflower

# 「炙热（ardent_heat）」冲撞可破坏方块清单（支持标签，可在 effect/ardent_heat.yml 覆写）
ardent-heat-breakable:
  - '#minecraft:base_stone_overworld'
  - '#minecraft:base_stone_nether'
  - minecraft:end_stone

# 「寻墓者（tomb_raider）」可缴械的目标生物清单（可在 effect/tomb_raider.yml 覆写）
tomb-raider-disarmable:
  - '#minecraft:skeletons'
  - minecraft:zombie
  - minecraft:zombie_villager
  - minecraft:drowned
  - minecraft:husk
  - minecraft:piglin
  - minecraft:piglin_brute
  - minecraft:zombified_piglin
  - minecraft:vindicator
  - minecraft:pillager
  - minecraft:witch
```

### 指令与权限一览

| 指令 | 别名 | 权限节点 | 说明 |
| --- | --- | --- | --- |
| `/kt recipes [设备] [页码]` | `/ktavern recipes` | `kaleidoscope_tavern.recipe.browse`（默认 `op`） | 打开酒馆配方中心（或按 `barrel` / `pressing_tub` / `shaker` / `tap` 分页查看文本配方） |
| `/ktrecipe [设备]` | — | `kaleidoscope_tavern.recipe.browse`（默认 `op`） | 快捷打开酒馆配方图鉴 GUI |
| `/kt status` | `/ktavern status` | 所有玩家 / 控制台 | 输出 CE 物品、酒桶/压榨桶配方数、饮品方块数、葡萄世界生成、灯串原生轮廓与扩展状态 |
| `/kt give <玩家> <物品ID> [数量]` | `/ktavern give` | `kaleidoscope_tavern.admin`（默认 `op`） | 发放 `kaleidoscope_tavern:` 物品（支持省略命名空间） |
| `/kt reload` | `/ktavern reload` | `kaleidoscope_tavern.admin`（默认 `op`） | 重载 `config.yml` 并即时刷新在线玩家 `DrinkTooltips`；CE 配置变更请执行 `/ce reload all` |

**厨房菜单联动：** `/kcfood`（`/kcrecipe`）支持 `kaleidoscopecookery.recipe.browse.all` 一次开放全部配方。也可只授予厨房 `kaleidoscopecookery.recipe.browse` 和本模块 `kaleidoscope_tavern.recipe.browse`。`/ktrecipe` 支持全局或本模块浏览权限；显式拒绝 `kaleidoscope_tavern.recipe.browse` 时，本模块不继承全局授权。

---

## 📁 配置目录结构

CraftEngine 玩法配置与资产统一释放至 `plugins/CraftEngine/resources/kaleidoscope_tavern/`，包根 `pack.yml` 固定声明命名空间：

```yaml
namespace: kaleidoscope_tavern
version: 26.12.20
```

```
plugins/CraftEngine/resources/kaleidoscope_tavern/
├── pack.yml                                固定 namespace，插件据此定位内容包
├── configuration/                          ← 所有 CraftEngine YAML 配置
│   ├── appliance/
│   │   ├── workstations.yml                大酒桶（barrel/barrel_part）、果盆（pressing_tub）、雪克杯（shaker）、龙头（tap）
│   │   ├── drinks.yml                      47 种可放置饮品与原版瓶子方块定义（含 1/3/4 瓶上限）
│   │   ├── string_lights.yml               17 色小灯串物品、家具与方块定义
│   │   ├── board_anchors.yml               立式招牌锚点方块（board_anchor）
│   │   └── light_mining_proxy.yml          灯串连续挖掘代理方块
│   ├── category/tavern.yml                 CraftEngine 物品浏览器分类目录（9 个子分类）
│   ├── crop/crops.yml                      葡萄架、普通/冰/金葡萄架与作物、野生葡萄藤
│   ├── effect/
│   │   ├── food_effects.yml                全部酒品（1–6 品质）与鸡尾酒效果表（kaleidoscope_tavern:effects）
│   │   ├── ardent_heat.yml                 炙热效果可破坏方块 CE 级覆写（可选）
│   │   ├── grass_stealth.yml               草丛隐匿植物与农作物扩展表
│   │   ├── tomb_raider.yml                 寻墓者可缴械生物 CE 级覆写（可选）
│   │   └── render_helpers.yml              状态效果渲染辅助模型
│   ├── fluid/containers.yml                酒桶可用流体桶映射（kaleidoscope_tavern:barrel_fluids）
│   ├── font/effect_icons.yml               12 种酒馆状态效果图标字体
│   ├── furniture/decorations.yml           酒柜、窖藏酒柜、酒架、酒杯架、16色高脚凳/沙发、吧台、桌子、梯凳、垂灯、8种熏香、黑板、14种招牌、14幅挂画及 cabinet_items 规则
│   ├── item/                               主物品、饮品/摇酒器/酒杯架/沙发/高脚凳/黑板/挂画/灯串挖掘与流体展示模型
│   ├── recipe/
│   │   ├── barrel.yml                      24 条大酒桶发酵酿造配方（kaleidoscope_tavern:barrel_recipes）
│   │   ├── pressing_tub.yml                6 条果盆踩踏榨汁配方（kaleidoscope_tavern:pressing_recipes）
│   │   ├── tap_sources.yml                 8 条龙头接取源配置（kaleidoscope_tavern:tap_sources）
│   │   ├── workstations.yml                12 条固定配方鸡尾酒调酒规则（station: shaker）
│   │   ├── cocktail_ingredients.yml        瓶装酒/药水作为调酒原料时的品质门槛与容器退还
│   │   ├── cocktail_tags.yml               16 色调酒色系标签映射与准入标签
│   │   └── crafting.yml                    工作台合成配方
│   └── worldgen/grapes.yml                 12 种原版树种野生葡萄藤自然生成配置（kaleidoscope_tavern:grape_worldgen）
└── resourcepack/                           模型、贴图、Ponder NBT 与 4 种语言文件（assets/kaleidoscope_tavern/）
```

---

## 📛 命名规范

| 命名空间 / 前缀 | 用途 | 示例 |
| --- | --- | --- |
| `kaleidoscope_tavern:` | 酒馆主物品、方块、家具、行为、自定义配置段与状态效果 | `kaleidoscope_tavern:barrel`、`kaleidoscope_tavern:slightly_tipsy` |
| `show:kaleidoscope_tavern/...` | 纯展示模型物品（供 `entity_renderer`、沙发/高脚凳/酒柜/灯串破坏动画等动态渲染使用） | `show:kaleidoscope_tavern/barrel_open`、`show:kaleidoscope_tavern/sofa/white` |
| `#kaleidoscope_tavern:...` | 物品标签或方块标签 | `#kaleidoscope_tavern:cocktail_ingredient_red`、`#kaleidoscope_tavern:can_grow_grape` |
| `#c:` / `#forge:` | 跨生态通用原料标签（用于兼容第三方葡萄） | `#c:fruits/grapes`、`#forge:fruits/grapes` |

---

## 🧩 模板与工厂

- **模板 `templates:`**：
  - `item/light_mining_helpers.yml` 定义 `kaleidoscope_tavern:light_break/north|east|south|west` 4 组旋转缩放与 10 阶段破坏帧列表，供小灯串原生挖掘动画复用。
- **工厂 `config_factory#`**：
  - `furniture/decorations.yml` 中的 `config_factory#decorations_visuals` 批量生成酒柜（`left`/`middle`/`right`/`single`）、窖藏酒柜、玻璃酒柜、酒架与熏香等 20+ 个 `show:kaleidoscope_tavern/...` 展示模型。
- **MC 版本组件门控（`$$>=1.21.2` / `$$<1.21.2` / `$$>=26.3` / `$$<26.3`）**：
  - 饮品与果汁桶在 `$$>=1.21.2` 使用 `minecraft:consumable` 与 `use_remainder`，旧版自动保留兼容回退；`grapevine` 等燃料/可堆肥物在 `$$>=26.3` 使用 `minecraft:cooking_fuel` / `minecraft:compostable`，旧版通过 `$$<26.3` 使用 `fuel_time`。

---

## 🏷️ 物品与方块标签

| 标签 | 类型 | 定义位置 | 作用 |
| --- | --- | --- | --- |
| `#kaleidoscope_tavern:can_grow_grape` | 方块标签 | `source-data.zip` 数据包 | 普通葡萄架（`trellis` → `grapevine_trellis`）可种植的地面方块 |
| `#kaleidoscope_tavern:sandwich_board` | 方块标签 | `appliance/board_anchors.yml` | 标记立式招牌锚点方块 |
| `#kaleidoscope_tavern:cocktail_ingredient` | 物品标签 | `source-data.zip` + `recipe/cocktail_tags.yml` | 允许投入雪克杯调酒的通用原料准入标签 |
| `#kaleidoscope_tavern:cocktail_ingredient_<16色>` | 物品标签（16 个） | `source-data.zip` + `recipe/cocktail_tags.yml` | 按 16 种原版染料色系（`black`、`dark_blue`、`red`、`gold`、`white` 等）归类调酒原料，用于匹配固定鸡尾酒配方与雪克杯菱形色标 |
| `#c:fruits/grapes` / `#forge:fruits/grapes` | 物品标签 | `item/items.yml` | 普通葡萄通用原料标签，果盆 `grape_bucket` 配方默认引用二者以自动兼容外部葡萄物品 |

---

## 🎛️ 设备、家具与行为（behaviors）配置参考

### 1. 酿造与吧台工作台

| 设备 / 方块 | 行为 Key | 当前状态属性 | 关键参数与说明 |
| --- | --- | --- | --- |
| 🛢️ **大酒桶** `barrel` / `barrel_part` | `kaleidoscope_tavern:barrel` | `barrel`: `facing`(4-dir), `open`(bool)；`barrel_part`: 单状态 | 3×3×3 多方块结构，底层中心为 `barrel`（默认容量 `4000 mB`），其余 26 格为 `barrel_part`。1.21.x 使用独立的开盖、关盖整桶模型，26.1 起使用组合模型；手持图标不作为已放置酒桶的模型。开盖投料/倒液，关盖开始按 `unit_time × quality` 分 6 级陈酿（1 难以下咽 → 6 典藏），支持 `BarrelUseHandler` 与龙头接取。 |
| 🚰 **龙头** `tap` | `kaleidoscope_tavern:tap` | `facing`(4-dir), `open`(bool), `waterlogged`(bool) | 可贴附在大酒桶侧面出酒，或贴附在 `tap_sources.yml` 配置的源方块上持续滴液取物；支持下方自定义容器通过 `TapSink` SPI 接液。 |
| 🍇 **果盆（压榨桶）** `pressing_tub` | `kaleidoscope_tavern:pressing_tub` | `facing`(4-dir), `tilt`(bool), `waterlogged`(bool) | 平放时投入原料并跳跃踩踏压汁（容量 `1000 mB`，满桶用空桶取汁）；支持倾斜（`tilt=true`）作为展示存储态及发射器自动化。 |
| 🍸 **雪克杯（摇酒器）** `shaker` | 方块：`kaleidoscope_tavern:workstation` (`station: shaker`)；物品：`kaleidoscope_tavern:shaker` (`block`) | 单状态（`minecraft:barrier`） | 可置桌投料（最多 3 种原料），拿起后长按右键摇制（匹配 12 种固定鸡尾酒，或合成携带原料效果的 `signature_cocktail` 招牌特调 / `mystery_cocktail`），再倒入空酒杯。 |

### 2. 饮品方块与燃烧瓶

| 方块 / 物品 | 行为 Key | 当前状态属性 | 关键参数与说明 |
| --- | --- | --- | --- |
| 🍾 **饮品方块**（47 种：瓶装酒、鸡尾酒、原版瓶） | 方块：`kaleidoscope_tavern:drink`；物品：`kaleidoscope_tavern:drink` | 默认配置 `waterlogged`(bool)；**`DrinkBehavior` / `DrinkFacing` 同时原生兼容自定义包保留 `facing` + `waterlogged` 状态属性**（省略 `facing` 时由 BlockEntity NBT `drink_facing` 持久化朝向） | 方块参数：`max_count`（`1..4`：鸡尾酒与原版瓶 `1`，宽瓶 `brandy`/`carignan`/`sunset_glow` 为 **`3`**，其余 22 种瓶装酒为 **`4`**）、`bottled`（bool，是否支持多瓶摆放与酒柜收纳）、`stored_item`（原版瓶映射物品 ID）、`populate_default`（默认填充）。物品参数：`block`、`drinkable`（bool）。支持投射物击碎（可由 `DrinkShatterHandler` 接管）与 `DrinkWaterPolicy`。 |
| 🔥 **燃烧瓶** `molotov` | 饮品方块 + `MolotovListener` / `MolotovManager` | `waterlogged`（潜行可摆放） | 右键蓄力 `>= 10 ticks`（`MolotovRules.canThrow`）即可投掷，命中后在 ±3 格半径内按 `MolotovRules` 概率散布火焰并遵守领地保护判定。 |

### 3. 储酒家具、座椅、照明与装饰

| 方块 / 家具 | 行为 Key | 当前状态属性 | 关键参数与说明 |
| --- | --- | --- | --- |
| 🗄️ **酒柜 / 玻璃酒柜** `bar_cabinet` / `glass_bar_cabinet` | `kaleidoscope_tavern:bar_cabinet` | 标准 4 态：`facing`(4-dir) + `position`(`single`, `left`, `middle`, `right`) + 可选 `wood_side`(`none`, `left`, `right`, `both`)；**可选折叠 9 态**：以 `shape`(`single`, `left`, `left_1`, `right`, `right_1`, `middle`, `middle_1`, `middle_left`, `middle_right`) 替代 `position` | 参数：`item_profile`（必选，关联 `kaleidoscope_tavern:cabinet_items`）、`automation`（bool，漏斗容器）、`comparator_output`（bool，比较器信号）、`shape_inset`（0–8 像素，默认 `0.001`）、可选 `wood_type`（同木种横连标识）与 `glass`（bool，用于计算与木柜邻接时的侧板状态）。 |
| 🧱 **窖藏酒柜** `cellar_cabinet` | `kaleidoscope_tavern:cellar_cabinet` | 继承 `bar_cabinet`（支持 `position` 4 态或 `shape` 9 态）+ 可选 `powered`(bool) | 同 `bar_cabinet` 参数；内置 4 格窖藏瓶槽，支持红石信号响应与漏斗/比较器自动化。 |
| 🍷 **酒架** `holder` / `tilted_rack` / `circular_rack` | `kaleidoscope_tavern:bottle_rack` | `facing`(4-dir) + 可选 `powered`(bool) | 参数：`layout`（`holder` / `tilted` / `circular`）与 `item_profile`（对应 `cabinet_items` 规则）。`circular_rack` 带粒子特效。 |
| 🥂 **酒杯架** `glassware_holder` | `kaleidoscope_tavern:glassware_holder` | `facing`(4-dir) | 悬挂展示鸡尾酒杯与空酒杯，支持方块注视 HUD 查看余量。 |
| 🛋️ **16 色沙发** `*_sofa` | `kaleidoscope_tavern:sofa` | `waterlogged`(bool)（朝向与转角连接态由控制器与 `models` 前缀驱动） | 参数：`models`（展示模型前缀，如 `show:kaleidoscope_tavern/sofa/white`）、`seat`（`position: 0,-0.05,0`, `yaw: 180`, `limit_player_rotation: false`）。 |
| 🪑 **16 色高脚凳** `*_bar_stool` | `kaleidoscope_tavern:stool` | `facing`(4-dir), `waterlogged`(bool) | 参数：`body`（凳体展示模型）、`seat`（`position: 0,0.3125,0`, `yaw: 180`）。支持座椅旋转与 `StoolVariantExtension` 扩展。 |
| 🪵 **吧台** `bar_counter` & **梯凳** `stepladder` | `kaleidoscope_tavern:bar_counter` / `kaleidoscope_tavern:stepladder` | `bar_counter`: `facing`, `connection`；`stepladder`: `facing`, `half`, `waterlogged` | 吧台支持水平无缝连接；梯凳为双格高装饰方块。 |
| 🍽️ **酒馆桌子** `table` | `kaleidoscope_tavern:table` | `table_axis`(`x`/`z`，亦兼容 `axis`), `position`(int `0..3`), `waterlogged`(bool) | 支持单桌及沿 `x`/`z` 轴横向拼接成多格长桌（0 单桌 / 1 左端 / 2 中段 / 3 右端）。 |
| 💡 **垂灯** `bell_pendant_lamp` / `yellow_pendant_lamp` / `blue_pendant_lamp` | `kaleidoscope_tavern:pendant_lamp` | `lamp_axis`(`x`/`z`, 优先于 `facing`), `half`(`upper`/`lower`) | 放置于顶部格并自动生成下方发光格（`lower`），破坏任意半格联动清除。 |
| 🏮 **熏香（8 种）** `sakura/pine/ginkgo/spore/catnip/snow/butterfly/firefly_incense` | `kaleidoscope_tavern:incense` | `facing`(4-dir), `open`(bool), 可选 `powered`(bool) | 参数：`large_y_offset`（默认 `-2`）、`large_y_range`（默认 `16`）、可选 `native_large_particle`（如 `cherry_leaves`、`spore_blossom_air`）。支持右键开关与红石触发。 |
| ✨ **17 色小灯串** `string_lights_*` | 方块/家具/物品：`kaleidoscope_tavern:string_lights` + 函数 `kaleidoscope_tavern:mine_light` | 方块：`facing`(4-dir), `waterlogged`(bool)；物品带 `equippable(chest)` 可穿戴 | 支持地面与墙面挂置、连续挖掘动画及玩家装备在胸甲槽发光展示。 |
| 📋 **告示板与黑板** `board_anchor` / `*_sandwich_board` / `chalkboard` | 方块：`kaleidoscope_tavern:board_anchor`；家具：`kaleidoscope_tavern:text_board` / `chalkboard`；物品：`kaleidoscope_tavern:sandwich_board` | `board_anchor`: `waterlogged`(bool) | 支持 14 种花饰立式招牌与多格拼接墙面黑板编辑文字（附带对应掉落容器 `board_anchor` / `text_board` / `chalkboard_group`）。 |
| 🖼️ **挂画（14 幅）** `*_painting` | 默认配置使用 `furniture_item`（`ground`/`wall`/`ceiling` 三变体）；同时注册固体方块行为 `kaleidoscope_tavern:source_painting` | `source_painting`: `face`, `facing`, `waterlogged` | 收录星空、蒙娜丽莎、神奈川冲浪里等 14 幅装饰画作，支持地板/墙面/天花板摆放。 |

**垂灯资源包兼容。** 三种垂灯的上半格默认共用 `kaleidoscope_tavern:block/deco/yellow_pendant_lamp/top`。`lamp_axis=x` 使用 `kaleidoscope_tavern/yellow_pendant_lamp_top_ew`（Y 轴旋转 90°），`lamp_axis=z` 使用 `kaleidoscope_tavern/yellow_pendant_lamp_top_ns`（不旋转）。这样 6 个上半格外观只需 2 个 `higher_tripwire` 槽；下半格仍分色、亮度 13，只有下半格掉落物品。上下格都不阻挡移动。

- 统一修改吊索几何：编辑 `models/block/deco/pendant_lamp/top.json`。三个原有的 `*_pendant_lamp/top.json` 路径继续可用，默认继承同一几何并各自指定纹理和粒子。
- 单独修改某一款：在 `configuration/furniture/decorations.yml` 将其两个 `half=upper` 的 `auto_state` 改为标量 `higher_tripwire` 或分配各自唯一的 ID，`model.path` 改为对应款式的 `.../<款式>_pendant_lamp/top`，保留上述旋转。不同模型不能使用相同的共享 ID。每拆出一款需额外 2 个槽。
- 启动迁移会检查本地各款上半模型、方块纹理和元数据。检测到非默认资源时，只将仍完全匹配默认共享配置的相关上半格拆回独立外观，保留自定义文件和已修改的外观配置。若资源仅由外部资源包提供，插件无法检查其内容，需手动拆分；恢复默认资源后可手动合并。

### 4. 葡萄栽培与野生葡萄藤

| 方块 | 行为 Key | 当前状态属性 | 关键参数与说明 |
| --- | --- | --- | --- |
| 🪵 **空葡萄架** `trellis` | `kaleidoscope_tavern:trellis` | `type`, `waterlogged`(bool), `waxed`(bool) | 参数 `planting:` 列表按脚下方块/标签自动决定种植后的架体类型（`#kaleidoscope_tavern:can_grow_grape` → `grapevine_trellis`；`#minecraft:ice`/`snow_block` → `ice_grapevine_trellis`；`netherrack`/`magma_block` → `gold_grapevine_trellis`）。 |
| 🍇 **带藤葡萄架** `grapevine_trellis` / `ice_grapevine_trellis` / `gold_grapevine_trellis` | `kaleidoscope_tavern:trellis` | **`variant`**（10 态：`single_0..3`, `north_south`, `east_west`, `six_direction`, `cross_north_south`, `cross_east_west`, `cross_up_down`）, `waterlogged`(bool) | 参数：`crop`（下方结果方块）、`chance`（默认 `0.25`）、以及可选温度加成 `cold_below: 0.15` / `hot_above: 1.0` + `boosted_chance: 0.8`。 |
| 🫐 **葡萄串作物** `grape_crop` / `ice_grape_crop` / `gold_grape_crop` | `kaleidoscope_tavern:grape_crop` | `age`(int `0..5`) | 参数：`fruit`、`light_requirement`(0)、`bone_meal_age_bonus`（1–2）、`chance` 及可选温区加成；成熟收割掉落对应葡萄并有 30% 概率额外掉落 `green_grape`。 |
| 🌿 **野生葡萄藤** `wild_grapevine` / `wild_grapevine_plant` | `kaleidoscope_tavern:wild_grapevine` | `wild_grapevine`: `age`, `sheared`；`wild_grapevine_plant`: 单状态 | 参数：`head`、`body`、`chance`(0.15)；自然生成由 `worldgen/grapes.yml` 控制。 |

### 5. 服务端形状与原版客户端

- 服务端龙头的选取、碰撞、支撑使用同一盒。朝北为 `(5,5,6)–(11,13,16)`（单位 1/16 格），其余朝向水平旋转，开关与含水不改变几何。葡萄架沿连接轴组合杆件，碰撞与支撑宽 4、选取宽 8；交叉处不是整格包围盒。
- 龙头和葡萄架的默认载体是 `barrier`（含水态保留 `waterlogged=true`），外观由 `entity_renderer` 绘制。原版客户端仍按整格预测碰撞和选取，可能被模型外的空隙挡住。改成 `higher_tripwire` 会失去客户端碰撞和含水能力，还可能因穿入服务端实心部分而被纠正位置。
- 垂灯保留 `higher_tripwire`（`tripwire[attached=false]`）：原版客户端无碰撞，选取范围是每格底部 `Y=0..8` 的整片，不能覆盖整根吊索。服务端使用上下半格各自的定向选取盒。资源包模型或服务端形状本身不能改变原版客户端的物理和射线判定。

---

## 🍷 酿造、榨汁、调酒、饮品标签与效果系统配置参考

### 1. 酿造、榨汁与龙头配置段

- **酒桶流体容器 `kaleidoscope_tavern:barrel_fluids`**（`fluid/containers.yml`）：将桶物品映射为流体 ID 与空桶返还（内置水、熔岩、6 种果汁桶，以及烟火联装时的 3 种食用油桶）。
- **大酒桶配方 `kaleidoscope_tavern:barrel_recipes`**（`recipe/barrel.yml`）：

```yaml
kaleidoscope_tavern:barrel_recipes:
  kaleidoscope_tavern:barrel/brandy:
    fluid: kaleidoscope_tavern:grape_juice     # 默认需 4000 mB 对应流体
    ingredients:                               # 最多 4 格辅料（[] 表示纯液体酿造，产出 16 瓶）
      - minecraft:apple
    carriers:
      - kaleidoscope_tavern:empty_bottle       # 取酒容器
    result: kaleidoscope_tavern:brandy
    unit_time: 2400                            # 基础每级发酵时间（实际每级为 unit_time × level 刻）
```

- **果盆榨汁配方 `kaleidoscope_tavern:pressing_recipes`**（`recipe/pressing_tub.yml`）：指定 `ingredients`（支持 `#c:fruits/grapes` 等标签）、`fluid` 与单颗产汁量 `amount`（默认 `125` mB，8 颗满 `1000` mB）。
- **龙头接取源 `kaleidoscope_tavern:tap_sources`**（`recipe/tap_sources.yml`）：声明 `kind`（`water`/`lava`/`honey`/`dragon_breath`/`watermelon`）、`bottle_block`、`bottle_item`、`lava_drip`。
- **调酒原料与色系 `kaleidoscope_tavern:cocktail_ingredients`**（`recipe/cocktail_ingredients.yml` & `cocktail_tags.yml`）：
  - 在 `cocktail_ingredients.yml` 为瓶装酒/药水声明 `container`（退还空瓶）、`minimum_quality`（默认 `4`，优质以上方可入调）与 `metadata_only: true`。
  - 在 `cocktail_tags.yml` 把 16 色物品标签映射为十进制 RGB `color`，供 `recipe/workstations.yml` 中 `station: shaker` 的 12 条鸡尾酒配方匹配。

### 2. 酒柜与酒架收纳规则 `kaleidoscope_tavern:cabinet_items`（`furniture/decorations.yml`）

每个储酒方块通过 `item_profile` 引用一条 `kaleidoscope_tavern:cabinet_items` 规则：

```yaml
kaleidoscope_tavern:cabinet_items:
  kaleidoscope_tavern:bar_cabinet:
    bottles_only: true            # 仅接受带 DrinkBehavior(bottled=true) 的瓶装饮品
    normal_requires_block: true   # 默认 true；允许 normal 选择器匹配普通方块/家具物品
    normal: []                    # 常规瓶槽白名单（支持物品 ID 或 #标签）
    irregular:                    # 宽瓶/异形瓶列表（在酒柜中占据更宽展示槽）
      - kaleidoscope_tavern:brandy
      - kaleidoscope_tavern:carignan
    blocked: []                   # 黑名单（优先禁止存入，如窖藏酒柜屏蔽过宽瓶型）
    display_items: {}             # 可选：将物品 ID 映射为专用展示模型 ID
```

> 第三方扩展包或服主自定义配置无需复制原文件，可直接用 `extend:` 增量追加规则（详见下文「公开扩展 API / SPI」）。

### 3. 饮品悬浮提示（`DrinkTooltips`）与品质系统

`DrinkTooltips` 作为 CraftEngine 全局网络物品处理器（优先级 `200`）动态投影只读 Tooltip（不破坏原始物品 NBT 与自定义重命名）：
- 根据物品 PDC `kaleidoscope_tavern:brew_level`（整数 `0..6`）显示酿造品质；同命名空间下的 `brewer_name`、`brew_year` 记录酿造者和年份，`collection_name` 仅在典藏级显示。
- CE 创造栏、物品浏览器、管理员发放及其他直接按 ID 新建物品的接口都使用 `item/items.yml` 中的物品模板。与原版创造栏一致，23 款基酒和醋在 `data.pdc` 中设置 `kaleidoscope_tavern:brew_level: 6`；醋不是调酒原料。自定义奖励若需其他品质，请显式设置。酒桶出酒时写入实际批次品质，雪克杯默认仍要求基酒达到 4 级。
- 升级不会重写背包或容器中的旧酒。旧版直接领取且没有品质的酒仍按未发酵处理，请重新领取。若自定义过物品配置，请合并上述 PDC 字段，勿覆盖原有自定义数据。
- 自动读取 `kaleidoscope_tavern:effects` 对应品质的效果列表并渲染时长与属性加成（支持通过 `TooltipBonusProvider` 注入扩展效果属性行）；对招牌鸡尾酒（`signature_cocktail`）按存储的原料/效果动态计算并缓存。
- 对所有可饮用且可潜行放置的酒品及启用了 `vanilla-bottle-placement` 的原版瓶子自动追加「潜行右键可放置」提示。

### 4. 内置 12 种酒馆状态效果（`TavernEffects` & `effect/food_effects.yml`）

| 效果 ID | 类型 | 触发机制与说明 |
| --- | --- | --- |
| `kaleidoscope_tavern:slightly_tipsy` | 中性 | **微醺**：同步至统一客户端增强模组驱动柔和视角倾斜与可开关暖色暗角；高浓度/劣质酒持续更久，精酿/典藏级显著缩短 |
| `kaleidoscope_tavern:high_heels` | 有益 | 增加迈步高度（`+0.5 × (等级)` 格） |
| `kaleidoscope_tavern:long_reach` | 有益 | 增加方块与实体交互距离（默认每级 +3 格，不另设上限，见 `long-reach`） |
| `kaleidoscope_tavern:grass_stealth` | 有益 | 身处草丛或成熟农作物中时隐匿身形并阻止怪物锁定（植物列表见 `config.yml` 与 `effect/grass_stealth.yml`） |
| `kaleidoscope_tavern:vision` | 有益 | 视野增强 / 高亮探测效果 |
| `kaleidoscope_tavern:bloody_mary` | 有益 | 血腥玛丽近战吸血/流血联动机制 |
| `kaleidoscope_tavern:ardent_heat` | 有益 | 炙热冲锋，可撞碎 `ardent-heat-breakable` 清单内的石头/岩石方块 |
| `kaleidoscope_tavern:tomb_raider` | 有益 | 寻墓者：攻击 `tomb-raider-disarmable` 清单内生物时触发缴械机制 |
| `kaleidoscope_tavern:xp_drain` | 有益 | 持续吸取周边经验球 / 经验加成 |
| `kaleidoscope_tavern:upside_down` | 中性（瞬时） | 瞬时波动效果（颠倒冲击） |
| `kaleidoscope_tavern:zenith` | 中性（瞬时） | 瞬时升腾/天顶效果 |
| `kaleidoscope_tavern:shriek_attack` | 有益（瞬时） | 瞬时声波尖啸攻击 |

---

## 🧩 公开扩展 API / SPI（面向第三方独立扩展插件）

基础酒馆内置面向第三方独立扩展的完整 Java API 与 YAML 增量扩展机制，允许独立插件在保留同版本 `KaleidoscopeTavernPlugin` 的前提下安全扩展酒品、家具、龙头接液与提示逻辑。

### 1. Maven 本地编译坐标

在酒馆仓库根目录执行以下命令，将 API 与主插件发布至本地 Maven 仓库：

```sh
./gradlew publishToMavenLocal \
  -PserverDir=/path/to/initialized-26.3-server \
  -Pversion=<版本> \
  -PkaleidoscopeLibVersion=<版本>
```

下游扩展在 `build.gradle` 中声明 `compileOnly` 依赖：

```groovy
dependencies {
    compileOnly 'ict.minesunshineone:kaleidoscope-tavern:<版本>'
}
```

### 2. 核心 SPI 接口（`ict.minesunshineone.tavern.api.*`）

| 接口 | 方法签名 | 职责与用途 |
| --- | --- | --- |
| `TapSink` | `Session match(World world, BlockPos below, String fluidId)`（`Session`: `isValid()` / `fill()`） | 让龙头下方的自定义方块/设备接收龙头流出的流体（如水、熔岩或自定义流体），支持两阶段校验与原子写入。 |
| `BarrelUseHandler` | `boolean onBarrelUse(Player player, BarrelController controller, Location clickedLocation)` | 在默认酒桶右键逻辑前拦截与已成型大酒桶的交互；返回 `true` 消费本次交互。 |
| `DrinkWaterPolicy` | `Boolean retainWater(String itemId, boolean waterlogged, boolean manualPickup)` | 覆盖拆除或手动拾取已放置饮品方块时是否保留水方块（返回 `null` 则交由后续策略或默认 `waterlogged` 决定）。 |
| `DrinkShatterHandler` | `boolean onShatter(Block block, BlockPos pos, String itemId)` | 自定义饮品方块被投射物击碎时的音效与粒子；返回 `true` 抑制默认玻璃碎裂效果。 |
| `StoolVariantExtension` | `matches(BlockDefinition)` + `disableWaterlogging()` / `validateDefinition(...)` / `updateStateForPlacement(...)` / `updateShape(...)` / `pickupBlock(...)` / `requireEmptyMainHandWhenStatic()` / `mountCustomSeat(...)` / `customSeatPosition(...)` | 复用 `kaleidoscope_tavern:stool` 行为扩展新型高脚凳（自定义含水逻辑、空手校验、原生座椅实体或自定义坐点高度/朝向）。 |
| `TooltipBonusProvider` | `void addBonuses(String effectId, int amplifier, List<EffectTooltipText.Bonus> bonuses)` | 为 `DrinkTooltips` 渲染的第三方自定义效果贡献属性加成 Tooltip 行。 |
| `ItemLabelRule` | `Material extraMaterial()`、`boolean repairsLore(String itemId)` | 扩展 `ItemLabels` 的运行时与配置迁移标签修复，支持对非 `PAPER` 材质物品或自定义物品补全缺失 Lore。 |

### 3. 注册表方法一览（全部返回 `AutoCloseable`，请在 `onDisable()` 关闭卸载）

通过 `KaleidoscopeTavernPlugin.instance()` 调用的实例注册方法：

| 方法 | 说明 |
| --- | --- |
| `registerTapSink(TapSink)` | 注册龙头下方接液容器 |
| `registerBarrelUseHandler(BarrelUseHandler)` | 注册大酒桶前置交互处理器 |
| `registerBottlePopSound(Function<Key, String>)` | 按酒架/酒柜 `item_profile` 自定义拔塞/取瓶音效 |
| `registerDrinkWaterPolicy(DrinkWaterPolicy)` | 注册饮品方块含水保留策略 |
| `registerDrinkShatterHandler(DrinkShatterHandler)` | 注册饮品方块投射物击碎特效处理器 |
| `registerStoolVariant(StoolVariantExtension)` | 注册 `kaleidoscope_tavern:stool` 变体行为扩展 |
| `registerLegacySecondProfile(EffectProfiles.LegacySecondProfile)` | 登记兼容秒级旧版效果配置文件判定 |
| `registerConsumableNamespace(String namespace)` | 将额外命名空间纳入酒馆饮品消耗追踪 |
| `registerExtraRecipeStation(RecipeHub.Station)` / `refreshRecipeHub()` | 向 `/ktrecipe` 配方中心动态追加额外设备页签并刷新 |
| `refreshTooltips()` | 立即重建 `DrinkTooltips` 缓存并刷新在线玩家背包显示 |
| `registerShapeUnloadHook(Runnable)` | 挂载 CraftEngine 方块卸载前的原生碰撞箱清理钩子 |
| `registerAdditionalStatusProvider(Consumer<CommandSender>)` | 向 `/kt status` 追加扩展模块状态摘要 |

相关静态与组件注册方法：
- `TavernEffects.registerTooltipBonusProvider(TooltipBonusProvider)` & `TavernEffects.registerEffectColor(String effectId, int rgb)`：为第三方自定义效果注册饮品 Tooltip 属性行与效果色值。
- `ItemLabels.registerOwnedNamespace(String prefix)` & `ItemLabels.registerExtraRule(ItemLabelRule)`：将扩展命名空间接入标签/组件自动修复。
- `plugin.cabinetItems().registerExtension(Key targetProfile, List<String> normal, List<String> irregular, List<String> blocked, Map<Key, Key> displays)`：以代码方式增量追加酒柜/酒架规则。

### 4. `CabinetItems` 的 YAML `extend:` 增量扩展语法

任意 CraftEngine 内容包均可在自己的 YAML 中通过 `extend:` 无侵入追加酒柜、窖藏酒柜或酒架的收纳白名单、异形瓶列表、黑名单与展示映射，无需复制或修改酒馆原文件：

```yaml
kaleidoscope_tavern:cabinet_items:
  my_addon:extend_cellar_cabinet:
    extend: kaleidoscope_tavern:cellar_cabinet
    normal:
      - my_addon:special_vintage_wine
    irregular:
      - my_addon:wide_decanter
    blocked:
      - my_addon:oversized_jug
    display_items:
      my_addon:special_vintage_wine: show:my_addon/special_vintage_wine_rack
```

执行 `/ce reload all` 后，`CabinetItems` 会先解析全部基础 profile，再按顺序把所有 YAML `extend:` 与编程 `registerExtension(...)` 增量合并生效。

---

## 🛠️ 常见改动怎么做

### 新增一种大酒桶酿造酒品

1. 在 `configuration/item/items.yml` 定义酒品物品（挂接 `kaleidoscope_tavern:drink` 物品行为，指向上一步或同名的饮品方块）。
2. 在 `configuration/appliance/drinks.yml` 定义同名饮品方块（`behavior.type: kaleidoscope_tavern:drink`、`bottled: true`、`max_count: 4` 或宽瓶 `3`）。
3. 在 `configuration/recipe/barrel.yml` 追加一条 `kaleidoscope_tavern:barrel_recipes` 配方（指定 `fluid`、`ingredients`、`carriers`、`result`、`unit_time`）。
4. 在 `configuration/effect/food_effects.yml` 按品质 `1..6` 定义饮用效果；若该酒可作为调酒基酒，在 `configuration/recipe/cocktail_ingredients.yml` 补充 `container` 与 `minimum_quality`，并按色系加入 `#kaleidoscope_tavern:cocktail_ingredient_<颜色>` 标签。
5. 若为宽瓶，在 `furniture/decorations.yml` 的 `cabinet_items` 中（或通过 `extend:`）将其加入 `irregular` / 窖藏 `blocked`，然后执行 `/ce reload all`。

### 调整酿造时间、压榨产汁量或龙头规则

- **酿造时间**：修改 `configuration/recipe/barrel.yml` 中各配方的 `unit_time`（单级发酵为 `unit_time × 当前品质等级` ticks）。
- **果盆产汁量**：修改 `configuration/recipe/pressing_tub.yml` 的 `amount`（默认 `125` mB，改大如 `250` 则 4 颗即可装满一桶）。
- **禁止龙头无限接熔岩或关闭某原版瓶放置**：编辑 `plugins/KaleidoscopeTavernPlugin/config.yml` 中的 `infinite-lava-from-tap` 与 `vanilla-bottle-placement`，执行 `/kt reload` 立即生效。

### 自定义草丛隐匿 / 炙热 / 寻墓者作用范围

- 快速修改：直接编辑 `plugins/KaleidoscopeTavernPlugin/config.yml` 中的 `grass-stealth-plants`、`ardent-heat-breakable`、`tomb-raider-disarmable`，执行 `/kt reload`。
- 资源包级覆写：在 `configuration/effect/ardent_heat.yml`、`grass_stealth.yml`、`tomb_raider.yml` 中显式填写 `breakable:` / `plants:` / `crops:` / `disarmable:`（支持标签与 `[]` 禁用），然后执行 `/ce reload all`。

### 调整野生葡萄藤生成概率

编辑 `configuration/worldgen/grapes.yml` 中各树种条目的 `probability`、`max_vine_count` 与 `vine_chain_length`，执行 `/ce reload all` 后对新生成区块生效。

---

## 🌐 多语言与客户端增强

- **内置 4 种语言**：资源包 `resourcepack/assets/kaleidoscope_tavern/lang/` 内置 **`zh_cn.json`（简体中文）**、**`en_us.json`（English）**、**`ja_jp.json`（日本語）** 与 **`ru_ru.json`（Русский）**。
- **统一客户端增强模组（可选）**：安装开源 MIT 模组 [KaleidoscopeClientEnhanced_Mod](https://github.com/KaleidoscopePluginStudio/KaleidoscopeClientEnhanced_Mod)（支持 MC `1.21–26.3`，无需 Fabric API）可获得：
  - 原版右上角 24×24 状态效果 HUD 图标与物品栏状态面板（覆盖全部 12 种酒馆效果）；
  - 截图风格注视方块 HUD 卡片（`ict_kaleidoscope:block_hud/v1`，实时显示大酒桶酿造品质/倒计时/液位、果盆压榨进度、雪克杯菱形色标与原料、龙头取液进度，以及酒柜/窖藏酒柜/酒架/酒杯架存储概览）；
  - **微醺（`slightly_tipsy`）专属客户端表现**：平滑视角倾斜与可在 `config/kaleidoscope_client_enhanced.json` 开关的暖色暗角。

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

**酒馆单品示例**：在酒馆 `items.yml` 找到 `kaleidoscope_tavern:molotov`。要保留摆放、禁止其特殊行为，只把 `special-effects` 改为 `false`（包括玩家主动使用、酒柜触发、已摆放物被投射物触发）；只限制制作则修改 `craftable`。两者互不代替。修改后执行 `/ce reload all`。

**只禁止燃烧瓶**：在酒馆 `config.yml` 的既有 `features:` 段写 `molotov-brewing: false`，保留 `barrel-brewing: true`。执行 `/kt reload` 后，酒桶和龙头均不再新制该物品，配方查询同步隐藏两条路线。不会删除库存、清空酒桶或阻止已有批次取回。仅关闭 `barrel-brewing` 时，所有酒桶暂停开始新批次，但龙头独立装瓶仍可用。这两个开关不改变已有物品的使用权限。


在厨房插件的 `plugins/KaleidoscopeCookeryPlugin/gameplay.yml` 中，`items` 按完整物品 ID 设置 `craftable: false` 或 `food-effects: false`。只关某条路线用 `crafting.disabled-recipes`，按产物禁用用 `crafting.disabled-results`。`effects.overrides` 可按物品和已有状态覆盖时长、等级、概率，详见厨房配置手册。禁用制作不删除已有物品，也不限制管理员发放。修改后执行 `/ce reload all`。

以下是本插件 `config.yml` 中的默认参数。已有文件缺项时使用默认值；请合并到原有同名段，不要重复顶层键。一般修改后执行 `/ce reload all`。

```yaml
# 酒桶开始装料后保留该批参数。容量按整桶配置，品质上限 1~6。
brewing:
  capacity-mb: 4000  # 1000~64000，必须是 1000 的整数倍
  max-quality: 6
  check-interval-ticks: 97
# 只替换标准 4 级基酒门槛，不覆盖无门槛的原料及其他自定义门槛。
shaker:
  minimum-quality: 4
  minimum-ingredients: 3  # 允许 1~3；物理槽位上限仍是 3
  # 以下五个时间值需严格递增，最后一项不得超过 1200 tick。
  minimum-ticks: 19
  signature-start-ticks: 69
  recipe-start-ticks: 89
  recipe-end-ticks: 99
  auto-release-ticks: 111
  signature-duration-multiplier: 1.2
# 长臂每级交互距离增量（0~64）与总增量上限（-1 表示不额外限制）。
long-reach:
  per-level: 3.0
  maximum: -1
```

酒桶首次注液锁定该批容量、品质上限和检查间隔，旧批次未记录参数时按 4000 mB、6 级、97 tick 处理，清空后新批次使用新参数。禁用配方不把已装液体强制变醋。检查间隔允许 1..1200 tick，不是配方的发酵用时。雪克杯在一次摇制期间保留开始时的规则，`minimum-quality` 取 0..6，`signature-duration-multiplier` 取 0.1..10。
