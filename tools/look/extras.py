"""Textures that are drawn by code: weight numbers, cast plate letters, knurling, grips, belts and console screens."""
import sys, os, math
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter
from textures import *
FONTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/res/font/archivo_")
def font(sz, w=700): return ImageFont.truetype(FONTS + ("bold" if w >= 700 else "semibold" if w >= 600 else "medium") + ".ttf", sz)
def text(d, xy, t, f, fill=255, anchor="mm"): d.text(xy, t, font=f, fill=fill, anchor=anchor)
L = lambda im: np.asarray(im).astype(np.float32)[..., None] / 255
blur = lambda im, r: im.filter(ImageFilter.GaussianBlur(r))

def main(root, out):
    rng = np.random.default_rng(3); one = lambda n, v: np.full((n, n, 1), v, np.float32); iron = Src(root, "Metal046B", 1024); ic = neutral(iron.col()); inn = iron.nor(1.); ir = iron.rough()
    # knurled steel: small diamonds, one tile = 24 mm
    n = 512; y, x = np.mgrid[0:n, 0:n] / n; k = 16; a = np.abs(((x + y) * k) % 1 - .5) * 2; b = np.abs(((x - y) * k) % 1 - .5) * 2; h = np.minimum(np.clip(a * 1.6, 0, 1), np.clip(b * 1.6, 0, 1)); nn = height_normal(h, 3.); colour(f"{out}/knurl_c.ktx", np.repeat((.36 + .16 * h)[..., None], 3, 2).astype(np.float32), "8x8"); surface(f"{out}/knurl_n.ktx", nn.astype(np.float32), one(n, .32) + .15 * (1 - h[..., None]).astype(np.float32), (.45 + .55 * h[..., None]).astype(np.float32), "5x5")
    # rubber grip: rows of soft pads, one tile = 30 mm
    u, v = (x * 10) % 1 - .5, ((y * 10) + (np.floor(x * 10) % 2) * .5) % 1 - .5; h = np.clip(1.15 - 2.6 * np.maximum(np.abs(u), np.abs(v)), 0, .35) / .35; nn = height_normal(h, 2.2); g = rng.normal(0, .03, (n, n, 1)); colour(f"{out}/grip_c.ktx", np.clip(np.repeat((.40 + .12 * h)[..., None], 3, 2) + g, 0, 1).astype(np.float32), "8x8"); surface(f"{out}/grip_n.ktx", nn.astype(np.float32), np.clip(one(n, .72) - .12 * h[..., None] + g, 0, 1).astype(np.float32), (.55 + .45 * h[..., None]).astype(np.float32), "5x5")
    # running belt: fine woven rubber, one tile = 80 mm
    h = .5 + .25 * np.sin(2 * np.pi * x * 32) * np.cos(2 * np.pi * y * 16) + .25 * np.sin(2 * np.pi * (y * 32 + np.floor(x * 32) * .5)); nn = height_normal(h, 1.1); g = rng.normal(0, .035, (n, n, 1)); colour(f"{out}/belt_c.ktx", np.clip(np.repeat((.42 + .1 * h)[..., None], 3, 2) + g, 0, 1).astype(np.float32), "8x8"); surface(f"{out}/belt_n.ktx", nn.astype(np.float32), np.clip(one(n, .78) + g, 0, 1).astype(np.float32), (.7 + .3 * h[..., None]).astype(np.float32), "5x5")
    # cast letters on the weight plates, four sizes in one sheet
    N = 2048; hi = Image.new("L", (N, N), 0); c = N // 2
    for (cx, cy), kg in (((0, 0), "20"), ((1, 0), "15"), ((0, 1), "10"), ((1, 1), "5")):
        cell = Image.new("L", (c, c), 0); d = ImageDraw.Draw(cell); R = c * .5 * .585; f = font(int(c * .098), 800)
        for word, mid, step, flip in (("SPOTTER", 90, 14.5, 1), (kg + " KG", 270, 14.5, -1)):
            m = len(word)
            for i, ch in enumerate(word):
                an = math.radians(mid + flip * ((m - 1) / 2 - i) * step); t = Image.new("L", (int(c * .16),) * 2, 0); text(ImageDraw.Draw(t), (t.width / 2, t.height / 2), ch, f); t = t.rotate(math.degrees(an) - 90 if flip > 0 else math.degrees(an) + 90, Image.BICUBIC); cell.paste(255, (int(c / 2 + R * math.cos(an) - t.width / 2), int(c / 2 - R * math.sin(an) - t.height / 2)), t)
        for an in (0, 180): p = math.radians(an); X, Y = c / 2 + R * math.cos(p), c / 2 - R * math.sin(p); d.ellipse((X - c * .018, Y - c * .018, X + c * .018, Y + c * .018), fill=255)
        hi.paste(cell, (cx * c, cy * c))
    m = L(blur(hi, 2.2))[..., 0]; nn = height_normal(m, 5.); base = np.tile(inn, (2, 2, 1)); q = np.stack([nn[..., 0] + base[..., 0] * .8, nn[..., 1] + base[..., 1] * .8, np.ones((N, N))], -1); w = np.clip(L(blur(hi, 1.))[..., 0] * 1.6 - .5, 0, 1)[..., None]; cc = np.tile(ic, (2, 2, 1)); worn = np.clip(np.tile(ic, (2, 2, 1)).mean(2, keepdims=True) * 1.4, .4, 1)
    colour(f"{out}/platetext_c.ktx", (cc * (1 - w) * .10 + .5 * worn * w).astype(np.float32), "8x8"); surface(f"{out}/platetext_n.ktx", q.astype(np.float32), (np.tile(ir, (2, 2, 1)) * (1 - w) + .55 * w).astype(np.float32), np.clip(1 - .5 * (L(blur(hi, 9)) - L(blur(hi, 1))).clip(0, 1), .4, 1).astype(np.float32), "6x6")
    # stickers: weight numbers + machine placard
    W, H = 1024, 1024; im = Image.new("RGB", (W, H), (238, 238, 236)); d = ImageDraw.Draw(im); cw, ch = W // 4, H // 8
    for k in range(16):
        X, Y = (k % 4) * cw, (k // 4) * ch; d.rectangle((X, Y, X + cw - 1, Y + ch - 1), fill=(236, 236, 233)); d.rectangle((X + 5, Y + 5, X + cw - 6, Y + ch - 6), outline=(25, 25, 27), width=4); kg = str((k + 1) * 5); text(d, (X + cw * .40, Y + ch / 2), kg, font(int(ch * .74), 800), (18, 18, 20)); text(d, (X + cw * .78, Y + ch * .60), "kg", font(int(ch * .36), 700), (18, 18, 20))
    X, Y = 0, int(H * .75); d.rectangle((X, Y, X + cw, H), fill=(20, 20, 22)); text(d, (X + cw / 2, Y + 34), "SPOTTER", font(38, 800), (245, 245, 245)); d.rectangle((X + 16, Y + 66, X + cw - 16, Y + 150), fill=(238, 238, 236)); [d.rounded_rectangle((X + 28 + 74 * i, Y + 78, X + 86 + 74 * i, Y + 138), 8, outline=(20, 20, 22), width=4) for i in range(3)]; [text(d, (X + 57 + 74 * i, Y + 108), str(i + 1), font(34, 800), (20, 20, 22)) for i in range(3)]; [d.rectangle((X + 18, Y + 166 + 15 * i, X + cw - (22 if i % 2 else 60), Y + 171 + 15 * i), fill=(150, 150, 152)) for i in range(5)]
    a = np.asarray(im).astype(np.float32) / 255; g = rng.normal(0, .012, (H, W, 1)); colour(f"{out}/label_c.ktx", (srgb(np.clip(a + g, 0, 1)) * .5).astype(np.float32), "6x6"); z = np.zeros((64, 64, 3), np.float32); z[..., 2] = 1; surface(f"{out}/flat_n.ktx", z, np.full((64, 64, 1), .5, np.float32), np.ones((64, 64, 1), np.float32), "8x8"); colour(f"{out}/flat_c.ktx", np.full((64, 64, 3), .5, np.float32), "8x8")
    # console display
    W, H = 1024, 512; im = Image.new("RGB", (W, H), (5, 6, 8)); d = ImageDraw.Draw(im); wht, gry, red = (245, 246, 248), (128, 131, 138), (255, 59, 64); text(d, (60, 50), "SPOTTER", font(40, 800), wht, "lm"); text(d, (964, 50), "18:24", font(38, 600), gry, "rm")
    for i, (v, t) in enumerate((("5.5", "km/h"), ("12:48", "time"), ("96", "kcal"))): X = 60 + i * 316; d.rounded_rectangle((X, 100, X + 288, 300), 34, fill=(22, 23, 27)); text(d, (X + 144, 185), v, font(104, 700), wht); text(d, (X + 144, 262), t, font(34, 600), gry)
    pts = [(60 + i * 5.2, 420 - 42 * math.sin(i * .16) * math.exp(-((i % 40) - 14) ** 2 / 160) - 14 * math.sin(i * .05)) for i in range(116)]; d.line(pts, fill=red, width=7, joint="curve"); text(d, (806, 395), "118", font(96, 700), red); text(d, (930, 410), "bpm", font(34, 600), gry); d.rounded_rectangle((60, 472, 964, 484), 6, fill=(40, 41, 46)); d.rounded_rectangle((60, 472, 430, 484), 6, fill=wht)
    a = np.asarray(im.resize((1024, 512))).astype(np.float32) / 255; colour(f"{out}/screen_c.ktx", (srgb(np.kron(a, np.ones((1, 1, 1)))) * .5).astype(np.float32), "6x6")
if __name__ == "__main__": main(*sys.argv[1:3])
