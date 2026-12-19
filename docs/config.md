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
| bossBar | false | 是否显示首领血条，布尔值 |
| weights | 各项 1 | 动作评分倍率，阶段可以逐项覆盖 |
| phases | 单个 default 阶段 | 非空列表，按生命阈值降序 |
| drops | 空列表 | 独立概率掉落，替换原版掉落并清零经验 |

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

`speedMultiplier` 默认 1，范围 0.05–5。使用技能时将 `demo:attack` 替换为服务器已安装的 Tickstage Skill 技能 ID。若任一阶段的技能或等级不可用，发布时该模板会列在 `unavailable` 中，无法生成。其他模板仍可使用。纯近战阶段省略以下全部字段。

| 字段 | 默认值 | 说明 |
|---|---|---|
| skill | 无 | 本阶段使用的技能 ID |
| skillLevel | 1 | 整数 1–1000，不能超过技能实际等级上限 |
| skillRange | 12 与 sight 的较小值 | 触发距离，0.1 至 sight，最大 64。实际施法还要通过 Skill 校验 |
| target | enemy | enemy 指向敌人，point 指向地面位置，self 指向自身。应与 Skill 的定义一致 |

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
