// Visualizador de decks: abas "Visão geral", "Cartas" e "Mão de teste".
// Usa funções do index.html ($, esc, t, simbolos, tiposCartas, grupoDaCarta, imgCarta, localGet...), que já existem quando o deck é aberto.
// De fora vêm: Scryfall (raridade, mana que a carta produz, Game Changers, preço e as etiquetas de função) e Commander Spellbook (combos).

// ---------------- contas ----------------
// chance de vir exatamente k certas em n cartas compradas, de um grimório de N com K certas
const dvLogFat = [0]; for (let i = 1; i < 400; i++) dvLogFat[i] = dvLogFat[i-1] + Math.log(i);
const dvComb = (n, k) => k < 0 || k > n ? -Infinity : dvLogFat[n] - dvLogFat[k] - dvLogFat[n-k];
const dvHiper = (N, K, n, k) => n > N ? 0 : Math.exp(dvComb(K, k) + dvComb(N-K, n-k) - dvComb(N, n));
// chance de ter terreno para baixar um em CADA turno, do 1 até o 7 (sem mulligan)
function dvTerrenosPorTurno(N, K, compraNoPrimeiro){
  let d = Array.from({length: 8}, (_, k)=>dvHiper(N, K, 7, k)), vistas = 7; const r = [];
  for (let turno = 1; turno <= 7; turno++){
    if (turno > 1 || compraNoPrimeiro){
      const nova = Array(d.length + 1).fill(0), sobra = Math.max(1, N - vistas);
      d.forEach((p, k)=>{ const q = Math.min(1, Math.max(0, (K - k) / sobra)); nova[k+1] += p*q; nova[k] += p*(1-q); });
      d = nova; vistas++;
    }
    d = d.map((p, k)=>k < turno ? 0 : p);   // faltou terreno neste turno: não conta para os próximos
    r.push(d.reduce((a, b)=>a + b, 0));
  }
  return r;
}
const dvSoma = l => l.reduce((n, c)=>n + c.qtd, 0);
const dvPct = p => Math.round(p * 100) + '%';
const dvNum = (n, casas) => n.toLocaleString(window.LINGUA === 'en' ? 'en-US' : 'pt-BR', {minimumFractionDigits: casas, maximumFractionDigits: casas});

const DV_TIPOS = [['Criaturas','#338ced'],['Instantâneas','#e76624'],['Feitiços','#00a888'],['Artefatos','#d28e05'],['Encantamentos','#e24d8b'],['Terrenos','#0aac23'],['Planeswalkers','#9887ef'],['Batalhas','#eb6263'],['Outras','#8B7857']];
// etiquetas do Scryfall Tagger. meta: o que um deck de Commander costuma ter
const DV_FUNCOES = [
  {k:'ramp', nome:'Ramp', q:'otag:ramp', meta:10}, {k:'compra', nome:'Compra', q:'otag:draw', meta:10},
  {k:'remocao', nome:'Remoção', q:'otag:removal', meta:8}, {k:'limpa', nome:'Limpa-campo', q:'otag:sweeper', meta:2},
  {k:'anula', nome:'Anulação', q:'otag:counterspell'}, {k:'tutor', nome:'Tutor', q:'otag:tutor'}, {k:'recursao', nome:'Recursão', q:'otag:recursion'},
  {k:'protecao', nome:'Proteção', q:'(otag:protection or otag:protects-creature)'}, {k:'descarte', nome:'Descarte', q:'otag:discard'}, {k:'vida', nome:'Ganho de vida', q:'otag:lifegain'},
  {k:'mld', q:'otag:mass-land-denial'}, {k:'turno', q:'otag:extra-turn'}   // só para o bracket
];
const DV_BRACKETS = {1:'Exibição', 2:'Básico', 3:'Turbinado', 4:'Otimizado', 5:'cEDH'};
const DV_BRACKET_TXT = {
  1:'Decks temáticos e casuais, sem Game Changers, combos de duas cartas ou destruição de terrenos em massa.',
  2:'Nível de deck pré-construído: sem Game Changers e sem combos de duas cartas.',
  3:'Mais forte que um pré-construído: até 3 Game Changers e sem combos de duas cartas no começo do jogo.',
  4:'Forte e eficiente, sem restrições além da lista de banidas.',
  5:'Competitivo: feito para ganhar o mais cedo possível.'};

