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
        tick, x, y: 64 + 2.5 * Math.sin(a*Math.PI) ** 2, z, health: tick === 200 ? 100 : tick >= 100 ? 36 : tick >= 60 ? 74 : 100,
        state: active ? "COMBAT" : tick === 200 ? "IDLE" : "RETURNING",
        phase: tick >= 100 && tick < 200 ? "pressure" : "opening", action, tier: tick === 200 ? "IDLE" : "ACTIVE",
        target: active ? "示例玩家" : null, targetX: active ? 12 + Math.sin(a * 8) : null,
        targetY: active ? 64 : null,
        routine: tick < 80 ? "RUNNING routineSteps=" + (tick < 50 ? 1 : 2) + " routineSkipped=0 routineReason=selected"
          : "IDLE routineSteps=2 routineSkipped=0 routineReason=completed",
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
          || (frame.targetY != null && !coordinate(frame.targetY))
          || (frame.routine != null && (typeof frame.routine !== "string" || frame.routine.length > 8192))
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
    let low = Infinity, high = -Infinity;
    function include(x, z, y) {
      if (y != null) { low = Math.min(low, y); high = Math.max(high, y); }
      left = Math.min(left, x); right = Math.max(right, x);
      top = Math.min(top, z); bottom = Math.max(bottom, z);
    }
    for (const f of frames) {
      include(f.x, f.z, f.y);
      if (f.targetX != null) include(f.targetX, f.targetZ, f.targetY);
    }
    return { low, high, x: (left + right) / 2, z: (top + bottom) / 2,
      width: Math.max(right - left, 6), height: Math.max(bottom - top, 6) };
  }


  // Orthographic camera in Minecraft world coordinates. Depth orders the cuboid faces;
  // the grid is the lowest observed elevation, not a reconstruction of world terrain.
  function drawScene(ctx, w, h, frames, index, area, camera) {
    const f = frames[index], ground = area.low;
    const cy = Math.cos(camera.yaw), sy = Math.sin(camera.yaw);
    const cp = Math.cos(camera.pitch), sp = Math.sin(camera.pitch);
    const middle = (area.high + ground) / 2 + 1;
    const width = area.width * Math.abs(cy) + area.height * Math.abs(sy);
    const depth = area.width * Math.abs(sy) + area.height * Math.abs(cy);
    const scale = Math.min((w - 74) / width, (h - 100) / (depth * sp + (area.high - ground + 2) * cp), 54)
        * camera.zoom;
    // Zoom towards the actor, so zooming in never pushes it out of the viewport.
    const focus = camera.follow ? 1 : Math.max(0, 1 - 1 / camera.zoom);
    const centerX = area.x + (f.x - area.x) * focus;
    const centerY = middle + (f.y + 1 - middle) * focus;
    const centerZ = area.z + (f.z - area.z) * focus;

    function project(x, y, z) {
      x -= centerX; y -= centerY; z -= centerZ;
      const forward = x * sy + z * cy;
      return [w * .5 + (x * cy - z * sy) * scale,
        h * .52 + (forward * sp - y * cp) * scale, forward * cp + y * sp];
    }
    function line(a, b, color, weight = 1) {
      ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]);
      ctx.strokeStyle = color; ctx.lineWidth = weight; ctx.stroke();
    }
    function ring(p, r, color, fill) {
      ctx.beginPath(); ctx.ellipse(p[0], p[1], r, r * sp, 0, 0, Math.PI * 2);
      if (fill) { ctx.fillStyle = fill; ctx.fill(); }
      ctx.lineWidth = 1.5; ctx.strokeStyle = color; ctx.stroke();
    }
    const sky = ctx.createLinearGradient(0,0,0,h);
    sky.addColorStop(0,"#10191f"); sky.addColorStop(1,"#15272d");
    ctx.fillStyle = sky; ctx.fillRect(0,0,w,h);
    const unit = 2 ** Math.ceil(Math.log2(21 / scale));
    const reach = (w + h / sp) / scale;
    const rows = Math.ceil(reach / unit);
    const ax = Math.round(centerX / unit), az = Math.round(centerZ / unit);
    ctx.lineCap = "round"; ctx.lineJoin = "round";
    for (let k = -rows; k <= rows; k++) {
      const x = (ax + k) * unit, z = (az + k) * unit;
      line(project(x, ground, centerZ - reach), project(x, ground, centerZ + reach),
        (ax + k) % 5 ? "#203238" : "#2c454a");
      line(project(centerX - reach, ground, z), project(centerX + reach, ground, z),
        (az + k) % 5 ? "#203238" : "#2c454a");
    }
    function trail(start, end, tint, floor, thickness) {
      ctx.beginPath();
      for (let i = start; i <= end; i++) {
        const p = frames[i];
        const [x, y] = project(p.x, floor ? ground : p.y + .03, p.z);
        ctx.lineTo(x,y);
      }
      ctx.lineWidth = thickness; ctx.strokeStyle = tint; ctx.stroke();
    }
    if (area.high !== ground) {
      trail(0, frames.length - 1, "#0c121658", true, 4);
      const stride = Math.ceil(frames.length / 24);
      for (let i = 0; i < frames.length; i += stride) {
        const p = frames[i];
        line(project(p.x, ground, p.z), project(p.x, p.y, p.z), "#66e3c438");
      }
    }
    ctx.setLineDash([5,5]); trail(index, frames.length - 1, "#799097", false, 1.8);
    ctx.setLineDash([]); trail(0, index, "#66e3c433", false, 7); trail(0, index, "#66e3c4", false, 2.7);

    const pos = project(f.x, f.y, f.z), foot = project(f.x, ground, f.z);
    const targetY = f.targetY ?? ground;
    const target = f.targetX == null ? null : project(f.targetX, targetY, f.targetZ);
    const size = Math.max(12, Math.min(55, scale));
    if (target) {
      ctx.setLineDash([4,5]);
      line(pos, target, "#ffd89a99", 1.5);
      ctx.setLineDash([]);
      ring(target, size * .75, "#ffc685", "#ffc68519");
    }
    line(foot, pos, "#66e3c4");
    ring(foot, size * .8, "#66e3c4aa", "#091516aa");
    ring(pos, size * .66, "#66e3c4", "#66e3c424");

    // Local +Z faces the target, or the travel direction when the target is lost.
    const next = frames[index+1] ?? f, prev = frames[index-1] ?? f;
    const heading = target ? Math.atan2(f.targetX - f.x, f.targetZ - f.z)
      : Math.atan2(next.x - prev.x, next.z - prev.z);
    const faces = [];
    function actor(center, angle, enemy) {
      const side = Math.sin(angle - camera.yaw), front = Math.cos(angle - camera.yaw);
      function vertex(x, y, z) {
        const depth = -x * side + z * front;
        return [center[0] + (x * front + z * side) * size,
          center[1] + (depth * sp - y * cp) * size, center[2] * scale + (depth * cp + y * sp) * size];
      }
      function box(x, y, z, dx, dy, dz, palette) {
        const points = [];
        for (let n = 0; n < 8; n++) {
          points.push(vertex(x + (n & 1 ? dx : -dx) / 2, y + (n & 2 ? dy : -dy) / 2,
            z + (n & 4 ? dz : -dz) / 2));
        }
        function face(ids, color) {
          const corners = ids.map(i => points[i]);
          faces.push({ corners, color, depth: corners.reduce((a,p) => a + p[2], 0) / 4 });
        }
        face([2,3,7,6], palette[0]);
        face(side < 0 ? [1,3,7,5] : [0,2,6,4], palette[2]);
        face(front > 0 ? [4,5,7,6] : [0,1,3,2], palette[1]);
      }
      const coat = enemy ? ["#ffdda9","#e59f5e","#a05a34"] : ["#adffed","#54d5b9","#259381"];
      const dark = enemy ? ["#967657","#73543e","#503c31"] : ["#597c81","#39515f","#253442"];
      const swing = !enemy && ["APPROACH","RETURN_HOME","RETREAT"].includes(f.action)
        ? Math.sin(f.tick * .55) * .16 : 0;
      for (const sign of [-1,1]) {
        box(.14 * sign, .34, sign * swing, .25,.68,.31, dark);
        const raised = !enemy && (f.action === "CAST" || (f.action === "MELEE" && sign === 1));
        if (raised) box(.4 * sign, 1.19, .29, .24,.24,.76, coat);
        else box(.4 * sign, 1, -sign * swing, .24,.68,.32, coat);
      }
      box(0, 1.02, 0, .52,.7,.34, coat);
      box(0, .77, 0, .54,.12,.36, dark);
      box(0, 1.68, 0, .65,.62,.65, coat);
      if (front > 0) {
        for (const sign of [-1,1]) box(sign * .15, 1.7, .334, .105,.095,.02, dark);
      }
    }
    if (target) actor(target, heading + Math.PI, true);
    actor(pos, heading, false);
    faces.sort((a,b) => a.depth - b.depth);
    for (const {corners, color} of faces) {
      ctx.beginPath();
      for (const p of corners) ctx.lineTo(p[0], p[1]);
      ctx.closePath(); ctx.fillStyle = color; ctx.fill();
      ctx.strokeStyle = "#0d191d45"; ctx.lineWidth = .6; ctx.stroke();
    }
    const labelY = p => Math.max(5, Math.min(h - 28, p[1] - size * (2 * cp + .45 * sp) - 30));
    function label(p, text, color, vertical) {
      ctx.font = "600 12px system-ui, sans-serif";
      const length = Math.min(ctx.measureText(text).width + 20, w - 12);
      const x = Math.max(6, Math.min(w - length - 6, p[0] - length / 2));
      ctx.beginPath(); ctx.roundRect(x, vertical, length, 23, 6);
      ctx.fillStyle = "#0c181df2"; ctx.fill(); ctx.strokeStyle = color; ctx.stroke();
      ctx.fillStyle = color; ctx.fillText(text, x+10, vertical+16, length-16);
    }
    const y = labelY(pos);
    if (target) {
      const overlap = Math.abs(pos[0]-target[0]) < 104 && Math.abs(y - labelY(target)) < 26;
      if (target[0] >= 0 && target[0] <= w && target[1] >= 0 && target[1] <= h + size)
        label(target, f.targetY == null ? "目标 · 投影" : "目标", "#ffc685",
          overlap ? (y > 31 ? y-27 : y+27) : labelY(target));
    }
    label(pos, "怪物 · " + nameOf(actions, f.action), "#66e3c4", y);
    ctx.fillStyle = "#a4b8bd"; ctx.font = "11px system-ui, sans-serif";
    ctx.fillText("网格 " + unit + " 格   ·   基准 Y " + number(ground), 12, h - 12);
  }
  function drawMap(canvas, frames, index, area, camera) {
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
    if (camera.spatial) return drawScene(ctx, w, h, frames, index, area, camera);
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

    const camera = { spatial: true };
    const hint = el("span", "hint", "拖动旋转 · 滚轮缩放");
    const zoomValue = el("span", "zoom-readout");
    const zoomOut = button("−", "zoom-out", () => zoom(camera.zoom / 1.25));
    const zoomIn = button("+", "zoom-in", () => zoom(camera.zoom * 1.25));
    zoomOut.setAttribute("aria-label", "缩小");
    zoomIn.setAttribute("aria-label", "放大");
    const follow = button("跟随", "follow", () => { camera.follow = !camera.follow; redraw(); });
    const reset = button("复位", "reset", resetCamera);
    const controls = div("camera", hint, zoomOut, zoomValue, zoomIn, follow, reset);
    const view3 = button("3D 轨迹", "view3d", () => changeView(true));
    const view2 = button("2D 俯视", "view2d", () => changeView(false));
    const pos = el("span", "pos"), distance = el("span", "distance");
    const map = div("panel",
      div("map-head", div("views", view3, view2),
        div("legend", el("span", "", "● 怪物"), el("span", "", "◇ 目标"), el("span", "", "┄ 后续轨迹"))),
      canvas, controls, div("map-foot", pos, distance));
    map.classList.add("tsr-stage");
    const pointers = new Map();
    const clamp = (value, min, max) => Math.max(min, Math.min(max, value));
    function redraw() {
      zoomValue.textContent = Math.round(camera.zoom * 100) + "%";
      follow.setAttribute("aria-pressed", String(camera.follow));
      zoomIn.disabled = camera.zoom >= 6;
      zoomOut.disabled = camera.zoom <= .5;
      if (!data || index < 0) return;
      drawMap(canvas, data.frames, index, area, camera);
      const f = data.frames[index];
      const spatial = camera.spatial && f.targetY != null;
      distance.textContent = f.targetX == null ? "无目标坐标" :
        (spatial ? "三维距离 " : "水平距离 ") +
          number(Math.hypot(f.targetX - f.x, f.targetZ - f.z, spatial ? f.targetY - f.y : 0)) + " 格";
    }
    function changeView(spatial) {
      pointers.clear();
      camera.spatial = spatial;
      controls.hidden = !spatial;
      canvas.tabIndex = spatial ? 0 : -1;
      canvas.classList.toggle("tsr-interactive", spatial);
      canvas.setAttribute("aria-label", spatial ? "三维轨迹，使用方向键旋转，加减号缩放，Home 键复位" : "怪物位置及目标的水平俯视图");
      view3.setAttribute("aria-pressed", String(spatial));
      view2.setAttribute("aria-pressed", String(!spatial));
      redraw();
    }
    function resetCamera() {
      Object.assign(camera, { yaw: .6, pitch: .54, zoom: 1, follow: false });
      changeView(camera.spatial);
    }
    function zoom(value) {
      camera.zoom = clamp(value, .5, 6);
      redraw();
    }
    function rotate(dx, dy) {
      camera.yaw += dx;
      camera.pitch = clamp(camera.pitch + dy, .17, 1.43);
      redraw();
    }
    canvas.addEventListener("pointerdown", e => {
      if (!camera.spatial || e.button !== 0) return;
      canvas.setPointerCapture(e.pointerId);
      pointers.set(e.pointerId, e);
    });
    function pinch() {
      const [a,b] = pointers.values();
      return Math.max(1, Math.hypot(a.clientX-b.clientX, a.clientY-b.clientY));
    }
    canvas.addEventListener("pointermove", e => {
      const before = pointers.get(e.pointerId);
      if (!before) return;
      const dist = pointers.size === 2 ? pinch() : 0;
      pointers.set(e.pointerId, e);
      if (dist) zoom(camera.zoom * pinch() / dist);
      else if (pointers.size === 1) rotate((e.clientX-before.clientX) * .01, (e.clientY-before.clientY) * .008);
    });
    for (const type of ["pointerup", "pointercancel", "lostpointercapture"])
      canvas.addEventListener(type, e => pointers.delete(e.pointerId));
    canvas.addEventListener("wheel", e => {
      if (!camera.spatial || e.ctrlKey) return;
      e.preventDefault();
      const delta = e.deltaY * (e.deltaMode ? 20 : 1);
      zoom(camera.zoom * Math.exp(-delta * .0015));
    }, { passive: false });
    canvas.addEventListener("keydown", e => {
      if (!camera.spatial) return;
      switch (e.key) {
        case "ArrowLeft": rotate(-.12, 0); break;
        case "ArrowRight": rotate(.12, 0); break;
        case "ArrowUp": rotate(0, -.1); break;
        case "ArrowDown": rotate(0, .1); break;
        case "+": case "=": zoom(camera.zoom * 1.25); break;
        case "-": zoom(camera.zoom / 1.25); break;
        case "Home": resetCamera(); break;
        default: return;
      }
      e.preventDefault();
    });
    const health = el("strong"), hpBar = el("i");
    const action = el("strong", "action"), state = el("span", "muted");
    const phase = el("b"), tier = el("b"), target = el("b"), scores = el("div", "scores");
    const frameStats = div("stats",
      div("stat", el("span", "", "阶段"), phase),
      div("stat", el("span", "", "调度"), tier),
      div("stat", el("span", "", "目标"), target));
    const routine = el("div", "routine");
    const inspector = div("panel",
      div("inspector",
        div("split", action, state),
        div("split", el("span", "muted", "生命值"), health),
        div("hp", hpBar), frameStats, routine,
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
      redraw();
      pos.textContent = "X " + number(f.x) + "   Y " + number(f.y) + "   Z " + number(f.z);
      const status = f.routine || f.trace.match(/\broutine=([A-Z]+(?: routine\w+=\S+)*)/)?.[1];
      routine.hidden = !status;
      if (status) {
        const running = status.includes("RUNNING");
        const steps = status.match(/\broutineSteps=(\d+)/)?.[1];
        const skipped = status.match(/\broutineSkipped=(\d+)/)?.[1];
        routine.title = status;
        routine.classList.toggle("tsr-running", running);
        routine.textContent = "编排 " + (running ? "进行中" : "空闲")
            + (steps ? " · 已执行 " + steps + " 步" : "") + (skipped ? " · 跳过 " + skipped + " 步" : "");
      }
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
        if (previous && f.routine && previous.routine?.includes("RUNNING") !== f.routine.includes("RUNNING"))
          label.push(f.routine.includes("RUNNING") ? "进入编排" : "退出编排");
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
      index = -1;
      resetCamera();
      source.textContent = label;
      source.classList.toggle("tsr-demo", simulated);
      template.textContent = data.template;
      error.textContent = "";
      scrub.min = String(firstTick()); scrub.max = String(lastTick());
      scrub.disabled = play.disabled = firstTick() === lastTick();
      updateEvents();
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
    const observer = new ResizeObserver(redraw);
    observer.observe(canvas);
    const destroy = () => { request++; pause(); observer.disconnect(); instances.delete(root); };
    instances.set(root, destroy);
    demo();
    return destroy;
  };
})();
