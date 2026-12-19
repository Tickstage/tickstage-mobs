# 配置模板与刷怪点

编辑插件数据目录中的 `mobs.yml`。首次启动会复制[内置示例](../src/main/resources/mobs.yml)，其中只有 `guard` 模板，自动刷怪默认关闭。

1. 使用 UTF-8 保存。运行 `/tmobs validate` 检查文件，确认 `unavailable=[]`。校验不会发布新配置。
2. 运行 `/tmobs reload` 发布。文件存在格式或引用错误时保留上一次成功的配置。已经生成的怪物仍使用生成时的模板。
3. 在游戏内运行 `/tmobs spawn guard`，在控制台则指定已加载的位置，例如 `tmobs spawn guard world 100.5 65 100.5`。使用返回的 UUID 执行 `/tmobs trace <uuid>` 查看决策。

## 模板

根节点必须包含非空的 `mobs` 映射。以下完整文件只声明一只基础近战怪物的模板，不需要安装 Skill。

```yaml
mobs:
  guard:
    entity: HUSK
```

模板、阶段、阵营、技能、刷怪点 ID 均以小写字母开头，允许小写字母、数字、下划线、点与连字符。允许添加同样格式的命名空间，如 `ruins:guard`，总长不超过 96。YAML 保留字用引号包围，例如 `"on"`。不允许重复键、未知字段、锚点或空值。省略可选项即可使用默认值。距离以格计，时间以服务器 tick 计。

| 字段 | 默认值 | 约束与用途 |
|---|---|---|
| extends | 省略 | 单个父模板 ID |
| growth | 省略 | 生成时确定等级、精英状态、最大生命与近战伤害 |
| entity | 继承后必填 | ZOMBIE、HUSK、VINDICATOR、SKELETON、WITHER_SKELETON、BLAZE、GUARDIAN、DROWNED |
| integrations | 省略 | 外部区域保护和属性服务 |
| model | 省略 | ModelEngine 模型 ID 和动作映射 |
| name | 模板 ID | 非空显示名，支持 `{level}` 和 `{elite}` |
| health | 20 | 最大生命，0.1–1024 |
| speed | 1 | 导航速度倍率，0.05–5 |
| damage | 4 | 基础近战伤害，0–2048 |
| combat | 省略 | 近战前后摇、出生和死亡粒子 |
| reach | 2.5 | 近战距离，0.1–16 |
| attackTicks | 20 | 近战最小间隔，整数 1–72000 |
| sight | 18 | 感知半径，reach 至 128 |
| awareness | 见下表 | 玩家与阵营选敌、视野角度、近距离感知与相对巡逻点 |
| leash | 32 与 sight 的较大值 | 归位半径，sight 至 256 |
| cadence | 见下表 | 待机决策间隔和远距离降频范围 |
| loseSightTicks | 60 | 失去视线后的宽限时间，整数 0–72000 |
| threatDecay | 0.05 | 每 20 tick 衰减的仇恨比例，0–1 |
| switchRatio | 1.25 | 换目标所需的仇恨倍率，1–100 |
| faction | neutral | 阵营 ID，neutral 不主动分享仇恨 |
| squad | 省略 | 可选小队及角色配置 |
| assistRadius | 0 | 同阵营协助半径，整数 0–128。0 关闭主动分享，非零时向附近同阵营友军分享一半新增仇恨 |
| keepDistance | 0 | 主动后撤的距离阈值，0 至 sight，0 关闭后撤 |
| movement | 见下表 | 地面、飞行和游泳模式，战斗侧移、搜索与寻路间隔 |
| bossBar | false | 是否显示首领血条，布尔值 |
| boss | 省略 | 可选首领机制，配置共享生命、独立护盾、狂暴和整组重置 |
| weights | 各项 1 | 动作评分倍率，阶段可以逐项覆盖 |
| rules | 省略 | 战斗事件触发的变量写入规则，可单独使用或为行为树提供条件 |
| behavior | 省略 | 可选反应式行为树，未选中动作时沿用评分结果 |
| phases | 单个 default 阶段 | 非空列表，按生命阈值降序 |
| drops | 空列表 | 独立概率掉落，替换原版掉落并清零经验 |
| rewards | 省略 | 个人奖励表、最低贡献比例和结算半径 |

## 模板继承与等级成长

`extends` 引用同一文件中的父模板，允许先写子模板。每个模板最多指定一个父模板，根模板深度为 1，整条继承链最多 16 层。缺少父模板、循环继承或展开后字段不合法都会导致校验失败。父模板本身也要能独立生成。

子模板按顶层字段继承。对子模板显式填写的 `growth`、`weights`、`movement`、`behavior`、`phases` 和 `drops` 等嵌套字段，整段替换父模板配置。先合并显式值，再应用默认值。未显式指定名称的继承链中，每个模板以自己的 ID 为默认名称。

```yaml
mobs:
  veteran:
    extends: guard
    name: "{elite}资深守卫 Lv.{level}"
    growth:
      minLevel: 3
      healthPerLevel: 5
      damagePerLevel: 1
      eliteChance: 0.2
      eliteHealth: 1.5
      eliteDamage: 2
  guard:
    entity: HUSK
    health: 40
    damage: 4
```

`{level}` 显示实例等级，`{elite}` 在精英名称中显示 ★，普通个体显示空串。用 `/tmobs inspect <uuid>` 查看 `Traits` 中的等级 `level`、精英标记 `elite`、最大生命 `maxHealth` 和基础近战伤害 `meleeDamage`。

