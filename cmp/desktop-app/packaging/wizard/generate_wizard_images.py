from PIL import Image, ImageDraw, ImageFont, ImageFilter
import math
import os

OUT = os.path.dirname(os.path.abspath(__file__)) + os.sep

S = 4  # supersample

FONT_BOLD = r"C:\Windows\Fonts\segoeuib.ttf"
FONT_REG  = r"C:\Windows\Fonts\segoeui.ttf"
FONT_CN   = r"C:\Windows\Fonts\msyh.ttc"
FONT_CNB  = r"C:\Windows\Fonts\msyhbd.ttc"

def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))

def vgradient(w, h, top, bottom):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        c = lerp(top, bottom, y / max(1, h - 1))
        for x in range(w):
            px[x, y] = c
    return img

def hgradient(w, h, left, right):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for x in range(w):
        c = lerp(left, right, x / max(1, w - 1))
        for y in range(h):
            px[x, y] = c
    return img

def rounded_mask(w, h, box, radius):
    m = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle(box, radius=radius, fill=255)
    return m

# ──────────────────────────────────────────────
# Dialog image 493x312 : left decorative panel 180px + white right
# ──────────────────────────────────────────────
DW, DH = 493, 312
W, H = DW * S, DH * S
canvas = Image.new("RGB", (W, H), (255, 255, 255))

# right side subtle gradient (almost white)
right = vgradient(W - 180 * S, H, (255, 255, 255), (248, 251, 255))
canvas.paste(right, (180 * S, 0))

# left panel gradient deep navy
panel_w = 180 * S
panel = vgradient(panel_w, H, (14, 22, 38), (22, 48, 92))
canvas.paste(panel, (0, 0))

# blue glow behind phone (radial)
glow = Image.new("RGB", (panel_w, H), (0, 0, 0))
gpx = glow.load()
cx, cy = 90 * S, 165 * S
maxr = 150 * S
for y in range(H):
    for x in range(panel_w):
        d = math.hypot(x - cx, y - cy) / maxr
        t = max(0.0, 1.0 - d)
        t = t * t
        gpx[x, y] = (int(37 * t), int(99 * t), int(235 * t))
# add glow (screen blend approximation: additive)
cpx = canvas.load()
for y in range(H):
    for x in range(panel_w):
        r, g, b = cpx[x, y]
        gr, gg, gb = gpx[x, y]
        cpx[x, y] = (min(255, r + int(gr * 0.55)), min(255, g + int(gg * 0.55)), min(255, b + int(gb * 0.55)))

draw = ImageDraw.Draw(canvas, "RGBA")

# subtle vertical accent line on panel right edge? small gradient divider
draw.rectangle([panel_w - 3 * S, 0, panel_w - 1, H], fill=(59, 130, 246, 60))

# ── phone outline ──
px0, py0, px1, py1 = 52 * S, 96 * S, 128 * S, 236 * S
draw.rounded_rectangle([px0, py0, px1, py1], radius=14 * S, fill=(11, 19, 34), outline=(96, 165, 250), width=int(2.2 * S))
# notch
draw.rounded_rectangle([86 * S, 101 * S, 94 * S, 103.5 * S], radius=1 * S, fill=(96, 165, 250))
# screen
sx0, sy0, sx1, sy1 = 58 * S, 108 * S, 122 * S, 224 * S
draw.rounded_rectangle([sx0, sy0, sx1, sy1], radius=6 * S, fill=(16, 26, 43))
# screen content: prompt lines
draw.text((64 * S, 116 * S), "adb devices", font=ImageFont.truetype(FONT_REG, int(7.5 * S)), fill=(125, 180, 250))
line_y = 134 * S
for (wdt, col) in [(40, (37, 99, 235)), (28, (30, 58, 95)), (34, (30, 58, 95))]:
    draw.rounded_rectangle([64 * S, line_y, (64 + wdt) * S, line_y + 6 * S], radius=3 * S, fill=col)
    line_y += 13 * S
# device row with green dot
dy = 196 * S
draw.ellipse([64 * S, dy + 1 * S, 70 * S, dy + 7 * S], fill=(74, 222, 128))
draw.rounded_rectangle([74 * S, dy + 1 * S, 112 * S, dy + 7 * S], radius=3 * S, fill=(74, 222, 128, 200))
# home bar
draw.rounded_rectangle([82 * S, 228 * S, 98 * S, 230.5 * S], radius=1 * S, fill=(96, 165, 250))

# ── brand text ──
f_brand = ImageFont.truetype(FONT_BOLD, int(24 * S))
draw.text((16 * S, 20 * S), "EasyADB", font=f_brand, fill=(230, 236, 246))
f_sub = ImageFont.truetype(FONT_CN, int(10 * S))
draw.text((17 * S, 56 * S), "Android 调试工具", font=f_sub, fill=(147, 197, 253))
# thin accent underline under subtitle
draw.rounded_rectangle([17 * S, 76 * S, 47 * S, 78 * S], radius=1 * S, fill=(59, 130, 246))

# bottom caption
f_cap = ImageFont.truetype(FONT_REG, int(8 * S))
draw.text((16 * S, 288 * S), "adb · scrcpy · logcat", font=f_cap, fill=(95, 112, 137))

dialog_img = canvas.resize((DW, DH), Image.LANCZOS)
dialog_img.save(OUT + "WixUI_Bmp_Dialog.bmp", format="BMP")

# ──────────────────────────────────────────────
# Banner 493x58
# ──────────────────────────────────────────────
BW, BH = 493, 58
W2, H2 = BW * S, BH * S
banner = hgradient(W2, H2, (255, 255, 255), (236, 243, 252))
bdraw = ImageDraw.Draw(banner, "RGBA")
# bottom accent line (3px) gradient blue
line_h = 3 * S
line = hgradient(W2, line_h, (59, 130, 246), (37, 99, 235))
banner.paste(line, (0, H2 - line_h))
# right logo mark: rounded square gradient
mx0, my0, mx1, my1 = 440 * S, 13 * S, 472 * S, 45 * S
mark = hgradient(mx1 - mx0, my1 - my0, (59, 130, 246), (37, 99, 235))
mask = rounded_mask(mx1 - mx0, my1 - my0, [0, 0, mx1 - mx0 - 1, my1 - my0 - 1], 8 * S)
banner.paste(mark, (mx0, my0), mask)
# white phone glyph inside mark
cxm, cym = (mx0 + mx1) // 2, (my0 + my1) // 2
bdraw = ImageDraw.Draw(banner, "RGBA")
pw, ph = 11 * S, 18 * S
bdraw.rounded_rectangle([cxm - pw // 2, cym - ph // 2, cxm + pw // 2, cym + ph // 2], radius=3 * S, outline=(255, 255, 255), width=int(1.6 * S))
bdraw.line([cxm - 2 * S, cym + ph // 2 - 4 * S, cxm + 2 * S, cym + ph // 2 - 4 * S], fill=(255, 255, 255), width=int(1.4 * S))

banner_img = banner.resize((BW, BH), Image.LANCZOS)
banner_img.save(OUT + "WixUI_Bmp_Banner.bmp", format="BMP")

print("done", dialog_img.size, banner_img.size)
