"""Cartas das fichas do evento de Natal (Carvão, Caixa Misteriosa, Rena, Diabrete) em web/natal/fichas/.
Carvão e Caixa: arte desenhada aqui. Rena e Diabrete: arte de fichas oficiais (Elk, OTJ; Devil, MID) baixada do Scryfall.
Uso: python fichas_natal.py <pasta com elk.jpg e devil.jpg> <saída>"""
import math, os, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

F = 'C:/Windows/Fonts/'
def fonte(nomes, t):
    for n in nomes:
        try: return ImageFont.truetype(F + n, t)
        except OSError: pass
    return ImageFont.load_default()
NEG = ['GeorgiaPro-Bold.ttf', 'georgiab.ttf']; REG = ['GeorgiaPro-Regular.ttf', 'georgia.ttf']; ITA = ['GeorgiaPro-Italic.ttf', 'georgiai.ttf']
W, H = 744, 1039
ROT, ROD = 'FICHA', 'Mesa · Evento de Natal'
AX0, AY0, AX1, AY1 = 46, 122, 698, 640   # área da arte

def degrade(w, h, c0, c1, radial=False):
    im = Image.new('RGB', (w, h)); px = im.load()
    for y in range(h):
        for x in range(w):
            t = math.hypot((x - w / 2) / (w / 2), (y - h * .45) / (h / 2)) / 1.2 if radial else y / h
            t = max(0, min(1, t)); px[x, y] = tuple(int(c0[k] + (c1[k] - c0[k]) * t) for k in range(3))
    return im

# ---------------- arte: Carvão ----------------
def arte_carvao(w, h):
    random.seed(7)
    im = degrade(w, h, (40, 14, 8), (6, 4, 4), radial=True)
    brilho = Image.new('RGB', (w, h), (0, 0, 0)); bd = ImageDraw.Draw(brilho)
    d = ImageDraw.Draw(im)
    pedras = []
    for (cx, cy, r) in [(w*.30, h*.70, 120), (w*.62, h*.72, 135), (w*.46, h*.50, 125), (w*.80, h*.60, 90), (w*.16, h*.52, 85), (w*.66, h*.40, 80), (w*.33, h*.32, 70)]:
        n = random.randint(7, 9); pts = []
        for i in range(n):
            a = i / n * 2 * math.pi + random.uniform(-.25, .25); rr = r * random.uniform(.7, 1.05)
            pts.append((cx + math.cos(a) * rr, cy + math.sin(a) * rr * .8))
        pedras.append((cx, cy, r, pts))
    pedras.sort(key=lambda p: p[1])
    for cx, cy, r, pts in pedras:
        d.polygon(pts, fill=(20, 18, 18))
        # facetas mais claras em cima (luz da brasa vem de baixo, reflexo frio em cima)
        for i in range(0, len(pts), 2):
            a, b = pts[i], pts[(i + 1) % len(pts)]
            tom = random.randint(30, 52)
            d.polygon([(cx, cy - r * .1), a, b], fill=(tom, tom - 4, tom - 6))
        d.line(pts + [pts[0]], fill=(8, 6, 6), width=3)
        # rachaduras em brasa
        for _ in range(random.randint(2, 4)):
            x, y = cx + random.uniform(-r * .4, r * .4), cy + random.uniform(-r * .3, r * .3)
            linha = [(x, y)]
            for _ in range(random.randint(3, 5)):
                x += random.uniform(-r * .25, r * .25); y += random.uniform(-r * .2, r * .2); linha.append((x, y))
            d.line(linha, fill=(255, 150, 50), width=4); bd.line(linha, fill=(255, 90, 20), width=16)
            d.line(linha, fill=(255, 235, 160), width=1)
    brilho = brilho.filter(ImageFilter.GaussianBlur(14))
    im = Image.blend(im, Image.eval(Image.composite(brilho, im, brilho.convert('L')), lambda v: v), .0)
    im = Image.fromarray if False else im
    im = ImageChops_add(im, brilho)
    d = ImageDraw.Draw(im)
    for _ in range(40):   # fagulhas subindo
        x, y, r = random.uniform(0, w), random.uniform(0, h * .8), random.uniform(1, 3)
        d.ellipse((x - r, y - r, x + r, y + r), fill=(255, random.randint(120, 200), 60))
    return im