上例的资深守卫固定为 3 级。普通个体有 50 点最大生命和 6 点基础近战伤害，20% 概率生成精英个体，分别提高到 75 和 12。生成后等级与精英身份保持不变，脱战重置不重新抽取。

| growth 字段 | 默认值 | 约束 |
|---|---|---|
| minLevel、maxLevel | 1、minLevel | 1 至 1000 的整数，最大等级不得低于最小等级。等概率抽取，包含两端 |
| healthPerLevel、damagePerLevel | 0 | 每升一级增加的生命、近战伤害，范围 0 至 100 |
| eliteChance | 0 | 精英概率，范围 0 至 1 |
| eliteHealth、eliteDamage | 1 | 精英生命与近战伤害倍率，范围 1 至 10 |

最终数值按 `(基础值 + (等级 - 1) × 每级增量) × 倍率` 计算。普通个体倍率为 1。生命上限为 1024，近战伤害上限为 2048。技能等级仍由阶段的技能配置决定。

## 可选外部服务

在模板内填写 `integrations` 按 ID 请求区域保护或属性服务。两项均可单独配置。指定后须确保服务器已经提供相应服务。服务 ID 采用模板 ID 的格式，最长 96 个字符。省略不使用的项目。若子模板需要清除父模板的这两项依赖，可以填写 `integrations: {}`。

```yaml
mobs:
  guard:
    entity: HUSK
    integrations:
      region: worldguard
      attributes: "custom:stats"
```

- `region` 使用 `worldguard` 或其他可用区域服务 ID。区域保护用于检查生成和选敌。
- `attributes` 指定属性服务。示例中的 `custom:stats` 需替换为服务器实际提供的 ID。

## 可选模型与动画

模板可用 `model` 引用服务器已导入的 ModelEngine 模型。请将下例的模型 ID 和动画名替换为实际资源中的名称，并确保客户端已加载匹配的资源包。省略 `model`、未安装 ModelEngine 或找不到模型时，怪物使用原版外观。配置校验检查字段格式，模型是否存在需要在服务器上确认。

```yaml
mobs:
  guard:
    entity: HUSK
    model:
      id: ruins_guard
      yawOffset: 180  # 模型正面与实际前进方向相反时使用
      animations:
        spawn: Appear
        windup: Prepare
        idle: Idle
        walk: Walk
        melee: Attack
        cast: Cast
        hurt: Hit
        phaseChange: Enrage
```

- `model.id` 必填，长度 1–96。首字符允许小写英文字母、数字、下划线，后续还可使用点与连字符。纯数字 ID 须用引号包围。
- `model.yawOffset` 按度设置水平朝向偏移，允许 -180 至 180，支持小数。默认 0，保留 ModelEngine 原生朝向。非零时由 Mobs 控制模型的水平朝向。若模型已朝向正确，省略此项即可。
- `model.animations` 可省略或仅配置部分动作。键只允许 `spawn`（出生）、`windup`（近战前摇）、`idle`（待机）、`walk`（移动）、`melee`（近战）、`cast`（施法）、`hurt`（受伤）、`phaseChange`（转阶段）。动画名由 1–96 个大小写英文字母、数字、下划线、点或连字符组成。
- 子模板若填写 `model` 会整段覆盖父模板的模型及动作映射，需重新指定 `id`。

## 小队协作

同世界、同阵营且 `squad.id` 相同的成员可以共享小队目标。使用默认阵营 `neutral` 也能组队。小队协作无需打开 `assistRadius`。省略 `squad` 时不加入小队。继承模板后若修改小队角色，要重新写出完整的 `squad` 配置。

```yaml
mobs:
  captain:
    entity: HUSK
    squad: {id: ruins, role: leader, radius: 24, ttlTicks: 30}
  soldier:
    extends: captain
    squad: {id: ruins}
  scout:
    extends: captain
    squad: {id: ruins, role: flank}
  sentry:
    extends: captain
    squad: {id: ruins, role: guard}
```

| squad 字段 | 默认值 | 约束与行为 |
|---|---|---|
| id | 必填 | 小队 ID，格式与模板 ID 相同 |
| role | assault | leader 发布目标，assault 集火，flank 集火并尝试侧翼绕行，guard 优先响应自身仇恨 |
| radius | 24 | 小队协作半径，1 至 128 格 |
| ttlTicks | 30 | 小队目标有效期，整数 5 至 200 tick |

以接收者的 radius 筛选指挥，按距离选择最近的一条可用指令，同距按指挥 UUID 排序。目标必须在接收者自己的感知范围内并且可见。指挥持续看见目标时刷新指令，失去视线后旧指令至多保留 ttlTicks，归位、移除或卸载时清除。跟随指令不会给队员增加仇恨。指令失效后重新按当地威胁和距离选敌。

侧翼在新指令下的头 20 tick 内，仅在选择接近且尚未贴近时尝试弧线靠近。显式 wait 会禁止移动。护卫存在可见的正仇恨目标时优先自主选择。查看 `/tmobs trace` 中的 focus、directed、motion 可区分收到指令、实际采纳和移动方式。`/tmobs performance` 的 orders 显示当前存储的指令数。

## 首领机制

`bossBar` 单独控制血条显示。省略 `boss` 时使用普通怪物机制。`boss: {}` 则启用独立首领的默认设置。若需要联动多只首领，请给它们设置相同的 `boss.pool`。

