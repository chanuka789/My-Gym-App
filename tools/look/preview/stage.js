// The same stage as in the app, with the same engine, materials and files. Used to judge the look and to make the still pictures.
let F = Filament; const cv = document.getElementById('c'); let E, sc, view, cam, ren, swap, look, loader, tex = {}, mats = {}, inst = {}, A = {}, cat, sunE, rimE, theme;
const $ = u => fetch(u, { cache: 'no-store' }).then(r => { if (!r.ok) throw Error(u); return r.arrayBuffer() }), J = u => $(u).then(b => JSON.parse(new TextDecoder().decode(b))), u8 = b => new Uint8Array(b);
const samp = () => { const s = new F.TextureSampler(F.MinFilter.LINEAR_MIPMAP_LINEAR, F.MagFilter.LINEAR, F.WrapMode.REPEAT); s.setAnisotropy(8); return s };
const clampS = () => new F.TextureSampler(F.MinFilter.LINEAR_MIPMAP_LINEAR, F.MagFilter.LINEAR, F.WrapMode.CLAMP_TO_EDGE);
async function T(name, srgb) { if (!tex[name]) tex[name] = E.createTextureFromKtx1(u8(await $('/stage/tex/' + name + '.ktx')), { srgb }); return tex[name] }
async function M(name) { if (!mats[name]) mats[name] = E.createMaterial(u8(await $('/stage/mat/' + name + '.filamat'))); return mats[name] }
async function surface(key, d, kind = 'surface', th = 0) {
  const pick = v => Array.isArray(v[0]) ? v[th] : v, m = (await M(kind)).createNamedInstance(key), f4 = (n, v) => m.setFloat4Parameter(n, v), tx = async (n, t, srgb) => m.setTextureParameter(n, await T(t, srgb), samp());
  if (kind === 'hair') { m.setFloat3Parameter('color', d.color); m.setFloat3Parameter('tip', d.tip); f4('look', d.look); return m }
  if (kind === 'eye') { await tx('baseMap', d.tex + '_c', true); f4('look', d.look); return m }
  if (kind === 'glass') { f4('color', d.color); m.setFloatParameter('rough', d.rough); return m }
  const nm = d.themed ? d.tex + (th ? '_day' : '_night') : d.tex; await tx('baseMap', nm + '_c', true); await tx('nraMap', (d.normal || d.tex) + '_n', false); m.setFloat3Parameter('color', pick(d.color)); f4('look', d.look); f4('look2', d.look2);
  if (kind === 'skin') { await tx('poreMap', 'pore_n', false); m.setFloat3Parameter('scatter', d.scatter); return m }
  if (kind === 'cloth') { await tx('weaveMap', d.weave + '_n', false); await tx('weaveCol', d.weave + '_c', true); m.setFloat3Parameter('sheen', d.sheen); return m }
  const k = d.k ?? 4; f4('tile', [d.tile[0] * k, d.tile[1] * k, 0, 0]); m.setFloat3Parameter('glow', pick(d.glow || [0, 0, 0]));
  if (kind === 'room') { const L = look.themes[theme]; m.setTextureParameter('lightMap', await T(th ? 'light_day' : 'light_night', false), clampS()); f4('macro', [...(d.macro || [0, 0]), 0, 0]); f4('bake', [L.room, L.shadow, L.contact, d.points ? 1 + th : 0]) }
  return m
}
const load = (url) => new Promise(async ok => { const a = loader.createAsset(u8(await $(url))); a.loadResources(() => ok(a), null, null, null) });
const ents = a => { const o = []; const e = a.getEntities(); for (let i = 0; i < (e.size ? e.size() : e.length); i++) o.push(e.get ? e.get(i) : e[i]); return o };
function paint(a, pick) { const rm = E.getRenderableManager(); for (const e of ents(a)) { if (!rm.hasComponent(e)) continue; const r = rm.getInstance(e); for (let i = 0; i < rm.getPrimitiveCount(r); i++) { const n = rm.getMaterialInstanceAt(r, i).getName(), m = pick(n); if (m) rm.setMaterialInstanceAt(r, i, m); else (window.miss ||= new Set()).add(n) } r.delete() } }
function decode(b) { const v = new DataView(b); let o = 0; const n = v.getUint16(o, 1); o += 2; const T = v.getFloat32(o, 1); o += 4; const p = new Uint8Array(b, o, n); o += n; const br = new Uint8Array(b, o, n); o += n; const nj = v.getUint8(o++); const q = () => { const a = [0, 0, 0, 0].map((_, i) => v.getInt16(o + i * 2, 1) / 32767); o += 8; return a }, t = () => { const a = [0, 1, 2].map(i => v.getFloat32(o + i * 4, 1)); o += 12; return a }, rep = (c, g) => Array.from({ length: c ? n : 1 }, g); const J = []; for (let i = 0; i < nj; i++) { const a = v.getUint8(o++); J.push(rep(a, q)) } const tr = rep(1, t); const nt = v.getUint8(o++), M = []; for (let i = 0; i < nt; i++) { const ni = v.getUint8(o++), fl = v.getUint8(o++); M.push({ ni, t: rep(fl & 1, t), q: rep(fl & 2, q), s: rep(fl & 4, t) }) } return { n, T, p, br, J, tr, M } }
const mat4 = (t, q, s = [1, 1, 1]) => { const l = Math.hypot(...q), [x, y, z, w] = q.map(v => v / l); return [(1 - 2 * (y * y + z * z)) * s[0], 2 * (x * y + z * w) * s[0], 2 * (x * z - y * w) * s[0], 0, 2 * (x * y - z * w) * s[1], (1 - 2 * (x * x + z * z)) * s[1], 2 * (y * z + x * w) * s[1], 0, 2 * (x * z + y * w) * s[2], 2 * (y * z - x * w) * s[2], (1 - 2 * (x * x + y * y)) * s[2], 0, t[0], t[1], t[2], 1] };
const byName = (a, n) => { if (a.getFirstEntityByName) return a.getFirstEntityByName(n); const v = a.getEntitiesByName(n); return v.get ? v.get(0) : v[0] };
const at = (a, i) => a.length > 1 ? a[i] : a[0];
window.boot = async (w, h, th = 'dark') => {
  await new Promise(ok => Filament.init([], ok)); F = Filament; cv.width = w; cv.height = h; cv.style.width = w + 'px'; cv.style.height = h + 'px'; look = await J('/look/look.json'); cat = await J('/kit/catalog.json'); theme = th;
  E = F.Engine.create(cv, { preserveDrawingBuffer: true }); sc = E.createScene(); swap = E.createSwapChain(); ren = E.createRenderer(); cam = E.createCamera(F.EntityManager.get().create()); view = E.createView(); view.setCamera(cam); view.setScene(sc); view.setViewport([0, 0, w, h]); cam.setExposureDirect(1); loader = E.createAssetLoader();
  const n = th === 'light' ? 1 : 0; for (const [k, d] of Object.entries(look.surface)) inst[k] = await surface(k, d); for (const [k, d] of Object.entries(look.person)) inst['p_' + k] = await surface(k, d, d.kind);
  for (const [k, d] of Object.entries(look.room)) inst['r_' + k] = await surface(k, { ...d, k: 1 }, 'room', n); for (const [k, d] of Object.entries(look.surface)) inst['r_s_' + k] = await surface(k, { ...d, points: true }, 'room', n);
  await light(look.themes[th])
};
window.light = async t => {
  const L = Object.assign({ iblPower: 1, iblTurn: 0, exposure: 0, sun: [-.45, -1, -.55], sunPower: 2.2, sunColor: [1, .97, .93], contrast: 1.05, saturation: 1.03, back: [.02, .02, .022] }, t);
  const ibl = E.createIblFromKtx1(u8(await $(`/stage/ibl/${L.ibl}/${L.ibl}_ibl.ktx`))); ibl.setIntensity(L.iblPower); const a = L.iblTurn * Math.PI / 180; ibl.setRotation([Math.cos(a), 0, -Math.sin(a), 0, 1, 0, Math.sin(a), 0, Math.cos(a)]); sc.setIndirectLight(ibl); sc.setSkybox(L.sky ? E.createSkyFromKtx1(u8(await $(L.sky))) : F.Skybox.Builder().color([...L.back, 1]).build(E));
  if (sunE) { sc.remove(sunE); E.destroyEntity(sunE) } sunE = F.EntityManager.get().create(); const d = L.sun, l = Math.hypot(...d);
  F.LightManager.Builder(F.LightManager$Type.DIRECTIONAL).color(L.sunColor).intensity(L.sunPower).direction(d.map(v => v / l)).castShadows(true).shadowOptions({ mapSize: 2048, shadowFar: 7.5, normalBias: .5, constantBias: .0008, shadowBulbRadius: L.bulb ?? .06, stable: false, lispsm: false }).build(E, sunE); sc.addEntity(sunE);
  view.setShadowType(F.View$ShadowType[L.shadowType || 'PCSS']); view.setAntiAliasing(F.View$AntiAliasing.FXAA); view.setMultiSampleAntiAliasingOptions({ enabled: true, sampleCount: 4 });
  view.setAmbientOcclusionOptions({ enabled: true, radius: .22, power: 1.1, intensity: 1.0, resolution: 1., quality: F.View$QualityLevel.HIGH, lowPassFilter: F.View$QualityLevel.HIGH, upsampling: F.View$QualityLevel.HIGH, bilateralThreshold: .04 });
  view.setBloomOptions({ enabled: true, strength: L.bloom ?? .07, resolution: 384, levels: 6, threshold: false }); view.setVignetteOptions({ enabled: true, midPoint: .75, roundness: .6, feather: .8 });
  const tm = L.tone || 'ACES'; let cg = F.ColorGrading.Builder().quality(F.ColorGrading$QualityLevel.HIGH).toneMapping(F.ColorGrading$ToneMapping[tm]).exposure(L.exposure).contrast(L.contrast).saturation(L.saturation).vibrance(1.0); view.setColorGrading(cg.build(E))
};
window.room = async () => { A.room = await load('/stage/room.glb'); paint(A.room, n => inst['r_' + n] || (n === 'mirror' ? null : null)); sc.addEntities(ents(A.room)); const rm = E.getRenderableManager(); for (const e of ents(A.room)) if (rm.hasComponent(e)) { const r = rm.getInstance(e); rm.setCastShadows(r, false); r.delete() }
  // the mirror shows a mirrored copy of the room
  A.room2 = await load('/stage/room.glb'); paint(A.room2, n => inst['r_' + n]); const tm = E.getTransformManager(), i = tm.getInstance(A.room2.getRoot()); tm.setTransform(i, [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, -1, 0, 0, 0, -12.4, 1]); sc.addEntities(ents(A.room2)); for (const a of [A.room, A.room2]) for (const e of ents(a)) if (rm.hasComponent(e)) { const r = rm.getInstance(e); if (rm.getMaterialInstanceAt(r, 0).getName() === 'mirror') sc.remove(e); rm.setCastShadows(r, false); r.delete() } };
