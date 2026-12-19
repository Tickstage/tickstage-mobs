# Tickstage Mobs

为 Paper 服务器提供可配置的地面怪物、仇恨决策、首领阶段和刷怪点。一个插件即可运行。需要高级施法时可选装 [Tickstage Skill](https://github.com/kzheart/tickstage-skill)。

当前为 0.1.0 开发预览，目标环境是 Paper 1.21.11、Java 21。默认模板不会自动刷怪。请先在测试服验证。

## 快速开始

1. 使用 JDK 21 和 Maven 3.9 执行 `mvn package`，将 `target/TickstageMobs.jar` 放入服务器 plugins 目录后启动。
2. 在游戏中以管理员身份执行 `/tmobs validate`。用 `/tmobs spawn guard` 在脚下生成一个临时守卫。生存或冒险模式的玩家会成为攻击目标。
3. 运行 `/tmobs list` 复制实例 UUID。用 `/tmobs trace <uuid>` 查看候选动作、评分、仇恨和执行次数。用 `/tmobs remove <uuid>` 回收。
4. 编辑 `plugins/TickstageMobs/mobs.yml`，校验后执行 `/tmobs reload`。重载失败保留上一份配置，已有怪物继续使用出生时的定义。

## 行为、成长和小队

- [反应式行为树](docs/config.md#反应式行为树)可以按生命比例、距离、交战时长、变量及事件选择动作。每次从根节点重新求值，未命中时回到普通评分。
- 模板支持单继承。等级与精英倍率在生成时确定，脱战或重载不会重新抽取。可用 `/tmobs inspect <uuid>` 或 `MobsApi.traits` 查询实际属性。
- 小队指挥共享可见目标。突击手集火，侧翼短暂绕行后接近，护卫受攻击时优先处理自己的仇恨。用 `node sdk/squad.ts ./squad-demo` 生成静止观察模板，便于比较四个角色的目标。

## 刷怪、结算和表现

- 刷怪点支持固定高度的水平圆、多只波次及存活上限。可按世界和实体类型替换自然生成。默认不开启。
- 个人奖励与普通掉落可并存。按受管怪物本轮受到的玩家伤害计算份额，按玩家、表及条目分别记录保底。用 `node sdk/rewards.ts ./reward-demo` 生成验证配置。
- 飞行与水下模式使用短距离三维避障。可选装 ModelEngine R4，按模型配置播放动作。客户端需要对应资源包，项目不包含第三方插件、模型或资源包。

正常停服会保存刷怪剩余时间和个人保底进度。备份插件目录时一并保留 `spawn-state.tsv`、`reward-state.tsv`。文件损坏会中止启用，修复前先保留原件并检查日志。

## 首领与调试

- 首领可按世界和池 ID 共享生命比例。每只单独消耗护盾，支持计时狂暴和全组无人重置。
- 事件规则按声明顺序写入变量。同一规则的写入一起提交，行为树可以在当轮读取结果。
- [Mobs Studio](studio/README.md) 提供离线行为树编辑、实例调参命令和三维战斗记录回放。运行 `node studio/build.mjs` 生成单文件工具。

## 作者与开发者

- [配置字段与刷怪点](docs/config.md) · [默认模板](src/main/resources/mobs.yml)
- [可选 Skill 接入](docs/skill.md) · [TypeScript SDK](sdk/README.md)
- [离线决策回放与压测](docs/replay.md) · [实服验收记录](docs/acceptance.md)
- [公开服务](src/main/java/dev/tickstage/mobs/MobsApi.java) · [生命周期事件](src/main/java/dev/tickstage/mobs/MobLifecycleEvent.java)

| 权限 | 子命令 |
|---|---|
| tickstage.mobs.inspect | list、validate、performance、inspect、trace |
| tickstage.mobs.manage | 包含查看权限，另有 spawn、summon、reset、remove、reload、export、record、stoprecord、tune |

权限默认仅给 OP。控制台生成用 `tmobs spawn <模板> <世界> <x> <y> <z>`，只接受已加载位置。用 `tmobs summon <父实体 UUID> <模板>` 在父实体位置生成随从。每个父实体最多 8 个直接子实体，最大深度 3。父实体脱战、死亡、卸载、重置或移除时回收后代。全服最多 512 个受管实例，这是保护上限，实际承载量取决于地图、寻路和战斗负载。

第三方插件在主线程通过 Bukkit ServicesManager 加载 MobsApi。读写变量分为 MOB、COMBAT、PHASE 三个作用域，各自最多 64 个有限数值，写 0 删除。战斗和阶段变量会在对应边界清理。生命周期事件含只读快照，通常在下一刻派发，实体可能已经离场。按 UUID 操作前请查询实例。不要把 Mobs 类打入调用方的 JAR。

## 当前边界

- 仅接管本插件生成的实体。支持八种实体，地面模式使用 Paper 寻路，支持阶段评分倍率、绕行换向、受阻后撤和最后可见位置搜索。战斗默认每 5 tick 决策，待机和休眠降低频率，目标是可攻击的玩家。阵营用于分享仇恨。
- 每阶段可配 1–16 条技能规则，支持优先级、轮转、间隔和连招，兼容原单技能配置。支持实体目标、脚下地面和自身三种模式。依赖不可用的模板无法生成。普通近战不需要 Skill。施法被受理不保证命中或扣血。
- 实例不跨区块卸载或服务器重启持久化。掉落替换原版物品和经验。贡献仅计可归因的玩家伤害，支持可选 Vault 货币、自定义物品、属性服务与 WorldGuard 保护。尚无治疗贡献、离线补领或异常崩溃时的事务保证。
- 行为树支持条件、事件、选择器、顺序节点、五种战斗动作与跨 tick 多轨编排。战斗决策可设全局预算。暂不支持复杂三维迷宫寻路或队伍治疗。

## 开源许可

本仓库代码采用 **MIT OR Apache-2.0** 双许可，可任选 [MIT](LICENSE-MIT) 或 [Apache-2.0](LICENSE-APACHE)。第三方依赖保留各自许可。
