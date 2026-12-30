// node shot.js <jobs.json> <out dir>   jobs: [{name, w, h, theme, js}]  js runs in the page and returns nothing or a data URL
const { chromium } = require('playwright'), http = require('http'), fs = require('fs'), path = require('path');
const WORK = process.env.SPOTTER_WORK, jobs = JSON.parse(fs.readFileSync(process.argv[2])), out = process.argv[3], R = { '/stage/': WORK + '/stage/', '/kit/': WORK + '/kitout/', '/look/': path.join(__dirname, '..') + '/' };
const srv = http.createServer((q, s) => { const u = decodeURIComponent(q.url.split('?')[0]); let f = path.join(__dirname, u === '/' ? 'index.html' : u); for (const [k, v] of Object.entries(R)) if (u.startsWith(k)) f = v + u.slice(k.length); fs.readFile(f, (e, d) => { if (e) { s.writeHead(404); s.end(); return } s.writeHead(200, { 'content-type': f.endsWith('.html') ? 'text/html' : f.endsWith('.js') ? 'text/javascript' : f.endsWith('.wasm') ? 'application/wasm' : 'application/octet-stream' }); s.end(d) }) }).listen(0);
(async () => {
  const phone = process.env.GPU === 'phone'; // calculates with 16-bit numbers like the graphics chip of a phone; the normal way always uses 32 bits and hides such mistakes
  const b = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=' + (phone ? 'gles-egl' : 'swiftshader'), '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'], env: { ...process.env, ...(phone ? { LIBGL_ALWAYS_SOFTWARE: '1', EGL_PLATFORM: 'surfaceless', GALLIUM_DRIVER: 'llvmpipe' } : {}) } }), er = []; fs.mkdirSync(out, { recursive: true });
  const groups = {}; jobs.forEach(j => (groups[`${j.w || 720}x${j.h || 720}x${j.theme || 'dark'}`] ||= []).push(j));
  await Promise.all(Object.values(groups).map(async g => {
    const p = await b.newPage({ viewport: { width: g[0].w || 720, height: g[0].h || 720 } }); p.on('pageerror', x => er.push(x.message.slice(0, 300))); p.on('console', m => { const t = m.text(); if (/error|warn|exceed|miss/i.test(t) && !/GPU stall|swiftshader/i.test(t)) er.push(t.slice(0, 260)) });
    await p.goto(`http://localhost:${srv.address().port}/`); await p.waitForFunction('window.ready'); let t0 = Date.now(); await p.evaluate(([w, h, t]) => boot(w, h, t), [g[0].w || 720, g[0].h || 720, g[0].theme || 'dark']); console.log('boot', Date.now() - t0, 'ms');
    for (const j of g) { t0 = Date.now(); try { const r = await p.evaluate(`(async()=>{${j.js}; const r = snap(${j.frames || 2}); ${j.after || ''}; return r})()`); fs.writeFileSync(`${out}/${j.name}.png`, Buffer.from(r.split(',')[1], 'base64')); if (!process.env.QUIET) console.log(j.name, Date.now() - t0, 'ms') } catch (x) { er.push(j.name + ': ' + x.message.slice(0, 400)) } }
    const miss = await p.evaluate('window.miss?[...window.miss]:[]'); if (miss.length) console.log('no material for', miss.join(' ')); await p.close()
  })); await b.close(); srv.close(); console.log([...new Set(er)].slice(0, 12).join('\n') || 'no errors')
})();