window.person = async () => { A.p = await load('/stage/avatar.glb'); paint(A.p, n => inst['p_' + n]); sc.addEntities(ents(A.p)); A.joints = cat.joints.map(n => byName(A.p, n)); const tm = E.getTransformManager(); A.rest = A.joints.map(e => { const m = tm.getTransform(tm.getInstance(e)); return [m[12], m[13], m[14]] }); A.anim = A.p.getInstance().getAnimator(); const rm = E.getRenderableManager(); for (const e of ents(A.p)) if (rm.hasComponent(e)) { const r = rm.getInstance(e); rm.setCulling(r, false); r.delete() } };
window.poseBody = (c, i) => { const tm = E.getTransformManager(), pel = cat.joints.indexOf('pelvis'); A.joints.forEach((e, j) => tm.setTransform(tm.getInstance(e), mat4(j === pel ? c.tr[i] : A.rest[j], at(c.J[j], i)))); A.anim.updateBoneMatrices(); if (A.p2) { A.joints2.forEach((e, j) => tm.setTransform(tm.getInstance(e), mat4(j === pel ? c.tr[i] : A.rest[j], at(c.J[j], i)))); A.anim2.updateBoneMatrices(); c.M.forEach(m => { const e = A.nodes2[m.ni]; if (e) tm.setTransform(tm.getInstance(e), mat4(at(m.t, i), at(m.q, i), at(m.s, i))) }) } };
const MZ = -12.4, FLIP = m => { const o = m.slice(); for (const c of [0, 1, 2, 3]) o[c * 4 + 2] = -m[c * 4 + 2]; o[14] = MZ - m[14]; return o };
window.twin = async () => { // second copy behind the mirror
  const mk = (src, pre) => n => inst[pre + n];
  const tm = E.getTransformManager(), rm = E.getRenderableManager(), prep = (a, pick) => { paint(a, pick); const i = tm.getInstance(a.getRoot()); tm.setTransform(i, FLIP([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1])); for (const e of ents(a)) if (rm.hasComponent(e)) { const r = rm.getInstance(e); rm.setCastShadows(r, false); rm.setCulling(r, false); r.delete() } sc.addEntities(ents(a)) };
  A.p2 = await load('/stage/avatar.glb'); prep(A.p2, mk(A.p, 'p_')); A.joints2 = cat.joints.map(n => byName(A.p2, n)); A.anim2 = A.p2.getInstance().getAnimator(); A.mach2 = await load('/kit/machines/' + A.eq + '.glb'); prep(A.mach2, mk(A.mach, '')); A.nodes2 = cat.equipment.find(e => e.id === A.eq).nodes.map(n => byName(A.mach2, n)) };