// ---------------- dados de fora ----------------
// o Scryfall aceita 2 consultas por segundo: as desta tela passam por esta fila, uma de cada vez
let dvFila = Promise.resolve();
function dvScry(url, corpo){
  const pedido = dvFila.then(async ()=>{
    const r = await fetch(url, corpo ? {method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify(corpo)} : undefined);
    if (r.status === 404) return {data: []};   // busca sem resultado
    if (!r.ok) throw new Error('Scryfall ' + r.status);
    return r.json();
  });
  dvFila = pedido.catch(()=>{}).then(()=>new Promise(ok=>setTimeout(ok, 550)));
  return pedido;
}
const dvFrente = n => String(n||'').split(' // ')[0];
const dvChave = n => semAcento(dvFrente(n)).toLowerCase();
const dvDados = new Map();   // carta (edição + número, ou nome) -> objeto do Scryfall
const dvId = c => c.set && c.num ? (c.set + '|' + c.num).toLowerCase() : dvChave(c.nome);
async function dvBuscarDados(cartas){
  const pedir = async (lista, ident, chave)=>{
    for (let i = 0; i < lista.length; i += 75){
      const parte = lista.slice(i, i+75), j = await dvScry('https://api.scryfall.com/cards/collection', {identifiers: parte.map(ident)});
      const por = new Map(); (j.data||[]).forEach(x=>{ por.set((x.set + '|' + x.collector_number).toLowerCase(), x); por.set(dvChave(x.name), x); });
      parte.forEach(c=>{ const x = por.get(chave(c)); if (x && dvChave(x.name) === dvChave(c.nome)) dvDados.set(dvId(c), x); });
    }
  };
  const faltam = () => [...new Map(cartas.filter(c=>!dvDados.has(dvId(c))).map(c=>[dvId(c), c])).values()];
  // primeiro a edição exata (a raridade e o preço mudam de uma para outra); o que não achar, pelo nome
  await pedir(faltam().filter(c=>c.set && c.num), c=>({set: c.set.toLowerCase(), collector_number: String(c.num)}), dvId);
  await pedir(faltam(), c=>({name: dvFrente(c.nome)}), c=>dvChave(c.nome));
}
// funções de cada carta: guardadas no navegador, então cada carta só é procurada uma vez a cada 60 dias
let dvFunc = null;   // lido na primeira vez que um deck abre: este arquivo carrega antes do localGet existir
function dvLerFuncoes(){ if (!dvFunc) try { dvFunc = JSON.parse(localGet('funcoesCartas') || '{}') || {}; } catch(e){ dvFunc = {}; } }
const DV_VALIDADE = 60 * 864e5;
const dvTemFunc = nome => { const f = dvFunc[dvChave(nome)]; return !!f && Date.now() - f.q < DV_VALIDADE; };
const dvBuscando = new Map();   // deck -> busca em andamento (abrir o deck de novo não começa outra)
function dvBuscarFuncoes(arq, nomes, aviso){
  const ja = dvBuscando.get(arq);
  if (ja){ ja.aviso = aviso; return ja.fim; }
  const ob = {aviso}; dvBuscando.set(arq, ob);
  ob.fim = (async ()=>{
    const faltam = [...new Set(nomes)].filter(n=>!dvTemFunc(n)), lotes = [];
    for (const n of faltam){   // a busca do Scryfall aceita até 1000 letras
      const p = `!"${n.replace(/"/g, '')}"`, u = lotes[lotes.length-1];
      if (u && u.tam + p.length + 4 < 900){ u.nomes.push(n); u.partes.push(p); u.tam += p.length + 4; } else lotes.push({nomes:[n], partes:[p], tam: p.length});
    }
    let feitas = 0; const total = lotes.length * DV_FUNCOES.length;
    for (const l of lotes){
      const achou = new Map(l.nomes.map(n=>[dvChave(n), []]));
      for (const f of DV_FUNCOES){
        ob.aviso(feitas, total);
        const j = await dvScry('https://api.scryfall.com/cards/search?unique=cards&q=' + encodeURIComponent(`${f.q} (${l.partes.join(' or ')})`));
        (j.data||[]).forEach(x=>{ for (const n of [x.name, ...x.name.split(' // ')]){ const a = achou.get(dvChave(n)); if (a){ a.push(f.k); break; } } });
        feitas++;
      }
      for (const [n, fs] of achou) dvFunc[n] = {q: Date.now(), f: fs};
      localSet('funcoesCartas', JSON.stringify(dvFunc));
    }
  })().finally(()=>dvBuscando.delete(arq));
  return ob.fim;
}
const dvCombos = new Map();   // lista de nomes -> combos de duas cartas
async function dvBuscarCombos(cmd, resto){
  const k = JSON.stringify([cmd.map(c=>c.nome), resto.map(c=>c.nome).sort()]);
  if (dvCombos.has(k)) return dvCombos.get(k);
  const lista = l => l.map(c=>({card: c.nome, quantity: c.qtd}));
  const r = await fetch('https://backend.commanderspellbook.com/find-my-combos', {method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify({commanders: lista(cmd), main: lista(resto)})});
  if (!r.ok) throw new Error('Spellbook ' + r.status);
  const inc = ((await r.json()).results||{}).included || [];
  const duas = inc.filter(v=>(v.uses||[]).length === 2 && !(v.requires||[]).length).map(v=>v.uses.map(u=>u.card.name));
  const unicos = [...new Map(duas.map(p=>[p.slice().sort().join('|'), p])).values()];
  dvCombos.set(k, unicos); return unicos;
}

// ---------------- a tela ----------------
// o: {arq, d, cartas (sem sideboard, já com id), cmd, resto (somado por nome), listaHtml}
function dvHtml(o){
  const total = dvSoma(o.cartas), nCmd = dvSoma(o.cmd);
  const ci = DBX_ORDEM.filter(k=>o.cmd.some(c=>((tiposCartas[c.nome]||{}).ci||[]).includes(k)));
  return `<div class="dvCab ${o.cmd.length ? 'comCmd' : ''}" ${o.cmd.length ? `style="background-image:${fundoCmd(o.cmd[0])}"` : ''}>
      ${o.cmd.map(c=>`<img class="dvCmdCarta" data-cid="${c.id}" src="${imgCarta(c)}" alt="${esc(c.nome)}">`).join('')}
      <div class="dvCmdTxt"><h2 data-sem-traducao>${esc(nomeDeckCurto(o.d))}</h2>
        ${o.cmd.length ? `<span class="dvRot">${t(o.cmd.length > 1 ? 'Comandantes' : 'Comandante')}</span>${o.cmd.map((c, i)=>`<div class="dvCmdNome" data-sem-traducao>${esc(c.nome)} <small id="dvPreco${i}"></small></div>`).join('')}` : `<span class="dvRot">${t('Sem comandante marcado')}</span>`}</div>
      <div class="dvCabNum"><span class="dvRot">Commander</span><div class="dvTotal"><b>${total}</b> / 100 ${t('cartas')}</div>
        <div class="dvCi">${(ci.length ? ci : ['C']).map(k=>`<img src="https://svgs.scryfall.io/card-symbols/${k}.svg" alt="${k}">`).join('')}</div>
        <div class="dicaMenu">${t('{a} no deck · {b} na zona de comando', {a: total - nCmd, b: nCmd})}</div>
        <label class="dvBrk">Bracket<select id="dvBracket">${[1,2,3,4,5].map(b=>`<option value="${b}">${b} · ${t(DV_BRACKETS[b])}</option>`).join('')}</select></label>
        <div class="dicaMenu" id="dvBracketDica"></div></div>
    </div>
    <div id="dvConfere" class="dvConfere"></div>
    <div id="oResultado" class="oResultado oculto"></div>
    <div class="dvAbas" role="tablist">${[['geral','Visão geral'],['cartas','Cartas'],['mao','Mão de teste']].map(([k, n], i)=>`<button role="tab" data-aba="${k}" aria-selected="${!i}">${t(n)}</button>`).join('')}</div>
    <div class="dvAba" data-painel="geral"><div class="dvCols">
      <div class="dvCol"><section class="dvCx"><h3>${t('Análise')}</h3><div id="dvAnalise"></div></section>
        <section class="dvCx"><h3>${t('Terrenos por turno')}</h3><div id="dvTurnos"></div></section>
        <section class="dvCx"><h3>${t('Funções das cartas')}</h3><div id="dvFuncoes"></div></section></div>
      <div class="dvCol"><section class="dvCx"><h3>${t('Tipos e curva')}</h3><div id="dvTipos"></div></section>
        <section class="dvCx"><h3>${t('Números')}</h3><div id="dvNumeros"></div></section>
        <section class="dvCx"><h3>Bracket</h3><div id="dvBracketCx"></div></section>
        <details class="dvCx dvFichas"><summary>${t('Fichas')} <b id="tkConta"></b></summary>
          <div class="dicaMenu">${t('Fichas que as cartas deste deck podem criar. Clique numa para escolher a arte: todos na partida veem a arte que você escolher.')}</div>
          <div id="tkLista" class="tkLista"><div class="dicaMenu">${t('Procurando os tokens...')}</div></div></details></div>
    </div></div>
    <div class="dvAba oculto" data-painel="cartas"><div class="dvCx dvFaixaNum" id="dvFaixaNum"></div>
      <div class="dicaMenu">${t('Passe o mouse num nome para ver a carta.')}</div><div class="colunasCartas">${o.listaHtml}</div></div>
    <div class="dvAba oculto" data-painel="mao" id="dvMao"></div>`;
}

