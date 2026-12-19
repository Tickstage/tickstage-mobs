# Mobs Studio 0.2.0

用浏览器打开 `Mobs-Studio.html` 即可离线编辑模板、回放战斗记录和生成调参命令。也可以在仓库根目录用 Node.js 24 运行 `node studio/build.mjs`，打开生成的 `target/Mobs-Studio.html`。页面不会连接服务器，关闭前请下载文件保存修改。

[入门配置](../examples/quickstart/mobs.yml) · [配置手册](../docs/config.md) · [验收记录](../docs/acceptance.md)

## 编辑与导回

1. 新建模板可直接使用页面示例。编辑已有配置时，以管理员身份在测试服执行 `/tmobs export`。该命令校验并合并磁盘上的 `mobs.yml` 和 `mobs/` 分片，生成 `plugins/TickstageMobs/catalog-*.json`。
2. 打开「模板编辑」→「JSON」→「导入 JSON」，选择导出文件，点击「应用 JSON」。表单提供四种 AI 预设、基础属性、首领参数、行为树、权重和事件规则。选择预设不会清除手动填写的参数。感知、巡逻、近战时序、阶段缩放和生成条件可在完整 JSON 中编辑。
3. 检查右侧 YAML 预览并下载。建议同时导出 JSON，方便下次继续编辑。SDK 校验字段和引用，实际材料、技能及服务是否可用仍需在 Paper 上检查。
4. 先备份服务器原配置。下载的 YAML 是完整目录的合并结果，原文件的注释和拆分方式不会保留。使用分片时，建议只把改动合并到对应源文件。若改用单一主文件，先将已合并的分片移到插件加载目录外保存，避免重复 ID。执行 `/tmobs validate` 和 `/tmobs reload`，再生成新实例验证。

旧版个人奖励仍可使用。无需删除原来的 `rewards`、`lootTables` 或保底记录。不使用个人奖励时可以省略这些配置。直接用页面默认示例替换主文件会丢失其他模板和设置，编辑已有服务器时请先导入其完整 JSON。

## 回放与临时调参

用 `/tmobs list` 获取 UUID，执行 `/tmobs record <uuid>` 开始录制，`/tmobs stoprecord <uuid>` 停止。实例离场、正常关服或达到 1200 帧时自动结束。最多同时录制四只。后台保存完成后，控制台会显示文件名。

打开「战斗回放」，选择插件目录下的 `replays/replay-*.json`。可以拖动时间轴、切换俯视和三维视图、查看决策诊断。采样间隔随调度变化，时间轴按每秒 20 tick 换算。记录展示实体位置、可见目标和决策结果，不包含实际地图、模型动画或技能画面。文件可能包含 UUID、位置及变量，公开前请脱敏。

在「战斗回放」底部展开「实例调参」，选择动作、权重和持续时间，复制命令并在游戏中执行。例如 `/tmobs tune <uuid> melee 0 80` 会临时禁用该实例的近战评分 80 tick。用 `/tmobs tune <uuid>` 查看剩余时间，用 `/tmobs tune <uuid> clear` 清除覆盖。调参不改写模板，也不会撤回已释放的技能。

## 浏览器回归

开发环境安装 `@playwright/test` 和 Chromium 后构建页面，执行 `node studio/smoke.cjs`。可在命令末尾追加本地回放 JSON 路径，或设置 `CHROME_CHANNEL=chrome` 使用已安装的 Chrome。
