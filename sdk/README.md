# Tickstage Mobs TypeScript SDK

用 Node.js 24 在本地生成插件可读的 `mobs.yml`。运行和测试均无需安装第三方依赖。服务端只读取 YAML。Node 执行本地 TypeScript 时拥有当前用户的系统权限，请只运行可信代码。

## 从仓库根目录运行

```sh
node --test sdk/*.test.ts
node sdk/example.ts ./demo-output
```

查看输出目录中的 `mobs.yml`。示例生成一个含两段生命阈值的独立模板，无 Skill 依赖，默认不自动刷怪。示例拒绝覆盖现有文件。正式使用前保留服务器已有配置，把需要的模板和刷怪点合并后再校验与重载。

## 编写定义

`defineMobs(catalog)` 检查输入并原样返回，便于保留字面量类型。`mobsYaml(catalog)` 在导出时再次检查并返回字符串。错误信息包含字段路径，数组下标从 0 开始。

将以下内容保存为本目录下的 `author.ts`，在仓库根目录执行 `node sdk/author.ts` 即可生成 `mobs.yml`。刷怪点的世界名、坐标、触发半径和上限需要按实际服务器调整。

```ts
import { writeFileSync } from "node:fs";
import { defineMobs, mobsYaml } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    "demo:watch": {
      entity: "HUSK",
      faction: "demo:ruins",
      assistRadius: 8,
      health: 50,
      sight: 16,
      leash: 24,
      weights: { approach: 1.2, melee: 1 },
      phases: [
        { id: "patrol" },
        { id: "pressure", threshold: 0.4, weights: { melee: 2 } },
      ],
    },
  },
  spawns: {
    gate: {
      mob: "demo:watch", world: "world", x: 10.5, y: 72, z: -5.5,
      activationRange: 24, limit: 1, respawnTicks: 400,
    },
  },
});
writeFileSync("mobs.yml", mobsYaml(catalog), { flag: "wx" });
```

## 字段规则

所有字段和类型见 [index.ts](index.ts)。没有配置的可选字段由服务器应用默认值。省略可选字段即可，不要传入 null 或 undefined。

