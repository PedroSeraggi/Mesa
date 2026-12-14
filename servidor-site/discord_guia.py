#!/usr/bin/env python3
"""Cria (ou atualiza) o canal #mesa-guide na categoria "English" do Discord da Mesa, com o guia de todas as funções.
O texto fica em guia-discord-en.md (na mesma pasta): cada seção "=== Título" vira uma mensagem (até 2000 caracteres)
e a primeira mensagem é um índice com links para cada seção, fixado no canal.
Roda na Oracle, com o mesmo token do discord_montar.py. Pode rodar de novo: apaga as mensagens antigas do bot
nesse canal e posta o guia atualizado (o canal e as permissões são reaproveitados pelo nome).

Uso:  python3 discord_guia.py            (posta)
      python3 discord_guia.py --teste    (só confere o texto, não mexe no Discord)"""
import json, os, re, sys, time, urllib.request, urllib.error

PASTA = os.path.dirname(os.path.abspath(__file__))
TEXTO = os.path.join(PASTA, "guia-discord-en.md")
CANAL, TOPICO = "mesa-guide", "Everything Mesa can do: how to play, game modes, decks, settings and more"
LIMITE = 2000

def ler_secoes():
    t = open(TEXTO, encoding="utf-8").read()
    t = re.sub(r"<!--.*?-->", "", t, flags=re.S)
    secoes = []
    for bloco in re.split(r"^=== ", t, flags=re.M)[1:]:
        titulo, _, corpo = bloco.partition("\n")
        corpo = corpo.strip()
        if len(corpo) > LIMITE: raise SystemExit(f"a seção '{titulo.strip()}' tem {len(corpo)} caracteres (máximo {LIMITE})")
        secoes.append((titulo.strip(), corpo))
    if not secoes: raise SystemExit("nenhuma seção encontrada em " + TEXTO)
    return secoes

SECOES = ler_secoes()
if "--teste" in sys.argv:
    for tit, corpo in SECOES: print(f"{len(corpo):5}  {tit}")
    print(f"{len(SECOES)} seções, tudo dentro de {LIMITE} caracteres")
    raise SystemExit(0)

API = "https://discord.com/api/v10"
TOKEN = open("/srv/web/discord-token.txt").read().strip()

def req(metodo, caminho, corpo=None):
    for _ in range(8):
        r = urllib.request.Request(API + caminho, method=metodo,
                                   data=None if corpo is None else json.dumps(corpo).encode(),
                                   headers={"Authorization": "Bot " + TOKEN, "Content-Type": "application/json",
                                            "User-Agent": "DiscordBot (https://mesa.seraggi.com.br, 1.0)"})
        try:
            with urllib.request.urlopen(r, timeout=20) as resp:
                t = resp.read()
                return json.loads(t) if t else None
        except urllib.error.HTTPError as e:
            if e.code == 429:
                time.sleep(float(json.loads(e.read()).get("retry_after", 1)) + 0.2); continue
            raise RuntimeError(f"{metodo} {caminho}: {e.code} {e.read()[:300]}")
    raise RuntimeError("muitas tentativas")

G = json.load(open("/srv/web/discord.json"))["servidor"]
eu = req("GET", "/users/@me")["id"]
canais = req("GET", f"/guilds/{G}/channels")
por_nome = {(c["type"], c["name"].lower()): c for c in canais}

# canal só de leitura (todos veem e reagem; só o bot escreve), logo depois de welcome e rules na categoria English
VER, ENVIAR, REAGIR, THREADS = 1 << 10, 1 << 11, 1 << 6, (1 << 35) | (1 << 36) | (1 << 38)
SO_LEITURA = [{"id": G, "type": 0, "allow": str(VER | REAGIR), "deny": str(ENVIAR | THREADS)}]
en = por_nome.get((4, "english"))
if not en: raise SystemExit('categoria "English" não encontrada: rode antes o discord_ingles.py')
dados = {"name": CANAL, "parent_id": en["id"], "position": 2, "topic": TOPICO, "permission_overwrites": SO_LEITURA}
c = por_nome.get((0, CANAL))
c = req("PATCH", f"/channels/{c['id']}", dados) if c else req("POST", f"/guilds/{G}/channels", dict(dados, type=0))
C = c["id"]

# apaga o guia antigo (só as mensagens do bot)
antes = None
while True:
    lote = req("GET", f"/channels/{C}/messages?limit=100" + (f"&before={antes}" if antes else ""))
    if not lote: break
    for m in lote:
        if m["author"]["id"] == eu: req("DELETE", f"/channels/{C}/messages/{m['id']}")
    antes = lote[-1]["id"]
    if len(lote) < 100: break

# 1º o índice (fica no topo), depois as seções; no fim o índice ganha os links de cada seção
SEM_MENCOES, SEM_PREVIA = {"parse": []}, 1 << 2   # SUPPRESS_EMBEDS: sem prévia gigante dos links
def postar(texto):
    return req("POST", f"/channels/{C}/messages", {"content": texto, "allowed_mentions": SEM_MENCOES, "flags": SEM_PREVIA})["id"]

def indice(links):
    """O índice em uma ou mais mensagens (cada uma até 2000 caracteres), com um link para cada seção."""
    cab = ["# 📖 Mesa guide", "Everything Mesa can do, explained step by step. Click a topic to jump to it.", ""]
    itens = [f"• [{tit}](https://discord.com/channels/{G}/{C}/{mid})" for (tit, _), mid in zip(SECOES, links)]
    rodape = ["", "Questions? Ask in the English channels. Found a bug? Post it in #bugs."]
    partes, atual = [], list(cab)
    for linha in itens:
        if len("\n".join(atual + [linha])) > LIMITE - 100: partes.append("\n".join(atual)); atual = []
        atual.append(linha)
    partes.append("\n".join(atual + rodape))
    return partes

# quantas mensagens o índice ocupa: calculado com ids do tamanho máximo, para não mudar depois de postar
N_INDICE = len(indice(["9" * 19] * len(SECOES)))
topos = [postar("📖 …") for _ in range(N_INDICE)]
ids = [postar(corpo) for _, corpo in SECOES]
for mid, texto in zip(topos, indice(ids) + [""] * N_INDICE):
    req("PATCH", f"/channels/{C}/messages/{mid}", {"content": texto or "·", "allowed_mentions": SEM_MENCOES, "flags": SEM_PREVIA})
try: req("PUT", f"/channels/{C}/pins/{topos[0]}")
except Exception: pass
print(f"pronto: #{CANAL} com {len(SECOES)} seções + índice")
