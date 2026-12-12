"""Carta do Krampus (o comandante do Papai Noel na fase 2), feita em cima da carta do Papai Noel.
Uso: python carta_krampus.py <papai-noel-carta.jpg> <krampus.jpg (arte)> <saída.jpg> [en]"""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance, ImageFont, ImageChops

F = 'C:/Windows/Fonts/'
def fonte(nomes, t):
    for n in nomes:
        try: return ImageFont.truetype(F + n, t)
        except OSError: pass
    return ImageFont.load_default()
NEG = ['GeorgiaPro-Bold.ttf', 'georgiab.ttf']; REG = ['GeorgiaPro-Regular.ttf', 'georgia.ttf']; ITA = ['GeorgiaPro-Italic.ttf', 'georgiai.ttf']

ARTE = (60, 120, 686, 578)          # janela da arte na carta
TEXTO = (60, 652, 684, 920)         # caixa de texto
NOME = (60, 62, 572, 103)           # nome (sem o custo)
TIPO = (60, 592, 625, 638)

EN = len(sys.argv) > 4 and sys.argv[4] == 'en'
T = (lambda pt, en: en if EN else pt)
base = Image.open(sys.argv[1]).convert('RGB')
W, H = base.size

# moldura vermelho-infernal: tinge tudo e depois devolve as partes claras (barras e texto) mais neutras
verm = Image.new('RGB', base.size, (150, 20, 20))
cinza = ImageEnhance.Color(base).enhance(0).point(lambda v: min(255, int(v * 1.1)))
tingida = ImageChops.multiply(cinza, Image.new('RGB', base.size, (190, 40, 36)))
tingida = ImageEnhance.Contrast(ImageEnhance.Brightness(tingida).enhance(.85)).enhance(1.2)
mascara = Image.new('L', base.size, 255)
dm = ImageDraw.Draw(mascara)
for box in (ARTE, TEXTO, NOME, TIPO, (530, 62, 698, 103), (600, 930, 688, 990)): dm.rectangle(box, fill=0)
im = Image.composite(tingida, base, mascara)
d = ImageDraw.Draw(im)

# arte do Krampus (ampliada com cuidado)
arte = Image.open(sys.argv[2]).convert('RGB')
w, h = ARTE[2] - ARTE[0], ARTE[3] - ARTE[1]
r = max(w / arte.width, h / arte.height)
arte = arte.resize((int(arte.width * r + 1), int(arte.height * r + 1)), Image.LANCZOS).filter(ImageFilter.UnsharpMask(2, 80, 2))
x0 = (arte.width - w) // 2; y0 = int((arte.height - h) * .3)
im.paste(arte.crop((x0, y0, x0 + w, y0 + h)), ARTE[:2])

def faixa(box, cor):
    d.rectangle(box, fill=cor)
barra = (214, 196, 186)
faixa(NOME, barra); d.text((66, 82), T('Krampus, o Verdadeiro', 'Krampus, the True One'), font=fonte(NEG, 31), fill=(30, 6, 6), anchor='lm')
faixa(TIPO, barra); d.text((66, 615), T('Criatura Lendária — Demônio Elfo', 'Legendary Creature — Demon Elf'), font=fonte(NEG, 29), fill=(30, 6, 6), anchor='lm')
d.rectangle(TEXTO, fill=(236, 226, 222)); d.rectangle((60, 920, 578, 950), fill=(236, 226, 222))
y = 664
def par(linhas, f=None, cor=(24, 8, 8), esp=30, depois=8):
    global y
    for l in linhas: d.text((70, y), l, font=f or fonte(REG, 25), fill=cor); y += esp
    y += depois
par([T('Ameaça, atropelar', 'Menace, trample')], depois=6)
par(T(['Sempre que o Krampus causar dano de combate', 'a um jogador, a criatura mais forte daquele', 'jogador vai para o Saco do Krampus.'], ['Whenever Krampus deals combat damage to a', "player, that player's strongest creature goes", "into Krampus's Sack."]))
par(T(['Vire o Krampus e dez Elfos desvirados que você', 'controla: cada oponente perde 10 de vida e você', 'ganha 10 de vida.'], ['Tap Krampus and ten untapped Elves you control:', 'each opponent loses 10 life and you gain', '10 life.']))
d.line((70, y, 674, y), fill=(190, 160, 150), width=2); y += 8
par([T('O Papai Noel nunca existiu.', 'Santa Claus never existed.')], f=fonte(ITA, 23), cor=(90, 20, 20))
faixa((600, 930, 688, 990), (214, 196, 186))
d.text((645, 962), '5/6', font=fonte(NEG, 40), fill=(30, 6, 6), anchor='mm')
im.save(sys.argv[3], quality=92)
print('ok', im.size)