```yaml
mobs:
  keeper:
    entity: HUSK
    health: 100
    leash: 30
    bossBar: true
    boss:
      pool: ruins:gate
      shield: 20
      enrageTicks: 1200
      enrageDamage: 1.5
      enrageSpeed: 1.2
      wipeTicks: 100
  sentinel:
    extends: keeper
    health: 200
```

同一世界中，所有存活且使用相同池 ID 的首领同步剩余生命比例。不同场次若需隔离，请使用不同的池 ID。每只首领的护盾单独消耗。上例中，若 keeper 护盾耗尽后实际损失 10 点生命，整组生命比例从 100% 降至 90%。此时 keeper 剩余 90 点，sentinel 剩余 180 点，sentinel 的护盾不受影响。

| boss 字段 | 默认值 | 约束与用途 |
|---|---|---|
| pool | 省略 | 使用模板 ID 格式。省略时每只首领独立，不能填空字符串 |
| shield | 0 | 每只首领的初始护盾，0–1024 |
| enrageTicks | 0 | 从战斗开始到狂暴的时间，整数 0–72000 tick，0 禁用 |
| enrageDamage | 1.5 | 狂暴时的近战伤害倍率，1–10 |
| enrageSpeed | 1.2 | 狂暴时的移动速度倍率，1–3 |
| wipeTicks | 100 | 整组连续无人后重置的等待时间，整数 5–72000 tick |

战斗中，每个成员都以自己的出生点和 `leash` 半径检查玩家。只要有合格玩家仍在任一成员的范围内，就不会触发整组重置。全部离开并持续达到 `wipeTicks` 后，整组恢复。建议同一池内将 `wipeTicks` 配成相同值。

## 全服 AI 决策预算

可选的 `budget` 放在文件根节点，与 `mobs` 同级。所有受管怪物共用每个服务器 tick 的决策预算。

```yaml
budget:
  maxDecisions: 128
  maxMicros: 4000
mobs:
  guard:
    entity: HUSK
```

| budget 字段 | 默认值 | 约束与用途 |
|---|---|---|
| maxDecisions | 128 | 每 tick 最多执行的 AI 决策数，整数 1–512 |
| maxMicros | 4000 | 每 tick 的决策耗时预算，单位微秒，整数 0–50000。设为 0 只关闭耗时限制，次数限制仍生效 |

达到任一限制后，其余待执行决策顺延，清理工作不计入预算。默认的 4000 微秒等于 4 毫秒。正在执行的单次决策会完成，实际耗时可能超过该值。此预算只约束 AI 决策，服务器整刻耗时还取决于实体物理、世界更新和其他插件。

## 待机决策频率

怪物在战斗和归位期间每 5 tick 安排一次决策，实际执行时间受全服决策预算影响。待机时，若 `sleepRadius` 范围内有玩家，使用 `idleTicks` 间隔。远处的怪物使用 `sleepTicks` 间隔以减少计算。受伤会立即唤醒怪物，玩家靠近时也有额外探测。`sleepRadius` 只影响调度，主动感知距离由 `sight` 决定。

```yaml
mobs:
  guard:
    entity: HUSK
    sight: 18
    leash: 32
    cadence:
      idleTicks: 15
      sleepTicks: 60
      sleepRadius: 32
```

| cadence 字段 | 默认值 | 范围 |
|---|---|---|
| idleTicks | 15 | 整数 5–100 tick |
| sleepTicks | 60 与 idleTicks 的较大值 | 整数，介于 idleTicks 与 400 tick 之间 |
| sleepRadius | leash | sight 至 256 格 |

希望待机也按战斗频率决策时，可将 `idleTicks` 和 `sleepTicks` 同时设为 5。

## 感知、阵营选敌与巡逻

模板可通过 `awareness` 调整选敌范围并设置巡逻路线。省略时保留默认的玩家选敌，不主动搜索其他阵营。子模板重写 awareness 时整段替换，约束按合并后的 faction、sight 和 leash 校验。

| awareness 字段 | 默认值 | 约束与用途 |
|---|---|---|
| players | true | 是否将玩家纳入选敌范围 |
| enemies | 省略 | 1 到 16 个不重复的敌对阵营 ID，不可包含自身阵营。只匹配 Tickstage Mobs 管理的其他怪物 |
| fov | 360 | 视野角度，1 到 360 度 |
| hearing | 0 | 近距离感知半径，0 到 sight。范围内可以发现身后目标，但仍要通过视线遮挡检查 |
| patrol | 省略 | 1 到 16 个相对于出生位置的水平偏移点。每点填写 x 和 z，分别在 -128 到 128 之间，水平距离不得超过 leash |
| pauseTicks | 20 | 巡逻点停留时间，0 到 1200 的整数 |

下例中，scout 不攻击玩家，只把受管的蓝方成员列为敌人。它在出生点与 X 正方向 5 格处巡逻，视野角为 120 度。身后 3 格内的蓝方成员若未被挡住，也能被发现。阵营敌对关系由各模板单独声明，rival 未配置反向敌对。

```yaml
mobs:
  scout:
    entity: HUSK
    faction: red
    awareness:
      players: false
      enemies: [blue]
      fov: 120
      hearing: 3
      patrol:
        - {x: 5, z: 0}
        - {x: 0, z: 0}
      pauseTicks: 20
  neutral:
    entity: HUSK
    faction: red
    awareness: {players: false}
  rival:
    entity: HUSK
    faction: blue
    health: 80
    awareness: {players: false}
```