def ImageChops_add(a, b):
    from PIL import ImageChops
    return ImageChops.add(a, b)

# ---------------- arte: Caixa Misteriosa ----------------
def arte_caixa(w, h):
    random.seed(3)
    im = degrade(w, h, (22, 34, 70), (6, 8, 20), radial=True)
    luz = Image.new('RGB', (w, h), (0, 0, 0)); ImageDraw.Draw(luz).ellipse((w*.18, h*.15, w*.82, h*.95), fill=(120, 80, 20))
    im = ImageChops_add(im, luz.filter(ImageFilter.GaussianBlur(60)))
    d = ImageDraw.Draw(im)
    for _ in range(70):   # neve
        x, y, r = random.uniform(0, w), random.uniform(0, h), random.uniform(1, 3.2)
        d.ellipse((x - r, y - r, x + r, y + r), fill=(235, 240, 255))
    # caixa em perspectiva
    fx0, fy0, fx1, fy1 = w*.26, h*.42, w*.66, h*.88        # frente
    dx, dy = w*.12, -h*.09                                   # profundidade
    frente = [(fx0, fy0), (fx1, fy0), (fx1, fy1), (fx0, fy1)]
    lado = [(fx1, fy0), (fx1 + dx, fy0 + dy), (fx1 + dx, fy1 + dy), (fx1, fy1)]
    d.polygon(lado, fill=(110, 12, 22)); d.polygon(frente, fill=(178, 26, 36))
    # tampa
    t0 = fy0 - h*.07
    tampa_f = [(fx0 - 12, t0), (fx1 + 12, t0), (fx1 + 12, fy0 + 6), (fx0 - 12, fy0 + 6)]
    tampa_t = [(fx0 - 12, t0), (fx0 - 12 + dx, t0 + dy), (fx1 + 12 + dx, t0 + dy), (fx1 + 12, t0)]
    tampa_l = [(fx1 + 12, t0), (fx1 + 12 + dx, t0 + dy), (fx1 + 12 + dx, fy0 + 6 + dy), (fx1 + 12, fy0 + 6)]
    d.polygon(tampa_t, fill=(214, 52, 60)); d.polygon(tampa_l, fill=(120, 16, 26)); d.polygon(tampa_f, fill=(196, 36, 46))
    ouro, ouro2 = (238, 190, 80), (170, 120, 30)
    mx = (fx0 + fx1) / 2
    d.rectangle((mx - 16, t0, mx + 16, fy1), fill=ouro)                       # fita vertical na frente
    d.polygon([(fx1, (fy0+fy1)/2 - 16), (fx1 + dx, (fy0+fy1)/2 - 16 + dy), (fx1 + dx, (fy0+fy1)/2 + 16 + dy), (fx1, (fy0+fy1)/2 + 16)], fill=ouro2)
    d.rectangle((fx0, (fy0+fy1)/2 - 16, fx1, (fy0+fy1)/2 + 16), fill=ouro)    # fita horizontal
    d.polygon([(mx - 16 + dx*.5, t0 + dy*.5 - 2), (mx + 16 + dx*.5, t0 + dy*.5 - 2), (mx + 16, t0), (mx - 16, t0)], fill=ouro)
    # laço
    bx, by = mx + dx * .45, t0 + dy * .45
    for s in (-1, 1):
        d.ellipse((bx + s * 70 - 52, by - 46, bx + s * 70 + 52, by + 18), fill=ouro, outline=ouro2, width=5)
        d.ellipse((bx + s * 70 - 24, by - 24, bx + s * 70 + 24, by), fill=ouro2)
    d.ellipse((bx - 22, by - 26, bx + 22, by + 10), fill=(250, 210, 110), outline=ouro2, width=4)
    # ponto de interrogação
    q = fonte(NEG, 120)
    d.text(((fx0 + mx) / 2 - 4, (fy0 + fy1) / 2 + 70), '?', font=q, fill=(255, 230, 150), anchor='mm', stroke_width=4, stroke_fill=(90, 50, 10))
    d.text(((mx + fx1) / 2 + 4, (fy0 + fy1) / 2 - 70), '?', font=fonte(NEG, 80), fill=(255, 230, 150), anchor='mm', stroke_width=3, stroke_fill=(90, 50, 10))
    # brilhos
    for (x, y, r) in [(w*.2, h*.3, 14), (w*.8, h*.25, 10), (w*.74, h*.9, 12), (w*.14, h*.78, 9)]:
        d.polygon([(x, y - r*2), (x + r*.4, y - r*.4), (x + r*2, y), (x + r*.4, y + r*.4), (x, y + r*2), (x - r*.4, y + r*.4), (x - r*2, y), (x - r*.4, y - r*.4)], fill=(255, 240, 190))
    return im

