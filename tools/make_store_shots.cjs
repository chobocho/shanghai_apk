// 스토어의 스크린샷을 찍는다. 게임은 sync_html.sh 가 받아 빌드한 .shanghai/ 의 것이다.
//   ./sync_html.sh && node tools/make_store_shots.cjs [이름의 일부 …]        예: tablet, phone_02 (playwright 와 Chromium 이 필요하다)
// 화면은 게임이 그린 그대로다: 합성하거나 보정하지 않는다. 여행의 기록(깬 판과 별)만 장면에 맞게 넣어 두고, 패는 게임의 규칙으로 지운다.
const fs = require('fs'), path = require('path');
const ROOT = path.join(__dirname, '..'), OUT = process.env.OUT || path.join(ROOT, 'store', 'screenshots'), only = process.argv.slice(2);
const FILE = require('url').pathToFileURL(path.join(ROOT, '.shanghai/release/index.html')).href;
const { chromium } = require('playwright');
// 휴대전화: 360×640 을 세 배로(1080×1920). 태블릿: 1280×720 을 두 배로(2560×1440). 플레이는 긴 변이 짧은 변의 2배를 넘으면 받지 않는다.
const TALL = { width: 360, height: 640, scale: 3 }, WIDE = { width: 640, height: 360, scale: 3 };
const TAB = { width: 1280, height: 720, scale: 2 }, TAB_TALL = { width: 720, height: 1280, scale: 2 };
const RULES = ['gold', 'cover', 'lock', 'fuse', 'wind', 'ice', 'sand', 'wild', 'wave'];

/** 앱이 넣어 주는 통로와, 빠르기를 바꿀 수 있는 시계(찍는 순간에는 거의 멈춘다). */
const before = ({ key, save }) => {
  window.ShanghaiApp = { postMessage: () => {} };
  localStorage.setItem(key, JSON.stringify(save));
  const real = performance.now.bind(performance), raf = window.requestAnimationFrame.bind(window); let at = real(), from = at, speed = 1;
  performance.now = () => at + (real() - from) * speed;
  window.requestAnimationFrame = fn => raf(() => fn(performance.now()));
  window.setSpeed = v => { at = performance.now(); from = real(); speed = v; };
  window.pass = async ms => { const t = performance.now() + ms; while (performance.now() < t) await new Promise(r => setTimeout(r, 4)); };
  window.freeze = async () => { setSpeed(0.0001); await new Promise(r => setTimeout(r, 250)); };
};
/** 여행의 기록. done: 깬 판의 수. 별은 대부분 셋이고 가끔 둘이다. */
const record = (done, more = {}) => {
  const stars = n => Array.from({ length: 576 }, (_, i) => (i >= n ? '0' : i % 7 === 4 ? '2' : '3')).join('');
  return { settings: { sfx: false, music: false, haptics: false, fx: true, logo: false, set: 'cn', helper: 'bohee' }, mode: 'link', stars: { link: stars(done), stack: stars(done) },
    seen: { link: '1'.repeat(192), stack: '1'.repeat(192) }, intro: true, ending: { link: false, stack: false }, learned: RULES, ...more };
};
async function open(browser, size, save) {
  const ctx = await browser.newContext({ viewport: { width: size.width, height: size.height }, deviceScaleFactor: size.scale, locale: 'ko-KR' });
  const page = await ctx.newPage();
  page.on('pageerror', e => { console.error(String(e)); process.exitCode = 1; });
  await page.addInitScript(before, { key: 'shanghai.save.v1', save });
  await page.goto(FILE);
  await page.waitForFunction(() => window.shanghai && window.shanghai.view.screen !== 'loading');
  return page;
}
/** 나라(국기의 두 글자)와 크기(0~2)의 판을 열고, pairs 쌍을 지운다. hold 를 주면 마지막 짝을 지운 뒤 그만큼 지난 순간에 멈춘다. */
const play = (page, { mode = 'link', country, size, pairs, hold }) => page.evaluate(async ({ mode, country, size, pairs, hold }) => {
  const s = window.shanghai, at = s.countries.map(c => c.replace('*', '')).indexOf(country);
  if (at < 0) throw new Error('없는 나라: ' + country);
  s.act.openMap(mode); s.act.stage(at * 3 + size);
  if (!s.view.game) throw new Error('아직 갈 수 없는 나라: ' + country);
  for (let i = 0; i < 50 && s.view.modal === 'story'; i++) s.act.storyStep(1);
  setSpeed(8); while (!s.ready()) await pass(50); await pass(600); setSpeed(1);
  for (let n = 0; pairs < 0 ? !s.view.game.over : n < pairs; n++) {
    while (!s.ready()) await pass(30);
    const m = s.peek(); if (!m) { await pass(60); if (s.view.game.over) break; continue; }
    const last = n === pairs - 1;
    if (!last) setSpeed(6);
    s.act.tile(m[0]); await pass(40); s.act.tile(m[1]);
    if (last) break;
    await pass(pairs < 0 ? 60 : 260); setSpeed(1);
  }
  if (hold) { await pass(hold); await freeze(); }
}, { mode, country, size, pairs, hold });