window.morph = (a, b, c) => { const rm = E.getRenderableManager(), e = byName(A.p, 'm_face'), r = rm.getInstance(e); rm.setMorphWeights(r, a, b, c, 0); r.delete() };
window.setRoom = v => { for (const [k, m] of Object.entries(inst)) if (k.startsWith('r_')) { const d = k.startsWith('r_s_') ? { points: true } : look.room[k.slice(2)], n = theme === 'light' ? 1 : 0; m.setFloat4Parameter('bake', [v, look.themes[theme].shadow, look.themes[theme].contact, d?.points ? 1 + n : 0]) } };
window.setInst = (k, d) => { const m = inst[k]; for (const [p, v] of Object.entries(d)) v.length === 3 ? m.setFloat3Parameter(p, v) : m.setFloat4Parameter(p, v) };
window.machine = async id => { const q = cat.equipment.find(e => e.id === id); if (A.eq === id) return q; if (A.mach) { sc.removeEntities(ents(A.mach)) } A.mach = await load('/kit/machines/' + id + '.glb'); paint(A.mach, n => inst[n]); sc.addEntities(ents(A.mach)); A.eq = id; A.nodes = q.nodes.map(n => byName(A.mach, n)); return q };
window.pose = async (clip, want, person = true) => {
  const c = decode(await $('/kit/clips/' + clip + '.bin')); let i = 0; for (let k = 0; k < c.n; k++)if (Math.abs(c.p[k] / 255 - want) < Math.abs(c.p[i] / 255 - want)) i = k; const tm = E.getTransformManager();
  c.M.forEach(m => { const e = A.nodes[m.ni]; if (!e) return; tm.setTransform(tm.getInstance(e), mat4(at(m.t, i), at(m.q, i), at(m.s, i))) });
  if (A.p) poseBody(c, i); return [c.n, c.T]
};
window.look3 = (cx, cy, cz, dist, yaw, pitch, fov = 28) => { const a = yaw * Math.PI / 180, b = pitch * Math.PI / 180, w = cv.width, h = cv.height; cam.setProjectionFov(fov, w / h, .1, 60, F.Camera$Fov.VERTICAL); cam.lookAt([cx + dist * Math.sin(a) * Math.cos(b), cy + dist * Math.sin(b), cz + dist * Math.cos(a) * Math.cos(b)], [cx, cy, cz], [0, 1, 0]) };
window.snap = (n = 2) => { for (let i = 0; i < n; i++) { ren.render(swap, view); E.execute() } return cv.toDataURL('image/png') };
window.ready = 1;
