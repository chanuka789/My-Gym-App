// Finds pictures that would flash on a real phone.
//   node flash.js <seed> <pictures per exercise> <exercise:machine,...> <dark|light> [who]
// The graphics chip of a phone calculates with 16-bit numbers. This test uses a driver that does the same (Mesa llvmpipe, OpenGL ES), so it shows
// mistakes that a computer normally hides. It draws the gym from random places with a glow effect that spreads every broken pixel over the picture.
// "who" also finds the part that made the broken pixel. MAT=<dir> uses other compiled materials, W and H set the size, SPOTTER_WORK is the work folder.
const { chromium } = require('playwright'), http = require('http'), fs = require('fs'), path = require('path');
const WORK = process.env.SPOTTER_WORK, MAT = process.env.MAT, W = +(process.env.W || 900), H = +(process.env.H || 900), [seed, n, list, theme, who] = process.argv.slice(2), R = { '/stage/': WORK + '/stage/', '/kit/': WORK + '/kitout/', '/look/': path.join(__dirname, '..') + '/' }, TYPE = { '.html': 'text/html', '.js': 'text/javascript', '.wasm': 'application/wasm' };
const srv = http.createServer((q, s) => { const u = decodeURIComponent(q.url.split('?')[0]); let f = path.join(__dirname, u === '/' ? 'index.html' : u); for (const [k, v] of Object.entries(R)) if (u.startsWith(k)) f = v + u.slice(k.length); if (MAT && u.startsWith('/stage/mat/')) f = path.join(MAT, path.basename(u)); fs.readFile(f, (e, d) => { if (e) { s.writeHead(404); s.end(); return } s.writeHead(200, { 'content-type': TYPE[path.extname(f)] || 'application/octet-stream' }); s.end(d) }) }).listen(0);
// runs inside the page
const inside = () => {
  const small = Object.assign(document.createElement('canvas'), { width: 60, height: 60 }), ctx = small.getContext('2d', { willReadFrequently: true });
  window.draw = async () => { for (let k = 0; k < 40; k++) { await new Promise(r => setTimeout(r, 1)); const ok = ren.beginFrame(swap); if (ok) { ren.renderView(view); ren.endFrame() } E.execute(); if (ok) return } throw new Error('no picture') };
  // part of the picture in % with a pure, impossible colour, and part that is completely black
  window.sick = async () => { await draw(); ctx.drawImage(cv, 0, 0, 60, 60); const d = ctx.getImageData(0, 0, 60, 60).data; let k = 0, b = 0; for (let i = 0; i < d.length; i += 4) { const hi = Math.max(d[i], d[i + 1], d[i + 2]), lo = Math.min(d[i], d[i + 1], d[i + 2]); if (hi > 235 && lo < 12) k++; if (hi < 1) b++ } return [k / 36, b / 36] };
  window.bad = async () => { const [k, b] = await sick(); return k > 1.5 || b > 30 };
  window.guilty = async () => {
    const rm = E.getRenderableManager(), all = []; for (const [k, a] of Object.entries(A)) if (a && a.getRoot) for (const e of ents(a)) if (rm.hasComponent(e)) all.push([k, e]);
    const layer = (e, v) => { const r = rm.getInstance(e); rm.setLayerMask(r, 0xff, v); r.delete() }; view.setVisibleLayers(0xff, 1); const out = [];
    const search = async l => { for (const x of l) layer(x[1], 2); const still = await bad(); for (const x of l) layer(x[1], 1); if (still) return; if (l.length > 1) { await search(l.slice(0, l.length >> 1)); await search(l.slice(l.length >> 1)); return } const r = rm.getInstance(l[0][1]); out.push(l[0][0] + ':' + rm.getMaterialInstanceAt(r, 0).getName()); r.delete() };
    await search(all); return out.join(' + ') || 'several parts' };
};
(async () => {
  const b = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=gles-egl', '--ignore-gpu-blocklist'], env: { ...process.env, LIBGL_ALWAYS_SOFTWARE: '1', EGL_PLATFORM: 'surfaceless', GALLIUM_DRIVER: 'llvmpipe', LP_NUM_THREADS: process.env.LP || '4' } }), p = await b.newPage({ viewport: { width: W, height: H } }); p.on('pageerror', x => console.log('ERR', x.message.slice(0, 200)));
  await p.goto(`http://localhost:${srv.address().port}/`); await p.waitForFunction('window.ready'); await p.evaluate(() => { window.GLOW = true }); await p.evaluate(([w, h, t]) => boot(w, h, t), [W, H, theme]); await p.evaluate(inside); await p.evaluate('(async()=>{await room();await person()})()');
  let s = +seed, all = 0; const rnd = () => (s = (s * 16807) % 2147483647) / 2147483647, blame = {}, t0 = Date.now();
  for (const it of list.split(',')) {
    const [clip, mach] = it.split(':'); await p.evaluate(`(async()=>{await machine('${mach}');await pose('${clip}',${rnd().toFixed(2)})})()`);
    for (let i = 0; i < +n; i++) { const c = [0, .5 + rnd(), .1, 1.2 + rnd() * 3, rnd() * 360 - 180, rnd() * 28 - 4].map(v => +v.toFixed(3)); all++; await p.evaluate(`look3(${c})`); if (!await p.evaluate('bad()')) continue; const by = who ? await p.evaluate('guilty()') : 'not checked'; blame[by] = (blame[by] || 0) + 1; console.log('BROKEN', clip, JSON.stringify(c), by) }
  }
  const k = Object.values(blame).reduce((a, c) => a + c, 0); console.log(`${theme}: ${k} broken of ${all} pictures, ${((Date.now() - t0) / all).toFixed(0)} ms each`, JSON.stringify(blame)); await b.close(); srv.close(); process.exit(k ? 1 : 0)
})().catch(e => { console.log('ERR', e.message.slice(0, 400)); process.exit(2) });