/** 장면들. */
const scene = {
  link: (size, where) => async b => { const p = await open(b, size, record(300)); await play(p, { country: 'kr', size: 1, pairs: 4, hold: 150, ...where }); return p; },
  stack: (size, where) => async b => { const p = await open(b, size, record(300)); await play(p, { mode: 'stack', country: 'it', size: 1, pairs: 5, hold: 150, ...where }); return p; },
  map: size => async b => { const p = await open(b, size, record(200)); await p.evaluate(async () => { shanghai.act.openMap('link'); shanghai.act.mapStep(47 - shanghai.view.mapAt); await pass(1600); await freeze(); }); return p; },
  arrive: size => async b => {
    const p = await open(b, size, record(90, { seen: { link: '1'.repeat(30) + '0'.repeat(162), stack: '1'.repeat(192) } }));
    await p.evaluate(async () => { const s = shanghai; s.act.openMap('link'); s.act.stage(90); await pass(900); await freeze(); });
    return p;
  },
  clear: size => async b => { const p = await open(b, size, record(300)); await play(p, { country: 'jp', size: 0, pairs: -1 }); await p.evaluate(async () => { while (shanghai.view.modal !== 'result') await pass(50); await pass(3500); await freeze(); }); return p; },
  special: (size, where) => async b => { const p = await open(b, size, record(420)); await play(p, { country: 'au', size: 1, pairs: 3, hold: 150, ...where }); return p; },
  home: size => async b => { const p = await open(b, size, record(300)); await p.evaluate(async () => { await pass(900); await freeze(); }); return p; },
};
const scenes = {
  phone_01_link: scene.link(TALL, { pairs: 3 }), phone_02_stack: scene.stack(TALL, { size: 2, pairs: 4 }), phone_03_special: scene.special(TALL), phone_04_map: scene.map(TALL),
  phone_05_arrive: scene.arrive(TALL), phone_06_clear: scene.clear(TALL), phone_07_landscape: scene.link(WIDE, { country: 'us' }), phone_08_home: scene.home(TALL),
  tablet_01_link: scene.link(TAB, { size: 2, pairs: 4 }), tablet_02_stack: scene.stack(TAB, { size: 2, pairs: 4 }), tablet_03_special: scene.special(TAB, { size: 2 }), tablet_04_map: scene.map(TAB),
  tablet_05_arrive: scene.arrive(TAB), tablet_06_clear: scene.clear(TAB), tablet_07_portrait: scene.link(TAB_TALL, { country: 'us', size: 2 }), tablet_08_home: scene.home(TAB),
};

(async () => {
  fs.mkdirSync(OUT, { recursive: true });
  const browser = await chromium.launch();
  const names = Object.keys(scenes).filter(n => !only.length || only.some(o => n.includes(o)));
  const work = async () => { for (let n; (n = names.shift());) { const p = await scenes[n](browser); await p.screenshot({ path: path.join(OUT, n + '.png') }); await p.context().close(); console.log(n); } };
  await Promise.all([work(), work(), work(), work()]);
  await browser.close();
})().catch(e => { console.error(e); process.exit(1); });
