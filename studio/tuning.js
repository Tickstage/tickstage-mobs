function mountTuning(root) {
  root.innerHTML = `<section class="tune-panel">
    <h2>临时调整战斗权重</h2>
    <p>从 /tmobs list 复制实例 UUID。只影响这一只怪物，到期后自动恢复当前阶段的权重。</p>
    <label>实例 UUID<input id="tuneId" placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx" maxlength="36" spellcheck="false" autocomplete="off"></label>
    <div class="tune-fields">
      <label>战斗动作<select id="tuneAction"><option value="melee">近战</option><option value="cast">施法</option><option value="approach">接近</option><option value="retreat">后退</option><option value="wait">等待</option></select></label>
      <label>权重 · 0 至 10<input type="number" min="0" max="10" step="any" id="tuneWeight" value="0" required></label>
      <label>持续 tick<input type="number" id="tuneDuration" min="1" max="12000" step="1" required value="600"></label>
    </div>
    <p id="tuneInfo"></p>
    <div class="tune-actions"><button data-mode="set" aria-pressed="true">调整权重</button><button data-mode="get" aria-pressed="false">查看剩余时间</button><button data-mode="clear" aria-pressed="false">清除全部调整</button></div>
    <label>管理员命令<textarea id="tuneCommand" readonly rows="2" spellcheck="false"></textarea></label>
    <div class="tune-actions"><button id="tuneCopy">复制命令</button><span role="status"></span></div>
    <p>在游戏中执行复制的命令，需要 tickstage.mobs.manage 权限。网页不连接服务器。动作仍受距离、冷却和行为树约束。</p>
  </section>`;
  const get = id => root.querySelector('#tune' + id);
  const status = root.querySelector('[role=status]');
  const buttons = root.querySelectorAll('[data-mode]');
  let mode = 'set';
  function update() {
    const id = get('Id').value.trim();
    const valid = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id);
    const weight = get('Weight'), ticks = get('Duration');
    const fields = root.querySelector('.tune-fields');
    fields.hidden = get('Info').hidden = mode !== 'set';
    const values = ticks.validity.valid && weight.validity.valid;
    get('Info').textContent = values ? '按每秒 20 tick 计算，持续 ' + ticks.valueAsNumber / 20 + ' 秒。各动作独立到期。' : '请输入有效权重和 1 至 12000 之间的整数 tick。';
    const suffix = mode === 'clear' ? ' clear' : mode === 'get' ? '' :
        ' ' + get('Action').value + ' ' + weight.valueAsNumber + ' ' + ticks.valueAsNumber;
    get('Command').value = valid && (mode !== 'set' || values) ? '/tmobs tune ' + id + suffix : '';
    get('Copy').disabled = !get('Command').value;
    status.textContent = valid ? '' : '请填写完整的实例 UUID';
    buttons.forEach(b => b.setAttribute('aria-pressed', String(b.dataset.mode === mode)));
  }
  buttons.forEach(b => b.onclick = () => { mode = b.dataset.mode; update(); });
  root.oninput = update;
  get('Copy').onclick = async () => {
    const command = get('Command');
    try {
      await navigator.clipboard.writeText(command.value);
      status.textContent = '已复制，请在游戏中执行';
    } catch {
      command.select();
      status.textContent = '已选中，请手动复制';
    }
  };
  update();
}