| 字段 | 规则 |
|---|---|
| mobs | 至少一个模板。ID 由小写字母开头，允许小写字母、数字、点、下划线、连字符及一段可选命名空间，最长 96 个字符 |
| entity | ZOMBIE、HUSK、VINDICATOR、SKELETON、WITHER_SKELETON、BLAZE、GUARDIAN、DROWNED。移动模式须与实体匹配 |
| reach、sight、leash | 近战距离 ≤ 视野 ≤ 归位半径，单位为格 |
| awareness | 配置玩家选敌、敌对阵营、视野和相对巡逻路线，见[感知与巡逻](../docs/config.md#感知阵营选敌与巡逻) |
| faction、assistRadius | 阵营使用 ID 格式，支援半径为 0 到 128 的整数 |
| keepDistance、bossBar | 期望距离不超过视野，首领血条开关使用布尔值 |
| ai | 可选 melee、ranged、caster 或 guard。省略时沿用父模板，根模板省略时使用基础行为 |
| weights | 模板及阶段可配置 melee、cast、approach、retreat、wait，分别对应近战、施法、接近、后撤、等待。倍率为 0 到 10 的有限数，未使用预设时默认 1，0 禁用该候选。所有动作都不可用时仍会等待 |
| phases | 首段 threshold 为 1，之后严格递减且大于 0。每段 id 唯一，scale 为 0.25 到 4 的实体缩放倍率，默认 1 |
| combat | windupTicks、recoveryTicks 分别配置近战前后摇，整数 0 到 200，默认 0。spawnEffect 和 deathEffect 控制出生与死亡粒子，默认 false。详见[近战时序与控制](../docs/config.md#近战时序与控制) |
| skill、skillLevel、skillRange、target | 后三项需要同阶段提供已注册的 skill。目标为 enemy、point 或 self，须与 Skill 定义一致。距离不超过视野且至多 64 格 |
| drops | material 使用 Paper Material 名称，amount 为 1 到 64 的整数，chance 为 0 到 1 的概率 |
| spawns | 固定点或区域刷怪，填写 world、x、y、z 和同一份配置中的模板 ID |
| natural | 自然生成规则，填写 world、source 和已有模板 ID。每个世界的同一种来源实体只能对应一条规则 |

阶段按字段继承模板倍率。上例进入 pressure 后近战倍率为 2，接近倍率仍为 1.2。SDK 仅导出显式配置的字段，继承由服务端解析。倍率不改变射程和冷却等条件。

Node.js 直接运行会擦除类型标记，不会替你做静态类型检查。SDK 运行时验证字段、范围和引用。具体物品是否存在、堆叠上限、世界与技能服务是否可用，仍以 Paper 的实际校验或运行结果为准。

## AI 预设

模板继承先合并显式字段，再应用预设默认值。切换预设不会改写手动配置的参数。省略 `ai` 时 SDK 不会向 YAML 添加该字段。Studio 的“AI 预设”选择“不指定”或“继承模板”也会省略此字段。

| 预设 | 默认行为 |
|---|---|
| melee 近战 | 偏好接近和近战，攻击间隔 16 tick |
| ranged 远程 | 偏好后撤和施法，保持距离 6 格 |
| caster 施法 | 偏好施法，保持距离 4 格，失去视线后记忆 80 tick |
| guard 守卫 | 仇恨每秒衰减 2%，换目标倍率 1.6，失去视线后记忆 100 tick |

远程和施法预设的默认保持距离不超过视野。若配置了绕行，`movement.strafeRadius` 必须为 0 或至少达到 2 格及生效的保持距离。预设本身不添加技能，需施法时仍要配置阶段技能。

```ts
import { defineMobs } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    archer: { entity: "HUSK", ai: "ranged", phases: [{ id: "opening", skill: "ember_bolt" }] },
    close: { extends: "archer", keepDistance: 0, weights: { retreat: 0 } },
    mage: { extends: "archer", ai: "caster" },
  },
});
```

## 阶段技能池

单技能阶段可沿用 `skill`。需要多个候选时，使用 `skills` 数组，每个阶段 1 到 16 项，不能同时写阶段级 `skill`、`target`、`skillLevel`、`skillRange`。不同阶段可分别使用两种写法。

```ts
import type { Phase } from "./index.ts";

const phase: Phase = {
  id: "opening",
  skills: [
    { id: "opener", target: "enemy", minRange: 2, range: 10, intervalTicks: 80 },
    { id: "follow", target: "point", range: 10, priority: 10,
      after: "opener", windowTicks: 40, minHealth: 0.2, maxHealth: 1 },
  ],
};
```

将该阶段放到模板的 `phases` 中，并替换成服务器已注册、目标类型匹配的技能 ID。

| 候选字段 | 默认值与约束 |
|---|---|
| id | 必填，同阶段唯一 |
| level、target | 等级默认 1，整数 1 到 1000。目标默认 enemy，可选 point、self |
| minRange、range | 最小距离默认 0，不能大于最大距离。最大距离默认取 12 和 sight 的较小值，至少 0.1，不超过 64 和 sight |
| priority、intervalTicks | 优先级为 0 到 100 的整数，最小施放间隔为 0 到 72000 的整数，单位 tick。两者默认 0 |
| minHealth、maxHealth | 生命比例区间，默认 0 到 1，包含两端，允许相等 |
| after、windowTicks | 指定同阶段前置技能时必须填写 1 到 72000 的整数窗口，单位 tick。前置技能可以靠后声明，禁止循环或跨阶段引用。没有 after 时省略窗口 |

## 战术移动

怪物模板使用 `movement` 指定移动方式，阶段可用 `weights` 调整动作优先级。ZOMBIE、HUSK、VINDICATOR、SKELETON 和 WITHER_SKELETON 可使用默认的地面移动或显式指定飞行。BLAZE 必须设置 `mode: "fly"`。GUARDIAN 与 DROWNED 必须设置 `mode: "swim"`，只有这两种实体支持游泳。子模板重写 movement 时要重新指定所需模式。

```ts
import { defineMobs } from "./index.ts";

const airAndWater = defineMobs({
  mobs: {
    flyer: { entity: "BLAZE", movement: { mode: "fly", hoverHeight: 2.5 } },
    swimmer: { entity: "GUARDIAN", movement: { mode: "swim" } },
    diver: { extends: "swimmer", entity: "DROWNED" },
  },
});
```

| 字段 | 默认值 | 取值 |
|---|---|---|
| mode | ground | ground、fly 或 swim |
| hoverHeight | 0 | 悬停高度，0 到 8 格。仅 fly 可填写，其他模式请省略此字段 |
| strafeRadius | 0 | 绕行半径，0 关闭。启用时至少 2 格，不小于 keepDistance，且不超过 sight |
| switchTicks | 60 | 绕行换向周期，10 到 1200 的整数 |
| investigate | false | 失去视线后，在 loseSightTicks 宽限期内向最后可见位置搜索，布尔值 |
| repathTicks | 10 | 重新规划路径的间隔，5 到 100 的整数 |

### 联调示例

在仓库根目录执行 `node sdk/tactics.ts ./tactics-output`。该命令生成 `tactics-output/mobs.yml`，拒绝覆盖已有文件。模板 `demo:tactics` 需要服务器已加载 Tickstage Skill 及 `ember_bolt`、`frost_circle`。请先查看 [Skill 接入条件](../docs/skill.md)，在测试服合并模板并运行 `/tmobs validate` 和 `/tmobs reload`。

将怪物生成在距离可攻击玩家约 8 到 10 格的位置，用 `/tmobs trace <uuid>` 观察动作与施法结果。首阶段使用火矢，最小间隔 180 tick。霜冻法阵在火矢后的 60 tick 窗口内可选，目标是地面。两次起手之间可观察绕行，遮挡视线后可以检查最后可见位置的搜索行为。生命从 60 降至 24 或更低且仍存活时，进入仅近战的 pressure 阶段。

## 反应式行为树

在怪物模板设置可选的 `behavior`。没有正在执行的 routine 时，每次决策从根节点重新评估。行为树最多 64 个节点，根深度为 1，最大深度为 8。树没有选出可执行动作时，沿用原有评分结果。省略 `behavior` 可继续只用评分决策。

```ts
import type { Behavior } from "./index.ts";

const behavior: Behavior = {
  selector: [
    { sequence: [
      { event: "damaged" },
      { condition: { field: "health", op: "le", value: 0.4 } },
      { action: "retreat" },
    ] },
    { sequence: [
      { condition: { field: "distance", op: "le", value: 2 } },
      { action: "melee" },
    ] },
  ],
};
```

每个节点只能有一个键。根节点可用 `selector`、`sequence`、`action` 或 `routine`。

- `selector` 为非空列表，按顺序尝试分支，选择第一个可执行动作。每个分支与根节点采用相同规则。
- `sequence` 为非空列表，最后一项是动作、routine 或子树，之前各项只能是 `condition` 或 `event`，全部通过才会尝试最后一项。
- `condition` 包含 `field`、`op` 和有限数值 `value`。字段支持生命比例 `health`、目标距离 `distance`、战斗时长 `combatTicks`，也可以读取 `mob.*`、`combat.*`、`phase.*` 变量。变量名以小写字母开头，可包含小写字母、数字、点、下划线和连字符，最多 48 个字符。比较符 `lt`、`le`、`eq`、`ne`、`ge`、`gt` 分别代表小于、小于等于、等于、不等于、大于等于、大于。
- `event` 可选 `engage`、`damaged`、`phaseChange`、`targetChange` 或 `released`。
- `action` 可选 `melee`、`cast`、`approach`、`retreat` 或 `wait`。攻击和移动仍需满足当前距离、冷却等条件。上例要让后撤生效，模板需设置大于 0 的 `keepDistance`，且目标进入该距离。

## 模板继承与成长

在 `mobs` 中用 `extends` 引用同一份配置里的一个父模板。可以先声明子模板。根模板必须填写 `entity`，子模板可以继承或覆盖。根深度为 1，最多 16 层，不允许缺失引用或循环继承。

```ts
import { defineMobs } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    veteran: {
      extends: "guard",
      growth: { minLevel: 5, eliteChance: 0.2, eliteHealth: 1.5 },
    },
    guard: {
      entity: "HUSK",
      health: 40,
      damage: 4,
      growth: { minLevel: 1, maxLevel: 3, healthPerLevel: 2 },
    },
  },
});
```

子模板按顶层字段覆盖。设置 `growth`、`weights`、`movement`、`behavior`、`phases` 或 `drops` 会替换整个对应字段。上例中 veteran 继承基础生命 40 和基础伤害 4，固定为 5 级。由于替换了整个 growth，生命每级增量回到默认值 0，精英生命为 60。SDK 校验合并后的模板，导出时保留原始继承关系。

| growth 字段 | 默认值与范围 |
|---|---|
| minLevel、maxLevel | 整数 1 到 1000，最小等级默认 1，最大等级默认为最小等级，不能更小 |
| healthPerLevel、damagePerLevel | 每级生命和伤害增量，默认 0，范围 0 到 100 |
| eliteChance | 精英概率，默认 0，范围 0 到 1 |
| eliteHealth、eliteDamage | 精英生命和伤害倍率，默认 1，范围 1 到 10 |

属性按 `(基础值 + (等级 - 1) × 每级增量) × 倍率` 计算。普通个体倍率为 1。最终生命上限为 1024，伤害上限为 2048。

## 小队协作

模板中的可选 `squad` 按世界、阵营和小队 ID 隔离。使用默认的 neutral 阵营也能组队。继承时子模板一旦填写 squad，就会替换父模板的整个小队设置，必须重新填写 ID。

| 字段 | 默认值与规则 |
|---|---|
| id | 必填，格式与模板 ID 相同 |
| role | 默认 assault。leader 发布目标，assault 跟随集火，flank 集火并尝试侧翼绕行，guard 优先自身仇恨 |
| radius | 通信半径默认 24 格，范围 1 到 128 |
| ttlTicks | 目标消息有效期默认 30 tick，范围 5 到 200，必须为整数 |

在仓库根目录运行 `node sdk/squad.ts ./squad-output`，可生成四个同队模板。rush 是基础模板，lead、wing 和 sentry 分别继承它并设置角色。队长固定 2 级，基础生命 60，每级增加 10，初始生命应为 70。

将模板合并到测试服配置后，先校验并重载。将四只怪物放在同一世界且互距小于 24 格的位置，安排两名可攻击玩家，分别观察 `/tmobs trace <uuid>` 中的目标与仇恨。示例通过 `behavior: { action: "wait" }` 让怪物原地选敌，方便核对目标共享。要观察实际侧翼运动，先移除 rush 的等待行为，再重新生成实例。

## 区域、波次与自然生成

`spawns` 和 `natural` 都是可选的顶层映射。下面的例子在固定高度的水平圆内每波最多生成 3 个守卫，另为指定世界自然生成的僵尸配置一条替换规则。使用前请按实际世界修改坐标和世界名。

```ts
import { defineMobs } from "./index.ts";

const catalog = defineMobs({
  mobs: { guard: { entity: "HUSK" } },
  spawns: {
    gate: {
      world: "world", x: 10.5, y: 72, z: -5.5, mob: "guard",
      radius: 6, waveSize: 3, limit: 8, respawnTicks: 200,
    },
  },
  natural: {
    patrol: { world: "world", source: "ZOMBIE", mob: "guard", chance: 0.1, limit: 16 },
  },
});
```

- `spawns.*.radius` 为 0 到 64 格的水平半径。默认 0，沿用原坐标。大于 0 时 X、Z 在圆内变化，默认保持 Y 固定。玩家激活距离由 `activationRange` 单独控制。
- `spawns.*.searchHeight` 是 0 到 8 的整数，默认 0。填写正数可在指定高度上下搜索落点。
- `spawns.*.conditions` 可限制时间、天气、亮度、玩家人数和生物群系。条件以刷怪中心为准。可用值及示例见[高度搜索与生成条件](../docs/config.md#高度搜索与生成条件)。
- `spawns.*.waveSize` 默认为 1，是 1 到该点 `limit` 的整数。该点存活上限 `limit` 默认 1，配置多只一波时需同时提高上限。实际生成数还受剩余名额和有效位置限制。
- `natural` 的每个键使用模板 ID 的命名规则。每条规则必须提供非空世界名、来源实体 `source` 和模板引用 `mob`。来源支持上表 entity 列出的八种实体。移动模式由替换后的模板决定。世界名区分大小写，重复的世界和来源组合会被拒绝。
- `natural.*.chance` 为 0 到 1 的概率，默认 1。每条规则的 `limit` 为 1 到 128 的整数，默认 16。自然生成和固定点可以引用同一个已定义的模板。

## 个人奖励和保底

在顶层 `lootTables` 定义奖励表，由模板的 `rewards.table` 引用。个人奖励可以与原有 `drops` 共存。继承时只要子模板重写了 rewards，就要重新填写 table。

```ts
import { defineMobs } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    prize: {
      entity: "HUSK", health: 20, behavior: { action: "wait" },
      rewards: { table: "patrol", minShare: 0.2 },
    },
  },
  lootTables: {
    patrol: [
      { id: "emerald", material: "EMERALD", amount: 1, chance: 1 },
      { id: "diamond", material: "DIAMOND", amount: 1, chance: 0, pity: 2 },
    ],
  },
});
```

每张表包含 1 到 64 条奖励，表名和条目 ID 遵循模板 ID 的规则。每条奖励必须提供表内唯一的 `id` 和物品 `material`。数量 `amount` 默认为 1，接受 1 到 64 的整数，还要符合物品的堆叠限制。概率 `chance` 默认为 1，范围 0 到 1。

- `minShare` 是最低贡献比例，范围 0 到 1，默认 0。达到阈值的参与者还需在结算半径 `radius` 内，默认 48 格，范围 1 到 256 格。
- `pity` 是 0 到 10000 的整数，默认 0，关闭保底。设为 2 时，若第一次符合资格但未获得该条奖励，下一次符合资格时必得。计数按玩家、表名和条目 ID 区分，获得后重置。

运行 `node sdk/rewards.ts ./rewards-output` 生成示例。测试服上选取没有该表历史计数的两名玩家，让两人各贡献一半伤害并保持在范围内。连续击杀两只 prize 时，每人每次应得到 1 个绿宝石，第二次还会得到 1 个钻石。另测贡献低于 20% 的玩家，应当跳过其个人奖励。

## 可选模型与动画

在模板中设置 `model` 即可引用 ModelEngine 模型。未安装 ModelEngine 或找不到对应模型时，怪物使用原版实体外观。SDK 仅校验字段格式，模型文件和动画名称需与服务器资源匹配。

```ts
import { defineMobs } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    guard: {
      entity: "HUSK",
      model: {
        id: "ruins_guard",
        yawOffset: 90,
        animations: {
          spawn: "Appear", windup: "Prepare",
          idle: "Idle", walk: "Walk", melee: "Attack.A",
          cast: "Spell", hurt: "Hit", phaseChange: "Rage",
        },
      },
    },
  },
});
```

- `model.id` 必填，长度为 1 到 96 个字符。首字符为小写英文字母、数字或下划线，后面还允许点和连字符。不能带命名空间冒号。
- `model.yawOffset` 为可选的水平朝向修正角，单位为度，范围为 -180 到 180，支持小数。默认 0 保留原生朝向。若模型制作时的正面与实体方向相反，可设为 180。
- `model.animations` 可省略，也可只填写需要的动作。允许的键为 `spawn`、`windup`、`idle`、`walk`、`melee`、`cast`、`hurt` 和 `phaseChange`，分别对应出生、近战前摇、待机、移动、近战、施法、受伤和阶段变化。值允许大小写英文字母、数字、下划线、点和连字符，长度 1 到 96。
- 子模板重写 `model` 时整段替换，仍须填写模型 ID。

## 事件规则与变量写入

在模板上添加 `rules` 即可让事件更新变量，再通过行为树读取。未配置规则时可省略整个字段。子模板填写 rules 时会替换父模板的整份规则列表。

```ts
import { defineMobs } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    sentinel: {
      entity: "HUSK",
      keepDistance: 2,
      rules: [
        { event: "damaged", actions: [{ op: "add", key: "combat.hits", value: 1 }] },
        {
          event: "pulse",
          conditions: [{ field: "combat.hits", op: "ge", value: 3 }],
          actions: [
            { op: "set", key: "phase.alert", value: 1 },
            { op: "set", key: "combat.hits", value: 0 },
          ],
          cooldownTicks: 40,
        },
      ],
      behavior: { sequence: [
        { condition: { field: "phase.alert", op: "eq", value: 1 } },
        { action: "retreat" },
      ] },
    },
  },
});
```

每个模板可配置 1 到 32 条规则。上例按受伤事件累加计数，达到 3 后将当前阶段标记为警戒并清零计数。目标过近时，行为树可以据此优先后撤。

| 字段 | 规则 |
|---|---|
| event | 必填。可用 engage、damaged、phaseChange、targetChange、released，以及仅供规则使用的 pulse。每次能看到战斗目标并执行决策时触发 pulse |
| conditions | 可选，填写时为 1 到 8 项。每项直接填写行为树条件的 field、op、value，须全部满足 |
| actions | 必填，1 到 8 项。每项都要设置 op、key 和有限数字 value。set 赋值，add 加上该值，multiply 乘以该值 |
| cooldownTicks | 规则冷却，默认 0，允许 0 到 72000 的整数 |

写入键必须使用 `mob.`、`combat.` 或 `phase.` 前缀。其后是 1 到 48 个字符的变量名，首字符为小写英文字母，其余可以是小写英文字母、数字、下划线、点或连字符。生命比例、距离和战斗时长只用于条件判断。作用域分别对应当前实体、当前战斗和当前阶段。

## 首领生命池、护盾与狂暴

模板的 `boss` 配置首领战斗规则，`bossBar` 单独控制血条显示。子模板重写 boss 时替换整个映射。省略 pool 的首领拥有独立生命值。同一世界且 pool 相同的首领共享生命比例，护盾各自独立。例如两只首领的生命上限分别为 100 和 200，共享比例降至 70% 后，生命值分别为 70 和 140。

| boss 字段 | 默认值与规则 |
|---|---|
| pool | 可选，生命池 ID 与模板 ID 的格式一致。独立首领请直接省略 |
| shield | 每个实例的护盾值，默认 0，范围 0 到 1024 |
| enrageTicks | 开战到狂暴的等待时间，整数 0 到 72000，默认 0，关闭狂暴 |
| enrageDamage | 狂暴伤害倍率，默认 1.5，范围 1 到 10 |
| enrageSpeed | 狂暴速度倍率，默认 1.2，范围 1 到 3 |
| wipeTicks | 团灭重置等待时间，默认 100，整数 5 到 72000 |

运行 `node sdk/boss.ts ./boss-output` 生成示例。在测试服合并模板并校验重载后，同一世界生成两只 `twin`。每只都有 100 点生命和 10 点护盾，生命池名为 `twins`。先检查一只受到伤害时另一只的护盾是否保持不变，再检查破盾后的生命同步。该示例固定等待，便于观察共享生命和状态变化。测试狂暴后的移动速度和伤害时请先移除等待行为，并重新生成实例。

## 决策频率与负载测试

模板的 `cadence` 控制待机与休眠时的决策间隔，单位为服务器 tick。省略的值由服务端使用最终模板计算。

| 字段 | 默认值与范围 |
|---|---|
| idleTicks | 待机间隔，默认 15，整数 5 到 100 |
| sleepTicks | 休眠间隔，默认取 60 与 idleTicks 的较大值，不得低于 idleTicks，最大 400，须为整数 |
| sleepRadius | 休眠半径，默认等于 leash，不得低于 sight，最大 256 格 |

仅在隔离的超平坦测试服使用 `node sdk/load.ts ./load-output` 生成的配置。请先确认世界名为 world，地面站立高度为 Y = -60。在中心 (0.5, -60, 0.5) 周围，配置按半径 13、15、17、19 格每圈放置 32 个刷怪点。每点上限 1 只，激活半径 48 格，刷新间隔 72000 tick。

模板 probe 设置为原地等待，待机间隔 15 tick，休眠间隔 60 tick，休眠半径 30 格。站在中心触发生成后，用 `/tmobs performance` 核对活跃数量，再改变玩家距离，保持相关区块加载，对比决策频率。这个场景覆盖选敌和调度，不代表真实追击、寻路或施法的成本。

## 全局决策预算与混战测试

在根节点用 `budget` 设置每个服务器 tick 的决策预算。省略的字段使用服务器默认值。预算控制插件的决策调度，无法限制整台服务器的 tick 耗时。

| 字段 | 默认值与范围 |
|---|---|
| maxDecisions | 每刻最多处理 128 次决策，可设为 1 到 512 的整数 |
| maxMicros | 每刻时间预算默认 4000 微秒，可设为 0 到 50000 的整数。0 仅关闭时间限制，决策次数限制仍生效 |

仅在隔离的超平坦测试服运行 `node sdk/battle.ts ./battle-output` 生成混战配置。使用前确认世界名为 world，地面站立高度为 Y = -60，并按 [Skill 接入条件](../docs/skill.md) 配置敌怪施法和 `ember_bolt`。建议将场景与原地等待测试分开运行。

在 (0.5, -60, 0.5) 周围分布 64 个固定点，点名从 battle_0 到 battle_63，激活半径 48 格，刷新间隔 72000 tick。半径 14 格的内圈有 32 个近战单位，基础伤害为 1。半径 18 格的外圈有 32 个远程单位，保持距离为 6 格，绕行半径为 10 格，技能射程 20 格，最小施放间隔 30 tick。两组的警戒距离均为 24 格，归位半径均为 36 格。

站在中心激活刷怪点，用 `/tmobs performance` 确认活跃数量，分别检查近战和远程实例的 `/tmobs trace <uuid>`，确认发生移动、攻击与施法后再采集数据。示例使用默认预算，可在同一场景中调整预算并对照调度表现。

## 多轨动作编排

行为树中允许填写 `action` 的位置也可以填写 `routine`，包括根节点、选择器分支和序列末项。下例在进入战斗时启动两个独立计时的轨道。

```ts
import type { Behavior } from "./index.ts";

const behavior: Behavior = {
  sequence: [
    { event: "engage" },
    { routine: {
      interruptOnDamage: true,
      parallel: [
        { repeat: 2, steps: [{ delayTicks: 20, action: "approach" }] },
        { steps: [{ delayTicks: 30, action: "wait" }] },
      ],
    } },
  ],
};
```

- `interruptOnDamage` 默认 true，控制受伤时是否中断编排。
- `parallel` 必填，包含 1 到 4 个轨道。每个轨道的 `repeat` 是 1 到 16 的整数，默认 1，表示整组步骤执行的总次数。
- 每个轨道的 `steps` 必填，包含 1 到 16 项。步骤必须给出 `action`，可选 melee、cast、approach、retreat 或 wait。`delayTicks` 是 0 到 1200 的整数，默认 0。
- 每个轨道从启动时或本轨上一步行动时开始计时。轨道同时计时，决策按轮转顺序最多选择一个合法动作。未到期时等待，不可用的动作跳过。

运行 `node sdk/routine.ts ./routine-output` 生成 80 点生命的 patrol 模板。进战后若目标始终在近战范围外且没有受到伤害，第一轨在等待 20 tick 后请求接近，第二轨在等待 30 tick 后请求等待。第一轨第二次请求接近的时间从本轨第一次行动起再计算 20 tick。实际执行时点由服务器决策频率和动作可用性决定。

## 区域、属性与额外个人奖励

在模板的 `integrations` 中声明需要的区域和属性服务。两项可分别省略。服务 ID 遵循模板 ID 规则，最长 96 个字符。区域服务可填写 `worldguard` 或其他已注册服务 ID。属性服务填写已注册服务 ID。

```ts
import { defineMobs } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    guard: {
      entity: "HUSK",
      integrations: { region: "worldguard", attributes: "rpg:stats" },
      rewards: { table: "patrol", money: 12.5, customItem: "custom:token", customAmount: 2 },
    },
  },
  lootTables: { patrol: [{ id: "base", material: "EMERALD" }] },
});
```

| rewards 字段 | 规则 |
|---|---|
| table | 仍须引用已定义的奖励表 |
| money | 省略时不发货币。显式填写时必须为正数，最多 1,000,000,000，允许小数 |
| customItem | 带命名空间的小写 ID，例如 custom:token。冒号两侧均以小写英文字母开头，含冒号总长最多 96 |
| customAmount | 配置 customItem 才可填写，默认 1，整数 1 到 64 |

子模板重写 integrations 或 rewards 时分别整段替换。SDK 校验格式与表引用，服务是否可用由服务器检查。模板所需的区域、属性、经济或自定义物品服务缺失时，服务器拒绝生成该模板。示例中的服务与物品 ID 请替换为当前服务器实际提供的 ID。
