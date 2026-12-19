// Run after building Studio with Node 24 and installing @playwright/test and Chromium.
const { chromium } = require('@playwright/test');
const assert = require('node:assert/strict');
const { pathToFileURL } = require('node:url');
const { resolve } = require('node:path');
const { readFile } = require('node:fs/promises');

async function smoke(page) {
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  page.setDefaultTimeout(5000);
  await page.goto(pathToFileURL(resolve(__dirname, '../target/Mobs-Studio.html')).href);
  const click = name => page.getByRole('button', { name, exact: true }).click();
  const select = (key, type) => page.locator(
    `[data-node="${key}"] > .tme-row > [data-field=nodeType]`
  ).selectOption(type);
  await page.click('[data-section=behavior] > summary');
  await click('添加行为树');
  await select('root.0', 'sequence');
  await click('添加事件');
  await select('root.0.1', 'routine');
  await click('添加轨道');
  await page.getByRole('button', { name: '添加步骤', exact: true }).last().click();
  const download = page.waitForEvent('download');
  await click('下载 YAML');
  const yaml = await readFile(await (await download).path(), 'utf8');
  assert.match(yaml, /"sequence":[\s\S]*"engage"[\s\S]*"parallel":[\s\S]*"steps":[\s\S]*"steps":/);

  await click('战斗回放');
  await page.click('#tuneTools summary');
  const id = '00000000-0000-0000-0000-000000000001';
  assert(await page.locator('#tuneCopy').isDisabled());
  await page.fill('#tuneId', id);
  await page.fill('#tuneDuration', '80');
  assert.equal(await page.inputValue('#tuneCommand'), '/tmobs tune ' + id + ' melee 0 80');
  await page.fill('#tuneWeight', '11');
  assert(await page.locator('#tuneCopy').isDisabled());
  await click('清除全部调整');
  assert.equal(await page.inputValue('#tuneCommand'), '/tmobs tune ' + id + ' clear');

  await click('战斗回放');
  const map = page.locator('.tsr-map').first();
  const replay = process.argv[2] || resolve(__dirname, 'sample.json');
  await page.locator('#viewer input[type=file]').setInputFiles(replay);
  await page.getByText('本地文件', {exact: true}).waitFor();
  await click('播放');
  await click('暂停');
  await page.getByLabel('回放时间轴').fill('15');
  await map.scrollIntoViewIfNeeded();
  const box = await map.boundingBox();
  const x = box.x + box.width / 2, y = box.y + box.height / 2;
  await page.mouse.move(x, y);
  const before = await map.screenshot();
  await page.mouse.down();
  await page.mouse.move(x + 120, y + 45, { steps: 10 });
  await page.mouse.up();
  assert(!before.equals(await map.screenshot()));
  await page.mouse.wheel(0, -200);
  await page.click('.tsr-reset');
  await page.click('.tsr-view2d');
  await page.click('.tsr-view3d');
  for (const width of [320, 390, 1440]) {
    await page.setViewportSize({width, height: 980});
    for (const tab of ['模板编辑', '战斗回放']) {
      await click(tab);
      assert(await page.evaluate(() => document.documentElement.scrollWidth) <= width, tab);
    }
  }
  assert.deepEqual(errors, []);
  console.log('Studio smoke passed');
}

(async () => {
  const browser = await chromium.launch({channel: process.env.CHROME_CHANNEL || undefined});
  try {
    await smoke(await browser.newPage({viewport: {width: 1440, height: 980}}));
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