`players: false` 仅影响选敌。固定刷怪点的玩家激活条件仍然生效。省略 enemies 或 patrol 表示不使用对应功能，请勿填写空列表。

## 近战时序与控制

把以下字段放在怪物模板内，与 `entity` 同级。省略 `combat` 时近战前后摇为 0，出生和死亡粒子均关闭。

```yaml
combat:
  windupTicks: 10
  recoveryTicks: 5
  spawnEffect: true
  deathEffect: true
```

| combat 字段 | 默认值 | 规则 |
|---|---|---|
| windupTicks | 0 | 近战命中前等待时间，整数 0–200 tick |
| recoveryTicks | 0 | 近战攻击后恢复时间，整数 0–200 tick |
| spawnEffect | false | 生成时播放粒子，布尔值 |
| deathEffect | false | 死亡时播放粒子，布尔值 |

只有近战触发这里的前后摇。前后摇期间怪物不会自主移动或施法。切换目标、丢失视线、进入新阶段或被眩晕会取消前摇。命中前会再次检查攻击距离。结算按决策节拍处理，因此实际执行时点可能晚于配置的等待时间。模型可额外使用 `spawn` 和 `windup` 动画。

通过 `/tmobs list` 获取实例 UUID。执行 `/tmobs control <uuid> <stun|root|silence|unstoppable> <1..1200>` 设置控制效果，最后一项是持续 tick 数。执行 `/tmobs control <uuid> clear` 清除控制。下表命令示例中的 `<uuid>` 请替换为实际实例 UUID。

| 命令示例 | 效果 |
|---|---|
| `/tmobs control <uuid> stun 40` | 眩晕，阻断战斗并取消近战前摇 |
| `/tmobs control <uuid> root 40` | 定身，仅禁止自主移动 |
| `/tmobs control <uuid> silence 40` | 沉默，阻断施法 |
| `/tmobs control <uuid> unstoppable 40` | 霸体，清除并免疫以上三种控制 |

施加控制不会撤回已经释放的技能。

## 战斗移动

将 `movement` 放在模板内，与 `entity` 同级。保留默认值时关闭侧移和搜索。

```yaml
mobs:
  guard:
    entity: HUSK
    sight: 18
    keepDistance: 4
    loseSightTicks: 60
    movement:
      strafeRadius: 6
      switchTicks: 60
      investigate: true
      repathTicks: 10
```

| 字段 | 默认值 | 约束与用途 |
|---|---|---|
| mode | ground | 移动模式，可选 ground、fly、swim，需与实体类型对应 |
| hoverHeight | 0 | 仅 fly 可设置，范围 0–8 格。追击时将导航目标的 Y 坐标提高指定高度 |
| strafeRadius | 0 | 侧移半径，0 关闭。启用时至少 2 格，不小于 keepDistance 且不大于 sight |
| switchTicks | 60 | 侧移换向间隔，整数 10–1200 tick |
| investigate | false | 布尔值。开启后在 loseSightTicks 宽限期内向目标最后可见的位置搜索 |
| repathTicks | 10 | 重新寻路间隔，整数 5–100 tick |

ZOMBIE、HUSK、VINDICATOR、SKELETON、WITHER_SKELETON 可选择地面或飞行模式。BLAZE 必须配置 `fly`，GUARDIAN 和 DROWNED 必须配置 `swim`。更换子模板实体时，请核对继承后的移动模式。子模板显式填写 `movement` 会替换整个区块。

```yaml
mobs:
  watcher:
    entity: BLAZE
    movement: {mode: fly, hoverHeight: 1.5}
  diver:
    entity: GUARDIAN
    movement: {mode: swim}
```

游泳实体只接受水内出生位置。飞行实体可以悬浮，攻击距离仍按真实三维距离计算。悬浮高度若超过近战距离，可能使实体无法命中地面目标。

侧移需在阶段内配置可用射程及非零施法倍率。进入射程且不远于侧移半径加 3 格，处于等待或接近动作时可绕行。真正施法和近战时暂停绕行。纯近战阶段继续接近目标。侧移和后撤每次最多尝试三条路径，检查落脚点、活动范围与常见危险方块。遇到阻挡会尝试备选路线，找不到路径则停下并延迟重试。

在 `/tmobs trace` 中，action 为战斗决策，motion 为导航请求。WAIT 期间仍可能侧移或搜索。destination 是最近提交的目的地，不能据此断定已到达。blocked 统计整轮没有成功提交路径的次数。

## 动作评分倍率

模板和阶段均可填写 `weights`。每个值在 0 至 10 之间，乘以该动作的基础评分。可选键为 `melee`（近战）、`cast`（施法）、`approach`（接近）、`retreat`（后撤）和 `wait`（等待）。倍率为 0 会禁用对应候选。距离、视线和冷却等限制仍然生效。没有可用动作时仍会等待。归位由生命周期决定。

模板未填的倍率默认为 1。每个阶段独立继承模板的值。下例在生命降至 40% 时提高近战评分，恢复模板的接近倍率和默认等待倍率。

```yaml
mobs:
  guard:
    entity: HUSK
    weights: {approach: 1.2}
    phases:
      - id: opening
        weights: {approach: 0.9, wait: 0.5}
      - id: pressure
        threshold: 0.4
        weights: {melee: 2}
```

