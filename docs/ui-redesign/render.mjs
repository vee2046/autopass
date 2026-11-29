/**
 * AutoPass UI 重设计 v2 · 截图渲染
 * 每个 390×844 的手机外框渲染成 780×1688 PNG（deviceScaleFactor: 2）
 *
 * 用法：node docs/ui-redesign/render.mjs
 *       node docs/ui-redesign/render.mjs 04 13   （按名字前缀过滤，不给参数则全部渲染）
 * 依赖：npm i -D playwright && npx playwright install chromium
 */
import { chromium } from 'playwright';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import fs from 'node:fs';

const DIR = path.dirname(fileURLToPath(import.meta.url));
const OUT = path.join(DIR, 'screens');
fs.mkdirSync(OUT, { recursive: true });

/** [screens.html 里的元素 id, 输出文件名（不含扩展名）] */
const TARGETS = [
  ['phone-01', '01-floating-bar-idle'],
  ['phone-02', '02-floating-bar-running'],
  ['phone-03', '03-floating-bar-paused'],
  ['phone-04', '04-panel-list'],
  ['phone-05', '05-panel-running'],
  ['phone-06', '06-panel-row-menu'],
  ['phone-07', '07-panel-editor'],
  ['phone-08', '08-panel-step'],
  ['phone-09', '09-panel-history'],
  ['phone-10', '10-panel-delete'],
  ['phone-11', '11-panel-permission'],
  ['phone-12', '12-panel-settings'],
  ['phone-13', '13-crosshair'],
  ['phone-14', '14-record'],
  ['phone-15', '15-launcher'],
  ['phone-01-light', '01-floating-bar-idle-light'],
  ['phone-04-light', '04-panel-list-light'],
];

// 只渲染部分屏幕：node render.mjs 03 08   （按名字前缀过滤，不给参数则全部渲染）
const filters = process.argv.slice(2).filter((a) => !a.startsWith('--'));
const targets = filters.length
  ? TARGETS.filter(([, name]) => filters.some((f) => name.includes(f)))
  : TARGETS;
if (filters.length && targets.length === 0) {
  console.error('没有匹配到任何屏幕：' + filters.join(', '));
  process.exit(1);
}

const browser = await chromium.launch();
const ctx = await browser.newContext({
  deviceScaleFactor: 2,
  viewport: { width: 600, height: 1000 },
});
const page = await ctx.newPage();
const errors = [];
page.on('pageerror', (e) => errors.push(String(e)));
page.on('console', (m) => {
  if (m.type() === 'error') errors.push(m.text());
});

await page.goto('file://' + path.join(DIR, 'screens.html'), { waitUntil: 'load' });
await page.evaluate(() => document.fonts.ready);

const report = [];
for (const [id, name] of targets) {
  // 只显示当前屏幕，并去掉页面外框，保证裁剪坐标是整数，输出正好 780×1688
  await page.evaluate((targetId) => {
    document.querySelectorAll('.screen').forEach((s) => {
      s.style.display = s.querySelector('#' + targetId) ? 'flex' : 'none';
    });
    const wrap = document.querySelector('.wrap');
    wrap.style.maxWidth = 'none';
    wrap.style.padding = '0';
    wrap.style.margin = '0';
    const head = document.querySelector('.wrap-head');
    if (head) head.style.display = 'none';
    document.querySelector('.grid').style.gap = '0';
    document.body.style.margin = '0';
    const phone = document.getElementById(targetId);
    document.body.style.background = phone.classList.contains('theme-light')
      ? '#F4F6FA'
      : '#0B0E14';
  }, id);
  await page.waitForTimeout(120);

  const el = await page.$('#' + id);
  const box = await el.boundingBox();
  await el.screenshot({ path: path.join(OUT, name + '.png') });

  report.push(
    `${name.padEnd(28)} box=${Math.round(box.width)}x${Math.round(box.height)} @${Math.round(box.x)},${Math.round(box.y)}`
  );
}

console.log(report.join('\n'));
if (errors.length) {
  console.error('\n页面报错：\n' + errors.join('\n'));
  process.exitCode = 1;
} else {
  console.log('\n无 console / page 错误');
}
await browser.close();