function dvContas(o, dadosProntos){
  const T = c => tiposCartas[c.nome] || {}, terras = o.resto.filter(c=>grupoDaCarta(c.nome) === 'Terrenos'), magias = o.resto.filter(c=>grupoDaCarta(c.nome) !== 'Terrenos');
  const N = dvSoma(o.resto), K = dvSoma(terras), nMag = dvSoma(magias), mv = c => T(c).mv || 0;
  const porTipo = DV_TIPOS.map(([nome, cor])=>({nome, cor, cartas: o.resto.filter(c=>grupoDaCarta(c.nome) === nome)})).map(g=>({...g, n: dvSoma(g.cartas)})).filter(g=>g.n);
  const curva = Array.from({length: 7}, (_, m)=>porTipo.filter(g=>g.nome !== 'Terrenos').map(g=>({nome: g.nome, cor: g.cor, n: dvSoma(g.cartas.filter(c=>Math.min(6, Math.floor(mv(c))) === m))})).filter(g=>g.n));
  // cores do deck: as do comandante; sem comandante, as dos custos
  const pips = {}; magias.forEach(c=>{ for (const k of ((T(c).mc||'').match(/[WUBRGC]/g)||[])) pips[k] = (pips[k]||0) + c.qtd; });
  let cores = DBX_ORDEM.filter(k=>o.cmd.some(c=>(T(c).ci||[]).includes(k)) || (!o.cmd.length && pips[k])); if (!cores.length) cores = ['C'];
  // fontes: terrenos, artefatos e criaturas que fazem mana; terreno que busca terreno conta para as cores que ele pode buscar
  const temDados = dadosProntos && o.resto.some(c=>dvDados.has(dvId(c)));
  const TERRA = {Plains:'W', Island:'U', Swamp:'B', Mountain:'R', Forest:'G'};
  const produz = c => {
    const x = dvDados.get(dvId(c)); if (!x || /Instant|Sorcery/.test(dvFrente(x.type_line))) return [];
    const p = x.produced_mana || (x.card_faces||[]).flatMap(f=>f.produced_mana||[]); if (p.length) return p;
    const txt = x.oracle_text || (x.card_faces||[]).map(f=>f.oracle_text||'').join(' ');
    if (!/Land/.test(x.type_line||'') || !/search your library/i.test(txt)) return [];
    const tipos = Object.keys(TERRA).filter(n=>new RegExp('\\b' + n + '\\b').test(txt)).map(n=>TERRA[n]);
    return tipos.length ? tipos : /basic land|land card/i.test(txt) ? cores : [];
  };
  const fontes = Object.fromEntries(cores.map(k=>[k, 0])); let nFontes = 0;
  if (temDados) o.resto.forEach(c=>{ const p = produz(c); if (cores.some(k=>p.includes(k))) nFontes += c.qtd; cores.forEach(k=>{ if (p.includes(k)) fontes[k] += c.qtd; }); });
  const rar = {}; o.cartas.forEach(c=>{ const x = dvDados.get(dvId(c)); if (x) rar[x.rarity] = (rar[x.rarity]||0) + c.qtd; });
  // funções (terrenos não entram)
  const func = {}, prontas = magias.every(c=>dvTemFunc(c.nome));
  if (prontas) DV_FUNCOES.forEach(f=>{ func[f.k] = magias.concat(f.nome ? [] : terras).filter(c=>((dvFunc[dvChave(c.nome)]||{}).f||[]).includes(f.k)); });
  return {N, K, nMag, terras, magias, porTipo, curva, pips, cores, fontes, nFontes, temDados, rar, func, prontas, mv,
    criaturas: dvSoma(o.resto.filter(c=>/Creature/.test(dvFrente(T(c).t)) && grupoDaCarta(c.nome) !== 'Terrenos')),
    media: nMag ? magias.reduce((s, c)=>s + mv(c)*c.qtd, 0) / nMag : 0};
}

