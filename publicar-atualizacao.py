"""
Publica a atualização automática de uma versão da Mesa.

Uso (depois de `gh release create vX.Y.Z ...`):
    python publicar-atualizacao.py "C:/Users/pedro/Desktop/Mesa-X.Y.Z/Mesa" vX.Y.Z
Teste local (não envia nada; monta uma "release falsa" numa pasta):
    python publicar-atualizacao.py "<pasta Mesa>" vX.Y.Z --teste "<pasta destino>"

O que faz:
  1. lista os arquivos da Mesa que a atualização pode trocar (pasta mesa-xmage e os plugins da Mesa no XMage),
     com o SHA-256 e o tamanho de cada um;
  2. aproveita os arquivos que já foram enviados em releases anteriores (mesmo SHA = mesmo arquivo);
  3. envia só os novos, como assets "f-<sha>" desta release;
  4. envia a lista "atualizacao.json".
A Mesa (Ponte.procurarAtualizacao) baixa só o que estiver diferente no PC de cada um.
"""
import hashlib, json, os, re, shutil, subprocess, sys, tempfile

REPO = 'PedroSeraggi/Mesa'
BASE = f'https://github.com/{REPO}/releases/download/'
# versão mínima que consegue se atualizar por aqui (suba quando o Java ou o XMage mudarem: aí só pelo instalador)
MINIMO = '1.7.8'
NAO_ENVIAR = re.compile(r'^mesa-xmage/((config|prefs|perfil|partida-atual)[^/]*\.json|decks/|cache/|atualizacao-baixando/|atualizacao-comando.txt$|.*\.log$)')
PLUGIN = re.compile(r'^XMage/xmage/mage-server/plugins/mage-[a-z-]*mesa[a-z-]*-[0-9.]+\.jar$')


def sha256(p):
    h = hashlib.sha256()
    with open(p, 'rb') as f:
        for b in iter(lambda: f.read(1 << 16), b''):
            h.update(b)
    return h.hexdigest()


def listar(raiz):
    out = []
    for pasta, _, arqs in os.walk(raiz):
        for a in arqs:
            p = os.path.join(pasta, a)
            cam = os.path.relpath(p, raiz).replace('\\', '/')
            if cam.startswith('mesa-xmage/') and not NAO_ENVIAR.match(cam) or PLUGIN.match(cam):
                out.append((cam, p))
    return sorted(out)


def gh(*args, saida=True):
    r = subprocess.run(['gh', *args], capture_output=True, text=True, encoding='utf-8')
    if r.returncode != 0:
        raise SystemExit(f'gh {" ".join(args[:3])}... falhou:\n{r.stderr}')
    return r.stdout if saida else None


def ja_enviados():
    """sha -> url dos arquivos de releases anteriores (pelas listas atualizacao.json já publicadas)"""
    m = {}
    rels = json.loads(gh('api', f'repos/{REPO}/releases?per_page=30'))
    for rel in rels:
        for a in rel.get('assets', []):
            if a['name'].startswith('f-'):
                m.setdefault(a['name'][2:], a['browser_download_url'])
    return m


def main():
    if len(sys.argv) < 3:
        raise SystemExit(__doc__)
    raiz, tag = sys.argv[1], sys.argv[2]
    teste = sys.argv[sys.argv.index('--teste') + 1] if '--teste' in sys.argv else None
    versao = tag.lstrip('vV')
    vt = open(os.path.join(raiz, 'mesa-xmage', 'versao.txt'), encoding='utf-8').read().strip()
    if vt != versao:
        raise SystemExit(f'versao.txt diz {vt}, mas a tag é {tag}')
    arquivos = listar(raiz)
    print(f'{len(arquivos)} arquivos')
    conhecidos = {} if teste else ja_enviados()
    lista, novos = [], {}
    for cam, p in arquivos:
        s = sha256(p)
        if teste:
            url = 'teste:f-' + s
            novos[s] = p
        elif s in conhecidos:
            url = conhecidos[s]
        else:
            url = f'{BASE}{tag}/f-{s}'
            novos[s] = p
        lista.append({'caminho': cam, 'sha': s, 'tam': os.path.getsize(p), 'url': url})
    man = {'versao': versao, 'minimo': MINIMO, 'arquivos': lista}
    tam_novos = sum(os.path.getsize(p) for p in novos.values())
    print(f'{len(novos)} arquivos novos para enviar ({tam_novos / 1048576:.1f} MB)')
    destino = teste or tempfile.mkdtemp(prefix='mesa-att-')
    os.makedirs(destino, exist_ok=True)
    for s, p in novos.items():
        shutil.copyfile(p, os.path.join(destino, 'f-' + s))
    with open(os.path.join(destino, 'atualizacao.json'), 'w', encoding='utf-8') as f:
        json.dump(man, f, ensure_ascii=False)
    if teste:
        with open(os.path.join(destino, 'release.json'), 'w', encoding='utf-8') as f:
            json.dump({'tag_name': tag, 'assets': [{'name': 'atualizacao.json', 'browser_download_url': 'teste:atualizacao.json'}]}, f)
        print('release de teste em', destino)
        return
    envio = [os.path.join(destino, 'f-' + s) for s in novos]
    import time
    for i in range(0, len(envio), 15):   # em lotes pequenos e com pausa: o GitHub barra envios rápidos demais
        if i: time.sleep(25)
        gh('release', 'upload', tag, *envio[i:i + 15], '--repo', REPO, '--clobber', saida=False)
        print(f'  enviados {min(i + 15, len(envio))}/{len(envio)}', flush=True)
    gh('release', 'upload', tag, os.path.join(destino, 'atualizacao.json'), '--repo', REPO, '--clobber', saida=False)
    shutil.rmtree(destino, ignore_errors=True)
    print('pronto: atualizacao.json publicada em', tag)


if __name__ == '__main__':
    main()
