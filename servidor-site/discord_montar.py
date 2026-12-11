#!/usr/bin/env python3
"""Monta o servidor do Discord da Mesa: canais, cargo de moderador, permissões, mensagens fixas e webhooks.
Roda na Oracle. Lê o token do bot em /srv/web/discord-token.txt e grava os webhooks em /srv/web/discord.json (só o dono lê).
Pode rodar de novo: o que já existe (pelo nome) é reaproveitado, nada é apagado."""
import json, os, time, urllib.request, urllib.error

API = "https://discord.com/api/v10"
TOKEN = open("/srv/web/discord-token.txt").read().strip()
SAIDA = "/srv/web/discord.json"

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

G = req("GET", "/users/@me/guilds")[0]["id"]
canais = req("GET", f"/guilds/{G}/channels")
por_nome = {(c["type"], c["name"].lower()): c for c in canais}

# permissões (bits do Discord)
VER, ENVIAR, REAGIR, THREADS = 1 << 10, 1 << 11, 1 << 6, (1 << 35) | (1 << 36) | (1 << 38)
SO_LEITURA = [{"id": G, "type": 0, "allow": str(VER | REAGIR), "deny": str(ENVIAR | THREADS)}]

def categoria(nome, pos):
    c = por_nome.get((4, nome.lower()))
    if not c:
        c = req("POST", f"/guilds/{G}/channels", {"name": nome, "type": 4, "position": pos}); por_nome[(4, nome.lower())] = c
    else:
        req("PATCH", f"/channels/{c['id']}", {"position": pos})
    return c["id"]

def canal(nome, tipo, pai, pos, topico=None, leitura=False, antigo=None):
    c = por_nome.get((tipo, nome.lower())) or (por_nome.get((tipo, antigo.lower())) if antigo else None)
    dados = {"name": nome, "parent_id": pai, "position": pos}
    if topico is not None: dados["topic"] = topico
    if leitura: dados["permission_overwrites"] = SO_LEITURA
    if c: c = req("PATCH", f"/channels/{c['id']}", dados)
    else: c = req("POST", f"/guilds/{G}/channels", dict(dados, type=tipo))
    por_nome[(tipo, nome.lower())] = c
    return c["id"]

info = categoria("Informações", 0)
jogar = categoria("Jogar", 1)
ajuda = categoria("Ajuda", 2)
voz = categoria("Voz", 3)

ids = {}
ids["boas-vindas"] = canal("boas-vindas", 0, info, 0, "Comece por aqui: como entrar na Mesa", leitura=True)
ids["regras"] = canal("regras", 0, info, 1, "As regras do servidor", leitura=True)
ids["novidades"] = canal("novidades", 0, info, 2, "Versões novas da Mesa e do site (aviso automático)", leitura=True)
ids["geral"] = canal("geral", 0, jogar, 0, "Conversa geral")
ids["procurando-partida"] = canal("procurando-partida", 0, jogar, 1, "Chame gente para jogar: diga o modo (1v1, 2v2, Gigante, draft) e o código da sala")
ids["chefe-do-dia"] = canal("chefe-do-dia", 0, jogar, 2, "Quem venceu o Chefe do dia (aviso automático) e as estratégias contra ele")
ids["decks"] = canal("decks", 0, jogar, 3, "Mostre e comente listas de deck")
ids["clipes-e-destaques"] = canal("clipes-e-destaques", 0, jogar, 4, "Jogadas bonitas, prints e vídeos")
ids["bugs"] = canal("bugs", 0, ajuda, 0, "Achou um erro? Mande print, o que você fez e, no aplicativo, o arquivo mesa-xmage\\ponte.log")
ids["sugestoes"] = canal("sugestões", 0, ajuda, 1, "Ideias para a Mesa")
for i, (nome, antigo) in enumerate([("Mesa 1", "Lobby"), ("Mesa 2", "Jogos"), ("Mesa 3", None), ("Mesa 4", None)]):
    canal(nome, 2, voz, i, antigo=antigo)

# as categorias padrão do Discord ficaram vazias: tira
for nome in ("canais de texto", "canais de voz"):
    c = por_nome.get((4, nome))
    if c and not any(x.get("parent_id") == c["id"] for x in req("GET", f"/guilds/{G}/channels")):
        req("DELETE", f"/channels/{c['id']}")

# cargo de moderador
cargos = req("GET", f"/guilds/{G}/roles")
if not any(r["name"] == "Moderador" for r in cargos):
    req("POST", f"/guilds/{G}/roles", {"name": "Moderador", "color": 0xC0982F, "hoist": True, "mentionable": True,
                                        "permissions": str((1 << 13) | (1 << 1) | (1 << 22) | (1 << 34) | (1 << 40))})

# mensagens fixas (só posta se o canal estiver vazio)
def mensagem(canal_id, texto):
    if req("GET", f"/channels/{canal_id}/messages?limit=1"): return
    m = req("POST", f"/channels/{canal_id}/messages", {"content": texto, "allowed_mentions": {"parse": []}})
    try: req("PUT", f"/channels/{canal_id}/pins/{m['id']}")
    except Exception: pass

mensagem(ids["boas-vindas"], """# Bem-vindo à Mesa!
A Mesa é um jeito de jogar **Magic: Commander** com as regras automáticas do XMage, com campanha, Chefe do dia, loja de boosters, coleção e partidas com os amigos.

## Dois jeitos de jogar
**No navegador (mais fácil, sem instalar nada)**
1. Abra **https://mesa.seraggi.com.br**
2. Clique em **Criar conta** (nome, e-mail e senha)
3. Pronto. Em **Decks**, use **Importar do PC** se você já tinha decks no aplicativo.

**No aplicativo para Windows** (os bots rodam no seu PC, mais rápido)
Baixe o instalador mais recente em https://github.com/PedroSeraggi/Mesa/releases/latest
Depois de instalado, ele se atualiza sozinho.

## Por aqui
<#""" + ids["procurando-partida"] + """> para achar gente para jogar
<#""" + ids["bugs"] + """> se algo der errado
<#""" + ids["novidades"] + """> para ver o que mudou em cada versão""")

mensagem(ids["regras"], """# Regras
1. Respeito com todo mundo. Sem ofensas, preconceito ou assédio.
2. Nada de spam, propaganda ou links suspeitos.
3. Nada de conteúdo adulto ou pesado.
4. Nunca peça nem mande senha de ninguém. A equipe da Mesa **nunca** pede a sua senha.
5. Achou um erro? Mande em <#""" + ids["bugs"] + """> com print. Não abuse de erros para ganhar ouro ou cartas.
6. Ganhar ou perder faz parte. Bom jogo!""")

# webhooks para avisos automáticos
cfg = json.load(open(SAIDA)) if os.path.exists(SAIDA) else {}
for nome in ("novidades", "chefe-do-dia"):
    if cfg.get("webhook_" + nome): continue
    w = req("POST", f"/channels/{ids[nome]}/webhooks", {"name": "Mesa"})
    cfg["webhook_" + nome] = f"https://discord.com/api/webhooks/{w['id']}/{w['token']}"

# convite permanente
if not cfg.get("convite"):
    inv = req("POST", f"/channels/{ids['boas-vindas']}/invites", {"max_age": 0, "max_uses": 0, "unique": False})
    cfg["convite"] = "https://discord.gg/" + inv["code"]
cfg["servidor"] = G
fd = os.open(SAIDA, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
with os.fdopen(fd, "w") as f: json.dump(cfg, f, indent=1)
print("pronto. convite:", cfg["convite"])