const dvCarregando = (txt) => `<div class="dvEspera"><span class="odGira">⚖</span> ${txt}</div>`;
function dvAnalise(R, falhou){
  const it = [], add = (tom, tit, txt) => it.push(`<div class="dvItem ${tom}"><b>${tit}</b><span>${txt}</span></div>`);
  if (R.N < 7) return `<div class="dicaMenu">${t('O deck tem poucas cartas para analisar.')}</div>`;
  const n = k => dvSoma(R.func[k]), h = k => dvHiper(R.N, R.K, 7, k);
  if (R.prontas){
    // conta de Frank Karsten para decks de Commander: custo médio, menos o que o ramp e a compra baratos ajudam
    const baratas = dvSoma(R.magias.filter(c=>R.mv(c) <= 2 && (R.func.ramp.includes(c) || R.func.compra.includes(c))));
    const ideal = Math.round((31.42 + 3.13*R.media - 0.28*baratas) * R.N / 99), dif = R.K - ideal;
    if (dif <= -2) add('alerta', t('Poucos terrenos'), t('{a} terrenos; para o custo deste deck, o normal seria uns {b}. Mãos sem terreno vão ser comuns.', {a:R.K, b:ideal}));
    else if (dif >= 3) add('alerta', t('Muitos terrenos'), t('{a} terrenos; para o custo deste deck, uns {b} já bastam. Dá para trocar alguns por mágicas.', {a:R.K, b:ideal}));
    else add('bom', t('Terrenos'), t('{a} terrenos: na medida para o custo deste deck.', {a:R.K}));
  }
  const boa = h(2) + h(3) + h(4), pouca = h(0) + h(1);
  add(boa < .72 ? 'alerta' : 'bom', t('Mão inicial'), t('Com 7 cartas, {a} das mãos têm de 2 a 4 terrenos, e {b} têm 0 ou 1.', {a:dvPct(boa), b:dvPct(pouca)}));
  if (R.prontas){
    for (const [k, um, varios] of [['ramp','1 acelerador de mana','{a} aceleradores de mana'],['compra','1 carta de compra','{a} cartas de compra'],['remocao','1 carta de remoção','{a} cartas de remoção'],['limpa','1 carta de limpa-campo','{a} cartas de limpa-campo']]){
      const f = DV_FUNCOES.find(x=>x.k === k), q = n(k), qtd = q === 1 ? t(um) : t(varios, {a:q});
      add(q >= f.meta ? 'bom' : q < f.meta/2 ? 'alerta' : '', t(f.nome), qtd + (q >= f.meta ? t(': bem servido.') : q < f.meta/2 ? t(': é pouco, o normal é uns {a}.', {a:f.meta}) : t('; dá para chegar a {a}.', {a:f.meta})));
    }
    const rc = dvSoma(R.magias.filter(c=>R.func.ramp.includes(c) || R.func.compra.includes(c)));
    add('', t('Ramp ou compra na mão'), t('{a} das mãos iniciais trazem pelo menos uma carta de ramp ou compra.', {a:dvPct(1 - dvHiper(R.N, rc, 7, 0))}));
  } else it.push(falhou ? '' : `<div class="dvItem">${dvCarregando(t('O resto da análise aparece quando as funções das cartas chegarem.'))}</div>`);
  return it.join('');
}

function dvTiposHtml(R){
  if (!R.N) return `<div class="dicaMenu">${t('Deck vazio.')}</div>`;
  const max = Math.max(1, ...R.curva.map(l=>l.reduce((n, g)=>n + g.n, 0))), ALT = 124;
  const dica = (n, nome, extra) => `data-dica="${esc(n + '|' + nome + (extra ? '|' + extra : ''))}"`;
  return `<div class="dvBarraTipos">${R.porTipo.map(g=>{ const p = g.n / R.N; return `<div tabindex="0" style="flex:${g.n};background:${g.cor}" ${dica(g.n, t(g.nome), dvPct(p))}>${p >= .07 ? dvPct(p) : ''}</div>`; }).join('')}</div>
    <div class="dvLeg">${R.porTipo.map(g=>`<span><i style="background:${g.cor}"></i>${t(g.nome)} <b>${g.n}</b></span>`).join('')}</div>
    <h4>${t('Curva de mana por tipo')} <small>${t('sem terrenos')}</small></h4>
    <div class="dvCurva">${R.curva.map((l, m)=>{ const tot = l.reduce((n, g)=>n + g.n, 0);
      return `<div class="dvColuna"><span class="dvQ">${tot || '–'}</span><div class="dvPilha">${l.slice().reverse().map(g=>`<div tabindex="0" style="height:${g.n/max*ALT}px;background:${g.cor}" ${dica(g.n, t(g.nome), t('custo {a}', {a: m === 6 ? '6+' : m}))}></div>`).join('')}</div><span class="dvMv">${m === 6 ? '6+' : m}</span></div>`; }).join('')}</div>
    <details class="dvTab"><summary>${t('Ver em tabela')}</summary><table><tr><th>${t('Custo')}</th>${R.porTipo.filter(g=>g.nome !== 'Terrenos').map(g=>`<th>${t(g.nome)}</th>`).join('')}</tr>
      ${R.curva.map((l, m)=>`<tr><td>${m === 6 ? '6+' : m}</td>${R.porTipo.filter(g=>g.nome !== 'Terrenos').map(g=>`<td>${(l.find(x=>x.nome === g.nome)||{n:0}).n}</td>`).join('')}</tr>`).join('')}</table></details>`;
}