def nevar(img):
    """Tom frio de inverno e neve caindo por cima de uma arte."""
    from PIL import ImageEnhance
    random.seed(11)
    im = ImageEnhance.Color(img).enhance(.55)
    frio = Image.new('RGB', im.size, (150, 185, 230)); im = Image.blend(im, frio, .28)
    neve = Image.new('RGBA', im.size, (0, 0, 0, 0)); d = ImageDraw.Draw(neve)
    for _ in range(int(im.width * im.height / 1400)):
        x, y, r = random.uniform(0, im.width), random.uniform(0, im.height), random.uniform(.8, 2.8)
        d.ellipse((x - r, y - r, x + r, y + r), fill=(255, 255, 255, random.randint(150, 240)))
    chao = Image.new('RGBA', im.size, (0, 0, 0, 0)); dc = ImageDraw.Draw(chao)
    dc.rectangle((0, int(im.height * .82), im.width, im.height), fill=(235, 242, 255, 150))
    chao = chao.filter(ImageFilter.GaussianBlur(18))
    im = im.convert('RGBA'); im.alpha_composite(chao); im.alpha_composite(neve)
    return im.convert('RGB')

def cobrir(img, w, h, foco=.45):
    r = max(w / img.width, h / img.height); im = img.resize((int(img.width * r + .5), int(img.height * r + .5)), Image.LANCZOS)
    x = (im.width - w) // 2; y = int((im.height - h) * foco)
    return im.crop((x, y, x + w, y + h))

def quebrar(d, txt, f, larg):
    linhas = []
    for par in txt.split('\n'):
        l = ''
        for p in par.split(' '):
            t = (l + ' ' + p).strip()
            if d.textlength(t, font=f) <= larg: l = t
            else: linhas.append(l); l = p
        linhas.append(l)
    return linhas

def carta(arte, nome, tipo, texto, moldura, pt=None, flavor=None):
    im = Image.new('RGB', (W, H), (0, 0, 0)); d = ImageDraw.Draw(im)
    claro, escuro = moldura
    d.rounded_rectangle((18, 18, W - 18, H - 18), 30, fill=escuro)
    d.rounded_rectangle((30, 30, W - 30, H - 30), 22, fill=claro)
    im.paste(cobrir(arte, AX1 - AX0, AY1 - AY0), (AX0, AY0))
    d.rectangle((AX0 - 3, AY0 - 3, AX1 + 3, AY1 + 3), outline=escuro, width=4)
    # nome (barra) e o rótulo FICHA
    d.rounded_rectangle((40, 44, W - 40, 112), 16, fill=(236, 228, 210), outline=escuro, width=3)
    d.text((62, 78), nome, font=fonte(NEG, 38), fill=(22, 16, 10), anchor='lm')
    d.text((W - 62, 78), ROT, font=fonte(NEG, 20), fill=(110, 90, 60), anchor='rm')
    # tipo
    d.rounded_rectangle((40, 650, W - 40, 708), 14, fill=(236, 228, 210), outline=escuro, width=3)
    d.text((62, 679), tipo, font=fonte(NEG, 29), fill=(22, 16, 10), anchor='lm')
    # caixa de texto
    d.rectangle((52, 720, W - 52, H - 62), fill=(242, 238, 228))
    f = fonte(REG, 30); y = 740
    for l in quebrar(d, texto, f, W - 140):
        d.text((70, y), l, font=f, fill=(22, 16, 10)); y += 38
    if flavor:
        y += 10; d.line((70, y, W - 70, y), fill=(190, 180, 160), width=2); y += 12
        fi = fonte(ITA, 26)
        for l in quebrar(d, flavor, fi, W - 140 - (120 if pt else 0)):
            d.text((70, y), l, font=fi, fill=(60, 48, 36)); y += 32
    if pt:
        d.rounded_rectangle((W - 190, H - 128, W - 46, H - 56), 16, fill=(236, 228, 210), outline=escuro, width=4)
        d.text((W - 118, H - 92), pt, font=fonte(NEG, 44), fill=(22, 16, 10), anchor='mm')
    d.text((W / 2, H - 38), ROD, font=fonte(REG, 18), fill=(200, 190, 170), anchor='mm')
    return im

