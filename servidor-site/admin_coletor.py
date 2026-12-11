#!/usr/bin/env python3
"""Coletor do painel de administrador (roda no servidor da Oracle a cada minuto, como root, pelo cron).
Junta o que a Portaria não enxerga de dentro do contêiner dela: uso de cada contêiner e processo, partidas
começadas (log do XMage), resumo do Amigos do site, disco e backups. Grava /srv/web/admin/host.json."""
import json, os, re, subprocess, time, glob, datetime

SAIDA = "/srv/web/admin/host.json"
LOG_XMAGE = "/srv/mesa/mage-server/mageserver.log"
DADOS_AMIGOS = "/srv/mesa/amigos-site/dados.json"

def sh(cmd):
    try: return subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=25).stdout
    except Exception: return ""

r = {"quando": int(time.time() * 1000)}

# contêineres (CPU em % de UM núcleo; 400% = os 4 núcleos cheios)
cont = []
for l in sh("docker stats --no-stream --format '{{.Name}}|{{.CPUPerc}}|{{.MemUsage}}'").splitlines():
    try:
        n, c, m = l.split("|"); usado = m.split("/")[0].strip()
        mb = float(re.sub(r"[^0-9.]", "", usado)) * (1024 if "GiB" in usado else 1 if "MiB" in usado else 1 / 1024)
        cont.append({"nome": n, "cpu": float(c.strip("%")), "memMB": round(mb)})
    except Exception: pass
r["containers"] = cont

# processos Java: quem é quem (Ponte de cada jogador, XMage, Amigos, Portaria)
procs = []
for l in sh("ps -eo pid,pcpu,rss,etimes,args --no-headers").splitlines():
    p = l.split(None, 4)
    if len(p) < 5 or "java" not in p[4]: continue
    a = p[4]
    m = re.search(r"-Dmesa\.dir=/srv/web/jogadores/(\S+)", a)
    nome = ("Mesa de " + m.group(1)) if m else "XMage" if "mage-server" in a else "Amigos" if " Amigos" in a else "Portaria" if "Portaria" in a else "Java"
    procs.append({"nome": nome, "cpu": float(p[1]), "memMB": round(int(p[2]) / 1024), "segundos": int(p[3])})
r["processos"] = sorted(procs, key=lambda x: -x["memMB"])

# partidas começadas por dia (log do XMage) e as últimas
por_dia, ultimas = {}, []
try:
    with open(LOG_XMAGE, "rb") as f:
        f.seek(max(0, os.path.getsize(LOG_XMAGE) - 8_000_000))
        for l in f.read().decode("utf-8", "replace").splitlines():
            m = re.search(r"INFO\s+(\d{4}-\d\d-\d\d) (\d\d:\d\d):\d\d,\d+ GAME started \S+ \[(.*?)\] (.*?)\s+=>", l)
            if not m: continue
            por_dia[m.group(1)] = por_dia.get(m.group(1), 0) + 1
            ultimas.append({"quando": m.group(1) + " " + m.group(2) + " UTC", "mesa": m.group(3), "jogadores": m.group(4).strip()[:120]})
except Exception: pass
r["partidasPorDia"] = dict(sorted(por_dia.items())[-14:])
r["ultimasPartidas"] = ultimas[-15:][::-1]

# Amigos do site: tamanho da comunidade e destaques
try:
    d = json.load(open(DADOS_AMIGOS))
    js = list(d.get("porId", {}).values())
    def num(v, k):
        try: return int(v.get(k) or 0)
        except Exception: return 0
    r["amigos"] = {
        "jogadores": len(js),
        "maisOuro": [{"nome": j.get("nome"), "ouro": num(j, "ouro")} for j in sorted(js, key=lambda j: -num(j, "ouro"))[:5]],
        "maisXp": [{"nome": j.get("nome"), "xp": num(j, "xp")} for j in sorted(js, key=lambda j: -num(j, "xp"))[:5]],
        "liderChefe": d.get("liderChefe"),
    }
except Exception as e:
    r["amigos"] = {"erro": str(e)}

# disco, memória da máquina e backups
st = os.statvfs("/")
r["disco"] = {"totalGB": round(st.f_blocks * st.f_frsize / 2**30, 1), "livreGB": round(st.f_bavail * st.f_frsize / 2**30, 1)}
bk = sorted(glob.glob("/srv/backup/mesa-site-*.tgz"))
r["backups"] = [{"arquivo": os.path.basename(b), "tamKB": os.path.getsize(b) // 1024,
                 "quando": datetime.datetime.fromtimestamp(os.path.getmtime(b), datetime.timezone.utc).strftime("%Y-%m-%d %H:%M UTC")} for b in bk[-3:]]
r["ligadoHa"] = sh("uptime -p").strip()

os.makedirs(os.path.dirname(SAIDA), exist_ok=True)
tmp = SAIDA + ".tmp"
json.dump(r, open(tmp, "w"), ensure_ascii=False)
os.replace(tmp, SAIDA)
