function mountEditor(root) {
  const entities = ["ZOMBIE", "HUSK", "VINDICATOR", "SKELETON", "WITHER_SKELETON", "BLAZE", "GUARDIAN", "DROWNED"];
  const events = { engage: "进入战斗", damaged: "受到伤害", phaseChange: "阶段变化",
    targetChange: "目标变化", released: "技能释放", pulse: "战斗周期" };
  const operands = { set: "赋值", add: "加上", multiply: "乘以" };
  const comparisons = { lt: "<", le: "≤", eq: "=", ne: "≠", ge: "≥", gt: ">" };
  const weightLabels = { melee: "近战", cast: "施法", approach: "接近", retreat: "后撤", wait: "等待" };
  const sample = () => ({ name: "遗迹守卫", entity: "HUSK", health: 60, speed: 1, damage: 4,
    sight: 18, reach: 2.5, weights: { melee: 1.2, approach: 1 } });
  let catalog = { mobs: { guard: sample() } };
  let selected = "guard";
  let yaml = "";
  let current = catalog;
  let editingJson = false;
  const expanded = new Set();

  function el(tag, cls, text) {
    const node = document.createElement(tag);
    if (cls) node.className = "tme-" + cls;
    if (text !== undefined) node.textContent = text;
    return node;
  }
  function button(label, click, cls = "button") {
    const node = el("button", cls, label);
    node.type = "button";
    node.addEventListener("click", click);
    return node;
  }
  function optionList(select, entries, value) {
    select.replaceChildren();
    for (const [key, name] of Object.entries(entries)) {
      const option = el("option", "", name);
      option.value = key;
      select.append(option);
    }
    select.value = value;
  }
  const shell = el("div", "editor");
  const left = el("section", "card");
  const right = el("section", "card");
  right.classList.add("tme-output");
  const top = el("div", "bar");
  const tabs = el("div", "tabs");
  const formTab = button("表单", () => switchMode(false), "tab");
  const jsonTab = button("JSON", () => switchMode(true), "tab");
  tabs.append(formTab, jsonTab);
  top.append(el("h2", "title", "模板编辑"), tabs);
  const form = el("div", "form");
  const jsonPanel = el("div", "json-panel");
  const json = el("textarea", "json");
  json.setAttribute("aria-label", "完整 JSON 配置");
  json.spellcheck = false;
  json.wrap = "off";
  json.addEventListener("input", preview);
  const file = el("input");
  file.type = "file";
  file.accept = ".json,application/json";
  file.hidden = true;
  file.addEventListener("change", async () => {
    const source = file.files[0];
    file.value = "";
    if (!source) return;
    try {
      json.value = await source.text();
      preview();
    } catch (error) {
      feedback.textContent = "读取失败 · " + error.message;
    }
  });
  const jsonTools = el("div", "buttons");
  const apply = button("应用 JSON", () => switchMode(false), "primary");
  jsonTools.append(button("导入 JSON", () => file.click()), button("放弃修改", () => switchMode(false, true)), apply);
  jsonPanel.append(el("p", "hint", "粘贴包含 mobs 的完整配置。应用后会保留其他模板和表单外的字段。"), json, file, jsonTools);
  left.append(top, form, jsonPanel);

  const outputBar = el("div", "bar");
  const status = el("span", "status");
  status.setAttribute("role", "status");
  outputBar.append(el("h2", "title", "mobs.yml"), status);
  const code = el("pre", "yaml");
  code.tabIndex = 0;
  code.setAttribute("aria-label", "YAML 预览");
  const feedback = el("div", "feedback");
  feedback.setAttribute("aria-live", "polite");
  const tools = el("div", "buttons");
  const copy = button("复制 YAML", async () => {
    const content = yaml;
    try {
      await navigator.clipboard.writeText(content);
      feedback.textContent = "YAML 已复制";
    } catch {
      const range = document.createRange();
      range.selectNodeContents(code);
      const selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
      feedback.textContent = "浏览器未授权剪贴板，已选中文本，请按 ⌘C 或 Ctrl+C";
    }
  });
  function download(name, content, type) {
    const url = URL.createObjectURL(new Blob([content], { type }));
    const link = el("a");
    link.href = url;
    link.download = name;
    document.body.append(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  const save = button("下载 YAML", () => download("mobs.yml", yaml, "application/yaml;charset=utf-8"), "primary");
  const saveJson = button("导出 JSON", () => download("mobs.json", JSON.stringify(current, null, 2) + "\n", "application/json"));
  tools.append(saveJson, copy, save);
  right.append(outputBar, code, feedback, tools);
  shell.append(left, right);
  root.replaceChildren(shell);

  function preview() {
    let error = "";
    try {
      current = editingJson ? JSON.parse(json.value) : catalog;
      if (!editingJson && form.querySelector("[aria-invalid=true]"))
        throw new Error("模板 ID 已被占用，请使用其他 ID");
      defineMobs(current);
      yaml = mobsYaml(current);
    } catch (e) {
      error = e.message || String(e);
      yaml = "";
    }
    for (const control of [save, saveJson, copy, apply]) control.disabled = !!error;
    status.textContent = error ? "检查未通过" : "校验通过";
    right.classList.toggle("tme-error", !!error);
    feedback.textContent = error || Object.keys(current.mobs).length + " 个模板 · " + (yaml.split("\n").length - 1) + " 行";
    code.textContent = error ? "修正配置后将恢复预览" : yaml;
  }

  function switchMode(toJson, discard = false) {
    if (editingJson !== toJson) {
      if (toJson) {
        if (form.querySelector("[aria-invalid=true]")) return;
        json.value = JSON.stringify(catalog, null, 2);
      } else if (!discard) {
        preview();
        if (apply.disabled) return;
        catalog = current;
        if (!Object.hasOwn(catalog.mobs, selected)) selected = Object.keys(catalog.mobs)[0];
      }
    }
    editingJson = toJson;
    form.hidden = toJson;
    jsonPanel.hidden = !toJson;
    formTab.setAttribute("aria-pressed", String(!toJson));
    jsonTab.setAttribute("aria-pressed", String(toJson));
    if (toJson) preview();
    else render();
  }

  function field(parent, label, key, value, kind, update, placeholder = "") {
    const wrapper = el("label", "field");
    wrapper.append(el("span", "", label));
    const choices = typeof kind === "object";
    const input = el(choices ? "select" : "input", "control");
    input.dataset.field = key;
    if (choices) optionList(input, kind, value ?? "");
    else {
      input.type = kind;
      if (kind === "number") input.step = "any";
      input.value = value ?? "";
      input.placeholder = placeholder;
    }
    input.addEventListener(choices ? "change" : "input", () => {
      update(kind === "number" ? (input.value === "" ? undefined : input.valueAsNumber) : input.value, input);
      preview();
    });
    wrapper.append(input);
    parent.append(wrapper);
    return input;
  }

  function bind(parent, obj, key, label, kind = "number", hint = "", required = false) {
    field(parent, label, key, obj[key], kind, value => {
      if (value === "" || value === undefined) {
        if (required) obj[key] = null;
        else delete obj[key];
      } else obj[key] = value;
    }, hint);
  }

  function section(key, name, summary) {
    const details = el("details", "section");
    details.dataset.section = key;
    details.open = expanded.has(key);
    const summaryNode = el("summary");
    summaryNode.append(el("span", "", name), el("small", "", summary));
    const body = el("div", "body");
    details.append(summaryNode, body);
    form.append(details);
    return body;
  }
  function group(parent) {
    const grid = el("div", "grid");
    parent.append(grid);
    return grid;
  }
  const treeHistory = new WeakMap();
  const treeEvents = Object.fromEntries(Object.entries(events).filter(([key]) => key !== "pulse"));
  const nodeKinds = { selector: "选择器", sequence: "序列", action: "动作", routine: "并行编排" };
  const guardKinds = { condition: "条件", event: "事件" };

  function behaviorEditor(mob) {
    const count = node => 1 + (node.selector ?? node.sequence ?? []).reduce((sum, child) => sum + count(child), 0);
    const total = mob.behavior ? count(mob.behavior) : 0;
    const panel = section("behavior", "行为树", total ? total + " / 64 节点" : (mob.extends ? "继承" : "可选"));
    const history = treeHistory.get(mob) ?? [];
    treeHistory.set(mob, history);
    function change(edit) {
      history.push(mob.behavior ? JSON.stringify(mob.behavior) : null);
      if (history.length > 12) history.shift();
      edit();
      render();
    }
    function command(label, edit, disabled = false, cls = "button") {
      const control = button(label, () => change(edit), cls);
      control.disabled = disabled;
      return control;
    }
    function order(items, index, label, end = items.length, min = 1) {
      const controls = el("div", "order");
      function move(to) {
        [items[to], items[index]] = [items[index], items[to]];
      }
      for (const [direction, step] of [["上移", -1], ["下移", 1]]) {
        const to = index + step;
        const item = command(direction, () => move(to), to < 0 || to >= end, "compact");
        item.title = direction + label;
        controls.append(item);
      }
      controls.append(command("删除" + label, () => items.splice(index, 1), end <= min, "minor"));
      return controls;
    }
    const newTrack = () => ({ steps: [{ action: "wait", delayTicks: 0 }] });

    function routineEditor(box, routine) {
      field(box, "受伤打断", "interruptOnDamage", routine.interruptOnDamage,
        { "": "默认开启", true: "开启", false: "关闭" }, value => {
          if (value === "") delete routine.interruptOnDamage;
          else routine.interruptOnDamage = value === "true";
        });
      routine.parallel.forEach((track, i) => {
        const trackBox = el("div", "track");
        trackBox.dataset.track = i;
        const title = el("div", "row");
        title.append(el("strong", "", "轨道 " + (i + 1)), order(routine.parallel, i, "轨道"));
        trackBox.append(title);
        bind(trackBox, track, "repeat", "重复次数", "number", "默认 1，最多 16");
        track.steps.forEach((step, j) => {
          const line = el("div", "step");
          line.dataset.step = j;
          const fields = group(line);
          bind(fields, step, "action", "步骤 " + (j + 1), weightLabels);
          bind(fields, step, "delayTicks", "延迟刻数", "number", "默认 0");
          line.append(order(track.steps, j, "步骤"));
          trackBox.append(line);
        });
        trackBox.append(command("添加步骤", () => track.steps.push({ action: "wait" }), track.steps.length >= 16));
        box.append(trackBox);
      });
      box.append(command("添加轨道", () => routine.parallel.push(newTrack()), routine.parallel.length >= 4));
    }

    function draw(parent, node, replace, path, depth, controls, isGuard = false) {
      const kind = Object.keys(node)[0];
      const box = el("div", "node");
      box.dataset.node = path;
      box.dataset.kind = kind;
      const title = el("div", "row");
      const type = el("select", "control");
      type.dataset.field = "nodeType";
      type.setAttribute("aria-label", "节点类型 " + path);
      const choices = isGuard ? guardKinds : nodeKinds;
      optionList(type, choices, kind);
      for (const option of type.options) {
        if (option.value === kind) continue;
        const wraps = option.value === "selector" || option.value === "sequence";
        if (wraps && (depth >= 8 || total - count(node) + 2 > 64)) option.disabled = true;
      }
      type.addEventListener("change", () => change(() => {
        const child = kind === "action" || kind === "routine" ? node : { action: "melee" };
        switch (type.value) {
          case "selector": replace({ selector: [child] }); break;
          case "sequence": replace({ sequence: [child] }); break;
          case "routine": replace({ routine: { parallel: [newTrack()] } }); break;
          case "condition": replace({ condition: { field: "health", op: "le", value: 0.5 } }); break;
          case "event": replace({ event: "engage" }); break;
          case "action": replace({ action: "melee" }); break;
        }
      }));
      title.append(el("span", "node-index", path === "root" ? "根" : path.slice(5).split(".").map(n => +n + 1).join(".")), type);
      if (controls) title.append(controls);
      box.append(title);
      if (kind === "action") bind(box, node, "action", "执行动作", weightLabels);
      if (kind === "event") bind(box, node, "event", "触发事件", treeEvents);
      if (kind === "condition") {
        bind(box, node.condition, "field", "读取字段", "text", "health 或 combat.hits", true);
        const fields = group(box);
        bind(fields, node.condition, "op", "比较", comparisons);
        bind(fields, node.condition, "value", "数值", "number", "", true);
      }
      if (kind === "routine") routineEditor(box, node.routine);
      if (kind === "selector" || kind === "sequence") {
        const children = node[kind];
        const sequence = kind === "sequence";
        const end = children.length - (sequence ? 1 : 0);
        const full = total >= 64 || depth >= 8;
        const add = el("div", "order");
        if (sequence) {
          add.append(command("添加条件", () => children.splice(end, 0,
            { condition: { field: "health", op: "le", value: 0.5 } }), full));
          add.append(command("添加事件", () => children.splice(end, 0, { event: "engage" }), full));
        } else {
          add.append(command("添加分支", () => children.push({ action: "melee" }), full));
        }
        box.append(add);
        children.forEach((child, i) => {
          const tools = i < end ? order(children, i, sequence ? "前置" : "分支", end, sequence ? 0 : 1) : null;
          draw(box, child, value => { children[i] = value; }, path + "." + i, depth + 1, tools, sequence && i < end);
        });
      }
      parent.append(box);
    }

    const bar = el("div", "row");
    if (mob.behavior) bar.append(command("移除行为树", () => delete mob.behavior, false, "minor"));
    else bar.append(command("添加行为树", () => { mob.behavior = { selector: [{ action: "melee" }] }; }, false, "primary"));
    if (history.length) bar.append(button("撤销结构修改", () => {
      const previous = history.pop();
      if (previous === null) delete mob.behavior;
      else mob.behavior = JSON.parse(previous);
      render();
    }));
    panel.append(bar);
    if (!mob.behavior) return;
    panel.append(el("p", "hint", "选择器按顺序尝试分支。序列先检查条件和事件，再执行末项。更换节点类型会替换该子树。"));
    draw(panel, mob.behavior, node => { mob.behavior = node; }, "root", 1);
  }

  function expressions(entry, model, key, label) {
    const action = key === "actions";
    const rows = model[key] ?? [];
    rows.forEach((row, i) => {
      const line = el("div", "expression");
      bind(line, row, action ? "key" : "field", action ? "写入变量" : "读取字段", "text", "", true);
      bind(line, row, "op", "运算", action ? operands : comparisons);
      bind(line, row, "value", "数值", "number", "", true);
      if (!action || rows.length > 1 || model.trigger) line.append(button("移除" + label, () => {
        rows.splice(i, 1);
        if (!rows.length) delete model[key];
        render();
      }, "minor"));
      entry.append(line);
    });
    if (rows.length < 8) entry.append(button("添加" + label, () => {
      model[key] ??= [];
      model[key].push(action ? { op: "add", key: "combat.hits", value: 1 } :
        { field: key === "filters" ? "targetHealth" : "health", op: "le", value: 0.5 });
      render();
    }));
  }

  function combatEditor(mob, key, label, max, initial, edit) {
    const items = mob.combat?.[key] ?? [];
    const panel = section(key, label, items.length + " 条");
    items.forEach((item, i) => {
      const entry = el("div", "rule");
      edit(entry, group(entry), item);
      entry.append(button("删除" + label, () => {
        items.splice(i, 1);
        if (!items.length) delete mob.combat[key];
        if (!Object.keys(mob.combat).length) delete mob.combat;
        render();
      }, "minor"));
      panel.append(entry);
    });
    if (items.length < max) panel.append(button("添加" + label, () => {
      mob.combat ??= {};
      mob.combat[key] ??= [];
      mob.combat[key].push(initial);
      render();
    }));
  }

  function render() {
    for (const item of form.querySelectorAll("details")) {
      if (item.open) expanded.add(item.dataset.section);
      else expanded.delete(item.dataset.section);
    }
    form.replaceChildren();
    const mob = catalog.mobs[selected];
    const toolbar = el("div", "chooser");
    const pick = el("select", "control");
    pick.setAttribute("aria-label", "选择模板");
    const refreshOptions = () => optionList(pick, Object.fromEntries(Object.keys(catalog.mobs).map(k => [k, k])), selected);
    refreshOptions();
    pick.addEventListener("change", () => { selected = pick.value; render(); });
    toolbar.append(pick, button("新增模板", () => {
      let i = 1;
      while (Object.hasOwn(catalog.mobs, "mob_" + i)) i++;
      selected = "mob_" + i;
      catalog.mobs[selected] = sample();
      render();
    }));
    form.append(toolbar);
    const base = group(form);
    field(base, "模板 ID", "id", selected, "text", (value, input) => {
      const conflict = value !== selected && Object.hasOwn(catalog.mobs, value);
      input.setAttribute("aria-invalid", String(conflict));
      if (conflict) return;
      const prior = selected;
      catalog.mobs = Object.fromEntries(Object.entries(catalog.mobs).map(([k, v]) => [k === prior ? value : k, v]));
      for (const entry of Object.values(catalog.mobs)) {
        if (entry.extends === prior) entry.extends = value;
        for (const phase of entry.phases ?? []) if (phase.summon?.mob === prior) phase.summon.mob = value;
        for (const cue of entry.combat?.cues ?? []) if (cue.event === "link" && cue.id === prior) cue.id = value;
        for (const source of [...(entry.combat?.modifiers ?? []), ...(entry.rules ?? []),
          ...(entry.phases ?? []).flatMap(phase => phase.skills ?? [])])
          for (const item of [...(source.conditions ?? []), ...(source.trigger?.filters ?? [])])
            if (item.field === "summonDistance." + prior) item.field = "summonDistance." + value;
      }
      for (const map of [catalog.spawns, catalog.natural]) {
        for (const rule of Object.values(map ?? {})) if (rule.mob === prior) rule.mob = value;
      }
      selected = value;
      refreshOptions();
    });
    bind(base, mob, "name", "显示名称", "text", mob.extends ? "继承" : selected);
    const choices = Object.fromEntries(entities.map(id => [id, id]));
    if (mob.extends) choices[""] = "继承";
    field(base, "实体", "entity", mob.entity, choices, value => {
      if (!value) delete mob.entity;
      else {
        mob.entity = value;
        if (value === "BLAZE" || value === "DROWNED" || value === "GUARDIAN") {
          mob.movement ??= {};
          mob.movement.mode = value === "BLAZE" ? "fly" : "swim";
        } else if (mob.movement?.mode === "swim") mob.movement.mode = "ground";
      }
    });
    for (const [key, label, hint] of [
      ["health", "生命", 20], ["speed", "速度倍率", 1], ["damage", "伤害", 4],
      ["sight", "警戒距离", 18], ["reach", "近战距离", 2.5],
    ]) bind(base, mob, key, label, "number", mob.extends ? "继承" : "默认 " + hint);
    const presetHint = el("p", "hint");
    function describePreset() {
      const summary = {
        melee: "优先接近和近战，攻击间隔默认 16 刻。",
        ranged: "倾向后撤和施法，默认保持 6 格距离。",
        caster: "优先施法，默认保持 4 格距离。",
        guard: "仇恨衰减较慢，更少切换目标。",
      };
      presetHint.textContent = (summary[mob.ai] ?? (mob.extends ? "沿用父模板的预设。" : "使用基础行为。"))
        + "手动填写的参数优先。";
    }
    field(base, "AI 预设", "ai", mob.ai, {
      "": mob.extends ? "继承模板" : "不指定",
      melee: "近战", ranged: "远程", caster: "施法", guard: "守卫",
    }, value => {
      if (value) mob.ai = value;
      else delete mob.ai;
      describePreset();
    });
    bind(base, mob, "keepDistance", "保持距离", "number", mob.extends ? "继承或使用预设" : "使用默认值");
    describePreset();
    form.append(presetHint);
    if (mob.extends) form.append(el("p", "hint", "继承自 " + mob.extends + "，嵌套字段整段覆盖。"));

    const boss = section("boss", "首领参数", mob.boss ? "已配置" : "可选");
    const bossGrid = group(boss);
    field(bossGrid, "首领血条", "bossBar", mob.bossBar, { "": "默认", true: "显示", false: "隐藏" }, value => {
      if (value === "") delete mob.bossBar;
      else mob.bossBar = value === "true";
    });
    if (mob.boss) {
      bind(bossGrid, mob.boss, "pool", "共享生命池", "text", "独立");
      for (const [key, label, hint] of [["shield", "护盾", 0], ["enrageTicks", "狂暴等待", 0],
        ["enrageDamage", "伤害倍率", 1.5], ["enrageSpeed", "速度倍率", 1.2], ["wipeTicks", "重置等待", 100]])
        bind(bossGrid, mob.boss, key, label, "number", "默认 " + hint);
    }
    boss.append(button(mob.boss ? "移除首领参数" : "添加首领参数", () => {
      if (mob.boss) delete mob.boss;
      else mob.boss = { shield: 10, enrageTicks: 200 };
      render();
    }));
    const weights = section("weights", "AI 权重", "0 – 10");
    const weightGrid = group(weights);
    for (const [key, label] of Object.entries(weightLabels)) {
      field(weightGrid, label, key, mob.weights?.[key], "number", value => {
        if (value !== undefined) {
          mob.weights ??= {};
          mob.weights[key] = value;
        } else if (mob.weights) delete mob.weights[key];
      }, "使用默认值");
    }
    combatEditor(mob, "modifiers", "伤害修饰", 16, {event:"incoming", multiplier:1}, (entry, grid, row) => {
      bind(grid, row, "event", "伤害事件", {incoming:"受到伤害", melee:"近战命中"});
      bind(grid, row, "source", "对方类型", {"":"不限", any:"任意", player:"玩家", mob:"生物", environment:"环境"});
      bind(grid, row, "multiplier", "基础倍率", "number", "默认 1");
      bind(grid, row, "stacks", "状态 ID", "text", "可选");
      bind(grid, row, "perStack", "每层追加倍率");
      bind(grid, row, "cap", "最多计算层数");
      expressions(entry, row, "conditions", "条件");
    });
    combatEditor(mob, "cues", "战斗提示", 64, {event:"idle", text:"战斗中"}, (_, grid, cue) => {
      field(grid, "时机", "event", cue.event, {idle:"待机", cast:"施法", release:"释放", phase:"阶段", break:"破招",
        victory:"胜利", link:"连线", stacks:"状态层数"}, event => {
        cue.event = event;
        if (event !== "link") { delete cue.range; delete cue.color; }
        if (event !== "cast") delete cue.progress;
        if (!["link","stacks"].includes(event)) delete cue.endSound;
        if (["idle","break","victory"].includes(event)) delete cue.id;
        render();
      });
      if (!["idle","break","victory"].includes(cue.event)) bind(grid, cue, "id", "关联 ID", "text");
      bind(grid, cue, "text", "提示内容", "text");
      bind(grid, cue, "channel", "显示位置", {"":"默认", bar:"动作栏", chat:"聊天", title:"标题"});
      bind(grid, cue, "subtitle", "副标题", "text");
      bind(grid, cue, "sound", "音效", "text");
      bind(grid, cue, "pitch", "音高");
      if (cue.event === "cast") field(grid, "进度条", "progress", cue.progress, {"":"隐藏", true:"显示"},
        value => { cue.progress = value === "true"; });
      if (["link","stacks"].includes(cue.event)) bind(grid, cue, "endSound", "结束音效", "text");
      if (cue.event === "link") {
        bind(grid, cue, "range", "连线距离");
        bind(grid, cue, "color", "颜色（RGB 整数）");
      }
    });
    behaviorEditor(mob);
    const rules = section("rules", "事件规则", String(mob.rules?.length ?? 0) + " 条");
    (mob.rules ?? []).forEach((rule, index) => {
      const entry = el("div", "rule");
      const head = el("div", "row");
      head.append(el("strong", "", "规则 " + (index + 1)), button("删除规则", () => {
        mob.rules.splice(index, 1);
        if (!mob.rules.length) delete mob.rules;
        render();
      }, "minor"));
      entry.append(head);
      const basic = group(entry);
      bind(basic, rule, "event", "触发事件", events);
      bind(basic, rule, "cooldownTicks", "冷却刻数", "number", "默认 0");
      if (rule.trigger) {
        bind(basic, rule.trigger, "skill", "技能 ID", "text", "pack:skill", true);
        bind(basic, rule.trigger, "level", "技能等级", "number", "默认 1");
        field(basic, "施法目标", "target", rule.trigger.target,
          {self: "自身", home: "出生点", target: "当前目标", attacker: "攻击者（仅受伤）", participant:"战斗参与者"}, value => {
            rule.trigger.target = value;
            if (value !== "participant")
              for (const key of ["sort","rank","minRange","range","filters"]) delete rule.trigger[key];
            if (value !== "home") {
              delete rule.trigger.x;
              delete rule.trigger.z;
            }
            render();
          });
        if (rule.trigger.target === "home") {
          bind(basic, rule.trigger, "x", "X 偏移");
          bind(basic, rule.trigger, "z", "Z 偏移");
        }
        if (rule.trigger.target === "participant") {
          bind(basic, rule.trigger, "sort", "排序", {"":"默认最近", nearest:"最近", farthest:"最远", lowestHealth:"最低血量比例", threat:"最高仇恨"});
          bind(basic, rule.trigger, "rank", "第几名", "number", "默认 1");
          bind(basic, rule.trigger, "minRange", "最小距离");
          bind(basic, rule.trigger, "range", "最大距离");
          expressions(entry, rule.trigger, "filters", "目标过滤");
        }
        entry.append(button("移除技能", () => {
          delete rule.trigger;
          render();
        }, "minor"));
      } else entry.append(button("触发技能", () => {
        rule.trigger = {skill: "", target: rule.event === "damaged" ? "attacker" : "self"};
        render();
      }));
      expressions(entry, rule, "conditions", "条件");
      expressions(entry, rule, "actions", "动作");
      rules.append(entry);
    });
    if ((mob.rules?.length ?? 0) < 32) rules.append(button("添加规则", () => {
      mob.rules ??= [];
      mob.rules.push({ event: "damaged", actions: [{ op: "add", key: "combat.hits", value: 1 }] });
      render();
    }, "primary"));
    preview();
  }
  switchMode(false);
}