function dvCoresHtml(R, falhou){
  const totPip = R.cores.reduce((n, k)=>n + (R.pips[k]||0), 0), max = Math.max(.01, ...R.cores.flatMap(k=>[(R.pips[k]||0)/(totPip||1), R.nFontes ? R.fontes[k]/R.nFontes : 0]));
  const cel = (n, tot) => `<td><b>${n}</b> <small>${tot ? dvPct(n/tot) : ''}</small></td>`;
  return `<table class="dvCores"><tr><th></th><th><i class="sim"></i>${t('Símbolos')}</th><th><i class="fon"></i>${t('Fontes')} ${R.temDados ? `<small>${t('({a} no deck)', {a:R.nFontes})}</small>` : ''}</th><th></th></tr>
    ${R.cores.map(k=>{ const s = totPip ? (R.pips[k]||0)/totPip : 0, f = R.nFontes ? R.fontes[k]/R.nFontes : 0;
      return `<tr><td><img src="https://svgs.scryfall.io/card-symbols/${k}.svg" alt="${k}"></td>${cel(R.pips[k]||0, totPip)}${R.temDados ? cel(R.fontes[k], R.nFontes) : `<td>${falhou ? '–' : '...'}</td>`}<td class="dvPar"><i class="sim" style="width:${s/max*56}px"></i><i class="fon" style="width:${f/max*56}px"></i></td></tr>`; }).join('')}</table>`;
}
const dvContagem = R => `<div class="dvConta"><div><b>${R.criaturas}</b> ${t('criaturas')}</div><div><b>${R.nMag - R.criaturas}</b> ${t('outras mágicas')}</div><div><b>${R.K}</b> ${t('terrenos')}</div></div>`;
const dvMedia = R => `<div class="dvMedia"><span>${t('Custo médio')}</span><b>${R.nMag ? dvNum(R.media, 1) : '–'}</b><small>${t('Sem terrenos')}</small></div>`;
function dvNumerosHtml(R, falhou){
  const RAR = [['mythic','Míticas'],['rare','Raras'],['uncommon','Incomuns'],['common','Comuns'],['special','Especiais'],['bonus','Bônus']];
  return `<div class="dvLinha">${dvContagem(R)}${dvMedia(R)}</div>${dvCoresHtml(R, falhou)}
    ${R.temDados ? `<div class="dvRar">${RAR.filter(([k])=>R.rar[k]).map(([k, n])=>`<span class="r-${k}"><b>${R.rar[k]}</b> ${t(n)}</span>`).join('')}</div>` : ''}`;
}
function dvFaixaHtml(R, falhou){
  const tot = R.curva.map(l=>l.reduce((n, g)=>n + g.n, 0)), max = Math.max(1, ...tot);
  return `${dvContagem(R)}<div class="dvMini" title="${t('Curva de mana (sem terrenos)')}">${tot.map((q, m)=>`<div><span>${q || '–'}</span><i style="height:${Math.max(2, q/max*52)}px"></i><span>${m === 6 ? '6+' : m}</span></div>`).join('')}</div>${dvMedia(R)}${dvCoresHtml(R, falhou)}`;
}