## 反应式行为树

在模板内添加 `behavior` 可以优先处理特定情况。没有正在执行的多步编排时，每次可决策且能看见当前目标都会从根重新判断。树没有选中合法动作时，使用原来的评分结果。树不会越过归位、视线、技能冷却等限制。

下例在受伤且生命降至 40% 或更低时，优先尝试后撤。目标不在后撤距离内时，继续检查下一个分支。第二个分支要求距离不超过 2 格且近战可用。

```yaml
mobs:
  guard:
    entity: HUSK
    keepDistance: 3
    behavior:
      selector:
        - sequence:
            - event: damaged
            - condition: {field: health, op: le, value: 0.4}
            - action: retreat
        - sequence:
            - condition: {field: distance, op: le, value: 2}
            - action: melee
```

每个节点只能有一个键。根深度为 1，最多 8 层、总计 64 个节点。根节点可用 `selector`、`sequence`、`action` 或 `routine`。

| 节点 | 规则 |
|---|---|
| selector | 非空列表。按顺序尝试各分支，选中第一个可执行的动作。每个分支遵循根节点语法 |
| sequence | 非空列表。最后一项遵循根节点语法，前面只能是 condition 或 event，全部通过才尝试最后一项 |
| condition | 必须填写 field、op 和有限数值 value |
| event | 可选 engage（开战）、damaged（受伤）、phaseChange（转阶段）、targetChange（获得或切换目标）、released（技能确认释放） |
| routine | 多步动作编排，可放在允许使用 action 的位置。整个编排算一个树节点 |
| action | 可选 melee、cast、approach、retreat、wait。前四项要求对应候选分数大于 0。显式 wait 会停下，不触发侧移 |

`field` 支持 `health`（自身生命比例）、`distance`（目标距离，单位格）、`combatTicks`（本轮交战经过的 tick 数）以及 `mob.变量名`、`combat.变量名`、`phase.变量名`。变量名须以小写英文字母开头，后续可用小写英文字母、数字、下划线、点或连字符，最长 48 个字符。未写入的变量按 0 读取。`op` 支持 lt、le、eq、ne、ge、gt，依次表示小于、小于等于、等于、不等于、大于等于和大于。

每轮决策间的同名事件合并为一次。跳过行为树时也会清空本轮事件。通过 `/tmobs trace <uuid>` 查看本次动作来源 `source`、匹配次数 `treeMatches` 和最近匹配 `lastTree`。

### 多步动作编排

`routine` 让怪物在多次决策间保留各条轨道的执行进度。可以单独作为根节点，或放在选择器分支和序列末尾。下例在开战时启动两条轨道。第一条立即尝试接近，第二条在 10 tick 后尝试近战，随后间隔 10 tick 再尝试一次。

```yaml
mobs:
  guard:
    entity: HUSK
    behavior:
      sequence:
        - event: engage
        - routine:
            interruptOnDamage: true
            parallel:
              - steps:
                  - action: approach
              - repeat: 2
                steps:
                  - {delayTicks: 10, action: melee}
```

| 字段 | 约束与用途 |
|---|---|
| interruptOnDamage | 布尔值，默认 true。受到伤害时中断当前编排 |
| parallel | 必填，含 1–4 条独立计时的轨道 |
| repeat | 每条轨道完整执行的次数，整数 1–16，默认 1 |
| steps | 每条轨道必填，含 1–16 个按顺序执行的步骤 |
| delayTicks | 每一步开始前的延迟，整数 0–1200 tick，默认 0 |
| action | 每一步必填，支持 melee、cast、approach、retreat、wait |

每条轨道首步从编排启动时开始计时，后续步骤从该轨道上一步开始计算延迟。多条轨道同时到期时轮流检查，每次决策最多选择一个合法动作。未到执行时间则等待，已到期但当前无法执行的步骤会跳过。0 延迟也不会在同一次决策中执行多个动作。实际动作时间受决策间隔与全服预算影响。

## 战斗事件与变量

在模板内填写 `rules`，定义 1 至 32 条规则。每次战斗决策看得见当前目标时，按配置顺序检查规则，再用更新后的变量判断行为树。没有行为树也可以使用规则。子模板显式填写 `rules` 会替换父模板整份列表。

下例在受伤且生命不高于 50% 时，给当前战斗的计数加 1。计数达到 2 后，只要距离和冷却允许，行为树就优先选择近战。每条规则独立计算冷却。

```yaml
mobs:
  guard:
    entity: HUSK
    rules:
      - event: damaged
        conditions:
          - {field: health, op: le, value: 0.5}
        actions:
          - {op: add, key: combat.hits, value: 1}
        cooldownTicks: 20
    behavior:
      sequence:
        - condition: {field: combat.hits, op: ge, value: 2}
        - action: melee
```

| 字段 | 约束与用途 |
|---|---|
| event | 必填，支持行为树的 5 种事件和规则专用的 pulse。pulse 在每次目标可见的战斗决策时触发 |
| conditions | 可省略。填写时要求 1–8 个条件全部通过。每项直接填写 field、op、value，含义与行为树条件相同 |
| actions | 必填，按顺序写入 1–8 次。每项填写 op、key 和有限数值 value |
| cooldownTicks | 整数 0–72000，默认 0。仅在写入成功后开始冷却 |