def main():
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    aw, ah = AX1 - AX0, AY1 - AY0
    cinza = ((150, 146, 140), (40, 38, 36)); verde = ((90, 130, 80), (24, 44, 22)); preto = ((70, 60, 64), (14, 10, 12))
    carta(arte_carvao(aw, ah), 'Carvão', 'Ficha de Encantamento — Carvão',
          'No começo da sua manutenção, Carvão causa 1 de dano a você.', cinza,
          flavor='Presente para quem bateu no Papai Noel.').save(os.path.join(out, 'carvao.jpg'), quality=90)
    carta(arte_caixa(aw, ah), 'Caixa Misteriosa', 'Ficha de Artefato',
          '{1}, {T}, sacrifique a Caixa Misteriosa: abra a caixa. Metade das vezes você compra duas cartas; na outra, sai um Diabrete 2/1 para o Papai Noel.', cinza,
          flavor='Abre, abre! O que será que tem dentro?').save(os.path.join(out, 'caixa.jpg'), quality=90)
    carta(nevar(Image.open(os.path.join(src, 'elk.jpg')).convert('RGB')), 'Rena', 'Ficha de Criatura — Alce',
          'Voar', verde, pt='2/2', flavor='Ninguém escapa do trenó.').save(os.path.join(out, 'rena.jpg'), quality=90)
    carta(Image.open(os.path.join(src, 'devil.jpg')).convert('RGB'), 'Diabrete', 'Ficha de Criatura — Diabo',
          'Ímpeto', preto, pt='2/1', flavor='O Krampus nunca anda sozinho.').save(os.path.join(out, 'diabrete.jpg'), quality=90)
    print('ok')

def main_en():
    """Versões em inglês (-en.jpg). Rena e Diabrete reaproveitam a arte das cartas em PT já geradas."""
    global ROT, ROD
    out = sys.argv[2]; ROT, ROD = 'TOKEN', 'Mesa · Christmas Event'
    aw, ah = AX1 - AX0, AY1 - AY0
    cinza = ((150, 146, 140), (40, 38, 36)); verde = ((90, 130, 80), (24, 44, 22)); preto = ((70, 60, 64), (14, 10, 12))
    arte = lambda n: Image.open(os.path.join(out, n + '.jpg')).convert('RGB').crop((AX0, AY0, AX1, AY1))
    carta(arte_carvao(aw, ah), 'Coal', 'Token Enchantment — Coal',
          'At the beginning of your upkeep, Coal deals 1 damage to you.', cinza,
          flavor='A present for whoever hit Santa.').save(os.path.join(out, 'carvao-en.jpg'), quality=90)
    carta(arte_caixa(aw, ah), 'Mystery Box', 'Token Artifact',
          '{1}, {T}, sacrifice Mystery Box: open the box. Half the time you draw two cards; otherwise, a 2/1 Imp appears for Santa.', cinza,
          flavor='Go on, open it! What could be inside?').save(os.path.join(out, 'caixa-en.jpg'), quality=90)
    carta(arte('rena'), 'Reindeer', 'Token Creature — Elk',
          'Flying', verde, pt='2/2', flavor='No one escapes the sleigh.').save(os.path.join(out, 'rena-en.jpg'), quality=90)
    carta(arte('diabrete'), 'Imp', 'Token Creature — Devil',
          'Haste', preto, pt='2/1', flavor='Krampus never walks alone.').save(os.path.join(out, 'diabrete-en.jpg'), quality=90)
    print('ok en')

if __name__ == '__main__':
    main_en() if sys.argv[1] == 'en' else main()
