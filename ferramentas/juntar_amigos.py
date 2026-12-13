"""Junta os dados do servidor de amigos do Zera no do Oracle (site), sem perder o que cada um ganhou nos dois.
Uso: python juntar_amigos.py <zera.json> <oracle.json> <base.json> <saida.json>
base.json = o Oracle logo depois da primeira cópia (backup de 11/12). Para cada jogador que existe nos dois:
começa pelo registro do Zera e soma o que mudou no site desde a base (XP, ouro, recordes, partidas)."""
import json, sys

z = json.load(open(sys.argv[1], encoding='utf-8'))
o = json.load(open(sys.argv[2], encoding='utf-8'))
b = json.load(open(sys.argv[3], encoding='utf-8'))
SOMA = ('xp', 'ouro', 'boosters')
REC_SOMA = ('partidas', 'dano', 'eliminacoes', 'chefesDerrotados', 'vitorias')
REC_MAX = ('partidaMaisLonga', 'melhorSequencia')
REC_MIN = ('vitoriaMaisRapida',)

def num(x): return x if isinstance(x, (int, float)) and not isinstance(x, bool) else 0

def juntar_jogador(Z, O, B):
    R = json.loads(json.dumps(Z))
    if B is None: B = {}
    for k in SOMA:
        if k in O or k in Z: R[k] = num(Z.get(k)) + num(O.get(k)) - num(B.get(k))
    # recordes
    rz, ro, rb = Z.get('recordes') or {}, O.get('recordes') or {}, B.get('recordes') or {}
    rr = dict(rz)
    for k in REC_SOMA:
        if k in rz or k in ro: rr[k] = num(rz.get(k)) + num(ro.get(k)) - num(rb.get(k))
    for k in REC_MAX:
        if k in ro: rr[k] = max(num(rz.get(k)), num(ro.get(k)))
    for k in REC_MIN:
        vals = [num(x.get(k)) for x in (rz, ro) if num(x.get(k)) > 0]
        if vals: rr[k] = min(vals)
    for k, v in ro.items():
        if k not in rr: rr[k] = v
        elif isinstance(v, dict) and isinstance(rr[k], dict) and num(v.get('n')) > num(rr[k].get('n')): rr[k] = v
    R['recordes'] = rr
    # histórico: as partidas dos dois lados, sem repetir, em ordem, até 150
    vistos, h = set(), []
    for x in (Z.get('historico') or []) + (O.get('historico') or []):
        g = x.get('gameId') or json.dumps(x, sort_keys=True)
        if g in vistos: continue
        vistos.add(g); h.append(x)
    h.sort(key=lambda x: x.get('data', ''))
    R['historico'] = h[-150:]
    # dia mais recente de vitória
    if (O.get('diaVitoria') or '') > (Z.get('diaVitoria') or ''): R['diaVitoria'] = O['diaVitoria']
    R['visto'] = max(num(Z.get('visto')), num(O.get('visto')))
    # coleção: maior quantidade de cada carta (o site não mexeu na coleção de ninguém, mas por garantia)
    cz, co = Z.get('colecao') or {}, O.get('colecao') or {}
    if co != (B.get('colecao') or {}):
        c = dict(cz)
        for k, v in co.items():
            if isinstance(v, (int, float)) and isinstance(c.get(k), (int, float)): c[k] = max(c[k], v)
            elif k not in c: c[k] = v
        R['colecao'] = c
    return R

def uniao_lista(a, b):
    r, vis = [], set()
    for x in (a or []) + (b or []):
        k = json.dumps(x, sort_keys=True)
        if k not in vis: vis.add(k); r.append(x)
    return r

def uniao_por_codigo(a, b):
    """listas de {codigo, turnos, vida...}: um por código, o melhor (menos turnos)"""
    m = {}
    for x in (a or []) + (b or []):
        c = x.get('codigo') if isinstance(x, dict) else json.dumps(x)
        if c not in m or (isinstance(x, dict) and num(x.get('turnos')) < num(m[c].get('turnos'))): m[c] = x
    return list(m.values())

R = json.loads(json.dumps(o))
mudados = []
for i, Z in z['porId'].items():
    O = o['porId'].get(i)
    if O is None: R['porId'][i] = Z; mudados.append((Z.get('nome'), 'novo')); continue
    R['porId'][i] = juntar_jogador(Z, O, b['porId'].get(i))
    mudados.append((Z.get('nome'), O.get('xp'), Z.get('xp'), R['porId'][i].get('xp')))
for k in ('amizades', 'pedidos', 'convites', 'ciclosPremiados', 'natalJaPremiados'):
    R[k] = uniao_lista(o.get(k), z.get(k))
R['natal'] = uniao_por_codigo(o.get('natal'), z.get('natal'))
for k in ('derrotaramChefe', 'venceramDeckDia'):
    d = dict(o.get(k) or {})
    for ciclo, lst in (z.get(k) or {}).items():
        d[ciclo] = uniao_por_codigo(d.get(ciclo), lst) if k == 'derrotaramChefe' else uniao_lista(d.get(ciclo), lst)
    R[k] = d
lz, lo = z.get('liderChefe') or {}, o.get('liderChefe') or {}
if lz.get('ciclo') == lo.get('ciclo') and (num(lz.get('turnos')), -num(lz.get('vida'))) < (num(lo.get('turnos')), -num(lo.get('vida'))): R['liderChefe'] = lz
json.dump(R, open(sys.argv[4], 'w', encoding='utf-8'), ensure_ascii=False)
for m in mudados: print(m)
