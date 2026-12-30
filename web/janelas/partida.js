// Liga as janelas novas (janelas.js e paineis.js) à partida: lê o pedido do motor, abre a janela certa e devolve a resposta.
// Só troca o desenho: quem conversa com o motor continua sendo a página (responder, post, desenharPrompt...). Se algo aqui falhar, a janela antiga abre no lugar.
// Com ?antigo=1 ou na bancada das lutas (?luta=) não faz nada.
(()=>{
  if (/[?&](antigo|luta)=/.test(location.search)) return;
  const html = document.documentElement, q = s=>document.querySelector(s), en = ()=>window.LINGUA === 'en', T = (p,e)=>en() ? e : p;
  html.classList.add('jnv');

  // ---------------- o que as janelas pegam emprestado da página
  let ctx = null; const sons = new Map(), ultimo = {};
  async function som(n, v=.4){
    if (cfgApp.somUi === false || !cfgApp.volFx) return; const ag = performance.now(); if (ag-(ultimo[n]||0) < 45) return; ultimo[n] = ag;
    try { ctx = ctx || new AudioContext(); if (ctx.state === 'suspended') await ctx.resume(); if (!sons.has(n)) sons.set(n, fetch(`client/sons/${n}.ogg`).then(r=>r.ok ? r.arrayBuffer() : Promise.reject(new Error(r.status))).then(b=>ctx.decodeAudioData(b)).catch(()=>null)); const b = await sons.get(n); if (!b) return; const s = ctx.createBufferSource(), g = ctx.createGain(); s.buffer = b; g.gain.value = v*Math.min(1, cfgApp.volFx/100); s.connect(g).connect(ctx.destination); s.start(); } catch(e){}
  }
  const simbolo = s=>s.replace(/\{this\}/gi, T('esta carta','this card')).replace(/\{([WUBRGCXYZTQSEP0-9]{1,2}(?:\/[WUBRGCP2])?|∞|½)\}/gi, (m,x)=>`<img alt="${m}" src="https://svgs.scryfall.io/card-symbols/${x.replace('/','').toUpperCase()}.svg">`);
  const H = {t:T, simb:simbolo, som, limpo:()=>cfgApp.visual === 'limpo', parado:()=>!!cfgApp.reduzir,
    img:(c,v)=>{ const u = imgCarta(c, v); return u.startsWith('/img?') ? u+(c.ficha ? '&f=1' : '')+(c.arteEscolhida ? '&a=1' : '') : u; },
    mesa(){ fechaDec(); desenharPrompt(); }, abriu(){ esconderHover(); }, casa:n=>q(n === 'canto' ? '#centro' : '#lateral')};
  const J = Janelas(H), P = Paineis(H, J);
  // os sons de passar e clicar da página não se somam aos das janelas
  let mudo = false; const dentro = ev=>{ mudo = !!(ev.target.closest && ev.target.closest('.jn,.ct,.hs,.hsM')); }; addEventListener('pointerover', dentro, true); addEventListener('pointerdown', dentro, true);
  const tocar0 = Sons.tocar; Sons.tocar = (n, a)=>{ if (!(mudo && (n === 'hover' || n === 'clique'))) tocar0(n, a); };

  // ---------------- textos e cartas
  const limpa = s=>semHtml(String(s||'').replace(/<br\s*\/?>/gi,' ')).replace(/\s*\[[0-9a-f]{3,4}\]/g,'').replace(/\s+/g,' ').trim(), curto = n=>String(n||'').replace(/^Chefe · /,'').replace(/^(IA|Bot) \d+ · /,'');
  const deNome = n=>{ const l = n ? [...cacheCartas.values()].filter(c=>c.nome === n) : []; return l.find(c=>c.set) || l[0] || null; };
  // a carta que fez o pedido: vem marcada no texto do motor, com o número dela na partida
  function fonte(p){
    for (const h of [(p.opcoes||{}).secondMessage, p.sub, p.msg]){ if (!h) continue; const s = String(h), id = (s.match(/object_id=['"]([0-9a-f-]{36})/i)||[])[1], c = id && cacheCartas.get(id); if (c && c.nome && c.nome !== 'Ability') return c; const nm = semHtml((s.match(/object_id=[^>]*>([^<]+)</i)||[])[1]||'').trim(); if (nm) return deNome(nm) || {nome:nm, set:'', num:''}; }
    return null;
  }
  const resolvendo = ()=>{ const c = (E.jogo.pilha||[])[0]; return c && c.nome && c.nome !== 'Ability' ? c : null; };
  const clicada = ()=>{ const c = ultimoClique && Date.now()-ultimoClique.t < 20000 && cacheCartas.get(ultimoClique.id); return c && c.nome ? c : null; };
  // títulos que o motor monta na hora: "Select a creature card", "Select targets to divide 2 damage"
  function tituloAlvo(s){ const x = limpa(s); if (en()) return x; let m = x.match(/^Select targets? to (divide|distribute) (\d+) (damage|.+? counters?)$/i); if (m) return `Escolha os alvos para dividir ${m[2]} ${/damage/i.test(m[3]) ? 'de dano' : 'marcadores'}`; m = x.match(/^(?:Select|Choose) ((?:an? |up to |one |two |three |\d+ )*)(.+?\bcards?)$/i); const n = m && nomeCarta(m[2]); if (n){ const k = (m[1].match(/\b(two|three|\d+)\b/i)||[])[1], q = {two:2,three:3}[k] || k; return `Escolha ${/up to/i.test(m[1]) ? 'até ' : ''}${q && q != 1 ? q+' cartas'+(n === 'uma carta' ? '' : ': '+n) : n === 'uma carta' ? n : 'uma carta: '+n}`; } return frase(s); }
  const PT = [[/^Choose (?:a )?color\.?$/i,'Escolha uma cor'],[/^Choose a basic land type\.?$/i,'Escolha um tipo de terreno básico'],[/^Choose a land type\.?$/i,'Escolha um tipo de terreno'],[/^Choose a card type\.?$/i,'Escolha um tipo de carta'],[/^Choose a planeswalker type\.?$/i,'Escolha um tipo de planeswalker'],[/^Choose protection from\.?$/i,'Proteção contra o quê?'],[/^Choose left or right\.?$/i,'Esquerda ou direita?'],[/^Choose (?:an? )?(?:option|one)\.?$/i,'Escolha uma opção'],[/^Choose a number\.?$/i,'Escolha um número'],[/^Choose an opponent\.?$/i,'Escolha um oponente'],[/^Choose a player\.?$/i,'Escolha um jogador']];
  const frase = s=>{ const l = limpa(s), a = !en() && PT.find(([re])=>re.test(l)); if (a) return a[1]; const x = tr(l).replace(/^Escolha: (?=qualquer|um |uma |até |outr|dois|duas|três)/,'Escolha '); return x.charAt(0).toUpperCase()+x.slice(1); };

  // ---------------- abrir e fechar. "dec" = a janela que espera uma resposta do jogo (cemitério e engrenagem são livres: ficam abertas enquanto o jogo anda)
  let dec = null, cfgAberta = false, pendente = false, zv = null;
  const fechaDec = ()=>{ const a = J.usa.agora(); if (dec && a && a.el === dec.el) J.fecha(); dec = null; };
  function decide(fn){ if (cfgAberta && J.aberta){ pendente = true; return; } const seq = E.prompt.seq; fn(); const a = J.usa.agora(); dec = a && !a.livre ? {el:a.el, seq} : null; }
  const fechar0 = window.fecharModal; window.fecharModal = f=>{ fechaDec(); return fechar0(f); };

  // várias cartas de uma vez: a pessoa marca tudo na janela e a Mesa entrega uma a uma, conferindo cada passo com o que o motor diz que já está escolhido
  let fila = null; const semConta = p=>semHtml(p.msg||'').replace(/\s*\(selected[^)]*\)/i,'').trim();
  const podeDe = p=>{ const o = p.opcoes||{}; return (p.alvos||[]).length ? p.alvos : o.possibleTargets || ('chosenTargets' in o ? [] : (p.cartas||[]).map(c=>c.id)); };
  function seguirFila(p){
    const f = fila; if (!f) return false; const tem = new Set((p.opcoes||{}).chosenTargets||[]);
    if (p.tipo !== 'target' || semConta(p) !== f.chave || (f.foi && !tem.size) || f.passos-- < 0){ fila = null; return false; }
    const tira = [...tem].find(id=>!f.quer.includes(id)), falta = f.quer.find(id=>!tem.has(id));
    if (tira){ responder('uuid', tira); return true; }
    if (falta){ if (!podeDe(p).includes(falta)){ fila = null; return false; } f.foi = true; responder('uuid', falta); return true; }
    fila = null; responder('bool', false); return true;
  }

  // ---------------- cartas numa janela: procurar no baralho, descartar, vidência...
  function acao(m, biblioteca){
    const s = m.toLowerCase(), a = (titulo, verbo, nada, dica)=>({titulo, verbo, nada, dica});
    if (/scry/.test(s) && /bottom/.test(s)) return a(T('O que vai para o fundo do baralho?','What goes to the bottom of your library?'), T('Pôr no fundo','Put on the bottom'), T('Deixar tudo no topo','Keep all on top'), T('O que você não escolher fica no topo.','Whatever you don’t pick stays on top.'));
    if (/surveil/.test(s) || (/graveyard/.test(s) && /library/.test(s))) return a(T('O que vai para o cemitério?','What goes to the graveyard?'), T('Mandar ao cemitério','Put in graveyard'), T('Deixar tudo no topo','Keep all on top'), T('O que você não escolher fica no topo.','Whatever you don’t pick stays on top.'));
    if (/bottom/.test(s)) return a(T('O que vai para o fundo do baralho?','What goes to the bottom of the library?'), T('Pôr no fundo','Put on the bottom'), T('Nenhuma','None'));
    if (/top of/.test(s)) return a(T('O que vai para o topo do baralho?','What goes on top of the library?'), T('Pôr no topo','Put on top'), T('Nenhuma','None'));
    if (/discard/.test(s)) return a(T('Escolha o que descartar','Choose what to discard'), T('Descartar','Discard'), T('Não descartar','Don’t discard'));
    if (/sacrifice/.test(s)) return a(T('Escolha o que sacrificar','Choose what to sacrifice'), T('Sacrificar','Sacrifice'), T('Não sacrificar','Don’t sacrifice'));
    if (/exile/.test(s)) return a(T('Escolha o que exilar','Choose what to exile'), T('Exilar','Exile'), T('Não exilar','Don’t exile'));
    if (/hand/.test(s)) return a(T('O que vai para a sua mão?','What goes to your hand?'), T('Pôr na mão','Put in hand'), T('Nenhuma','None'));
    if (/battlefield/.test(s)) return a(T('O que entra no campo?','What enters the battlefield?'), T('Pôr no campo','Put onto the battlefield'), T('Nenhuma','None'));
    return a('', biblioteca ? T('Pegar','Take') : T('Escolher','Choose'), biblioteca ? T('Não pegar nada','Take nothing') : T('Não escolher nada','Choose nothing'));
  }
  // "Select up to two basic land cards" vira "Procure até 2 terrenos básicos". O que não souber traduzir fica como o motor mandou, em inglês inteiro, em vez de misturado
  const TIPO = {land:'terreno',creature:'criatura',artifact:'artefato',enchantment:'encantamento',instant:'mágica instantânea',sorcery:'feitiço',planeswalker:'planeswalker',permanent:'permanente',battle:'batalha',equipment:'equipamento',aura:'aura',forest:'Floresta',island:'Ilha',swamp:'Pântano',mountain:'Montanha',plains:'Planície',spell:'mágica'}, FEM = /^(criatura|mágica|batalha|aura|permanente$)/, JEITO = {basic:['básico','básica'],legendary:['lendário','lendária'],nonland:['que não seja terreno',0],noncreature:['que não seja criatura',0],nonbasic:['não básico','não básica'],white:['branco','branca'],blue:['azul','azul'],black:['preto','preta'],red:['vermelho','vermelha'],green:['verde','verde'],colorless:['incolor','incolor'],snow:['da neve','da neve']};
  function nomeCarta(x){
    x = x.toLowerCase().replace(/^(a|an|one|up to one|target|any number of|up to \w+|two|three|four|\d+)\s+/,'').replace(/\bcards?\b/g,'').replace(/\s+/g,' ').trim(); if (!x) return 'uma carta';
    const alt = x.split(/,? or |, /).map(a=>{ const ps = a.trim().split(' '), n = TIPO[ps[ps.length-1]] || (JEITO[ps[ps.length-1]] ? 'carta' : ''); if (!n) return null; const f = n === 'carta' || FEM.test(n) && n !== 'permanente', js = (n === 'carta' ? ps : ps.slice(0,-1)).map(w=>TIPO[w] && w !== ps[ps.length-1] ? 'de '+TIPO[w] : JEITO[w] ? JEITO[w][1] && f ? JEITO[w][1] : JEITO[w][0] : null); return js.includes(null) ? null : [n, ...js].join(' '); });
    return alt.includes(null) ? null : alt.length > 1 ? alt.slice(0,-1).join(', ')+' ou '+alt[alt.length-1] : alt[0]; }
  function escolherCartas(p){
    const o = p.opcoes||{}, cru = semHtml(p.msg||''), puro = limpa(semConta(p)), n = cru.match(/\(selected \d+(?: of (\d+))?(?:, min (\d+))?\)/i), pode = new Set([...podeDe(p), ...(o.chosenTargets||[])]);
    const biblioteca = o.targetZone ? /library/i.test(o.targetZone) : p.cartas.length > 25, ac = acao(puro, biblioteca), max = n ? (n[1] ? +n[1] : 1e6) : 1, min = n && n[2] ? +n[2] : 0, de = fonte(p) || resolvendo();
    // "Select a basic land card" vira "Procure: carta de terreno básico"
    const pedida = !en() && (puro.match(/^(?:Select|Choose) (.+?)\.?$/i)||[])[1], nc = pedida && nomeCarta(pedida), titulo = ac.titulo || (pedida ? (nc ? `${biblioteca ? 'Procure' : 'Escolha'}${nc === 'uma carta' ? max > 1 ? ' as cartas' : ' uma carta' : ': '+nc}` : pedida.length < 44 && !/ (to|from|with|that|you|for) /i.test(pedida) ? `${biblioteca ? 'Procure' : 'Escolha'}: ${pedida}` : biblioteca ? 'Procure no baralho' : 'Escolha as cartas') : frase(puro)), solto = !ac.titulo && pedida && !nc && !titulo.includes(pedida) ? puro : '';
    const sub = [solto ? solto+'.' : '', ac.titulo && frase(puro) !== ac.titulo && en() ? puro : '', max > 1 ? (max < 1e6 ? (min === max ? T(`Escolha ${max}.`,`Choose ${max}.`) : T(`Até ${max} cartas${min ? `, pelo menos ${min}` : ''}.`,`Up to ${max} cards${min ? `, at least ${min}` : ''}.`)) : T(`Quantas você quiser${min ? `, pelo menos ${min}` : ''}.`,`Any number${min ? `, at least ${min}` : ''}.`)) : '', ac.dica||''].filter(Boolean).join(' ');
    decide(()=>J.cartas({titulo, sub, origem:de && de.nome, cartas:p.cartas, pode, maximo:Math.min(max, 1e6), minimo:min, marcadas:o.chosenTargets||[], semNada:p.obrigatorio && pode.size ? null : ac.nada, verbo:(k,m)=>`${ac.verbo} ${k}${m < 1e6 ? T(' de ',' of ')+m : ''}`, vazio:biblioteca ? '' : T('Nenhuma carta daqui serve.','No card here fits.'), inteiro:biblioteca ? null : k=>T(`Ver todas (${k})`,`See all (${k})`),
      ok:ids=>{ if (max === 1){ responder('uuid', ids[0]); return; } fila = {chave:semConta(p), quer:ids.slice(), passos:ids.length*2+6, foi:false}; if (!seguirFila(p)) desenharPrompt(); }, nada:()=>responder('bool', false)}));
  }

  // ---------------- X, kicker, quantas vezes pagar, um número
  function pagamento(p, g){
    const o = origemPagamento(g), c = o.c || fonte(p), unit = g.modo === 'x' ? (g.custo.match(/\{X\}/gi)||[]).length : valorMana(g.custo), disp = unit ? manaDisponivel(o.menosId) : {n:0, mais:false}, uma = g.modo === 'uma', LIM = 1e6;
    const titulo = g.modo === 'x' ? T('Escolha o valor de X','Choose the value of X')+(g.oque ? ': '+g.oque : '') : g.modo === 'numero' ? frase(g.titulo) : uma ? (unit ? `${T('Pagar','Pay')} ${g.custo}?` : `${g.palavra}: ${g.custo}?`) : `${T('Quantas vezes pagar','How many times to pay')} ${g.custo}?`;
    decide(()=>P.quantidade({carta:c, titulo, efeito:efeitoPagamento(g, o), modo:g.modo, custo:g.custo, unit, base:Math.max(0, o.base-(g.modo === 'vezes' ? unit*g.ja : 0)), tem:disp.n, temMais:disp.mais, min:g.modo === 'vezes' ? g.ja : uma ? 0 : p.min, max:g.modo === 'vezes' ? LIM : uma ? 1 : p.max,
      ok:v=>{ if (g.modo === 'x' || g.modo === 'numero'){ responder('int', v); return; } const alvo = uma ? (v ? 1 : 0) : v, vezes = alvo-g.ja; if (vezes > 0 && unit) extrasPagos = {id:g.id, mana:(extrasPagos && extrasPagos.id === g.id ? extrasPagos.mana : 0)+unit*vezes}; autoPagar = g.modo === 'vezes' && vezes > 0 ? {id:g.id, chave:g.chave, n:alvo, feito:g.ja+1} : null; responder('bool', vezes > 0); }}));
  }

  // ---------------- repartir dano, marcadores, mana
  function repartir(p){
    const o = p.opcoes||{}, texto = `${semHtml(p.msg||'')} ${o.title||''} ${o.header||''}`, itens = p.itens.map((it,i)=>{ const x = semHtml(it.texto), id = (x.match(/\[([0-9a-f]{3,4})\]/i)||[])[1], carta = id && [...cacheCartas.values()].find(c=>c.id && c.id.startsWith(id)) || null, pt = x.match(/P\/T:\s*(\d+)\/(\d+)/), res = carta && carta.resist !== undefined ? +carta.resist : pt ? +pt[2] : null;
      return {id:'i'+i, carta, nome:carta ? carta.nome : x.replace(/\s*\[[0-9a-f]{3,4}\].*$/i,'').replace(/,\s*P\/T:.*$/,''), letal:res === null || isNaN(res) ? null : Math.max(0, res-(carta && carta.dano ? +carta.dano : 0)), min:it.min, max:it.max, valor:it.padrao}; });
    const combate = /combat|damage/i.test(texto) || p.itens.some(x=>/P\/T:/.test(x.texto)), ids = itens.map(x=>x.carta && x.carta.id).filter(Boolean); if (!combate) for (const x of itens) x.letal = null;
    // de quem é o dano: o atacante que esses bloqueadores seguram (ou o bloqueador, quando ele segura vários)
    let de = null; if (combate && ids.length) for (const g of E.jogo.combate||[]){ const a = g.atacantes||[], b = g.bloqueadores||[]; if (ids.every(i=>b.includes(i)) && a.length) de = cacheCartas.get(a[0]); else if (ids.every(i=>a.includes(i)) && b.length) de = cacheCartas.get(b[0]); if (de) break; }
    de = de || fonte(p) || resolvendo(); const titulo = combate ? '' : /mana/i.test(o.title||'') ? T('Reparta a mana entre as cores','Split the mana among colors') : /remove/i.test(o.header||'') ? T('Quais marcadores tirar?','Which counters to remove?') : /counter/i.test(texto) ? T('Reparta os marcadores','Distribute the counters') : '';
    decide(()=>P.distribuir({itens, min:p.min, max:p.max, combate, titulo, origem:de ? {carta:de, valor:combate ? p.max : null} : null, ok:v=>responder('str', v.join(' ')), cancela:o.canCancel ? ()=>responder('bool', false) : null}));
  }

  // ---------------- escolhas de uma lista: cor, tipo de criatura, nome de carta, modo...
  const COR = {white:'W', blue:'U', black:'B', red:'R', green:'G', colorless:'C'}, corDaOpcao = o=>{ const x = semHtml(o.texto||'').toLowerCase().replace(/[^a-z]/g,' ').trim(), k = String(o.chave||'').toLowerCase().trim(); return COR[k] || COR[x] || null; };
  function escolha(p){
    const ops = p.opcoes||[], msg = limpa(p.msg), cancela = p.obrigatorio ? null : ()=>responder('str', null), cores = ops.map(corDaOpcao);
    if (ops.length && cores.every(Boolean) && new Set(cores).size === cores.length){ const ord = 'WUBRGC', c = cores.slice().sort((a,b)=>ord.indexOf(a)-ord.indexOf(b)); decide(()=>J.mana({cores:c, carta:fonte(p) || (/mana/i.test(msg) && clicada()) || resolvendo(), titulo:/mana/i.test(msg) ? '' : frase(msg), ok:k=>responder('str', ops[cores.indexOf(k)].chave), cancela})); return; }
    if (/creature type/i.test(msg) && ops.length > 20){
      const eu_ = eu()||{}, minhas = [...(E.jogo.mao||[]), ...['campo','comando','cemiterio','exilio'].flatMap(z=>eu_[z]||[])], outras = E.jogo.jogadores.filter(x=>!x.eu).flatMap(x=>['campo','comando','cemiterio','exilio'].flatMap(z=>x[z]||[])), tem = (l,t)=>l.filter(c=>c.nome && new RegExp(`(^|[\\s—-])${t.replace(/[^\w' -]/g,'')}(\\s|$)`,'i').test(String(c.tipo||'').split(/—| - /).slice(1).join(' ')));
      const itens = ops.map(o=>{ const x = semHtml(o.texto), m = x.match(/\s*\(([^)]*)\)\s*$/); return {chave:o.chave, tipo:x.replace(/\s*\([^)]*\)\s*$/,''), quem:m ? m[1] : ''}; }), meus = itens.filter(x=>/\bme\b/.test(x.quem)).map(x=>{ const l = tem(minhas,x.tipo); return {tipo:x.tipo, carta:l.find(c=>c.criatura) || l[0], q:new Set(l.map(c=>c.id)).size}; }).sort((a,b)=>b.q-a.q || a.tipo.localeCompare(b.tipo)), deles = itens.filter(x=>x.quem && !/\bme\b/.test(x.quem)).map(x=>({tipo:x.tipo, carta:tem(outras,x.tipo)[0]})), de = fonte(p) || resolvendo();
      decide(()=>J.tipos({origem:de && de.nome, meus:meus.filter(x=>x.carta).slice(0,12), deles:deles.filter(x=>x.carta).slice(0,12), todos:itens.map(x=>x.tipo), ok:x=>responder('str', itens.find(i=>i.tipo === x).chave)})); return; }
    const carta = fonte(p) || resolvendo(), sub = limpa(p.sub), nomes = ops.length > 60 && /card|name/i.test(msg);
    decide(()=>P.opcoes({titulo:frase(p.msg), sub:sub && !(carta && sub === carta.nome) ? tr(sub) : '', carta, nomes, itens:ops.map(o=>({id:o.chave, texto:trOpcao(limpa(o.texto))})), ok:x=>responder('str', x.id), cancela}));
  }

  // ---------------- qual janela para cada pedido
  const abrir0 = window.abrirModalSePreciso;
  window.abrirModalSePreciso = function(){ try { abrir(); } catch(e){ console.error('janela nova:', e); fechaDec(); abrir0(); } };
  function abrir(){
    const p = E.prompt; pendente = false; if (!p || respondido){ fecharModal(); return; }
    if (dec && dec.seq !== p.seq) fechaDec(); indexarCartas(); if (lutaCena(p)) return;   // as lutas do mundo 2 trocam alguns pedidos por uma cena própria
    if (['select','mana','xmana'].includes(p.tipo)) extrasPagos = null;
    const g = lerPagamento(p), msg = limpa(p.msg); if (seguirPagamento(g) || seguirFila(p)) return;
    if (g){ pagamento(p, g); return; }
    if (p.tipo === 'ask'){
      if (/mulligan/i.test(p.sim||'')){ const mao = E.jogo.mao||[]; if (!mao.length){ fechar0(); return; } const n = +(msg.match(/(\d+) cards?/)||[])[1]; decide(()=>P.mulligan({mao:ordenarMao(mao), para:n || mao.length-1, gratis:/for free/i.test(msg), fica:()=>responder('bool', false), troca:()=>responder('bool', true)})); return; }
      // pergunta sobre uma carta (cascata, "conjurar sem pagar"...): o nome vem entre parênteses, ou citado no texto
      const txt = semHtml(p.msg||''), m = txt.match(/\(([^()]{2,60})\)\??\s*$/); let nome = m && m[1].replace(/\s*\[[0-9a-z]{1,6}\]\s*$/i,'').trim(), c = deNome(nome);
      if (!c && nome && /^[a-z]/.test(nome)){ c = [...cacheCartas.values()].filter(x=>x.nome && txt.includes(x.nome)).sort((a,b)=>b.nome.length-a.nome.length)[0] || null; nome = c ? c.nome : null; }
      if (!c && nome && /^\d/.test(nome)) nome = null; if (!nome){ c = fonte(p); nome = c && c.nome; }
      if (!nome){ fechar0(); return; }
      const expl = m && m[1].replace(/\s*\[[0-9a-z]{1,6}\]\s*$/i,'').trim() !== nome ? m[1].trim() : '', bt = (x, sn, pad)=>x && !sn.test(x) ? trOpcao(x) : pad;
      decide(()=>J.pergunta({carta:c || {nome, set:'', num:''}, titulo:frase(txt.replace(/\s*\([^()]*\)\??\s*$/,'?').replace(/\?\?$/,'?')), texto:expl ? frase(expl)+'.' : '', sim:bt(p.sim,/^(yes|sim)$/i,T('Sim','Yes')), nao:bt(p.nao,/^(no|não)$/i,T('Não','No')), ok:s=>responder('bool', s)})); return;
    }
    if (p.tipo === 'target' && (p.cartas||[]).length){
      if (ehOrdemGatilhos(p)){
        if (filaGatilhos.length){ const ids = new Set(p.cartas.map(c=>c.id)), prox = filaGatilhos.find(id=>ids.has(id)); if (prox){ filaGatilhos = filaGatilhos.filter(id=>id !== prox); responder('uuid', prox); return; } filaGatilhos = []; }
        // a pilha é invertida: o que resolve por último entra primeiro
        decide(()=>J.gatilhos({itens:p.cartas.map(c=>({id:c.id, carta:c, texto:textoHab(c).replace(/\{this\}/gi, c.nome)})), ok:ids=>{ const entra = ids.slice().reverse(); filaGatilhos = entra.slice(1); responder('uuid', entra[0]); }})); return; }
      if (/Bolsa de ferramentas/.test(msg)){ abrir0(); return; }
      escolherCartas(p); return; }
    if (p.tipo === 'ability'){
      const dado = rolarPlanoPendente && (p.opcoes||[]).find(o=>/planar die/i.test(o.texto||'')); if (dado){ rolarPlanoPendente = false; responder('uuid', dado.id); return; }
      const txt = p.opcoes.map(o=>semHtml(o.texto).replace(/^\s*\d+\.\s*/,'')), tudo = txt.join(' '), carta = fonte(p) || [...cacheCartas.values()].filter(c=>c.nome && c.nome.length > 2 && tudo.includes(c.nome)).sort((a,b)=>b.nome.length-a.nome.length)[0] || null, modo = /^Choose mode/i.test(msg), cont = msg.match(/\(selected (\d+) of (\d+)(?:, min (\d+))?/i);
      const itens = p.opcoes.map((o,i)=>{ const x = trOpcao(txt[i]), k = x.indexOf(': '), custo = k > 0 && k < 70 && /\{|^(Sacrifi|Discard|Pay|Exile|Remove|Tap|Untap|Return)/i.test(x.slice(0,k)); return {id:o.id, custo:custo ? x.slice(0,k) : '', texto:custo ? x.slice(k+2) : x}; });
      const titulo = modo ? (cont && +cont[2] > 1 ? T(`Escolha os modos (${cont[1]} de ${cont[2]})`,`Choose modes (${cont[1]} of ${cont[2]})`) : T('Escolha o modo','Choose a mode')) : '', ok = id=>responder('uuid', id), cancela = ()=>responder('bool', false), sai = modo && itens.find(x=>/^(Cancel|Cancelar)$/i.test(x.texto)), ops = itens.filter(x=>x !== sai);
      // terreno de duas ou três cores: o motor manda uma habilidade por cor. Se é só isso (mesmo custo, nenhum efeito a mais), é a roda de mana
      const so = p.opcoes.map((o,i)=>txt[i].match(/^(.*?):\s*Add \{([WUBRGC])\}\.?\s*$/i)), cr = so.map(m=>m && m[2].toUpperCase());
      if (!modo && so.length > 1 && so.every(m=>m && m[1] === so[0][1]) && new Set(cr).size === cr.length){ const ord = 'WUBRGC'; decide(()=>J.mana({cores:cr.slice().sort((a,b)=>ord.indexOf(a)-ord.indexOf(b)), carta:carta || clicada(), titulo:'', ok:k=>ok(p.opcoes[cr.indexOf(k)].id), cancela})); return; }
      if (ops.length > 9) decide(()=>P.opcoes({titulo:titulo || T('O que você quer fazer?','What do you want to do?'), carta, itens:ops.map(x=>({id:x.id, texto:(x.custo ? x.custo+': ' : '')+x.texto})), ok:x=>ok(x.id), cancela:sai ? ()=>ok(sai.id) : cancela}));
      else decide(()=>J.habilidades({carta, titulo, itens:ops, ok, cancela:sai ? ()=>ok(sai.id) : cancela})); return; }
    if (p.tipo === 'choice'){ if (/^Laboratório/.test(msg)) abrir0(); else escolha(p); return; }
    if (p.tipo === 'multiamount'){ repartir(p); return; }
    if (p.tipo === 'pile'){ abrir0(); return; }
    fechar0();
  }

  // ---------------- cemitério e exílio
  const zona0 = window.mostrarZona, podeUsar = ()=>{ const p = E.prompt; return new Set(!p || respondido ? [] : p.tipo === 'target' ? alvosAtivos() : p.jogaveis || p.tipo === 'select' || p.tipo === 'mana' ? E.jogo.jogaveis||[] : []); };
  const donos = ()=>{ const ps = podeUsar(); return E.jogo.jogadores.map(p=>({eu:!!p.eu, nome:curto(p.nome), cor:corDe(p), zonas:Object.fromEntries(['cemiterio','exilio'].map(z=>[z, (p[z]||[]).map(c=>({...c, tipo:c.tipo||'', joga:ps.has(c.id)})).reverse()]))})).sort((a,b)=>b.eu-a.eu); }, rotuloZona = ()=>E.prompt && !respondido && E.prompt.tipo === 'target' ? T('Dá para escolher','You can pick these') : T('Dá para jogar daqui','You can play these from here'), marcaZona = d=>JSON.stringify(d.map(x=>['cemiterio','exilio'].map(z=>x.zonas[z].map(c=>c.id+(c.joga ? '!' : '')))));
  window.mostrarZona = function(titulo, cartas){
    try { const js = E.jogo.jogadores, z = /ex[íi]l/i.test(titulo) ? 'exilio' : 'cemiterio', dono = js.find(p=>p[z] === cartas) || js.find(p=>titulo.endsWith(p.nome)); if (!dono || cfgAberta) return zona0(titulo, cartas); indexarCartasExtra(cartas); const d = donos(), i = d.findIndex(x=>x.eu ? dono.eu : !dono.eu && x.nome === curto(dono.nome) && x.cor === corDe(dono));
      const api = P.zona({donos:d, dono:Math.max(0,i), zona:z, rotulo:rotuloZona(), ok:c=>clicarCarta(c.id)}); zv = {api, el:J.usa.agora().el, as:marcaZona(d)}; dec = null; }
    catch(e){ console.error(e); zona0(titulo, cartas); } };
  function zonaViva(){ const a = J.usa.agora(); if (!zv) return; if (!a || a.el !== zv.el){ zv = null; return; } const d = donos(), as = marcaZona(d)+rotuloZona(); if (as === zv.as) return; zv.as = as; zv.api.atualiza(d, rotuloZona()); }

  // ---------------- a caixa do canto. A faixa antiga continua sendo desenhada, escondida: a caixa nova só mostra e aperta os botões dela
  const FASE = {Upkeep:['manutenção','upkeep'], Draw:['compra','draw'], 'Precombat Main':['fase principal 1','main phase 1'], 'Begin Combat':['início do combate','beginning of combat'], 'Declare Attackers':['atacantes','declare attackers'], 'Declare Blockers':['bloqueadores','declare blockers'], 'First Combat Damage':['dano','damage'], 'Combat Damage':['dano','damage'], 'End Combat':['fim do combate','end of combat'], 'Postcombat Main':['fase principal 2','main phase 2'], 'End Turn':['etapa final','end step']};
  const MENU = {STACK:'PASS_PRIORITY_UNTIL_STACK_RESOLVED', END:'PASS_PRIORITY_UNTIL_TURN_END_STEP', NEXT:'PASS_PRIORITY_UNTIL_NEXT_TURN', MY:'PASS_PRIORITY_UNTIL_MY_NEXT_TURN', MAIN:'PASS_PRIORITY_UNTIL_NEXT_MAIN_PHASE', UNDO:'UNDO', ROLL0:'ROLLBACK_TURNS', ROLL1:'ROLLBACK_TURNS'};
  function menu(id){ const v = MENU[id]; post('/api/acao', id.startsWith('ROLL') ? {t:'acao', v, d:+id.slice(4)} : {t:'acao', v}); if (id.startsWith('ROLL')) avisoLocal(T('Pedido enviado: os outros jogadores precisam aceitar para voltar o turno.','Request sent: the other players must accept to roll back.')); else if (id !== 'UNDO'){ respondido = true; post('/api/acao', {t:'bool', v:false}); } desenharPrompt(); }
  const SOLTA = [['WHITE','W'],['BLUE','U'],['BLACK','B'],['RED','R'],['GREEN','G'],['COLORLESS','C']];
  const antigos = ()=>[...q('#prompt .botoes').querySelectorAll('button')].filter(b=>!b.closest('#menuPassar') && b.id !== 'btnMais'), chave = b=>b.id || [...b.classList].find(c=>/^btn/.test(c)) || `${b.dataset.t}|${b.dataset.v}`;
  const FIXOS = {btnReabrir:()=>[T('Voltar à escolha','Back to the choice'),1], btnCancelarAlvos:()=>[T('Cancelar','Cancel')], btnPararPulo:()=>[T('Parar de pular','Stop skipping')]};
  const espelha = b=>{ const k = chave(b), f = FIXOS[k] && FIXOS[k](); return {id:k, t:f ? f[0] : t(b.textContent.trim()), ouro:f ? !!f[1] : b.classList.contains('pri'), dica:b.title ? t(b.title) : ''}; };
  function quemConjurou(c){ const l = E.log||[]; for (let i = l.length-1; i >= Math.max(0, l.length-60); i--){ const m = String(l[i].msg||''); if (m.includes(c.id) || m.includes('>'+c.nome+'<') || m.includes('>'+esc(c.nome)+'<')){ const x = semHtml(m).match(/^(.+?) (?:casts|activates|- Ability triggers)/); if (x) return x[1]; } } return ''; }

  function pedido(p, bt){
    const o = p.opcoes||{}, j = E.jogo, minha = j.ativoId === E.eu, luta = lutaMsg(limpa(p.msg)), acha = k=>bt.find(b=>chave(b) === k), sobra = new Set(bt), usa = (k, t, extra={})=>{ const b = acha(k); if (!b) return null; sobra.delete(b); return {...espelha(b), t, ...extra}; };
    const fecha = (titulo, texto, l=[], mais)=>({quem:'eu', titulo, texto, botoes:[...l.filter(Boolean), ...[...sobra].map(espelha)], mais:!!mais});
    if (luta) return fecha(t(luta), '');
    if (p.tipo === 'select'){
      const passa = 'btnPassarFase', comb = j.combate||[];
      if (o.possibleAttackers){ const vai = comb.some(g=>(g.atacantes||[]).length); usa('btnEncerrar',''); return fecha(T('Escolha quem ataca','Choose attackers'), T('Clique nas suas criaturas.','Click your creatures.'), [usa('btnAtacarTodas', T('Atacar com todas','Attack with all'), {ouro:!vai}), usa(passa, vai ? T('Confirmar o ataque','Confirm attack') : T('Não atacar','Don’t attack'), {ouro:vai, link:!vai})], 1); }
      if (o.possibleBlockers){ const ja = comb.some(g=>(g.bloqueadores||[]).length), at = comb.flatMap(g=>g.atacantes||[]).map(id=>cacheCartas.get(id)).filter(Boolean); usa('btnEncerrar',''); return fecha(at.length === 1 ? T(`${at[0].nome} está atacando`,`${at[0].nome} is attacking`) : at.length ? T(`${at.length} criaturas atacando`,`${at.length} creatures attacking`) : T('Escolha quem bloqueia','Choose blockers'), T('Clique em quem bloqueia e depois no atacante.','Click a blocker, then the attacker.'), [usa(passa, ja ? T('Confirmar bloqueios','Confirm blocks') : T('Não bloquear','Don’t block'), {ouro:true})], 1); }
      const topo = (j.pilha||[])[0];
      if (topo){ const quem = quemConjurou(topo), meu = quem === (eu()||{}).nome, n = topo.nome === 'Ability' ? T('uma habilidade','an ability') : topo.nome, hab = topo.origem || topo.habilidade; const titulo = hab ? (topo.tipoPilha === 'TRIGGERED' ? T(`Gatilho de ${n}`,`${n} trigger`) : T(`Habilidade de ${n}`,`${n} ability`)) : meu ? T(`Você conjurou ${n}`,`You cast ${n}`) : quem ? T(`${curto(quem)} conjurou ${n}`,`${curto(quem)} cast ${n}`) : n; return fecha(titulo, T('Responda com uma carta ou deixe resolver.','Respond with a card or let it resolve.'), [{id:'resolver', t:T('Resolver','Resolve'), ouro:true}], 1); }
      const f = FASE[j.passo] ? T(...FASE[j.passo]) : '', main = /main/i.test(j.passo||''), l = [usa(passa, p.botao && p.botao !== 'Passar' ? t(p.botao) : minha && main ? T('Passar a fase','Next phase') : T('Passar','Pass'), {ouro:true}), usa('btnEncerrar', E.cabecas && minha ? T('Encerrar a minha parte','End my part') : minha ? T('Encerrar o turno','End turn') : T('Pular este turno','Skip this turn'), {ouro:false, link:true})];
      return fecha((minha ? T('Sua vez','Your turn') : T(`Vez de ${curto(j.ativo)}`,`${curto(j.ativo)}’s turn`))+(f ? ', '+f : ''), minha && main ? T('Clique numa carta acesa para jogar ou ativar.','Click a lit card to play or activate it.') : T('Você pode responder com uma carta ou habilidade.','You can respond with a card or ability.'), l, 1); }
    const janela = p.tipo !== 'target' || (p.cartas||[]).length, de = fonte(p), quemPede = de ? de.nome+': ' : '', n = semHtml(p.msg||'').match(/\(selected (\d+)(?: of (\d+))?/i), titulo = tituloAlvo(semConta(p))+(n && +n[2] !== 1 ? ` (${n[1]}${n[2] ? T(' de ',' of ')+n[2] : ''})` : '');
    if (p.tipo === 'target' && p.obrigatorio && !escolhidos().size) usa('bool|false','');   // escolha obrigatória: "Concluir" sem nada escolhido não faz nada
    if (p.tipo === 'target') return fecha(titulo, janela ? T('A escolha está na janela.','The choice is in the window.') : quemPede+((p.alvos||[]).length && p.alvos.every(i=>(j.mao||[]).some(c=>c.id === i)) ? T('clique numa carta da sua mão.','click a card in your hand.') : T('clique num alvo aceso na mesa.','click a lit target on the table.')).replace(/^./, x=>quemPede ? x : x.toUpperCase()), [janela && usa('btnReabrir', T('Voltar à escolha','Back to the choice'), {ouro:!escolhidos().size})]);
    // a mana solta também vai na caixa: a da barra do jogador pode ficar embaixo da pilha
    if (p.tipo === 'mana' || p.tipo === 'xmana'){ const custo = (semHtml(p.msg||'').match(/(?:\{[^}]+\})+/)||[])[0], mana = SOLTA.map(([k,s])=>({k, s, n:((eu()||{}).mana||{})[k]||0})).filter(m=>m.n); return {mana, ...fecha(p.tipo === 'mana' && custo ? T('Falta pagar ','Left to pay ')+custo : frase(p.msg), p.tipo === 'mana' ? mana.length ? T('Use a mana solta aqui embaixo ou clique nos terrenos.','Use your floating mana below or click your lands.') : T('Clique nos terrenos ou em outra fonte de mana.','Click your lands or another mana source.') : T('Gere a mana para o X e confirme.','Make the mana for X, then confirm.'))}; }
    if (p.tipo === 'ask' && /still have mana in your mana pool/i.test(p.msg)) return fecha(T('Sobrou mana solta','You have floating mana'), T('Ela se perde se você passar agora. Passar mesmo assim?','It will be lost if you pass now. Pass anyway?'), [usa('bool|true', T('Passar','Pass'), {ouro:true}), usa('bool|false', T('Voltar','Go back'), {ouro:false})]);
    if (p.tipo === 'ask'){ const mu = /mulligan/i.test(p.sim||''); return fecha(mu ? T('Fica com esta mão?','Keep this hand?') : titulo, mu ? '' : quemPede.replace(/: $/,''), mu ? [usa('bool|false', T('Ficar com esta mão','Keep hand'), {ouro:true}), usa('bool|true', T('Trocar a mão','Mulligan'), {ouro:false})] : [usa('bool|true', p.sim && !/^(yes|sim)$/i.test(p.sim) ? trOpcao(p.sim) : T('Sim','Yes'), {ouro:true}), usa('bool|false', p.nao && !/^(no|não)$/i.test(p.nao) ? trOpcao(p.nao) : T('Não','No'), {ouro:false})]); }
    if (p.tipo === 'ability') return fecha(/^Choose mode/i.test(limpa(p.msg)) ? T('Escolha o modo','Choose a mode') : T('O que você quer fazer?','What do you want to do?'), de ? de.nome : '');
    return fecha(p.tipo === 'choice' || p.tipo === 'ask' ? titulo : p.tipo === 'pile' ? T('Escolha uma das pilhas','Choose a pile') : titulo, T('A escolha está na janela.','The choice is in the window.'));
  }
  function espera(bt){
    if (bt.length) return {quem:'espera', html:esc(pularAteMeuTurno ? T('Pulando até o seu turno','Skipping to your turn') : T('Pulando o resto do seu turno','Skipping the rest of your turn')), botoes:bt.map(espelha)};
    if (!pensando) return {quem:'espera', html:esc(T('Esperando o jogo','Waiting for the game'))};
    const bot = /^(Chefe · |IA \d+ · |Bot \d+ · )/.test(pensando.nome), n = `<b>${esc(curto(pensando.nome))}</b>`, s = Math.floor((Date.now()-pensando.t)/1000), cheia = bot && s >= 20 && E.jogo.jogadores.reduce((a,x)=>a+(x.campo||[]).length, 0) >= 20;
    return {quem:'espera', html:(bot ? n+T(' está pensando',' is thinking') : T('Esperando ','Waiting for ')+n)+' <span data-seg></span>', texto:cheia ? T('Mesa cheia: o bot está calculando muitas jogadas.','Full table: the bot is working through many plays.') : ''};
  }
  let antes = '', tm = 0, relogio = 0, avisei = 0;
  const segundos = ()=>{ const s = q('.ct [data-seg]'); if (!s || !pensando) return; const n = Math.floor((Date.now()-pensando.t)/1000); s.textContent = n >= 3 ? n+' s' : ''; if (n >= 20 && avisei !== pensando.t){ avisei = pensando.t; caixa(true); } };   // uma vez por espera: caixa() chama segundos() de volta
  function caixa(forca){
    const j = E && E.jogo, p = E && E.prompt; clearTimeout(tm);
    if (!j || E.fase !== 'jogo' || E.assistindo || desistiuEm && desistiuEm === E.eu || (eu()||{}).saiu){ P.limpaCanto(); antes = ''; return; }
    if (dec && (!p || respondido || p.seq !== dec.seq)) fechaDec(); zonaViva();
    const bt = antigos(), meu = p && !respondido;
    // respondeu e o jogo ainda não disse o que vem: a caixa só apaga um instante, sem trocar de texto à toa
    if (!meu && !forca && antes === 'eu' && !bt.length){ const c = q('.ct'); if (c) c.classList.add('foi'); tm = setTimeout(()=>{ try { caixa(true); } catch(e){} }, 380); return; }
    antes = meu ? 'eu' : 'espera'; const el = P.canto(meu ? pedido(p, bt) : espera(bt), id=>{ if (id === 'resolver'){ responder('bool', false); return; } if (id.startsWith('mana|')){ responder('mana', id.slice(5)); return; } if (MENU[id]){ menu(id); return; } const b = antigos().find(x=>chave(x) === id); if (b) b.click(); }); el.classList.remove('foi'); segundos(); if (!relogio) relogio = setInterval(segundos, 1000);
    const r = el.getBoundingClientRect(), v = q('#prompt'); v.style.width = r.width+'px'; v.style.height = Math.max(0, r.height-14)+'px';   // a pilha desvia da faixa antiga: ela ocupa o lugar da caixa, invisível
  }
  const prompt0 = window.desenharPrompt; window.desenharPrompt = function(){ prompt0(); try { caixa(); html.classList.add('jnv'); } catch(e){ console.error('caixa nova:', e); P.limpaCanto(); html.classList.remove('jnv'); } };
  // quanto da largura da mão a caixa ocupa
  window.folgaMao = ()=>{ if (matchMedia('(max-width:700px),(max-height:480px)').matches) return 0;   // no celular a caixa não divide a largura com a mão
    const w = Math.round(Math.max(320, Math.min(452, innerWidth*.34))); html.style.setProperty('--ct', w+'px'); return w-22; }; folgaMao(); addEventListener('resize', folgaMao);

  // ---------------- histórico
  const lateral0 = window.desenharLateral; let hAs = '';
  // linhas do motor que a tradução da página ainda não conhecia
  const LOG = [[/ gains (\d+) life( from )?/i,(m,n,d)=>` ganha ${n} de vida${d ? ' com ' : ''}`],[/ loses (\d+) life( from )?/i,(m,n,d)=>` perde ${n} de vida${d ? ' com ' : ''}`],[/ puts a card from library into their hand/i,' põe uma carta do baralho na mão'],[/ puts a card from hand (?:on|to) the top of their library/i,' põe uma carta da mão no topo do baralho'],[/^Pile (\d), going to HAND: /i,'Pilha $1, vai para a mão: '],[/^Pile (\d), going to GRAVEYARD: /i,'Pilha $1, vai para o cemitério: '],[/\(none\)/i,'nenhuma'],[/ skips attack/i,' não ataca'],[/ shuffles their library| library is shuffled/i,' embaralha'],[/ keeps hand/i,' fica com a mão'],[/ puts (.+?) from library onto the Battlefield/i,' põe $1 do baralho no campo'],[/ puts (.+?) from (?:hand|stack) onto the Battlefield/i,' põe $1 no campo']];
  // as linhas que os chefes escrevem saem em português do plugin: em inglês, a frase inteira passa pelo tradutor
  const DOPLUGIN = /^(A Balança|A Forja|O Pacto|Os Refeitos|Sheoldred|Krenko|Papai Noel|Krampus|Taverna|O Chefe|Caixa misteriosa|Nevasca|Dano de comandante|Elfos|Esquema|Lista do|Saco do|O time de|2v2|Jornada)\b|[ãõçáéíóúâêô]/, nomeLog = n=>en() && (ehBotNome(n) || /^Chefe · |^(A|O|As|Os) | (de|da|do|das|dos|e) /.test(n) || DOPLUGIN.test(n)) ? window.t(curto(n)) : curto(n),
    cartaLog = n=>en() && (/^(Emblema d|Voz d)/.test(n) || DOPLUGIN.test(n)) ? window.t(n) : n;
  const linhaLog = s=>{ if (en()){ if (!DOPLUGIN.test(s)) return s; const w = window.t(s); return w !== s ? w : s.split(' - ').map(x=>window.t(x)).join(' - '); } for (const [a,b] of LOG) s = s.replace(a, b); return s; };
  function turnos(){
    const js = E.jogo.jogadores, jog = n=>js.find(x=>x.nome === n), out = [{n:'', quem:T('Antes do jogo','Before the game'), cor:'#7a5c33', itens:[]}], l = E.log||[], jogadas = new Set(l.flatMap(x=>{ const m = String(x.msg||''); return / (plays|casts) </.test(m) ? [(m.match(/(?:plays|casts) <font[^>]*object_id='([^']+)'/)||[])[1]] : []; }).filter(Boolean));
    for (const x of l){
      const cru = String(x.msg||''), t0 = semHtml(cru); if (/has (joined|reconnected)/.test(cru) || RE_RESP.test(t0.replace(/^[^:]{1,40}:\s*/,''))) continue;
      const pm = t0.replace(/^[^:]{1,40}:\s*/,'').match(RE_PERG); if (pm){ out[out.length-1].itens.push({k:'', html:`<b>${esc(curto(pm[2]))}</b> ${T('perguntou ao Oráculo:','asked the Oracle:')} ${esc(pm[3])}`}); continue; }
      const tn = turnoDoTime(t0).match(/^TURN (\d+) for (.+?)(?: \([-\d ]+\))?$/); if (tn){ const p = jog(tn[2].split(' & ')[0]); out.push({n:tn[1], quem:tn[2].split(' & ').map(nomeLog).join(' & '), cor:p ? corDe(p) : '#7a5c33', itens:[]}); continue; }
      // "põe no campo" repetia o que "joga" e "conjura" já disseram
      const mv = cru.match(/ puts <font[^>]*object_id='([^']+)'[^>]*>.*from (hand|stack) onto the Battlefield/); if (mv && jogadas.has(mv[1])) continue;
      const cartas = [...new Set([...cru.matchAll(/<font[^>]*object_id=[^>]*>([^<]+)</g)].map(m=>semHtml(m[1])))].sort((a,b)=>b.length-a.length), gente = [...new Set([...cru.matchAll(/<font(?![^>]*object_id)[^>]*>([^<]+)</g)].map(m=>semHtml(m[1])))].filter(n=>jog(n)).sort((a,b)=>b.length-a.length);
      let s = linhaLog(tr(t0)).replace(/\s*\(source: (.+?)\)\s*$/i, (m,f)=>tr(t0).split(f).length > 2 ? '' : T(` (por ${f})`,` (from ${f})`)); const guarda = [], troca = (n, h)=>{ if (!n) return; const k = guarda.push(h)-1; s = s.split(n).join('\u0001'+k+'\u0002'); }; for (const n of cartas){ const h = `<span data-c="${esc(n)}">${esc(cartaLog(n))}</span>`; troca(n, h); if (cartaLog(n) !== n) troca(cartaLog(n), h); } for (const n of gente){ const h = `<b>${esc(nomeLog(n))}</b>`; troca(n, h); if (nomeLog(n) !== n && nomeLog(n) !== curto(n)) troca(nomeLog(n), h); }
      const v = t0.match(/ (loses|gains) (\d+) life/i); out[out.length-1].itens.push({k:tipoLog(t0), n:v ? (v[1] === 'gains' ? 1 : -1)*v[2] : 0, html:simbolo(esc(s)).replace(/\u0001(\d+)\u0002/g, (m,k)=>guarda[+k])});
    }
    return out.filter(x=>x.n || x.itens.length).reverse().map(x=>({...x, itens:x.itens.slice().reverse()}));
  }
  function historico(){
    const l = E.log||[], u = l[l.length-1], fechado = q('#lateral').classList.contains('fechado'); let b = q('.hsM'); if (fechado){ if (q('.hs')) P.limpaHist(); hAs = ''; if (!b){ b = document.createElement('button'); b.className = 'hsM'; b.setAttribute('data-sem-traducao',''); b.textContent = T('Histórico','History'); b.onclick = ev=>{ ev.stopPropagation(); som('clique',.35); b.remove(); $('#btnLog').click(); setTimeout(()=>{ hAs = ''; historico(); }, 0); }; q('#lateral').append(b); } return; }
    if (b) b.remove(); const as = [l.length, u && u.msg, l[0] && l[0].msg, en()].join('|'); if (as === hAs && q('.hs')) return; hAs = as; P.historico(turnos(), {img:n=>deNome(n) || {nome:n, set:'', num:''}, fechou:()=>{ $('#btnLog').click(); hAs = ''; historico(); }});
  }
  window.desenharLateral = function(){ lateral0(); try { historico(); } catch(e){ console.error('histórico novo:', e); } };

  // ---------------- a engrenagem, desistir e sair
  // as paradas vêm antes, no começo da partida: com muitas imagens baixando, pedir só no clique fazia a engrenagem demorar
  let paradas = null, buscando = null; const buscaParadas = ()=>buscando = buscando || fetch('/api/paradas').then(r=>r.json()).then(x=>paradas = x).catch(()=>null).finally(()=>{ buscando = null; });
  async function engrenagem(aba='visao'){
    if (cfgAberta && J.aberta) return; if (!paradas) await Promise.race([buscaParadas(), new Promise(r=>setTimeout(r, 1500))]); let par = paradas || {}; if (!E || !E.jogo) return;
    const pct = v=>{ musica.volume(v/100); localSet('cfgApp', JSON.stringify(cfgApp)); if (window.natalVolume) natalVolume(); }, bd = q('#btnDesistir'), pode = bd && !bd.classList.contains('oculto');
    const v = {visual:cfgApp.visual === 'limpo' ? 'limpo' : 'classico', camera:visao, todos:cfg.todos, duo:cfg.duo, fx:nivelFx(), fundo:cfgApp.fundoMesa === 'nada' ? 'nada' : 'arte', ordemMao:modoMao(), modosMao:MODOS_MAO.map(([k,n])=>[k,t(n)]), tamanho:Math.round(escalaCartas()*100), telaCheia:telaCheia(), musica:!!cfgApp.musica, volume:cfgApp.volume, volFx:cfgApp.volFx, volVoz:cfgApp.volVoz ?? 90, verCursores:cfgApp.verCursores !== false, verDesenhos:cfgApp.verDesenhos !== false, pincel:cfgApp.corPincel||'', semCamera:[...document.querySelectorAll('#visoes [data-v]')].filter(b=>b.classList.contains('oculto')).map(b=>b.dataset.v), ...par};
    function muda(k, x){
      if (k in par){ par[k] = x; post('/api/paradas', {[k]:x}); return; }
      if (k === 'visual'){ cfgApp.visual = x; salvarCfgApp(); desenhar(); const a = J.usa.agora(); if (a) a.el.classList.toggle('limpo', x === 'limpo'); }
      else if (k === 'camera'){ const b = q(`#visoes [data-v="${x}"]`); if (b) b.click(); }
      else if (k === 'todos' || k === 'duo'){ cfg[k] = x; salvarCfg(); desenhar(); }
      else if (k === 'fx') poeNivelFx(x);
      else if (k === 'fundo'){ cfgApp.fundoMesa = x; salvarCfgApp(); }
      else if (k === 'ordemMao'){ cfgApp.ordemMao = x; salvarCfgApp(); desenharMao(); }
      else if (k === 'tamanho'){ cfgApp.tamanhoCartas = x; localSet('cfgApp', JSON.stringify(cfgApp)); cancelAnimationFrame(redesenhoTamanho); redesenhoTamanho = requestAnimationFrame(()=>{ if (E && E.jogo){ desenharMesa(); desenharMao(); } }); }
      else if (k === 'telaCheia'){ (x ? html.requestFullscreen() : document.exitFullscreen()).catch(()=>avisoLocal(t('O navegador não deixou entrar em tela cheia (tente F11).'))); }
      else if (k === 'volume'){ cfgApp.volume = x; pct(x); }
      else if (k === 'volVoz'){ cfgApp.volVoz = x; localSet('cfgApp', JSON.stringify(cfgApp)); if (window.vozVolume) vozVolume(); }
      else if (k === 'pincel'){ cfgApp.corPincel = x; salvarCfgApp(); }
      else if (['musica','volFx','verCursores','verDesenhos'].includes(k)){ cfgApp[k] = x; salvarCfgApp(); }
    }
    const acao = (k, refaz)=>{ if (k === 'centro'){ if (visao !== 'livre'){ visao = 'livre'; localSet('visao', visao); v.camera = 'livre'; } centralizarCamera(); desenhar(); refaz(); } else if (k === 'padrao') post('/api/paradas', {padrao:true}).then(()=>fetch('/api/paradas')).then(r=>r.json()).then(n=>{ par = paradas = n; Object.assign(v, n); refaz(); }); };
    async function desiste(){ const r = await post('/api/acao', {t:'acao', v:'CONCEDE'}); if (r && r.erro){ avisoLocal(r.erro); return; } desistiuEm = E && E.eu; atualizarBtnDesistir(); avisoLocal(t('Você desistiu. Pode continuar assistindo ou sair da partida.')); }
    fechaDec(); cfgAberta = true; P.config({v, aba:aba === 'desistir' && !pode ? 'visao' : aba, muda, acao, desiste:pode ? desiste : null, sai:()=>post('/api/sair')});
    // o jogo pediu algo enquanto a engrenagem estava aberta: a janela dele abre quando esta fechar
    J.usa.agora().fim = ()=>{ cfgAberta = false; setTimeout(()=>{ if (E && E.prompt && !respondido && !J.aberta) abrirModalSePreciso(); }, 0); };
  }
  $('#btnCfg').onclick = ev=>{ ev.stopPropagation(); engrenagem(); };
  $('#btnDesistir').onclick = ()=>engrenagem('desistir'); $('#btnSair').onclick = ()=>engrenagem('sair');

  // ---------------- saiu da partida ou ela acabou: não sobra nada na tela
  const desenhar0 = window.desenhar; window.desenhar = function(){ try { return desenhar0(); } finally { if (!E || !E.jogo || E.fase !== 'jogo'){ if (J.aberta) J.fecha(); dec = null; cfgAberta = false; fila = null; zv = null; antes = ''; P.limpaCanto(); if (!E || !E.jogo){ P.limpaHist(); hAs = ''; } } } };
  if (!E || !E.jogo) setTimeout(buscaParadas, 2500); else buscaParadas();
  if (E && E.jogo) window.desenhar();   // entrou com a partida já aberta
})();
