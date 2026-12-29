// Makes the 3D files small for the app: better triangle order for the graphics chip, rounded numbers, and meshopt compression.
// node pack.mjs <module folder> <in.glb> <out.glb> [more pairs...]
import { createRequire } from 'module'; import fs from 'fs';
const [mod, ...pairs] = process.argv.slice(2); const { MeshoptEncoder: E } = createRequire(mod + '/')('meshoptimizer'); await E.ready;
const SIZE = { 5120: 1, 5121: 1, 5122: 2, 5123: 2, 5125: 4, 5126: 4 }, N = { SCALAR: 1, VEC2: 2, VEC3: 3, VEC4: 4, MAT4: 16 }; let a0 = 0, a1 = 0;
for (let f = 0; f < pairs.length; f += 2) {
  const src = fs.readFileSync(pairs[f]), jl = src.readUInt32LE(12), g = JSON.parse(src.subarray(20, 20 + jl).toString()), bin = src.subarray(28 + jl), out = []; let len = 0; const views = [], done = new Map();
  const put = b => { const o = len; out.push(b); len += b.length; if (len % 4) { const p = Buffer.alloc(4 - len % 4); out.push(p); len += p.length } return o };
  const raw = (i, tight) => { const a = g.accessors[i], v = g.bufferViews[a.bufferView], es = SIZE[a.componentType] * N[a.type], st = v.byteStride || es, o = (v.byteOffset || 0) + (a.byteOffset || 0), s2 = tight ? es : Math.ceil(es / 4) * 4, r = new Uint8Array(a.count * s2); for (let k = 0; k < a.count; k++) r.set(bin.subarray(o + k * st, o + k * st + es), k * s2); return { r, st: s2, n: a.count, a } };
  const view = (data, count, stride, mode, filter, target) => { const e = E.encodeGltfBuffer(data, count, stride, mode, 0); const small = e.length < data.length; const o = put(Buffer.from(small ? e : data)); const v = { buffer: small ? 1 : 0, byteOffset: small ? 0 : o, byteLength: data.length, ...(mode === 'ATTRIBUTES' ? { byteStride: stride } : {}), target }; if (small) v.extensions = { EXT_meshopt_compression: { buffer: 0, byteOffset: o, byteLength: e.length, byteStride: stride, count, mode, ...(filter ? { filter } : {}) } }; views.push(v); return views.length - 1 };
  for (const m of g.meshes) for (const p of m.primitives) {
    const ix = raw(p.indices, true), u32 = new Uint32Array(ix.n); { const t = ix.a.componentType === 5123 ? new Uint16Array(ix.r.buffer) : new Uint32Array(ix.r.buffer); u32.set(t) }
    const [remap, unique] = E.reorderMesh(u32, true, false), all = [...Object.entries(p.attributes).map(([k, i]) => [k, i, 0]), ...(p.targets || []).flatMap(t => Object.entries(t).map(([k, i]) => [k, i, 1]))];
    const big = unique > 65535, id = big ? u32 : Uint16Array.from(u32); ix.a.componentType = big ? 5125 : 5123; ix.a.bufferView = view(new Uint8Array(id.buffer, id.byteOffset, id.byteLength), ix.n, big ? 4 : 2, 'TRIANGLES', null, 34963); delete ix.a.byteOffset;
    for (const [k, i, morph] of all) {
      if (done.has(i)) throw Error('shared accessor'); done.set(i, 1); const s = raw(i), r = new Uint8Array(unique * s.st); for (let q = 0; q < s.n; q++) if (remap[q] !== 0xffffffff) r.set(s.r.subarray(q * s.st, (q + 1) * s.st), remap[q] * s.st); s.a.count = unique; delete s.a.byteOffset;
      if (s.a.componentType === 5126) { const fl = new Float32Array(r.buffer), n = N[s.a.type]; let filt = null, d = r; const bits = k === 'POSITION' ? (morph ? 12 : 17) : k === 'NORMAL' ? 8 : 15; d = E.encodeFilterExp(fl, unique, s.st, bits, k.startsWith('TEX') ? 'SharedComponent' : 'SharedVector'); filt = 'EXPONENTIAL'; s.a.bufferView = view(d, unique, s.st, 'ATTRIBUTES', filt, 34962) } else s.a.bufferView = view(r, unique, s.st, 'ATTRIBUTES', null, 34962) }
  }
  for (const s of g.skins || []) if (s.inverseBindMatrices != null) { const q = raw(s.inverseBindMatrices, true); views.push({ buffer: 0, byteOffset: put(Buffer.from(q.r)), byteLength: q.r.length }); q.a.bufferView = views.length - 1; delete q.a.byteOffset }
  for (const im of g.images || []) { const v = g.bufferViews[im.bufferView]; views.push({ buffer: 0, byteOffset: put(Buffer.from(bin.subarray(v.byteOffset || 0, (v.byteOffset || 0) + v.byteLength))), byteLength: v.byteLength }); im.bufferView = views.length - 1 }
  let raws = 0; for (const v of views) if (v.buffer === 1) { v.byteOffset = raws; raws += Math.ceil(v.byteLength / 4) * 4 }
  g.bufferViews = views; g.buffers = [{ byteLength: len }, { byteLength: raws, extensions: { EXT_meshopt_compression: { fallback: true } } }]; for (const k of ['extensionsUsed', 'extensionsRequired']) g[k] = [...new Set([...(g[k] || []), 'EXT_meshopt_compression'])];
  let js = Buffer.from(JSON.stringify(g)); js = Buffer.concat([js, Buffer.alloc((4 - js.length % 4) % 4, 32)]); const body = Buffer.concat(out), head = Buffer.alloc(20), h2 = Buffer.alloc(8); head.write('glTF'); head.writeUInt32LE(2, 4); head.writeUInt32LE(28 + js.length + body.length, 8); head.writeUInt32LE(js.length, 12); head.write('JSON', 16); h2.writeUInt32LE(body.length, 0); h2.write('BIN\0', 4);
  const all = Buffer.concat([head, js, h2, body]); fs.writeFileSync(pairs[f + 1], all); a0 += src.length; a1 += all.length }
console.log(pairs.length / 2, 'files', (a0 / 1e6).toFixed(1), 'MB ->', (a1 / 1e6).toFixed(1), 'MB');
