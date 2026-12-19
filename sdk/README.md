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
| entity | ZOMBIE、HUSK、VINDICATOR、SKELETON、WITHER_SKELETON |
| reach、sight、leash | 近战距离 ≤ 视野 ≤ 归位半径，单位为格 |
| faction、assistRadius | 阵营使用 ID 格式，支援半径为 0 到 128 的整数 |
| keepDistance、bossBar | 期望距离不超过视野，首领血条开关使用布尔值 |
| weights | 模板及阶段可配置 melee、cast、approach、retreat、wait，分别对应近战、施法、接近、后撤、等待。倍率为 0 到 10 的有限数，默认 1，0 禁用该候选。所有动作都不可用时仍会等待 |
| phases | 首段 threshold 为 1，之后严格递减且大于 0。每段 id 唯一 |
| skill、skillLevel、skillRange、target | 后三项需要同阶段提供已注册的 skill。目标为 enemy、point 或 self，须与 Skill 定义一致。距离不超过视野且至多 64 格 |
| drops | material 使用 Paper Material 名称，amount 为 1 到 64 的整数，chance 为 0 到 1 的概率 |
| spawns | 每个固定刷怪点必须引用同一份配置中的已有模板，完整填写 world、x、y、z |

阶段按字段继承模板倍率。上例进入 pressure 后近战倍率为 2，接近倍率仍为 1.2。SDK 仅导出显式配置的字段，继承由服务端解析。倍率不改变射程和冷却等条件。

Node.js 直接运行会擦除类型标记，不会替你做静态类型检查。SDK 运行时验证字段、范围和引用。具体物品是否存在、堆叠上限、世界与技能服务是否可用，仍以 Paper 的实际校验或运行结果为准。