`op` 支持 `set`（赋值）、`add`（加上给定数值）和 `multiply`（乘以给定数值）。`key` 使用行为树的变量名格式。变量前缀 `mob.` 表示当前实例，`combat.` 表示当前战斗，`phase.` 表示当前阶段。每个作用域最多 64 个非零变量，写入 0 会删除对应变量。

同一条规则里的后续写入能读到前面的结果。若任一步超过变量数量限制或产生非有限数值，整条规则的写入都不生效。通过 `/tmobs trace <uuid>` 查看成功次数 `ruleHits`、失败次数 `ruleFailures` 和最近一次执行记录 `lastRule`。

## 阶段与技能依赖

将以下字段放在模板内，与 `entity` 同级。阶段 ID 在模板中唯一。首阶段阈值为 1，后续阈值必须大于 0 且严格递减。当前生命比例小于或等于阈值时进入相应阶段，一次跨越多个阈值直接进入最后符合条件的阶段。

```yaml
phases:
  - id: opening
    threshold: 1
  - id: pressure
    threshold: 0.4
    speedMultiplier: 1.2
    scale: 1.5
    skill: demo:attack
    skillLevel: 1
    skillRange: 10
    target: enemy
```

`speedMultiplier` 默认 1，范围 0.05–5。阶段的 `scale` 控制实体缩放倍率，默认为 1，范围 0.25–4，允许小数。

使用技能时将 `demo:attack` 替换为服务器已安装的 Tickstage Skill 技能 ID。若任一阶段的技能或等级不可用，发布时该模板会列在 `unavailable` 中，无法生成。其他模板仍可使用。纯近战阶段省略技能相关字段。每个阶段可以使用下表的单技能写法，或使用下文的技能池。

| 字段 | 默认值 | 说明 |
|---|---|---|
| skill | 无 | 本阶段使用的技能 ID |
| skillLevel | 1 | 整数 1–1000，不能超过技能实际等级上限 |
| skillRange | 12 与 sight 的较小值 | 触发距离，0.1 至 sight，最大 64。实际施法还要通过 Skill 校验 |
| target | enemy | enemy 指向敌人，point 指向地面位置，self 指向自身。应与 Skill 的定义一致 |

### 多技能与衔接条件

在阶段内填写 `skills` 列表时，省略同层的 `skill`、`skillLevel`、`skillRange` 和 `target`。每个阶段允许 1 至 16 条规则。单技能写法在加载后等价于只有一条规则的技能池。阶段的 `weights.cast` 调节整个施法动作相对于近战等动作的分数，技能池中的 `priority` 用于区分技能候选。

```yaml
phases:
  - id: opening
    skills:
      - id: opener
        target: enemy
        minRange: 2
        range: 10
        intervalTicks: 80
      - id: follow
        target: point
        range: 10
        priority: 10
        minHealth: 0.2
        after: opener
        windowTicks: 40
```

请将示例中的 `opener` 和 `follow` 替换为已安装的技能 ID，并同步修改 `after`。上例中后续技能要求施法者剩余生命至少 20%，前置技能窗口为 40 tick。进入候选后仍需满足 Skill 的冷却、消耗与目标校验。

优先级越高越先选。同一优先级从上次尝试的下一项开始轮换，受理失败仅推动轮换。附加间隔从该技能上次确认释放时开始计时。前置技能必须是本阶段最近一次确认释放的技能，窗口包含最后一刻。切换阶段或脱战后清空这些记录。

| 字段 | 默认值 | 约束 |
|---|---|---|
| id | 必填 | 本阶段内唯一的技能 ID |
| level | 1 | 整数 1–1000，不能超过技能实际等级上限 |
| target | enemy | enemy、point 或 self，含义同单技能写法 |
| minRange、range | 0、12 与 sight 的较小值 | 距离含两端。range 为 0.1 至 sight，最大 64。minRange 为 0 至 range |
| priority | 0 | 整数 0–100 |
| intervalTicks | 0 | 附加施放间隔，整数 0–72000 tick |
| minHealth、maxHealth | 0、1 | 施法者生命比例，含两端。满足 0 ≤ minHealth ≤ maxHealth ≤ 1 |
| after、windowTicks | 均省略 | 指定 after 时必须给出 1–72000 的整数窗口，单位 tick。未指定 after 时不能填写窗口。仅允许引用同阶段技能，可引用后方条目，禁止循环 |

## 掉落

`drops` 与 `entity` 同级。每行独立抽取一次，`chance` 默认 1，接受 0 到 1 的比例。`amount` 默认 1，必须为整数且不超过 64 和该物品最大堆叠数。Paper 主线程在发布前检查物品注册表。

```yaml
drops:
  - material: IRON_NUGGET
    amount: 2
    chance: 0.5
```

## 个人奖励与保底

根节点 `lootTables` 声明可复用的奖励表。模板内的 `rewards` 引用一张表，可以和普通地面掉落 `drops` 同时使用。已有怪物保留生成时的奖励表内容。

```yaml
lootTables:
  ruins:
    - id: gem
      material: EMERALD
      amount: 2
      chance: 0.2
      pity: 5
mobs:
  guard:
    entity: HUSK
    drops:
      - material: IRON_NUGGET
    rewards:
      table: ruins
      minShare: 0.1
      radius: 32
```

每张表含 1 至 64 条奖励，表 ID 和条目 `id` 均使用模板 ID 格式，条目 ID 在表内唯一。每条必填 `id`、`material`，数量与概率规则同 `drops`。未引用的表也会校验，包括物品和堆叠上限。

