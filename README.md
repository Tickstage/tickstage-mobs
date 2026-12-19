# Tickstage Mobs 0.2.0

为 Paper 1.21.11 制作可巡逻、选敌、协作和切换阶段的怪物。只装 Tickstage Mobs 就能运行基础近战和刷怪点。需要施法时再接入 [Tickstage Skill](docs/skill.md)。

[入门示例](examples/quickstart/mobs.yml) · [配置手册](docs/config.md) · [离线编辑与回放](studio/README.md) · [实服验收记录](docs/acceptance.md)

## 在测试服生成第一只守卫

1. 使用 Java 21 和 Maven 3.9，在源码根目录运行 `mvn package`。将 `target/TickstageMobs.jar` 放进测试服的 `plugins/` 后启动。
2. 以管理员身份运行 `/tmobs validate`，检查 `unavailable=[]`。首次安装的[默认配置](src/main/resources/mobs.yml)不会自动刷怪。
3. 在空旷处执行 `/tmobs spawn guard`。守卫会在脚下生成，能攻击生存或冒险模式玩家。退开几格，准星对准它，执行 `/tmobs trace` 查看目标和动作评分。
4. 用 `/tmobs list` 查找实例 UUID，再用 `/tmobs remove <uuid>` 回收该实例。编辑配置后先运行 `/tmobs validate`，再运行 `/tmobs reload`。已生成的怪物保留原定义。

## 0.2.0 新增能力

| 用途 | 配置与操作 |
|---|---|
| 快速建怪 | 选择近战、远程、施法、守卫预设，手动参数优先。支持按文件拆分模板、批量生成和准星检查。预设不会自动添加技能。 |
| 感知与巡逻 | 配置视野、近距离感知、敌对阵营和相对巡逻点。身后目标仍需通过视线检查，阵营选敌仅匹配受管怪物。 |
| 战斗与控制 | 设置近战前后摇、出生与死亡粒子、阶段缩放。用 `/tmobs control` 施加眩晕、定身、沉默或霸体。控制不会撤回已经释放的技能。 |
| 刷怪与寻路 | 按时间、天气、亮度、附近人数和生物群系限制生成。地面刷怪可上下寻找落点，路径受阻时尝试绕行，复杂地形仍可能无法到达。 |

## 升级与可选依赖

- 停服后先备份整个 `plugins/TickstageMobs/`，再替换 JAR。保留原有 `mobs.yml`、`mobs/` 分片和 `spawn-state.tsv`、`reward-state.tsv`。旧版个人奖励配置继续兼容，`rewards` 与 `lootTables` 均为可选功能。无需删除配置或重建保底进度。
- 高级施法需要 Skill 提供对应技能。连招与额外间隔需要施法跟踪接口。缺少必需的技能、区域、属性或奖励服务时，相关模板无法生成。施法受理不保证命中。
- 自定义模型可选用 ModelEngine R4。模型、动画和客户端资源包需另备，仓库不含第三方插件或付费资源。未安装 ModelEngine 或找不到模型时使用原版外观。

## 更多工具

[TypeScript SDK](sdk/README.md) · [离线决策回放](docs/replay.md) · [Java API](src/main/java/dev/tickstage/mobs/MobsApi.java) · [生命周期事件](src/main/java/dev/tickstage/mobs/MobLifecycleEvent.java)

查看命令需要 `tickstage.mobs.inspect`，管理、导出和录制需要 `tickstage.mobs.manage`。两者默认仅授予 OP。实例不跨区块卸载或服务器重启保存。

代码可任选 [MIT](LICENSE-MIT) 或 [Apache-2.0](LICENSE-APACHE) 许可。第三方依赖保留各自许可。
