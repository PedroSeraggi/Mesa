"""Monta a carta custom do Papai Noel (aparência do comandante Lathril na luta de Natal).
Base: arte de carta custom de fã (Old Saint Nicholas, mtg.design); troca nome, custo, tipo, texto e P/T pelo Lathril em português.
Uso: python carta_papai_noel.py <base.webp> <saida.jpg>"""
import sys
from PIL import Image, ImageDraw, ImageFont

F = 'C:/Windows/Fonts/'
def fonte(nome, t):
    for n in nome:
        try: return ImageFont.truetype(F + n, t)
        except OSError: pass
    return ImageFont.load_default()

im = Image.open(sys.argv[1]).convert('RGB')
d = ImageDraw.Draw(im)

def faixa(box, y_amostra=None):
    """Pinta a área com um degradê horizontal das cores das bordas (apaga o texto antigo)."""
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        a = b = im.getpixel((x0 - 3, y))   # a cor da borda esquerda da faixa, linha a linha
        for x in range(x0, x1):
            t = (x - x0) / max(1, x1 - x0)
            im.putpixel((x, y), tuple(int(a[k] + (b[k] - a[k]) * t) for k in range(3)))

def caixa_lisa(box, cor):
    d.rectangle(box, fill=cor)

TIT = fonte(['GeorgiaPro-Bold.ttf', 'georgiab.ttf'], 29)
TIPO = fonte(['GeorgiaPro-Bold.ttf', 'georgiab.ttf'], 31)
TX = fonte(['GeorgiaPro-Regular.ttf', 'georgia.ttf'], 25)
TXI = fonte(['GeorgiaPro-Italic.ttf', 'georgiai.ttf'], 25)
PT = fonte(['GeorgiaPro-Bold.ttf', 'georgiab.ttf'], 40)
SIM = fonte(['GeorgiaPro-Bold.ttf', 'georgiab.ttf'], 24)

# nome
faixa((60, 62, 530, 103))
d.text((66, 82), 'Papai Noel, Senhor da Oficina', font=TIT, fill=(20, 14, 8), anchor='lm')
# custo {2}{B}{G}
faixa((530, 62, 572, 103))
for i, (txt, cor, cl) in enumerate([('2', (205, 198, 190), (20, 14, 8)), ('', (168, 160, 168), None), ('', (150, 196, 150), None)]):
    cx = 590 + i * 40
    d.ellipse((cx - 17, 82 - 17, cx + 17, 82 + 17), fill=cor, outline=(30, 20, 10), width=2)
    if txt: d.text((cx, 82), txt, font=SIM, fill=cl, anchor='mm')
# caveira (preto) e árvore (verde) simplificadas
cx = 630; d.ellipse((cx - 8, 72, cx + 8, 88), fill=(30, 22, 26)); d.rectangle((cx - 5, 86, cx + 5, 93), fill=(30, 22, 26))
d.ellipse((cx - 5, 77, cx - 1, 81), fill=(168, 160, 168)); d.ellipse((cx + 1, 77, cx + 5, 81), fill=(168, 160, 168))
cx = 670; d.polygon([(cx, 69), (cx - 10, 88), (cx + 10, 88)], fill=(20, 60, 24)); d.rectangle((cx - 2, 88, cx + 2, 95), fill=(60, 36, 16))
# tipo
faixa((60, 592, 625, 638))
d.text((66, 615), 'Criatura Lendária — Elfo Nobre', font=TIPO, fill=(20, 14, 8), anchor='lm')
# caixa de texto
caixa_lisa((60, 652, 684, 920), (238, 235, 226)); caixa_lisa((60, 920, 578, 950), (238, 235, 226))
y = 672
def par(linhas, f=TX, cor=(20, 14, 8), esp=30, depois=8):
    global y
    for l in linhas:
        d.text((70, y), l, font=f, fill=cor); y += esp
    y += depois
y = 664
par(['Ameaça'], depois=6)
par(['Sempre que o Papai Noel causar dano de combate a', 'um jogador, crie aquele número de fichas de', 'criatura Elfo Guerreiro 1/1 verdes.'])
par(['Vire o Papai Noel e dez Elfos desvirados que você', 'controla: cada oponente perde 10 de vida e você', 'ganha 10 de vida.'])
d.line((70, y, 674, y), fill=(190, 180, 160), width=2); y += 8
par(['Ho, ho, ho! Feliz Natal, crianças malcriadas!'], f=fonte(['GeorgiaPro-Italic.ttf', 'georgiai.ttf'], 23))
# P/T
faixa((600, 930, 688, 990))
d.text((645, 964), '2/3', font=PT, fill=(20, 14, 8), anchor='mm')
im.save(sys.argv[2], quality=92)
print('ok', im.size)