| rewards 字段 | 默认值 | 说明 |
|---|---|---|
| table | 必填 | 对应的 lootTables 表 ID |
| minShare | 0 | 个人伤害贡献占比下限，0 至 1。即使设置为 0，也需要有正贡献 |
| radius | 48 | 结算时玩家与死亡位置的最大距离，1 至 256 格 |
| money | 省略 | 附加货币数额，必须大于 0 且不超过 1000000000，需要经济服务 |
| customItem | 省略 | 附加物品 ID，需要对应物品服务。使用带命名空间的小写 ID，如 `custom:token` |
| customAmount | 1 | 自定义物品数量，整数 1–64，仅可与 customItem 一起填写 |

贡献来自本轮战斗中可归因给玩家的有效伤害，单次按事件最终伤害和剩余生命的较小值计算。归位中的伤害不计入贡献。可用 `/tmobs trace <uuid>` 查看 `shares`。死亡结算时，同世界且在范围内的合格玩家达到贡献门槛后，各自独立抽取表中的每项奖励。奖励优先放入背包，放不下的物品在玩家位置掉落并设置物品所有者。

`pity` 是每个条目的保底次数，整数 0–10000，默认 0 关闭。上例每次合格结算有 20% 概率获得两颗绿宝石。连续四次未中，第五次必得，中奖即重置。保底按玩家 UUID、表 ID 和条目 ID 独立累计，多个模板引用相同的表和条目时共用计数。计数在正常关服时写入 `reward-state.tsv`，请勿在运行中修改该文件。

### 附加货币与自定义物品

在上例的 `guard` 模板中，可以改用以下 `rewards`。每名符合贡献和距离门槛的玩家会额外获得 25 单位货币和 2 个自定义物品。附加奖励独立于奖励表中的随机抽取与保底，仍须填写 `table`。货币和物品可以只配其中一项。不需要货币奖励时省略 `money`，显式填写 0 会被拒绝。

```yaml
rewards:
  table: ruins
  minShare: 0.1
  radius: 32
  money: 25
  customItem: "custom:token"
  customAmount: 2
```

## 固定点、区域与波次生成

在根节点添加 `spawns`，与 `mobs` 同级。请先确认所在世界、坐标、区块已加载与生成空间安全。只有当范围内存在可攻击的生存或冒险模式玩家时才尝试生成。刷怪点 ID 决定存活计数归属，手动生成的实体不占该点名额。

```yaml
spawns:
  gate:
    mob: guard
    world: world
    x: 100.5
    y: 65
    z: 100.5
    respawnTicks: 200
    limit: 6
    activationRange: 32
    radius: 8
    waveSize: 3
```

- 必填 `mob` 必须引用已有模板。`world` 和三个坐标均必填。X、Z 绝对值最大 29999984，Y 绝对值最大 2048。实际生成还受世界边界和高度限制。
- `limit` 是该点的存活上限，默认 1，接受整数 1–128。`activationRange` 是玩家到生成中心的激活距离，默认 32，范围 1–128。
- `radius` 是生成位置相对中心的水平半径，默认 0，范围 0–64。为 0 时使用中心 X、Z。大于 0 时在水平圆内抽取落点。未配置高度搜索时使用固定 Y。请为地面实体准备平地，为飞行实体留出净空，为游泳实体在该高度准备足够的水域。
- `waveSize` 是一波计划生成的数量，默认为 1，接受 1 至 `limit` 的整数。每波按剩余名额裁剪。上例每次最多生成 3 只，场上已有 5 只时只补 1 只。
- `respawnTicks` 默认 200，接受整数 1–1728000，从一波最后一只成功生成起算。达到上限后不会积攒补刷次数。单次失败保留未完成数量，至少等待 20 tick 再试。
- 每轮最多轮询 64 个点、尝试生成 8 只。达到本轮预算后，下轮从未完成的数量继续。大量点同时激活时，实际生成时间可能晚于最小间隔。
- 重载时保留同 ID 刷怪点的等待记录。移除点会丢弃该点的记录。正常关服保存剩余等待时间与未完成波次，离线期间不消耗等待时间。此机制不保存已生成的实体。

### 高度搜索与生成条件

刷怪点可选 `searchHeight`，取值为 0 到 8 的整数。默认 0，使用配置的 Y。设置正数后，仅地面模式以配置的 Y 为基准上下搜索可用落点，最大偏移为该数值。水平半径仍由 `radius` 控制。固定点和区域都检查实体占用、支撑与净空，半砖等非完整支撑面会被跳过。同一固定点无法堆叠整波怪物，建议为多只同时生成设置正半径。

以下示例将夜间、天气、亮度、玩家人数和生物群系条件组合使用。所有条件必须同时满足。世界时间和天气取自刷怪点所在世界，亮度与生物群系读取**刷怪中心**的方块，人数按玩家到中心的三维距离统计。调整落点高度或随机水平位置不会改变条件的采样中心。

```yaml
spawns:
  ruins:
    mob: guard
    world: world
    x: 100.5
    y: 65
    z: 100.5
    radius: 8
    searchHeight: 3
    activationRange: 32
    conditions:
      time: night
      weather: clear
      minLight: 0
      maxLight: 7
      minPlayers: 2
      biome: minecraft:plains
```

