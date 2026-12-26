# Builds the launcher foreground, in-app mark and TV banner from the SAMR TV logo.
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os
root = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res')
src = Image.open(os.path.join(os.path.dirname(__file__), 'samr_logo_source.png')).convert('RGB')
bg = src.getpixel((8, 8))
print('bg', '#%02X%02X%02X' % bg)
# in-app mark (rounded tile is clipped in Compose)
src.resize((512, 512), Image.LANCZOS).save(os.path.join(root, 'drawable-nodpi', 'samr_mark.png'))
# adaptive launcher foreground, full-bleed with the same background colour
src.resize((432, 432), Image.LANCZOS).save(os.path.join(root, 'drawable-xxxhdpi', 'ic_launcher_foreground.png'))
# TV banner 640x360 (xhdpi = 320x180dp)
W, H = 640, 360
ban = Image.new('RGB', (W, H), (5, 10, 20))
d = ImageDraw.Draw(ban)
for y in range(H):
    t = y / H
    d.line([(0, y), (W, y)], fill=(int(5 + 6 * t), int(10 + 11 * t), int(20 + 20 * t)))
glow = Image.new('L', (W, H), 0)
ImageDraw.Draw(glow).ellipse((30, 40, 330, 320), fill=90)
glow = glow.filter(ImageFilter.GaussianBlur(60))
ban.paste(Image.new('RGB', (W, H), (6, 120, 190)), (0, 0), glow)
crop = src.crop((200, 160, 824, 864)).resize((190, 214), Image.LANCZOS)
mask = Image.new('L', crop.size, 0)
mpx = crop.load(); mk = mask.load()
for x in range(crop.size[0]):
    for y in range(crop.size[1]):
        r, g, b = mpx[x, y]
        mk[x, y] = max(0, min(255, (max(r, g, b) - 30) * 3))
ban.paste(crop, (40, 73), mask)
font = ImageFont.truetype(os.path.join(root, 'font', 'cairo_bold.ttf'), 70)
d = ImageDraw.Draw(ban)
d.text((250, 118), 'SAMR', font=font, fill=(240, 246, 255))
font2 = ImageFont.truetype(os.path.join(root, 'font', 'cairo_regular.ttf'), 70)
d.text((250, 118), '', font=font2)
w = d.textlength('SAMR', font=font)
d.text((250 + w + 14, 118), 'TV', font=font2, fill=(6, 182, 212))
d.rounded_rectangle((254, 240, 350, 245), radius=3, fill=(37, 99, 235))
ban.save(os.path.join(root, 'drawable-xhdpi', 'tv_banner.png'))
