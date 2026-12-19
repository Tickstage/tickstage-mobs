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
| entity | 必填 | ZOMBIE、HUSK、VINDICATOR、SKELETON、WITHER_SKELETON |
| name | 模板 ID | 非空显示名 |
| health | 20 | 最大生命，0.1–1024 |
| speed | 1 | 导航速度倍率，0.05–5 |
| damage | 4 | 基础近战伤害，0–2048 |
| reach | 2.5 | 近战距离，0.1–16 |
| attackTicks | 20 | 近战最小间隔，整数 1–72000 |
| sight | 18 | 感知半径，reach 至 128 |
| leash | 32 与 sight 的较大值 | 归位半径，sight 至 256 |
| loseSightTicks | 60 | 失去视线后的宽限时间，整数 0–72000 |
| threatDecay | 0.05 | 每 20 tick 衰减的仇恨比例，0–1 |
| switchRatio | 1.25 | 换目标所需的仇恨倍率，1–100 |
| faction | neutral | 阵营 ID，neutral 不主动分享仇恨 |
| assistRadius | 0 | 同阵营协助半径，整数 0–128。0 关闭主动分享，非零时向附近同阵营友军分享一半新增仇恨 |
| keepDistance | 0 | 主动后撤的距离阈值，0 至 sight，0 关闭后撤 |
| movement | 见下表 | 战斗侧移、丢失视线后的搜索与寻路间隔 |
| bossBar | false | 是否显示首领血条，布尔值 |
| weights | 各项 1 | 动作评分倍率，阶段可以逐项覆盖 |
| phases | 单个 default 阶段 | 非空列表，按生命阈值降序 |
| drops | 空列表 | 独立概率掉落，替换原版掉落并清零经验 |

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
| strafeRadius | 0 | 侧移半径，0 关闭。启用时至少 2 格，不小于 keepDistance 且不大于 sight |
| switchTicks | 60 | 侧移换向间隔，整数 10–1200 tick |
| investigate | false | 布尔值。开启后在 loseSightTicks 宽限期内向目标最后可见的位置搜索 |
| repathTicks | 10 | 重新寻路间隔，整数 5–100 tick |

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

## 阶段与技能依赖

将以下字段放在模板内，与 `entity` 同级。阶段 ID 在模板中唯一。首阶段阈值为 1，后续阈值必须大于 0 且严格递减。当前生命比例小于或等于阈值时进入相应阶段，一次跨越多个阈值直接进入最后符合条件的阶段。

```yaml
phases:
  - id: opening
    threshold: 1
  - id: pressure
    threshold: 0.4
    speedMultiplier: 1.2
    skill: demo:attack
    skillLevel: 1
    skillRange: 10
    target: enemy
```

`speedMultiplier` 默认 1，范围 0.05–5。使用技能时将 `demo:attack` 替换为服务器已安装的 Tickstage Skill 技能 ID。若任一阶段的技能或等级不可用，发布时该模板会列在 `unavailable` 中，无法生成。其他模板仍可使用。纯近战阶段省略技能相关字段。每个阶段可以使用下表的单技能写法，或使用下文的技能池。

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

## 固定刷怪点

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
    limit: 1
    activationRange: 32
```

- 必填 `mob` 必须引用已有模板。`world` 和三个坐标均必填。X、Z 绝对值最大 29999984，Y 绝对值最大 2048。实际生成还受世界边界和高度限制。
- `limit` 默认 1，接受整数 1–128。`activationRange` 默认 32，范围 1–128。
- `respawnTicks` 默认 200，接受整数 1–1728000，从上次成功生成时起算。达到上限后不会积攒补刷次数。生成失败至少等待 20 tick 再试。
- 重载保留同 ID 刷怪点的等待时间。移除点会丢弃该点的等待记录。调度器不跨服务器重启保存计时。
- 每轮最多轮询 64 个点、尝试生成 8 次。大量点同时激活时按顺序轮换，实际生成时间可能晚于最小间隔。