| conditions 字段 | 默认值 | 约束与用途 |
|---|---|---|
| time | any | any 不限，day 为世界时间 0–11999，night 为 12000–23999，每 24000 tick 一轮 |
| weather | any | any 不限，clear 晴天，rain 下雨但不含雷暴，thunder 雷暴 |
| minLight、maxLight | 0、15 | 亮度区间包含两端，均为 0 到 15 的整数，最小值不能超过最大值 |
| minPlayers | 1 | 激活半径内至少需要的合格玩家人数，整数 1 到 128 |
| biome | 省略 | 省略时不限。填写带命名空间的 ID，如 minecraft:plains |

## 自然生成替换

可选根节点 `natural` 与 `mobs`、`spawns` 同级。每条规则的键使用模板 ID 格式。下例中，世界 `world` 自然生成的僵尸有 25% 的概率被替换成已有的 `guard` 模板，该规则最多同时维持 8 只。

```yaml
natural:
  ruins:
    world: world
    source: ZOMBIE
    mob: guard
    chance: 0.25
    limit: 8
```

| 字段 | 默认值 | 用途 |
|---|---|---|
| world | 必填 | 世界名称，区分大小写 |
| source | 必填 | 原生实体类型，支持 ZOMBIE、HUSK、VINDICATOR、SKELETON、WITHER_SKELETON、BLAZE、GUARDIAN、DROWNED |
| mob | 必填 | 已声明的目标模板 ID |
| chance | 1 | 每次匹配的替换概率，范围 0–1 |
| limit | 16 | 该规则的存活上限，整数 1–128 |

同一世界与来源类型的组合只能配置一次。只处理 Paper 的 `NATURAL` 生成事件，跳过刷怪笼、命令等其他来源。下一刻会重新检查原实体，已命名、正在骑乘或带乘客的实体会被跳过。达到上限、目标模板依赖缺失或替换生成被取消时保留原实体。

### 共享首领结算细节

每刻根据各成员实际损失的生命比例扣减池子，护盾吸收的部分不计入共享扣血。池子接管成员生命，外部直接给单体加血不会回复池子。不同成员配置的无人等待时间不同时取最大值。范围以各自出生点为中心，半径为 leash。目标失去视线和全员离场分别处理。

同一池的个人贡献合并计算。致死成员决定整组的奖励配置，其他成员按移除回收，不重复掉落。建议为同一池的成员配置相同的奖励。按实例执行 reset 会重置整个池；普通 remove 只移除指定成员和它的召唤物。

### 可选服务与失败处理

`integrations.region: worldguard` 需要 WorldGuard 与 WorldEdit。生成按位置查询 mob-spawning，选敌和执行动作前按玩家位置查询 mob-damage。已经释放的范围技能仍由技能及保护插件控制。未指定区域服务的模板不额外查询。

其他插件可声明依赖 TickstageMobs，用 Bukkit ServicesManager 注册 `dev.tickstage.mobs.MobProviders` 的嵌套接口，编译时引用插件，不打包其类。注册后直接生效，启动时的缺失提示可用 `/tmobs validate` 复核。所有调用在主线程，不能阻塞。

- `Attributes.id()` 对应 attributes。adjust 在成长结算后调用，保留等级及精英标志，生命范围 0.1–1024，近战伤害 0–2048。
- `Regions.id()` 对应 region。spawnAllowed 检查出生点，combatAllowed 检查玩家。worldguard 是保留名。
- `Items.id()` 对应自定义物品的命名空间。create 接收完整 ID，在验证和生成期间也可能调用，必须无副作用。没有对应注册时查询 ItemsAdder。
- money 通过 Vault Economy 发放。自定义物品与货币各按个人贡献和距离资格独立结算一次，不随表内每次抽奖重复。服务缺失时拒绝新生成。结算时服务失效会记录失败，不回滚其他奖励，不自动重试。performance 显示 deposits、customItems、rewardFailures。

## 快速配置与分文件

主文件 mobs.yml 保留刷怪点、奖励表和全局设置。可在插件数据目录的 mobs/ 中按主题拆分 .yml 或 .yaml 文件，每份只放一个顶层 mobs 映射。支持跨文件继承，模板 ID 全局唯一。不要把备份留在这个目录。export 输出合并后的配置，Studio 下载的是完整文件，替换主文件前需移走已合并的分片。

```yaml
mobs:
  sentry:
    entity: HUSK
    ai: guard
    health: 40
```

省略 ai 保留原默认值。先合并继承，再用预设填充未指定的字段。melee 加快近战，ranged 偏向后撤并保持 6 格距离，caster 偏向施法并保持 4 格距离，guard 更持久地锁定仇恨。保持距离不超过 sight。远程和法师仍需为阶段配置可用的 Skill 技能。

准星对准 32 格内的怪物，直接执行 /tmobs inspect 或 /tmobs trace。/tmobs spawn sentry 4 从脚下按每行四只向正 X、正 Z 排列，单次最多 16 只，遇到失败停止，已生成的保留。管理员用 /tmobs clearnear sentry 8 清理同世界半径 8 格内的指定模板，范围 1–32 格。移除主人也会按原规则回收其随从。

地面追击、巡逻、搜索和归位持续请求同一类路径时，如果 60 tick 内位移不足半格且尚未接近目的地，下一次寻路将尝试最多三个短距离侧移点，要求路径可达且沿途安全。成功计入 trace 的 detours，失败则继续寻路，不会强制传送。实际检查间隔受 repathTicks 与决策预算影响。
