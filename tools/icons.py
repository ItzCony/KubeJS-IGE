"""Draws the icons of the editor: white, 32 px each, in the order of Ui.Icon. The game tints them."""
import math
from PIL import Image, ImageDraw
S, N = 16, 32
OUT = 'src/main/resources/assets/kubejsige/textures/gui/icons.png'

def icon(*shapes, w=2.6):
    im = Image.new('L', (N * S, N * S)); d = ImageDraw.Draw(im); r = w * S / 2
    def line(points, on=255):
        p = [(x * S, y * S) for x, y in points]
        d.line(p, fill=on, width=round(2 * r))
        for x, y in p: d.ellipse((x - r, y - r, x + r, y + r), fill=on)
    for s in shapes:
        if s[0] == 'line': line(s[1])
        elif s[0] == 'arc':
            _, x, y, q, a, b = s
            line([(x + q * math.cos(math.radians(t)), y + q * math.sin(math.radians(t))) for t in range(a, b + 1, 3)])
        elif s[0] == 'fill': d.polygon([(x * S, y * S) for x, y in s[1]], fill=255)
    return im.resize((N, N), Image.LANCZOS)

L = lambda *p: ('line', p)
ICONS = [
    icon(L((19, 7), (10, 16), (19, 25)), w=3),                                                             # BACK
    icon(L((16, 6), (16, 26)), L((6, 16), (26, 16)), w=3),                                                 # PLUS
    icon(L((7, 16), (25, 16)), w=3),                                                                       # MINUS
    icon(L((8, 8), (24, 24)), L((24, 8), (8, 24)), w=3),                                                   # CLOSE
    icon(('arc', 14, 14, 8, 0, 360), L((20, 20), (26, 26)), w=3),                                          # SEARCH
    icon(L((12, 12), (26, 12), (26, 26), (12, 26), (12, 12)), L((8, 20), (6, 20), (6, 6), (20, 6), (20, 8))),  # COPY
    icon(('arc', 16, 16, 10, 0, 360), L((9, 9), (23, 23))),                                                # OFF
    icon(('arc', 16, 17, 9, -130, 160), L((5, 5), (9.5, 10.2), (16, 9))),                                  # UNDO
    icon(L((6, 9), (26, 9)), L((12, 9), (13, 5), (19, 5), (20, 9)), L((8, 9), (10, 27), (22, 27), (24, 9)), L((16, 14), (16, 22))),  # TRASH
    icon(L((6, 17), (13, 24), (26, 9)), w=3.2),                                                            # CHECK
    icon(('arc', 16, 16, 9, -40, 130), ('arc', 16, 16, 9, 140, 310), L((23, 4), (23.2, 10), (17, 10.5)), L((9, 28), (8.8, 22), (15, 21.5))),  # RELOAD
    icon(L((16, 5), (28, 26), (4, 26), (16, 5)), L((16, 13), (16, 18)), L((16, 22), (16, 22.1))),          # WARN
    icon(L((9, 13), (16, 20), (23, 13)), w=3),                                                             # DOWN
    icon(L((5, 10), (10, 10), (21, 22), (27, 22)), L((5, 22), (10, 22), (13, 19)), L((18, 13), (21, 10), (27, 10)), L((24, 7), (27, 10), (24, 13)), L((24, 19), (27, 22), (24, 25))),  # SHUFFLE
    icon(('fill', [(16, 3), (19, 13), (29, 16), (19, 19), (16, 29), (13, 19), (3, 16), (13, 13)])),        # SPARK
    icon(L((4, 16), (27, 16)), L((19, 8), (27, 16), (19, 24)), w=3),                                       # ARROW
    icon(('arc', 16, 16, 7.6, 0, 360), ('arc', 16, 16, 2.6, 0, 360),
         *(L((16 + 8 * math.cos(a), 16 + 8 * math.sin(a)), (16 + 11.4 * math.cos(a), 16 + 11.4 * math.sin(a)))
           for a in (math.radians(i * 45 + 22.5) for i in range(8))), w=3),                                          # GEAR
    icon(L((16, 5), (16, 19)), L((10, 13), (16, 19), (22, 13)), L((6, 20), (6, 26), (26, 26), (26, 20)), w=3),        # EXPORT
    icon(L((5, 7), (27, 7), (27, 25), (5, 25), (5, 7)), L((6, 23), (13, 15), (18, 20), (21, 17), (26, 22)),
         ('arc', 21, 12, 1.2, 0, 360)),                                                                             # PICTURE
    icon(('arc', 16, 25, 14, 220, 320), ('arc', 16, 7, 14, 40, 140), ('arc', 16, 16, 2.4, 0, 360)),                    # EYE
    icon(('arc', 16, 25, 14, 220, 320), ('arc', 16, 7, 14, 40, 140), ('arc', 16, 16, 2.4, 0, 360), L((7, 25), (25, 7))),   # EYE_OFF
    icon(L((5, 5), (15, 5), (27, 17), (17, 27), (5, 15), (5, 5)), ('arc', 10.5, 10.5, 1.2, 0, 360)),    # TAG
    icon(L((6, 26), (8, 19), (21, 6), (26, 11), (13, 24), (6, 26)), L((17, 10), (22, 15))),    # EDIT
    icon(L((7, 4), (19, 4), (25, 10), (25, 28), (7, 28), (7, 4)), L((12, 14), (20, 14)), L((12, 19), (20, 19)), L((12, 24), (17, 24))),    # SCRIPT
]
sheet = Image.new('RGBA', (N * len(ICONS), N), (255, 255, 255, 0))
for i, a in enumerate(ICONS):
    cell = Image.new('RGBA', (N, N), (255, 255, 255, 0)); cell.putalpha(a); sheet.paste(cell, (i * N, 0))
sheet.save(OUT)
open(OUT + '.mcmeta', 'w').write('{"texture": {"blur": true}}\n')