function dvTurnosHtml(R){
  if (R.N < 14) return `<div class="dicaMenu">${t('O deck tem poucas cartas para analisar.')}</div>`;
  const s = [{nome:'Jogando primeiro', cor:'#338ced', v: dvTerrenosPorTurno(R.N, R.K, false)}, {nome:'Jogando depois', cor:'#e76624', tr:'6 4', v: dvTerrenosPorTurno(R.N, R.K, true)}];
  const L = 560, A = 236, e = 46, d = 14, c = 10, b = 26, X = i => e + (L-e-d)*i/6, Y = p => c + (A-c-b)*(1-p);
  return `<p>${t('No turno 4, {a} das partidas jogando primeiro têm os 4 terrenos ({b} jogando depois).', {a:dvPct(s[0].v[3]), b:dvPct(s[1].v[3])})}</p>
    <div class="dvLeg linhas">${s.map(x=>`<span><svg width="20" height="6"><line x1="0" y1="3" x2="20" y2="3" stroke="${x.cor}" stroke-width="2" ${x.tr?`stroke-dasharray="${x.tr}"`:''}/></svg>${t(x.nome)}</span>`).join('')}</div>
    <svg class="dvLinhas" viewBox="0 0 ${L} ${A}" role="img" aria-label="${t('Terrenos por turno')}">
      ${[0,.25,.5,.75,1].map(p=>`<line x1="${e}" x2="${L-d}" y1="${Y(p)}" y2="${Y(p)}" class="gr"/><text x="${e-8}" y="${Y(p)+4}" text-anchor="end">${p*100}%</text>`).join('')}
      ${s[0].v.map((_, i)=>`<text x="${X(i)}" y="${A-6}" text-anchor="middle">${i+1}</text>`).join('')}<text x="2" y="${A-6}">${t('Turno')}</text>
      <line class="mira" y1="${c}" y2="${A-b}" x1="-9" x2="-9"/>
      ${s.map(x=>`<polyline fill="none" stroke="${x.cor}" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" ${x.tr?`stroke-dasharray="${x.tr}"`:''} points="${x.v.map((p, i)=>X(i)+','+Y(p)).join(' ')}"/>${x.v.map((p, i)=>`<circle cx="${X(i)}" cy="${Y(p)}" r="4.5" fill="${x.cor}"/>`).join('')}`).join('')}
      ${s[0].v.map((_, i)=>`<rect class="alvo" tabindex="0" x="${X(i)-(L-e-d)/12}" y="0" width="${(L-e-d)/6}" height="${A}" data-x="${X(i)}" data-dica="${esc([t('Turno {a}', {a:i+1}), '', ...s.map(x=>dvPct(x.v[i]) + '~' + t(x.nome) + '~' + x.cor)].join('|'))}"/>`).join('')}
    </svg>
    <div class="dicaMenu">${t('Chance de ter terreno para baixar um em cada turno, até o turno marcado, sem mulligan. Quem joga primeiro não compra no primeiro turno.')}</div>
    <details class="dvTab"><summary>${t('Ver em tabela')}</summary><table><tr><th>${t('Turno')}</th>${s.map(x=>`<th>${t(x.nome)}</th>`).join('')}</tr>${s[0].v.map((_, i)=>`<tr><td>${i+1}</td>${s.map(x=>`<td>${dvPct(x.v[i])}</td>`).join('')}</tr>`).join('')}</table></details>`;
}

function dvFuncoesHtml(R, aberta){
  const metas = DV_FUNCOES.filter(f=>f.meta), n = f => dvSoma(R.func[f.k]), max = Math.max(15, ...metas.map(n));
  return `<div class="dvMetas">${metas.map(f=>`<span>${t(f.nome)}</span><div class="dvMeta"><i style="width:${n(f)/max*100}%"></i><u style="left:${f.meta/max*100}%"></u></div><span class="dvDe">${t('{a} de {b}', {a:`<b>${n(f)}</b>`, b:f.meta})}</span>`).join('')}</div>
    <div class="dicaMenu dvTraco">${t('O traço marca o que um deck de Commander costuma ter.')}</div>
    <div class="dvCats">${DV_FUNCOES.filter(f=>f.nome && n(f)).map(f=>`<div class="dvCat ${aberta === f.k ? 'on' : ''}"><button data-func="${f.k}" aria-expanded="${aberta === f.k}"><b>${n(f)}</b> ${t(f.nome)}</button>
      ${aberta === f.k ? `<div class="dvCatLista" data-sem-traducao>${R.func[f.k].slice().sort((a, b)=>a.nome.localeCompare(b.nome)).map(c=>`<span data-cid="${c.id}">${c.qtd > 1 ? c.qtd + '× ' : ''}${esc(c.nome)}</span>`).join('')}</div>` : ''}</div>`).join('')}</div>
    <div class="dicaMenu">${t('Pelas etiquetas de função da comunidade do Scryfall (Tagger). Terrenos não entram. Clique numa categoria para ver as cartas.')}</div>`;
}

// o que as cartas pedem: Game Changers, combos de duas cartas e destruição de terrenos em massa
function dvBracketMin(o, R, combos){
  const gc = o.cartas.filter(c=>(dvDados.get(dvId(c))||{}).game_changer), mld = R.func.mld || [], duas = combos || [];
  return {gc, mld, duas, turnos: R.func.turno || [], min: mld.length || gc.length > 3 ? 4 : gc.length || duas.length ? 3 : 1};
}

function dvConferir(o){
  const total = dvSoma(o.cartas), semX = o.cartas.filter(c=>naoTemXmage(c.nome)), nomes = l => l.map(c=>esc(c.nome)).join(', '), av = [];
  const ids = new Set(o.cmd.flatMap(c=>(tiposCartas[c.nome]||{}).ci||[]));
  const soma = new Map(); o.cartas.forEach(c=>soma.set(c.nome, (soma.get(c.nome)||0) + c.qtd));
  const fora = o.cmd.length ? o.resto.filter(c=>((tiposCartas[c.nome]||{}).ci||[]).some(x=>!ids.has(x))) : [];
  const rep = o.resto.filter(c=>soma.get(c.nome) > (BASICOS.test(c.nome) ? Infinity : (MULTIPLAS[c.nome] || 1)));
  const banidas = o.cartas.filter(c=>((dvDados.get(dvId(c))||{}).legalities||{}).commander === 'banned');
  if (semX.length) av.push(t('Ainda não existem no XMage e não entram na partida: {a}.', {a:nomes(semX)}));
  if (!o.cmd.length) av.push(t('Falta marcar o comandante.'));
  if (total !== 100) av.push(total === 99 ? t('Falta 1 carta para 100.') : total === 101 ? t('Sobra 1 carta além das 100.') : total < 100 ? t('Faltam {a} cartas para 100.', {a:100-total}) : t('Sobram {a} cartas além das 100.', {a:total-100}));
  if (fora.length) av.push(t('Fora das cores do comandante: {a}.', {a:nomes(fora)}));
  if (rep.length) av.push(t('O Commander só permite 1 cópia: {a}.', {a:nomes(rep)}));
  if (banidas.length) av.push(t('Banidas no Commander: {a}.', {a:nomes(banidas)}));
  return av;
}

// ---------------- mão de teste ----------------
function dvMaoDeTeste(o, box, ligarZoom){
  const baralho = o.cartas.filter(c=>!c.comandante).flatMap(c=>Array(c.qtd).fill(c));
  let mao = [], grim = [], mull = 0, devolver = 0;
  const embaralhar = ()=>{ grim = baralho.slice(); for (let i = grim.length - 1; i > 0; i--){ const j = Math.floor(Math.random()*(i+1)); [grim[i], grim[j]] = [grim[j], grim[i]]; } mao = grim.splice(0, 7); };
  const desenhar = ()=>{
    const ter = mao.filter(c=>grupoDaCarta(c.nome) === 'Terrenos').length;
    box.innerHTML = `<div class="dvMaoTopo"><button class="pri" data-m="nova">${t('Nova mão')}</button><button data-m="mull">Mulligan</button><button data-m="comprar" ${devolver || !grim.length ? 'disabled' : ''}>${t('Comprar')}</button>
        <span>${mao.length === 1 ? t('1 carta na mão') : t('{a} cartas na mão', {a:mao.length})}, ${ter === 1 ? t('1 terreno') : t('{a} terrenos', {a:ter})}.</span></div>
      ${mull ? `<div class="dvMull">${devolver ? (devolver === 1 ? t('Mulligan {a}: clique em 1 carta para pôr no fundo do grimório.', {a:mull}) : t('Mulligan {a}: clique em {b} cartas para pôr no fundo do grimório.', {a:mull, b:devolver})) : mull === 1 ? t('Primeiro mulligan: é grátis no Commander, fique com as 7.') : t('Mulligan {a} feito.', {a:mull})}</div>` : ''}
      <div class="dvMaoCartas ${devolver ? 'devolve' : ''}">${mao.map((c, i)=>`<img data-i="${i}" data-cid="${c.id}" src="${imgCarta(c)}" alt="${esc(c.nome)}">`).join('')}</div>
      <div class="dicaMenu">${t('{a} cartas no grimório. A zona de comando fica fora do sorteio.', {a:grim.length})}</div>`;
    box.querySelector('[data-m=nova]').onclick = ()=>{ mull = devolver = 0; embaralhar(); desenhar(); };
    box.querySelector('[data-m=mull]').onclick = ()=>{ mull++; devolver = Math.min(7, mull - 1); embaralhar(); desenhar(); };
    box.querySelector('[data-m=comprar]').onclick = ()=>{ if (grim.length) mao.push(grim.shift()); desenhar(); };
    if (devolver) box.querySelectorAll('.dvMaoCartas img').forEach(el=>el.onclick = ()=>{ esconderHover(); grim.push(mao.splice(+el.dataset.i, 1)[0]); devolver--; desenhar(); });
    ligarZoom(box);
  };
  embaralhar(); desenhar();
}

// dica dos gráficos: "valor|nome|extra" ou, na linha, "título||valor~nome~cor|..."
function dvDicas(raiz){
  const cx = document.createElement('div'); cx.className = 'dvDica oculto'; raiz.appendChild(cx);
  const mostrar = el => {
    const p = el.dataset.dica.split('|'); cx.textContent = '';
    const por = (tag, txt, pai = cx)=>{ const x = document.createElement(tag); x.textContent = txt; pai.appendChild(x); return x; };
    if (p[1] === ''){ por('span', p[0]); p.slice(2).forEach(l=>{ const [v, n, cor] = l.split('~'), ln = por('div', ''); por('i', '', ln).style.background = cor; por('b', v, ln); por('span', n, ln); }); }
    else { por('b', p[0]); por('span', p[1] + (p[2] ? ' · ' + p[2] : '')); }
    cx.classList.remove('oculto');
    const r = el.getBoundingClientRect(), l = cx.offsetWidth, a = cx.offsetHeight;
    cx.style.left = Math.max(6, Math.min(innerWidth - l - 6, r.left + r.width/2 - l/2)) + 'px'; cx.style.top = (r.top - a - 8 < 6 ? r.bottom + 8 : r.top - a - 8) + 'px';
    const mira = el.closest('svg') && el.closest('svg').querySelector('.mira'); if (mira){ mira.setAttribute('x1', el.dataset.x); mira.setAttribute('x2', el.dataset.x); }
  };
  const some = ev => { cx.classList.add('oculto'); const s = ev.target.closest && ev.target.closest('svg'), m = s && s.querySelector('.mira'); if (m){ m.setAttribute('x1', -9); m.setAttribute('x2', -9); } };
  const alvo = ev => ev.target.closest && ev.target.closest('[data-dica]');
  for (const e of ['mouseover','focusin']) raiz.addEventListener(e, ev=>{ const a = alvo(ev); if (a) mostrar(a); });
  for (const e of ['mouseout','focusout']) raiz.addEventListener(e, ev=>{ if (alvo(ev)) some(ev); });
  raiz.addEventListener('scroll', ()=>cx.classList.add('oculto'), true);
}

// liga tudo depois que o HTML está na tela
function dvLigar(o, raiz){
  dvLerFuncoes();
  const $r = s => raiz.querySelector(s), naTela = () => raiz.isConnected;
  const ligarZoom = el => el.querySelectorAll('[data-cid]').forEach(x=>{ x.onmouseenter = ev=>{ mostrarPreview(x.dataset.cid); posicionarHover(ev); }; x.onmouseleave = esconderHover; });
  let combos = null, combosFalhou = false, dadosFalhou = false, funcFalhou = false, dadosProntos = false, aberta = null, prog = '';
  let escolhas = {}; try { escolhas = JSON.parse(localGet('bracketsDecks') || '{}'); } catch(e){}

  const desenharFuncoes = R => {
    const cx = $r('#dvFuncoes');
    if (R.prontas) cx.innerHTML = dvFuncoesHtml(R, aberta);
    else if (funcFalhou) cx.innerHTML = `<div class="dicaMenu">${t('Não consegui buscar as funções das cartas agora (sem internet?).')}</div><button class="peq" id="dvDeNovo">${t('Tentar de novo')}</button>`;
    else { cx.innerHTML = dvCarregando(`${t('Procurando a função de cada carta no Scryfall. Só demora na primeira vez.')} <span id="dvProg">${prog}</span>`); return; }
    cx.querySelectorAll('[data-func]').forEach(b=>b.onclick = ()=>{ aberta = aberta === b.dataset.func ? null : b.dataset.func; esconderHover(); desenharFuncoes(R); });
    const dn = cx.querySelector('#dvDeNovo'); if (dn) dn.onclick = ()=>{ funcFalhou = false; desenhar(); buscarFuncoes(); };
    ligarZoom(cx);
  };
  const desenharBracket = R => {
    const pronto = dadosProntos && R.prontas && (combos || combosFalhou), M = dvBracketMin(o, R, combos), sel = $r('#dvBracket');
    const salvo = +escolhas[o.arq] || 0, atual = salvo || Math.max(2, M.min), nomes = l => l.map(c=>esc(c.nome)).join(', '), abaixo = atual < M.min;
    if (document.activeElement !== sel) sel.value = atual;
    const porque = [M.gc.length ? `<b>Game Changers (${M.gc.length}):</b> ${nomes(M.gc)}` : '', M.duas.length ? `<b>${t('Combos de duas cartas')} (${M.duas.length}):</b> ${M.duas.slice(0, 6).map(p=>esc(p.join(' + '))).join('; ')}${M.duas.length > 6 ? '...' : ''}` : '',
      M.mld.length ? `<b>${t('Destruição de terrenos em massa')}:</b> ${nomes(M.mld)}` : '', M.turnos.length ? `<b>${t('Turnos extras')}:</b> ${nomes(M.turnos)}` : ''].filter(Boolean);
    const falta = [dadosFalhou ? 'Game Changers' : '', combosFalhou ? t('combos') : '', funcFalhou ? t('destruição de terrenos') : ''].filter(Boolean);
    const parecer = abaixo ? `<div class="dvAviso">⚠ ${t('As cartas pedem pelo menos o bracket {a}.', {a:M.min})}</div>` : '';
    const nada = porque.length || falta.length ? '' : pronto ? t('Nenhuma carta que pese no bracket: sem Game Changers, combos de duas cartas ou destruição de terrenos em massa.') : '';
    $r('#dvBracketDica').innerHTML = `${t(DV_BRACKET_TXT[atual])}${pronto && !falta.length && !abaixo ? ' ' + t('Nada nas cartas pede um bracket mais alto.') : ''}${parecer}`;
    $r('#dvBracketCx').innerHTML = `<div class="dvBrkNome"><b>Bracket ${atual}</b> · ${t(DV_BRACKETS[atual])}</div>${parecer}${porque.map(p=>`<p>${p}</p>`).join('')}${nada ? `<p>${nada}</p>` : ''}
      ${falta.length ? `<p>${t('Não consegui conferir agora: {a}.', {a:falta.join(', ')})}</p>` : pronto ? '' : dvCarregando(t('Conferindo as cartas...'))}
      <div class="dicaMenu">${t('Combos pelo Commander Spellbook. O bracket é uma estimativa: combine com a mesa.')}</div>`;
  };
  const desenharConfere = ()=>{
    const av = dvConferir(o);
    $r('#dvConfere').innerHTML = av.length ? av.map(a=>`<div class="dvAviso">⚠ ${a}</div>`).join('') : `<div class="dvOk">✓ ${t('Deck pronto para jogar')}</div><div class="dicaMenu">${t('100 cartas, cores e cópias conferidas, e todas existem no XMage.')}</div>`;
  };
  const desenhar = ()=>{
    if (!naTela()) return;
    const R = dvContas(o, dadosProntos);
    $r('#dvAnalise').innerHTML = dvAnalise(R, funcFalhou);
    $r('#dvNumeros').innerHTML = dvNumerosHtml(R, dadosFalhou); $r('#dvFaixaNum').innerHTML = dvFaixaHtml(R, dadosFalhou);
    desenharFuncoes(R); desenharBracket(R); desenharConfere();
    o.cmd.forEach((c, i)=>{ const p = ((dvDados.get(dvId(c))||{}).prices||{}), v = p.usd || p.usd_foil, el = $r('#dvPreco' + i); if (v && el) el.textContent = 'US$ ' + dvNum(+v, 2); });
  };
  const R0 = dvContas(o);
  $r('#dvTipos').innerHTML = dvTiposHtml(R0); $r('#dvTurnos').innerHTML = dvTurnosHtml(R0);
  desenhar(); dvDicas(raiz); ligarZoom(raiz);

  $r('#dvBracket').onchange = ev=>{ escolhas[o.arq] = +ev.target.value; localSet('bracketsDecks', JSON.stringify(escolhas)); ev.target.blur(); desenharBracket(dvContas(o, dadosProntos)); };
  let temMao = false;
  raiz.querySelectorAll('[data-aba]').forEach(b=>b.onclick = ()=>{
    raiz.querySelectorAll('[data-aba]').forEach(x=>x.setAttribute('aria-selected', x === b));
    raiz.querySelectorAll('[data-painel]').forEach(p=>p.classList.toggle('oculto', p.dataset.painel !== b.dataset.aba));
    esconderHover();
    if (b.dataset.aba === 'mao' && !temMao){ temMao = true; dvMaoDeTeste(o, $r('#dvMao'), ligarZoom); }
  });

  const buscarFuncoes = ()=>dvBuscarFuncoes(o.arq, o.resto.map(c=>c.nome), (f, n)=>{ prog = `${f} / ${n}`; const p = naTela() && $r('#dvProg'); if (p) p.textContent = prog; })
    .catch(()=>{ funcFalhou = true; }).then(desenhar);
  checarXmage(o.cartas.map(c=>c.nome), ()=>{ if (naTela()) desenharConfere(); });
  dvBuscarCombos(o.cmd, o.resto).then(c=>{ combos = c; }).catch(()=>{ combosFalhou = true; }).then(desenhar);
  dvBuscarDados(o.cartas).catch(()=>{ dadosFalhou = true; }).then(()=>{ dadosProntos = true; desenhar(); if (naTela()) carregarTokensDeck(o.arq, o.cartas); buscarFuncoes(); });
}

// ---------------- exportar: .txt, .dck ou área de transferência ----------------
function dvBaixar(nome, texto){
  const a = document.createElement('a'), url = URL.createObjectURL(new Blob([texto], {type:'application/octet-stream'}));
  a.href = url; a.download = nome; document.body.appendChild(a); a.click(); a.remove(); setTimeout(()=>URL.revokeObjectURL(url), 10000);
}
async function dvCopiar(texto){
  try { await navigator.clipboard.writeText(texto); return true; } catch(e){}
  // sem permissão (ou site sem https): o jeito antigo, por uma caixa de texto escondida
  const a = document.createElement('textarea'); a.value = texto; a.style.cssText = 'position:fixed;opacity:0'; document.body.appendChild(a); a.select();
  let ok = false; try { ok = document.execCommand('copy'); } catch(e){} a.remove(); return ok;
}
function dvLigarExportar(arq, cx){
  const bt = cx.querySelector('#mExportar'), menu = bt.nextElementSibling;
  bt.onclick = ev=>{ ev.stopPropagation(); const abrir = menu.classList.contains('oculto'); cx.querySelectorAll('.oMenuLista').forEach(m=>m.classList.add('oculto')); menu.classList.toggle('oculto', !abrir); };
  cx.addEventListener('click', ()=>menu.classList.add('oculto'));
  menu.querySelectorAll('[data-x]').forEach(b=>b.onclick = async ev=>{
    ev.stopPropagation(); menu.classList.add('oculto');
    let r; try { r = await (await fetch('/api/deck/exportar?arquivo=' + encodeURIComponent(arq))).json(); } catch(e){ r = {erro: t('sem resposta')}; }
    if (!r || r.erro || !r.txt){ avisoLocal(r && r.erro ? t('Não deu para exportar: {a}', {a: r.erro}) : t('Este deck está vazio.')); return; }
    if (b.dataset.x === 'copiar'){ avisoLocal(await dvCopiar(r.txt) ? t('Lista copiada.') : t('O navegador não deixou copiar. Use Baixar .txt.')); return; }
    const nome = r.arquivo + '.' + b.dataset.x;
    dvBaixar(nome, r[b.dataset.x]);
    avisoLocal(t('Baixando {a}', {a: nome}));
    if (b.dataset.x === 'dck' && r.faltam.length) avisoLocal(t('O XMage não tem e vai ignorar: {a}', {a: r.faltam.join(', ')}));
  });
}
