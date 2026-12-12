"""Carta do Papai Noel em inglês: cobre o nome, o tipo e o texto da carta em português e escreve em inglês.
Uso: python carta_noel_en.py <papai-noel-carta.jpg> <saída.jpg>"""
import sys
from PIL import Image, ImageDraw, ImageFont
F = 'C:/Windows/Fonts/'
def fonte(nomes, t):
    for n in nomes:
        try: return ImageFont.truetype(F + n, t)
        except OSError: pass
    return ImageFont.load_default()
NEG = ['GeorgiaPro-Bold.ttf', 'georgiab.ttf']; REG = ['GeorgiaPro-Regular.ttf', 'georgia.ttf']; ITA = ['GeorgiaPro-Italic.ttf', 'georgiai.ttf']
im = Image.open(sys.argv[1]).convert('RGB'); d = ImageDraw.Draw(im)
NOME = (60, 62, 572, 103); TIPO = (60, 592, 625, 638); TEXTO = (60, 652, 684, 920)
cor_barra = im.getpixel((NOME[2] - 6, NOME[1] + 6)); cor_tipo = im.getpixel((TIPO[2] - 6, TIPO[1] + 6)); cor_txt = im.getpixel((TEXTO[2] - 6, TEXTO[3] - 6))
d.rectangle(NOME, fill=cor_barra); d.text((66, 82), 'Santa Claus, Lord of the Workshop', font=fonte(NEG, 25), fill=(20, 10, 6), anchor='lm')
d.rectangle(TIPO, fill=cor_tipo); d.text((66, 615), 'Legendary Creature — Elf Noble', font=fonte(NEG, 29), fill=(20, 10, 6), anchor='lm')
d.rectangle(TEXTO, fill=cor_txt); d.rectangle((60, 920, 578, 950), fill=cor_txt)
y = 664
def par(linhas, f=None, cor=(20, 10, 6), esp=30, depois=8):
    global y
    for l in linhas: d.text((70, y), l, font=f or fonte(REG, 25), fill=cor); y += esp
    y += depois
par(['Menace'], depois=6)
par(['Whenever Santa Claus deals combat damage to', 'a player, create that many 1/1 green Elf', 'Warrior creature tokens.'])
par(['Tap Santa Claus and ten untapped Elves you', 'control: each opponent loses 10 life and you', 'gain 10 life.'])
d.line((70, y, 674, y), fill=(170, 150, 120), width=2); y += 8
par(['Ho, ho, ho! Merry Christmas, naughty children!'], f=fonte(ITA, 23), cor=(90, 20, 20))
im.save(sys.argv[2], quality=92); print('ok', im.size)
