# Tickstage Skill 接入

Mobs 通过 Paper 的 ServicesManager 查找 TickstageSkillApi。两个插件分别安装，Mobs 无需编译或打包 Skill。所有调用在服务器主线程执行。每次调用重新取得当前服务，插件重新注册后可继续使用。无法取得服务时，调用方应暂停依赖 Skill 的动作。

## 实服前置条件

- 将两个插件放入同一台 Paper 1.21.11 服务器。需要精确跟踪与清理时选用提供 castTracked、castAtTracked、status 和 clearCast 的 Skill。本文核对的版本为 87df0dc。
- 敌怪使用自动索敌、范围或投射物攻击玩家时，在 TickstageSkill 的 config.yml 中设置 `enemy-casters-target-players: true` 并重启。该设置影响全服敌怪技能的自动目标。请在允许此类战斗的测试世界验证。
- 目标玩家需位于同一世界，处于生存或冒险模式，且世界允许 PvP。无敌、旁观或失效目标可能被拒绝。地面施法需指向已加载区块的碰撞面上表面。Skill 仍会检查距离和视线。
- 由服务器插件控制技能 ID、目标与等级。不要将未经授权的玩家输入原样交给施法接口。冷却和消耗由 Skill 管理。

## 控制器使用约定

以下为桥接层 API。具体怪物模板支持的目标类型取决于运行时对接。

| 操作 | 结果 |
|---|---|
| available、hasSkill、maxLevel | 查询兼容服务与技能注册。等级上限返回 0 表示不可用或未知 |
| cooldownRemaining | 剩余冷却 tick。负值表示不可用或未知，0 仅表示冷却结束 |
| castTracked、castAtTracked | 分别请求实体和地面施法，返回 Admission。普通 cast 与 castAt 只返回结果名 |
| status | 获取 Ticket 对应的只读快照。空值表示未能读取，服务更换时旧 Ticket 失效 |
| cancel | 停止当前施法，已释放的独立效果继续运行 |
| clearCast | 仅清理给定 Ticket 的施法和派生实例。不会扩大到该怪物的其他施法 |
| clearOwned | 用于归位、脱战等整只怪物重置，返回清理数量。旧版仅尝试取消当前施法，返回 -1 表示无法确认完整清理 |

`ACCEPTED` 表示已受理，不能据此增加仇恨、计入命中或确认伤害。`UNAVAILABLE` 表示服务缺失，`ERROR` 表示调用异常，可能已扣费。调用异常后禁止自动补发同一请求。其他结果沿用 Skill 的拒绝原因。

### 跟踪时序

1. 保存受理时的怪物实例、战斗轮次和 Admission.ticket。旧版 API 受理时没有 Ticket，无法确认释放与派生效果结束。
2. Skill 当前提供快照查询，未提供施法生命周期回调。由主线程在后续 tick 轮询，应用结果前重查战斗轮次。不要从同步伤害回调内再次施法或清理。桥接层拒绝同一调用栈中的重入，运行时应把重置请求排到调度边界。
3. 短施法可能在两次采样间完成。releasedAt 和 endedAt 是引擎 tick，负数表示尚未发生。finished() 只表示时间轴已经结束。drained() 还要求对象、区域、投射物和托管特效的存量全部归零。
4. 换阶段时按策略调用 clearCast。整轮结束时可在战斗回调外调用 clearOwned，但必须确认仍为同一轮次，避免误清新一轮。清理不退费、不重置冷却。停止轮询时释放 Ticket 引用。
5. 真实扣血由服务端战斗事件与 Skill 诊断确认。普通施法完成、目标碰撞和实际扣血分别统计。

## 复核

运行 `mvn -Dtest=SkillBridgeTest test` 检查服务缺失、替换、旧版降级、地面坐标、拒绝码、重入与跟踪清理。单元测试使用服务替身，实服验收另行核对实体状态、施法时序与伤害。

## 多技能与连招诊断

`/tmobs trace <uuid>` 中的 casts 为提交次数，releases 为通过 Skill 快照确认的释放次数，均按实例累计。lastAttempt 和 lastRelease 在换阶段、归位和重置时清除。pool 是上次筛选记录，SELECTED 只表示技能池优先候选，仍需赢得本轮动作评分。AFTER 表示最近的释放不是指定前置，WINDOW 表示已过期，INTERVAL 是额外间隔，COOLDOWN 是 Skill 自身冷却。

使用 after 或正数 intervalTicks 需要可跟踪的 Skill 服务。旧版仅受理请求时不会凭空确认释放。每 5 tick 决策，提交尝试之间至少间隔 10 tick；过短的窗口可能没有下一次决策机会。前置条件依据释放而非伤害。窗口使用 Skill 的释放时刻与开始时刻之差换算到本地 tick，老版本缺少开始时刻时用首次观察到释放的 tick。插件执行异常或跟踪丢失会暂停当前阶段的后续施法，避免重复扣费。

控制效果优先检查当前施法票据。眩晕和沉默会尝试取消尚未释放的施法。旧版 Skill 没有跟踪票据，只能对施法者请求取消当前时间轴，无法精确判断释放瞬间或确认取消结果。需要准确释放时序的模板建议使用带跟踪接口的版本。
