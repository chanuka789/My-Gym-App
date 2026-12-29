"""Cuts and mixes real recordings (BigSoundBank by Joseph Sardin, CC0) into the sounds of the gym.
make.py <folder with NNNN.ogg> <output folder>"""
import sys, os, subprocess
import numpy as np
from scipy.ndimage import uniform_filter1d
from scipy.signal import butter, sosfiltfilt, resample_poly, fftconvolve
SRC, OUT = sys.argv[1:3]; SR = 44100; os.makedirs(OUT, exist_ok=True); rng = np.random.default_rng(5)
def load(n): r = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{SRC}/{n}.ogg", "-ac", "1", "-ar", str(SR), "-f", "f32le", "-"], capture_output=True).stdout; return np.frombuffer(r, "<f4").astype(np.float64).copy()
def band(x, lo=None, hi=None, o=4):
    if lo: x = sosfiltfilt(butter(o, lo, "highpass", fs=SR, output="sos"), x)
    if hi: x = sosfiltfilt(butter(o, hi, "lowpass", fs=SR, output="sos"), x)
    return x
def pitch(x, f): n = int(len(x) / f); return np.interp(np.arange(n) * f, np.arange(len(x)), x)
def env(x, ms=10): return np.sqrt(np.maximum(0, uniform_filter1d(x * x, max(1, int(SR * ms / 1000)))) + 1e-12)
def fade(x, a=.004, b=.08): x = x.copy(); n = int(a * SR); m = min(len(x), int(b * SR)); x[:n] *= np.linspace(0, 1, n); x[-m:] *= np.cos(np.linspace(0, np.pi / 2, m)) ** 2; return x
def norm(x, peak=.9): return x * peak / (np.abs(x).max() + 1e-9)
def rms(x, db): return x * 10 ** (db / 20) / (np.sqrt((x * x).mean()) + 1e-9)
def onsets(x, gap=.25, rel=.18):
    """Start of every single hit in a recording."""
    e = env(x, 8); d = np.maximum(0, np.diff(np.log(e + e.max() * .01), prepend=np.log(e[0] + e.max() * .01))); th = e.max() * rel; out = []; i = 0
    while i < len(x):
        if e[i] > th:
            j = i
            while j > 0 and e[j] > th * .18 and i - j < SR * .06: j -= 1
            out.append(j); i += int(gap * SR)
        else: i += 32
    return out
def hits(n, length, gap=.25, rel=.18, **f): x = load(n); x = band(x, **f) if f else x; return [fade(x[max(0, o - 60):o + int(length * SR)], .002, length * .45) for o in onsets(x, gap, rel) if o + length * SR * .6 < len(x)]
def mix(*parts):
    n = max(len(x) + int(at * SR) for x, g, at in parts); o = np.zeros(n)
    for x, g, at in parts: a = int(at * SR); o[a:a + len(x)] += x * g
    return o
