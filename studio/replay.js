// Offline replay viewer. Imported files are parsed as data and never injected as markup.
(() => {
  "use strict";
  const format = "tickstage.mobs.replay.v1";
  const instances = new WeakMap();
  const actions = new Map(Object.entries({
    WAIT: "等待", MELEE: "近战", RETREAT: "后撤", CAST: "施法", APPROACH: "接近",
    RETURN_HOME: "归位", "-": "未决策"
  }));
  const states = new Map(Object.entries({
    COMBAT: "交战", RETURNING: "归位", DEAD: "死亡", REMOVED: "移除",
    ACTIVE: "活跃", IDLE: "待机", SLEEP: "休眠"
  }));
  const reasons = new Map(Object.entries({
    inside_buffer: "距离过近", safe_distance: "距离安全", cast_ready: "可以施法",
    unavailable: "暂不可用", out_of_range: "超出范围", melee_ready: "近战就绪",
    cooldown: "冷却中", close_distance: "需要接近", in_position: "已就位",
    fallback: "备用动作", disabled: "权重为零", lost_sight: "视线丢失",
    no_target: "没有目标", home: "已归位", leash_or_no_target: "超出边界或失去目标"
  }));
  const nameOf = (map, value) => map.get(value) ?? value;
  const number = value => Number(value.toFixed(2)).toString();

  function example() {
    const frames = [];
    for (let tick = 0; tick <= 200; tick += 5) {
      const a = tick / 200;
      const action = tick < 50 ? "APPROACH" : tick < 80 ? "CAST" : tick < 100 ? "RETREAT"
        : tick < 140 ? "APPROACH" : tick < 160 ? "MELEE" : tick < 200 ? "RETURN_HOME" : "WAIT";
      const active = tick < 160;
      const x = tick < 50 ? tick * 0.16 : tick < 80 ? 8 : tick < 100 ? 8 - (tick - 80) * .16
        : tick < 140 ? 4.8 + (tick - 100) * .18 : tick < 160 ? 12 : (200 - tick) * .3;
      const z = 2.5 * Math.sin(a * 2 * Math.PI);
      const scores = ["RETREAT", "CAST", "MELEE", "APPROACH", "WAIT"].map(key => {
        const value = action === key ? .95 : key === "WAIT" ? .1 : 0;
        return "Score[action=" + key + ", value=" + value + ", reason=demo]";
      });
      frames.push({
        tick, x, y: 64, z, health: tick === 200 ? 100 : tick >= 100 ? 36 : tick >= 60 ? 74 : 100,
        state: active ? "COMBAT" : tick === 200 ? "IDLE" : "RETURNING",
        phase: tick >= 100 && tick < 200 ? "pressure" : "opening", action, tier: tick === 200 ? "IDLE" : "ACTIVE",
        target: active ? "示例玩家" : null, targetX: active ? 12 + Math.sin(a * 8) : null,
        targetZ: active ? 2 * Math.cos(a * 12) : null,
        trace: "模拟数据 · tick=" + tick + " scores=[" + (active ? scores.join(", ") : "") + "]"
      });
    }
    return { format, template: "demo:guard", maxHealth: 100, frames };
  }

  function validate(data) {
    const text = v => typeof v === "string" && v.length <= 128 && v.trim().length > 0;
    if (data?.format !== format) throw Error("需要 " + format + " 格式的 JSON 文件");
    if (!text(data.template) || !Number.isFinite(data.maxHealth) || data.maxHealth <= 0)
      throw Error("模板或最大生命值无效");
    if (!Array.isArray(data.frames) || !data.frames.length || data.frames.length > 1200)
      throw Error("回放需包含 1 至 1200 帧");
    let previous = -1;
    const coordinate = value => Number.isFinite(value) && Math.abs(value) <= 1e8;
    data.frames.forEach((frame, i) => {
      if (!frame || !Number.isSafeInteger(frame.tick) || frame.tick < 0 || frame.tick < previous
          || ![frame.x, frame.y, frame.z].every(coordinate)
          || !Number.isFinite(frame.health) || frame.health < 0
          || ![frame.state, frame.phase, frame.action, frame.tier].every(text)
          || typeof frame.trace !== "string" || frame.trace.length > 8192
          || (frame.target != null && !text(frame.target))
          || ((frame.targetX != null || frame.targetZ != null) &&
            !(coordinate(frame.targetX) && coordinate(frame.targetZ)))) {
        throw Error("第 " + (i + 1) + " 帧字段无效或 tick 发生倒退");
      }
      previous = frame.tick;
    });
    return data;
  }

  function el(tag, cls, label) {
    const node = document.createElement(tag);
    if (cls) node.className = "tsr-" + cls;
    if (label != null) node.textContent = label;
    return node;
  }
  const div = (cls, ...children) => {
    const box = el("div", cls);
    box.append(...children);
    return box;
  };
  function button(label, cls, click) {
    const btn = el("button", cls, label);
    btn.type = "button";
    btn.addEventListener("click", click);
    return btn;
  }

  function showScores(panel, frame) {
    panel.replaceChildren();
    const pattern = /Score\[action=([A-Z_]+), value=([+\-.\dEe]+), reason=([^\]]{1,128})\]/g;
    const scores = [];
    for (const [, action, value, reason] of frame.trace.matchAll(pattern)) {
      if (Number.isFinite(+value)) scores.push({ action, value: +value, reason });
      if (scores.length >= 12) break;
    }
    if (!scores.length) {
      panel.append(el("p", "muted", "该帧未记录候选评分"));
      return;
    }
    const maximum = Math.max(1, ...scores.map(s => s.value));
    for (const score of scores) {
      const bar = el("i");
      bar.style.width = Math.max(0, score.value / maximum * 100) + "%";
      const [code, weight] = score.reason.split("*");
      const why = (code === "demo" ? "模拟评分" : nameOf(reasons, code)) + (weight ? " × " + weight : "");
      const row = div("score",
        div("score-title", el("strong", "", nameOf(actions, score.action)), el("span", "", why),
          el("b", "", number(score.value))),
        div("bar", bar));
      if (score.action === frame.action) row.classList.add("tsr-chosen");
      panel.append(row);
    }
  }

  function bounds(frames) {
    let left = Infinity, right = -Infinity, top = Infinity, bottom = -Infinity;
    function include(x, z) {
      left = Math.min(left, x); right = Math.max(right, x);
      top = Math.min(top, z); bottom = Math.max(bottom, z);
    }
    for (const f of frames) {
      include(f.x, f.z);
      if (f.targetX != null) include(f.targetX, f.targetZ);
    }
    return { x: (left + right) / 2, z: (top + bottom) / 2,
      width: Math.max(right - left, 6), height: Math.max(bottom - top, 6) };
  }

  function drawMap(canvas, frames, index, area) {
    const w = canvas.clientWidth, h = canvas.clientHeight;
    if (w < 90 || h < 90) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const cw = Math.round(w * dpr), ch = Math.round(h * dpr);
    if (canvas.width !== cw || canvas.height !== ch) {
      canvas.width = cw; canvas.height = ch;
    }
    const ctx = canvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);
    const scale = Math.min((w - 76) / area.width, (h - 76) / area.height);
    const px = x => w / 2 + (x - area.x) * scale;
    const pz = z => h / 2 + (z - area.z) * scale;
    const unit = Math.pow(2, Math.ceil(Math.log2(30 / scale)));
    const step = unit * scale;
    ctx.strokeStyle = "#203036"; ctx.lineWidth = 1;
    ctx.beginPath();
    for (let x = px(0) % step; x < w; x += step) {
      ctx.moveTo(x, 0); ctx.lineTo(x, h);
    }
    for (let z = pz(0) % step; z < h; z += step) {
      ctx.moveTo(0, z); ctx.lineTo(w, z);
    }
    ctx.stroke();
    ctx.fillStyle = "#92a9af"; ctx.font = "11px monospace";
    ctx.fillText("北 ↑  −Z", 12, 20);
    ctx.fillText("网格间距 " + unit + " 格", 12, h - 12);
    const f = frames[index], x = px(f.x), z = pz(f.z);
    ctx.lineJoin = ctx.lineCap = "round";
    function path(start, end, color, width) {
      ctx.beginPath();
      for (let i = start; i <= end; i++) ctx.lineTo(px(frames[i].x), pz(frames[i].z));
      ctx.strokeStyle = color; ctx.lineWidth = width; ctx.stroke();
    }
    ctx.setLineDash([5, 6]);
    path(index, frames.length - 1, "#52676d", 1.5);
    ctx.setLineDash([]);
    path(0, index, "#66e3c4", 2.5);
    function dot(cx, cz, r, color) {
      ctx.beginPath(); ctx.arc(cx, cz, r, 0, 2 * Math.PI);
      ctx.fillStyle = color; ctx.fill();
    }
    dot(px(frames[0].x), pz(frames[0].z), 4, "#a6b7bd");
    if (f.targetX != null) {
      const tx = px(f.targetX), tz = pz(f.targetZ);
      ctx.beginPath(); ctx.moveTo(x,z); ctx.lineTo(tx,tz);
      ctx.setLineDash([3, 4]); ctx.strokeStyle = "#ffc685a6"; ctx.lineWidth = 1; ctx.stroke();
      ctx.setLineDash([]);
      ctx.beginPath(); ctx.moveTo(tx, tz-10); ctx.lineTo(tx+10, tz);
      ctx.lineTo(tx, tz+10); ctx.lineTo(tx-10, tz); ctx.closePath();
      ctx.strokeStyle = "#ffc685"; ctx.lineWidth = 2; ctx.stroke();
    }
    dot(x,z,15,"#66e3c433"); dot(x,z,8,"#112023"); dot(x,z,6,"#66e3c4");
  }

  window.mountReplay = function mountReplay(root) {
    instances.get(root)?.();
    const shell = el("section", "viewer");
    const source = el("span", "badge"), template = el("strong", "template");
    const file = el("input");
    file.type = "file"; file.accept = ".json,application/json"; file.hidden = true;
    const error = el("p", "error");
    error.setAttribute("role", "alert");
    const header = div("header",
      div("title", el("h2", "", "战斗回放"), source, template),
      div("tools",
        button("载入示例", "minor", () => { request++; demo(); }),
        button("导入回放 JSON", "primary", () => file.click()), file));

    const canvas = el("canvas", "map");
    canvas.setAttribute("role", "img");
    canvas.setAttribute("aria-label", "怪物位置及目标的水平俯视图");
    const pos = el("span", "pos"), distance = el("span", "distance");
    const map = div("panel",
      div("map-head", el("strong", "", "俯视轨迹"),
        div("legend", el("span", "", "● 怪物"), el("span", "", "◇ 目标"), el("span", "", "┄ 后续轨迹"))),
      canvas, div("map-foot", pos, distance));

    const health = el("strong"), hpBar = el("i");
    const action = el("strong", "action"), state = el("span", "muted");
    const phase = el("b"), tier = el("b"), target = el("b"), scores = el("div", "scores");
    const frameStats = div("stats",
      div("stat", el("span", "", "阶段"), phase),
      div("stat", el("span", "", "调度"), tier),
      div("stat", el("span", "", "目标"), target));
    const inspector = div("panel",
      div("inspector",
        div("split", action, state),
        div("split", el("span", "muted", "生命值"), health),
        div("hp", hpBar), frameStats,
        el("strong", "score-head", "AI 候选评分"), scores));

    const scrub = el("input", "scrub");
    scrub.type = "range"; scrub.step = "1"; scrub.setAttribute("aria-label", "回放时间轴");
    const rate = el("select", "rate");
    rate.setAttribute("aria-label", "播放速度");
    for (const speed of [.25, .5, 1, 1.5, 2, 4]) rate.add(new Option(speed + "×", speed));
    rate.value = "1";
    const play = button("播放", "primary", () => playing ? pause() : start());
    const prev = button("上一帧", "minor", () => seek(index - 1));
    const next = button("下一帧", "minor", () => seek(index + 1));
    const time = el("span", "time"), frameCount = el("span", "muted");
    const timeline = div("panel", div("transport",
      div("tools", prev, play, next, rate), scrub, div("timebox", time, frameCount)));
    const events = div("events");
    const raw = el("pre", "trace");
    const details = el("details", "panel");
    details.append(el("summary", "", "诊断原文 · Actor.trace"), raw);
    shell.append(header, error, div("main", map, inspector), timeline,
      div("panel", div("event-head", el("strong", "", "动作与事件"), el("span", "muted", "点击跳转到对应帧")), events),
      details);
    root.replaceChildren(shell);

    let data, area, changes = [], index = 0, cursor = 0, lastTime = 0, animation, playing = false, request = 0;
    const firstTick = () => data.frames[0].tick;
    const lastTick = () => data.frames.at(-1).tick;
    const clock = tick => ((tick - firstTick()) / 20).toFixed(2) + " s";

    function refresh() {
      const f = data.frames[index];
      drawMap(canvas, data.frames, index, area);
      pos.textContent = "X " + number(f.x) + "   Y " + number(f.y) + "   Z " + number(f.z);
      distance.textContent = f.targetX == null ? "无目标坐标" :
        "水平距离 " + number(Math.hypot(f.targetX - f.x, f.targetZ - f.z)) + " 格";
      action.textContent = nameOf(actions, f.action);
      state.textContent = nameOf(states, f.state);
      phase.textContent = phase.title = f.phase;
      tier.textContent = nameOf(states, f.tier);
      target.title = f.target ?? "";
      target.textContent = f.target ? (f.target.length > 12 ? f.target.slice(0, 8) + "…" : f.target) : "无";
      health.textContent = number(f.health) + " / " + number(data.maxHealth);
      hpBar.style.width = Math.min(f.health / data.maxHealth * 100, 100) + "%";
      showScores(scores, f);
      raw.textContent = f.trace || "该帧没有诊断记录";
      prev.disabled = index === 0;
      next.disabled = index === data.frames.length - 1;
      frameCount.textContent = "帧 " + (index + 1) + " / " + data.frames.length + " · " + f.tick + " tick";
      const current = changes.findLast(change => change.index <= index).node;
      if (!current.hasAttribute("aria-current")) {
        events.querySelector("[aria-current]")?.removeAttribute("aria-current");
        current.setAttribute("aria-current", "true");
        if (playing) events.scrollLeft = current.offsetLeft - events.clientWidth / 3;
      }
    }

    function renderAt(tick, exactIndex) {
      cursor = Math.max(firstTick(), Math.min(lastTick(), tick));
      const at = exactIndex ?? data.frames.findLastIndex(f => f.tick <= cursor);
      if (at !== index) {
        index = at;
        refresh();
      }
      scrub.value = String(Math.floor(cursor));
      time.textContent = clock(cursor) + " / " + clock(lastTick());
    }

    function pause() {
      playing = false;
      cancelAnimationFrame(animation);
      play.textContent = "播放";
    }
    function seek(i) {
      pause();
      if (i >= 0 && i < data.frames.length) renderAt(data.frames[i].tick, i);
    }
    function advance(now) {
      if (!playing) return;
      renderAt(cursor + Math.max(0, now - lastTime) * Number(rate.value) / 50);
      lastTime = now;
      if (cursor >= lastTick()) pause();
      else animation = requestAnimationFrame(advance);
    }
    function start() {
      if (cursor >= lastTick()) renderAt(firstTick(), 0);
      playing = true;
      play.textContent = "暂停";
      lastTime = performance.now();
      animation = requestAnimationFrame(advance);
    }
    scrub.addEventListener("input", () => { pause(); renderAt(Number(scrub.value)); });

    function updateEvents() {
      changes = [];
      const fragment = document.createDocumentFragment();
      data.frames.forEach((f, i) => {
        const previous = data.frames[i - 1], label = [];
        if (!previous || previous.action !== f.action) label.push(nameOf(actions, f.action));
        if (previous && previous.phase !== f.phase) label.push("阶段 " + f.phase);
        if (previous && previous.state !== f.state) label.push(nameOf(states, f.state));
        if (previous && previous.target !== f.target) label.push(f.target ? "切换目标" : "失去目标");
        if (previous && previous.health !== f.health) {
          const delta = f.health - previous.health;
          label.push((delta > 0 ? "+" : "") + number(delta) + " HP");
        }
        if (!label.length) return;
        const node = button("", "event", () => seek(i));
        node.append(el("span", "", f.tick + " t"), el("b", "", label.join(" · ")));
        node.title = node.textContent;
        fragment.append(node);
        changes.push({ node, index: i });
      });
      events.replaceChildren(fragment);
      events.scrollLeft = 0;
    }

    function load(input, label, simulated = false) {
      const valid = validate(input);
      pause();
      data = valid;
      area = bounds(data.frames);
      source.textContent = label;
      source.classList.toggle("tsr-demo", simulated);
      template.textContent = data.template;
      error.textContent = "";
      scrub.min = String(firstTick()); scrub.max = String(lastTick());
      scrub.disabled = play.disabled = firstTick() === lastTick();
      updateEvents();
      index = -1;
      renderAt(firstTick(), 0);
    }
    function demo() {
      try {
        if (window.demoReplay) load(window.demoReplay, "内置回放");
        else load(example(), "模拟数据", true);
      } catch (e) {
        load(example(), "模拟数据", true);
        error.textContent = "内置回放无法读取。" + e.message;
      }
    }
    file.addEventListener("change", async () => {
      const selected = file.files[0];
      if (!selected) return;
      const id = ++request;
      file.value = "";
      pause();
      try {
        if (selected.size > 64 * 1024 * 1024) throw Error("文件超过 64 MiB");
        const content = await selected.text();
        if (request === id) load(JSON.parse(content.replace(/^\uFEFF/, "")), "本地文件");
      } catch (e) {
        if (request === id) error.textContent = e instanceof SyntaxError ? "文件不是有效的 JSON" : "无法载入。" + e.message;
      }
    });
    const observer = new ResizeObserver(() => {
      if (data) drawMap(canvas, data.frames, index, area);
    });
    observer.observe(canvas);
    const destroy = () => { request++; pause(); observer.disconnect(); instances.delete(root); };
    instances.set(root, destroy);
    demo();
    return destroy;
  };
})();
