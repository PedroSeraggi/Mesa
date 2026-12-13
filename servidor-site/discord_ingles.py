#!/usr/bin/env python3
"""Deixa o Discord da Mesa bilíngue: cria a categoria "English" com canais e mensagens fixas em inglês
e coloca as descrições dos canais em comum (novidades, bugs, sugestões, chefe do dia) nas duas línguas.
Roda na Oracle, com o mesmo token do discord_montar.py. Pode rodar de novo: reaproveita o que já existe pelo nome."""
import json, time, urllib.request, urllib.error

API = "https://discord.com/api/v10"
TOKEN = open("/srv/web/discord-token.txt").read().strip()

def req(metodo, caminho, corpo=None):
    for _ in range(5):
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
canais = req("GET", f"/guilds/{G}/channels")
por_nome = {(c["type"], c["name"].lower()): c for c in canais}
VER, ENVIAR, REAGIR, THREADS = 1 << 10, 1 << 11, 1 << 6, (1 << 35) | (1 << 36) | (1 << 38)
SO_LEITURA = [{"id": G, "type": 0, "allow": str(VER | REAGIR), "deny": str(ENVIAR | THREADS)}]

def categoria(nome, pos):
    c = por_nome.get((4, nome.lower()))
    if not c:
        c = req("POST", f"/guilds/{G}/channels", {"name": nome, "type": 4, "position": pos}); por_nome[(4, nome.lower())] = c
    return c["id"]

def canal(nome, pai, pos, topico, leitura=False):
    c = por_nome.get((0, nome.lower()))
    dados = {"name": nome, "parent_id": pai, "position": pos, "topic": topico}
    if leitura: dados["permission_overwrites"] = SO_LEITURA
    c = req("PATCH", f"/channels/{c['id']}", dados) if c else req("POST", f"/guilds/{G}/channels", dict(dados, type=0))
    por_nome[(0, nome.lower())] = c
    return c["id"]

def topico(nome, texto):
    c = por_nome.get((0, nome.lower()))
    if c: req("PATCH", f"/channels/{c['id']}", {"topic": texto})

def mensagem(canal_id, texto):
    if req("GET", f"/channels/{canal_id}/messages?limit=1"): return
    m = req("POST", f"/channels/{canal_id}/messages", {"content": texto, "allowed_mentions": {"parse": []}})
    try: req("PUT", f"/channels/{canal_id}/pins/{m['id']}")
    except Exception: pass

# a categoria em inglês fica logo abaixo de "Informações"
en = categoria("English", 1)
ids = {}
ids["welcome"] = canal("welcome", en, 0, "Start here: how to play Mesa", leitura=True)
ids["rules"] = canal("rules", en, 1, "Server rules", leitura=True)
ids["general"] = canal("general", en, 2, "General chat in English")
ids["looking-for-game"] = canal("looking-for-game", en, 3, "Find people to play: say the mode (1v1, 2v2, Two-Headed Giant, draft) and the room code")

# canais em comum: descrição nas duas línguas
topico("novidades", "Versões novas da Mesa e do site · New versions of Mesa and the site (automatic)")
topico("chefe-do-dia", "Quem venceu o Chefe do dia e estratégias · Daily Boss winners and strategies")
topico("bugs", "Achou um erro? Mande print e o que você fez · Found a bug? Send a screenshot and what you did")
topico("sugestões", "Ideias para a Mesa · Ideas for Mesa")
topico("decks", "Mostre e comente listas de deck · Share and discuss decklists")
topico("clipes-e-destaques", "Jogadas bonitas, prints e vídeos · Great plays, screenshots and videos")

def id_de(nome):
    c = por_nome.get((0, nome.lower())); return c["id"] if c else None

mensagem(ids["welcome"], """# Welcome to Mesa!
Mesa is a free way to play **Magic: The Gathering Commander** with the rules enforced automatically by the XMage engine. Play with friends or against AI bots, take on the Daily Boss, follow the campaign, open boosters and build your collection.

## Two ways to play
**In your browser (easiest, nothing to install)**
1. Open **https://mesa.seraggi.com.br/en**
2. Click **Create account** (name, email and password)
3. That's it. New accounts start with a ready-to-play Krenko deck.

**Windows app** (bots run on your own PC, a bit faster)
Download the latest installer at https://github.com/PedroSeraggi/Mesa/releases/latest
Once installed, it updates itself.

The game switches to English automatically when your browser is in English. You can also change it in **Settings → Language**.

## Around here
<#""" + ids["looking-for-game"] + """> to find people to play
<#""" + (id_de("bugs") or ids["general"]) + """> if something goes wrong (English or Portuguese, both are fine)
<#""" + (id_de("novidades") or ids["general"]) + """> to see what changed in each version""")

mensagem(ids["rules"], """# Rules
1. Be respectful to everyone. No insults, hate or harassment.
2. No spam, ads or suspicious links.
3. No adult or graphic content.
4. Never ask for or send anyone's password. The Mesa team will **never** ask for your password.
5. Found a bug? Report it in <#""" + (id_de("bugs") or ids["general"]) + """> with a screenshot. Don't abuse bugs to get gold or cards.
6. Winning and losing are part of the game. Have fun!

This server has Portuguese and English channels. Please use English in the English channels.""")
print("pronto:", ids)