def room(x, wet=.10, size=.34):
    """The short echo of a medium gym room."""
    n = int(SR * size * 2.2); t = np.arange(n) / SR; ir = rng.normal(0, 1, n) * np.exp(-t * 6.9 / size); ir[:int(.006 * SR)] = 0; ir = band(ir, 250, 5200); ir /= np.sqrt((ir ** 2).sum()); w = fftconvolve(x, ir)[:len(x) + n // 2]; o = np.zeros(len(w)); o[:len(x)] = x; return o + w * wet
def loop(x, sec, cross=.6):
    n = int(sec * SR); c = int(cross * SR); x = x[:n + c]; o = x[:n].copy(); w = np.linspace(0, 1, c); o[:c] = o[:c] * np.sqrt(w) + x[n:n + c] * np.sqrt(1 - w); return o
def save(name, x, peak=.9, q=5):
    x = norm(x, peak); p = subprocess.run(["ffmpeg", "-y", "-v", "error", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", str(q), f"{OUT}/{name}.ogg"], input=x.astype("<f4").tobytes()); print(f"{name:12s} {len(x) / SR:5.2f} s  rms {20 * np.log10(np.sqrt((x * x).mean())):6.1f} dB")
best = lambda L, k: sorted(L, key=lambda x: -np.abs(x).max())[:k]
# ---- weight stack: iron plates that touch each other softly, with the frame ringing under it
put = [norm(load(n)) for n in ("3295", "3296", "3297")]; iron = [norm(load(n)) for n in ("0234", "0235", "1771", "1772", "1773")]
for i in range(4): a, b, c = put[i % 3], iron[i % 5], iron[(i + 2) % 5]; save(f"stack_{i + 1}", room(fade(mix((pitch(band(a, 60, 5200), .86 + .05 * i), 1., 0), (pitch(band(b, 180, 4200), .74 + .04 * i), .34, .004), (pitch(band(c, 300, 3600), .66), .16, .011)), .001, .25), .12), .9)
for i in range(2): save(f"top_{i + 1}", room(fade(band(pitch(norm(load(("3294", "3292")[i])), .8), 80, 2600), .002, .2), .08), .6)
# ---- dumbbells and barbell
use = best(hits("3290", .42, .3, .12) + hits("3291", .42, .3, .12), 6)
for i in range(3): save(f"dumb_{i + 1}", room(use[i]), .75)
for i in range(3): save(f"set_{i + 1}", room(mix((put[i], 1., 0), (band(norm(load("2452")), 40, 420), .5, 0))), .9)
for i in range(3): save(f"bar_{i + 1}", room(fade(mix((band(pitch(iron[2 + i], .82), 120, 6000), .8, 0), (norm(use[3 + i]), .35, .02)), .002, .3)), .6)
save("rack", room(mix((pitch(iron[1], .7), 1., 0), (put[1], .7, .03), (pitch(iron[3], .8), .4, .09))), .9)
save("pin", room(norm(load("1506"))[:int(1.1 * SR)]), .7)
# ---- cable, pulleys and guide rods
rope = band(load("1823"), 140, 3400)[int(.6 * SR):]; wheel = band(load("0140"), 300, 6500); e = env(wheel, 200); st = int(np.argmax(uniform_filter1d(e, 4 * SR)[2 * SR:-3 * SR])); wheel = wheel[st:st + 5 * SR]
save("cable", loop(rms(rope[:int(4.2 * SR)], -20) + .35 * rms(np.resize(wheel, int(4.2 * SR)), -22), 3.4), .8, 4)
save("spin", loop(rms(wheel, -20), 4.), .8, 4)
save("chain", room(band(norm(load("0361")), 200, 9000)), .7)
# ---- treadmill, stairs, steps
esc = band(load("3065"), 45, 2300); save("belt", loop(rms(esc[SR:], -18), 6., 1.), .8, 4)
def steps(n, lo, hi, L=.30): return best(hits(n, L, .22, .22, lo=lo, hi=hi), 5)
run = steps("1318", 45, 2600) + steps("1319", 45, 2600); thump = [band(norm(load(n)), 35, 300) for n in ("2452", "2453", "2454")]
for i in range(4): save(f"step_{i + 1}", fade(mix((norm(run[i]), .8, 0), (thump[i % 3][:int(.25 * SR)], .5, 0)), .002, .12), .85)
soft = steps("0165", 50, 1500) + steps("0376", 50, 1500)
for i in range(4): save(f"floor_{i + 1}", room(fade(norm(soft[i]), .003, .15), .07), .7)
st = steps("3213", 40, 3000, .4) + steps("3215", 40, 3000, .4)
for i in range(3): save(f"stair_{i + 1}", room(norm(st[i])), .8)
sq = best(hits("3447", .25, .3, .3), 2)
for i, x in enumerate(sq): save(f"squeak_{i + 1}", room(x), .4)
# ---- air: fan bike, rower, rope
wind = band(load("3598"), 120, 3800); save("air", loop(rms(wind[2 * SR:], -18), 5., 1.), .8, 4)
for i, (n, m) in enumerate((("1796", "0360"), ("1800", "0361"))): save(f"row_{i + 1}", room(mix((pitch(band(norm(load(n)), 90, 3500), .62), 1., 0), (band(norm(load(m)), 400, 7000), .28, .02))), .8)
for i, n in enumerate(("1798", "1799", "1802")): save(f"rope_{i + 1}", band(norm(load(n)), 250, 9000), .7)
for i, n in enumerate(("1835", "1836")): save(f"jump_{i + 1}", room(mix((band(best(hits(n, .4, .4, .3), 1)[0], 40, 2600), 1., 0), (thump[i][:int(.2 * SR)], .5, 0))), .85)
b = best(hits("1045", .5, .35, .25), 2)
for i, x in enumerate(b): save(f"ball_{i + 1}", room(x), .85)
save("slam", room(mix((band(norm(load("2453")), 30, 1800), 1., 0), (norm(b[0]), .35, 0))), .95)
for i, n in enumerate(("1491", "1492")): save(f"press_{i + 1}", room(band(norm(load(n)), 100, 3000)), .4)
# ---- the person: breathing
x = band(load("2195"), 90, 9000); e = env(x, 60); th = np.percentile(e, 62); on = e > th; near = uniform_filter1d(on.astype(float), int(.10 * SR)) > 1e-6; seg = []; i = 0
while i < len(on):
    if on[i]:
        j = i
        while j < len(on) and near[j]: j += 1
        if .45 < (j - i) / SR < 2.6: seg.append((i, j))
        i = j
    i += 1
def bright(a): f = np.abs(np.fft.rfft(a * np.hanning(len(a)))); q = np.fft.rfftfreq(len(a), 1 / SR); return (f * q).sum() / f.sum()
info = [(a, b, bright(x[a:b]), e[a:b].mean()) for a, b in seg]; print(len(info), "breaths", [(round((b - a) / SR, 2), int(c), round(float(d), 3)) for a, b, c, d in info][:24])
np.save(OUT + "/../breaths.npy", np.array(info)); alt = [info[k::2] for k in (0, 1)]; m = [np.median([q[2] for q in s]) for s in alt]; out_, in_ = (alt[0], alt[1]) if m[0] < m[1] else (alt[1], alt[0]); print("tone of the two groups", [round(v) for v in m])
for nm, S_ in (("out", out_), ("in", in_)):
    S_ = sorted(S_, key=lambda q: -q[3])[:3]
    for i, (a, b2, *_) in enumerate(S_): save(f"{nm}_{i + 1}", fade(x[int(max(0, a - .03 * SR)):int(b2 + .10 * SR)], .05, .18), .75)
for i, n in enumerate(("1405",)): save("effort", fade(band(norm(load(n)), 90, 6000)[:int(1.8 * SR)], .03, .4), .7)
# ---- the room: ventilation and people training far away
n = 20 * SR; r = rms(band(load("3598"), 50, 900)[:n + 2 * SR], -34); far = np.zeros(n + 2 * SR)
for t in np.sort(rng.uniform(.5, 19, 9)): h = [put, iron, use][rng.integers(3)]; s = band(norm(h[rng.integers(len(h))]), 150, 1700); s = room(s, .9, .9); a = int(t * SR); far[a:a + len(s)] += (s * rng.uniform(.012, .035))[:len(far) - a]
save("room", loop(r + far, 20, 1.5), .5, 3)
save("bell", fade(norm(load("0479"))[int(onsets(load("0479"), 1, .3)[0]):][:int(2.2 * SR)], .001, 1.2), .8)
save("heart", band(norm(load("0243")), 25, 400), .8)
