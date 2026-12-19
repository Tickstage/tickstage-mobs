# Mobs Studio

这是随 Tickstage Mobs 交付的本地单文件工具。无需安装桌面主程序。用浏览器打开预览包里的 Mobs-Studio.html，或在源码仓库根目录用 Node.js 24 执行 `node studio/build.mjs`，打开生成的 `target/Mobs-Studio.html`。构建时 Node 可能提示类型剥离 API 处于实验阶段。

## 编辑已有配置

1. 在 Paper 服上用 `/tmobs export` 导出磁盘中的 mobs.yml。先校验文件，然后在插件目录生成 catalog-*.json。磁盘定义可能与已生成的旧实例不同。
2. 在「模板编辑」切换到 JSON，导入文件并选择「应用 JSON」。可编辑基础属性、首领参数、AI 权重和事件规则。其他字段使用完整 JSON 模式。切换标签不丢弃已应用的内容，关闭页面前请手动下载。
3. 下载 YAML 并备份服务器原配置，再将新文件放入插件目录。执行 `/tmobs validate`、`/tmobs reload` 并新生成实例。建议保留导出的 JSON 方便继续编辑。JSON 往返不保留原 YAML 注释。网页只进行 SDK 校验，物品注册表和插件依赖以服务器为准。

## 录制与查看

在 `/tmobs list` 中找到实例 UUID，用 `/tmobs record <uuid>` 开始，`/tmobs stoprecord <uuid>` 停止。上述写入命令需要 tickstage.mobs.manage。记录在实例离场、关服或达到 1200 帧后自动结束。最多同时录制四只，后台保存完成后控制台输出文件名。

从插件目录 replays/ 导入 replay-*.json 至「战斗回放」。记录只包含指定实例的决策采样、目标可见位置、生命、动作和诊断，不是游戏录像。采样频率会随调度级别变化，时间轴以 20 tick 每秒换算。点击事件跳帧或展开诊断原文，结合 source、ruleHits 和技能池状态判断为何采取当前动作。评分最高的动作可能被行为树覆盖。

回放文件含实体与玩家 UUID、世界坐标和变量，公开前应脱敏。内置 sample.json 来自本地测试服 64 帧观测，UUID 已替换为代号。工具不上传数据，不运行服务器脚本。页面不自动应用配置，也不修改 Tickstage 桌面程序。

## 行为树与实例调参

在「模板编辑」展开行为树，添加选择器分支或顺序节点，再为顺序节点设置条件、事件和末尾动作。选择「并行编排」可调整轨道、步骤、延迟、循环次数与受伤打断。多条轨道共用一个动作执行机会，详见 [行为树配置](../docs/config.md)。

「实例调参」只会生成命令。管理员复制到游戏执行后，下一次决策使用新权重。可用 `/tmobs tune <uuid> melee 0 80` 暂停近战评分 80 tick。可选动作有 melee、cast、approach、retreat、wait。权重绝对值为 0–10，持续 1–12000 tick，默认 600。用 `/tmobs tune <uuid>` 查看剩余时间，用 `/tmobs tune <uuid> clear` 清除覆盖。各项独立到期，不写入模板，不影响其他实例，也不取消已释放的技能。记录内 trace 的 tuning 可用于核查。

三维视图使用实测坐标投影，拖动旋转、滚轮缩放，可复位、跟随或切换二维俯视。网格参考全片最低观测高度。旧记录缺少目标高度时使用平面投影。方块角色用于标示位置和朝向，不还原地图、模型资源或技能特效。

## 浏览器回归

开发环境安装 @playwright/test 和 Chromium 后，先构建页面，再运行 `node studio/smoke.cjs`。可追加本地回放 JSON 路径，或设 `CHROME_CHANNEL=chrome` 使用已安装的 Chrome。测试覆盖行为树导出、命令范围、回放交互与窄屏布局。
