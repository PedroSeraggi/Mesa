// Os dados de verdade do client: decks, cartas, ouro, coleção, perfil, amigos, campanha e o estado da partida, vindos do servidor.
// Enche DADOS e CARTAS (que as telas já usam), carrega as telas e avisa quando algo muda. A página de fora entrega o resto pelo MesaHost.
window.VIVO = (()=>{
  const H = window.parent !== window && window.parent.MesaHost; if (!H){ location.replace('./'); return {}; }
  const D = DADOS, DB = CARTAS.DB, G = D.G, MP = D.P, CORES = 'WUBRG', FAIXA_TX = {comum:'Comum', incomum:'Incomum', rara:'Rara', mitica:'Mítica'};
  const ouvintes = {}, V = {H, C:null, E:H.E, decks:[], perfil:{}, foto:null, nivel:null, camp:null, saldo:{}, prontas:new Set()};
  V.quando = (n, f)=>{ (ouvintes[n] = ouvintes[n] || []).push(f); }; const emite = (n, x)=>(ouvintes[n] || []).forEach(f=>{ try { f(x); } catch(e){ console.error(n, e); } });
  // nomes que as pessoas digitam entram no meio do HTML: os quatro sinais perigosos viram os parecidos
  const lim = V.limpo = s=>String(s ?? '').replace(/</g,'‹').replace(/>/g,'›').replace(/"/g,'”').replace(/'/g,'’').replace(/`/g,'´'), frente = n=>String(n||'').split(' // ')[0];
  // corpo undefined = GET. Nunca estoura: devolve o padrão, ou {erro}
  const pega = V.pega = async (u, corpo, padrao, ms=12000)=>{ try { return await Promise.race([corpo === undefined ? H.pega(u) : H.post(u, corpo), new Promise((_,n)=>setTimeout(()=>n(new Error('demorou')), ms))]); } catch(e){ console.warn(u, e.message); return padrao !== undefined ? padrao : {erro:'A Mesa não respondeu. Tente de novo.'}; } };

  // ================================================================ cartas: a chave é EDIÇÃO:NÚMERO, e o resto vem do servidor, uma vez só por carta
  const chave = V.chave = c=>c.set && c.num ? c.set+':'+c.num : '?:'+c.nome, de = k=>{ const i = k.indexOf(':'), c = DB[k]; return k[0] === '?' ? {nome:k.slice(2), set:'', num:''} : {set:k.slice(0,i), num:k.slice(i+1), nome:c ? frente(c.n) : ''}; };
  V.carta = de; const seguro = u=>u.replace(/\(/g,'%28').replace(/\)/g,'%29');
  V.img = k=>seguro(H.imgCarta(de(k))); V.arte = k=>seguro(H.imgCarta(typeof k === 'string' ? de(k) : k, 'art'));
  const sabe = new Set();
  V.cartas = async l=>{ const falta = new Map(); for (const c of l){ const k = chave(c); if (!sabe.has(k)) falta.set(k, {set:c.set || '', num:c.num || '', nome:c.nome || ''}); } const ks = [...falta.keys()];
    for (let i=0;i<ks.length;i+=1200){ const p = ks.slice(i, i+1200), r = await pega('/api/cartasInfo', {cartas:p.map(k=>falta.get(k))}, null, 40000), a = r && (r.cartas || r); if (!Array.isArray(a)) break;
      p.forEach((k,j)=>{ const x = a[j] || {}, v = DB[k] || {}, f = funcaoDe(x.n || falta.get(k).nome); DB[k] = {n:x.n || falta.get(k).nome, t:x.t || '', mv:x.mv || 0, mc:x.mc || '', ci:x.ci || '', r:x.r || 'c', pm:x.pm || '', pt:x.pt || '', f:v.sf ? v.f : undefined, sf:v.sf, fn:f.fn, gc:f.gc}; if (x.t) sabe.add(k); }); }
    return l.map(chave); };
  // funções de cada carta (ramp, compra, remoção...) e Game Changers: a página de fora já guarda isso no navegador
  const funcaoDe = n=>{ try { H.funcoes.ler(); const f = H.funcoes.de(n); return f ? {fn:Object.keys(f).filter(k=>f[k] === 1 || f[k] === true).join(' ') || (Array.isArray(f.f) ? f.f.join(' ') : typeof f.f === 'string' ? f.f : ''), gc:f.gc} : {}; } catch(e){ return {}; } };
  V.funcaoDe = funcaoDe;
  // na primeira vez que um deck abre, o papel de cada carta ainda não é conhecido: busca (uma vez só, fica guardado) e avisa do andamento
  let gcs = null; V.sabeFuncoes = ks=>{ H.funcoes.ler(); return ks.every(k=>H.funcoes.tem(frente(DB[k].n))); };
  V.buscaFuncoes = async (arq, ks, aviso)=>{ const nomes = [...new Set(ks.map(k=>frente(DB[k].n)))]; H.funcoes.ler(); if (!gcs) gcs = H.funcoes.gc().catch(()=>null); if (!V.sabeFuncoes(ks)) await H.funcoes.buscar(arq, nomes, aviso || (()=>{})); const g = await gcs; if (!g || !g.size) gcs = null;
    for (const k of ks){ DB[k].fn = funcaoDe(frente(DB[k].n)).fn; if (g && g.size) DB[k].gc = g.has(DB[k].n) || g.has(frente(DB[k].n)); } };

  // ================================================================ decks
  // as artes grandes que já existem, pela edição exata do comandante; as outras vêm da imagem da carta
  const GRANDES = {'INR:234':'edgar','CMM:361':'urdragon','TDC:297':'meren','FDN:367':'giada2','FIN:482':'cloud','BLB:209':'clement','M3C:4':'ulalek','SLD:1371':'sliver'}, POSE = Object.fromEntries(D.DECKS.map(d=>[d.id,d]));
  const GENTE = {}; D.FASES.forEach(f=>f.d.forEach(x=>{ GENTE[frente(x.cmd)] = x; }));
  // pinta de um comandante: {url, mini, x, y, zoom, rosto}
  const pose = V.pose = c=>{ if (!c || !c.nome) return {url:'fundos/gw-30.jpg', mini:MP+'f-gw-30.webp', x:.46, y:.38, zoom:1, rosto:[.46,.38]}; const g = POSE[GRANDES[chave(c)]] || (c.nome === 'Papai Noel' ? D.RIVAIS.noel : null); if (g) return {url:g.url, mini:g.mini || g.url, x:g.x ?? g.rosto[0], y:g.y ?? g.rosto[1], zoom:g.zoom || 1, rosto:g.rosto}; const u = V.arte(c); return {url:u, mini:u, x:.5, y:.36, zoom:1, rosto:[.5,.32]}; };
  const curto = n=>{ const s = String(n || '').replace(/\s*\([^)]*\)/g,'').replace(/\s*[—–]\s*[—–]\s*/g,' — ').replace(/\s+/g,' ').trim(); return s || String(n || 'Sem nome'); };
  const VAZIO = {id:'', arquivo:'', vazio:true, nome:'Nenhum deck', nomeTodo:'', cmd:'Monte o seu primeiro deck', cor:'', cartas:[], total:0, ...pose(null)};
  const caixas = (()=>{ try { return JSON.parse(localStorage.getItem('mesaClient.caixas') || '{}'); } catch(e){ return {}; } })(), hash = s=>{ let h = 0; for (const c of s) h = (h*31+c.charCodeAt(0))>>>0; return h; };
  function umDeck(d){ const cs = d.comandantes || [], ks = cs.map(chave), ci = [...CORES].filter(c=>ks.some(k=>DB[k] && (DB[k].ci||'').includes(c))).join(''), cx = caixas[d.arquivo], am = hash((d.amostra || []).map(chave).join());
    return {id:d.arquivo, arquivo:d.arquivo, nome:lim(curto(d.nome)), nomeTodo:d.nome, cmd:cs.length ? lim(cs.map(c=>frente(c.nome)).join(' e ')) : 'Sem comandante', cmdK:ks[0], cor:ci, ...pose(cs[0]), total:d.cartas || 0, chefe:!!d.chefe, cmdErrado:d.cmdErrado, semCmd:!cs.length, quando:d.quando || 0, amostra:d.amostra || [], am, cartas:cx && cx.h === am ? cx.c.map(c=>seguro(H.imgCarta(c))) : []}; }
  V.pronto = d=>d && !d.vazio && !d.semCmd && !d.cmdErrado && d.total === 100;
  V.comoEsta = d=>d.semCmd ? 'sem comandante' : d.cmdErrado ? 'o comandante não vale' : d.total !== 100 ? `${d.total} cartas, precisa de 100` : '100 cartas, pronto para jogar';
  V.leDecks = async ()=>{ const l = await pega('/api/decks', undefined, null); if (!Array.isArray(l)) return D.DECKS; H.decks(l); await V.cartas(l.flatMap(d=>d.comandantes || [])); const n = l.map(umDeck).sort((a,b)=>a.chefe-b.chefe || b.quando-a.quando); D.DECKS.splice(0, D.DECKS.length, ...(n.length ? n : [VAZIO])); V.decks = n; window.naoTraduzir(n.map(d=>d.nome)); emite('decks'); clearTimeout(V.leDecks.t); V.leDecks.t = setTimeout(sorteia, V.C ? 300 : 4500); return D.DECKS; };
  // as três cartas que saem de cada caixinha: criaturas do deck, sempre as mesmas
  async function sorteia(){ const f = V.decks.filter(d=>!d.cartas.length && d.amostra.length); if (!f.length) return; await V.cartas(f.flatMap(d=>d.amostra)); for (const d of f){ const t = c=>(DB[chave(c)] || {}).t || ''; let l = d.amostra.filter(c=>/Creature/.test(t(c))); if (l.length < 3) l = l.concat(d.amostra.filter(c=>!l.includes(c) && !/Land/.test(t(c)))).slice(0, Math.max(3, l.length)); let h = hash(d.arquivo); const c3 = [], p = [...l]; while (p.length && c3.length < 3){ h = (h*1103515245+12345)>>>0; c3.push(p.splice(h%p.length,1)[0]); } const c = c3.map(x=>({set:x.set, num:x.num, nome:x.nome})); caixas[d.arquivo] = {h:d.am, c}; d.cartas = c.map(x=>seguro(H.imgCarta(x))); } try { localStorage.setItem('mesaClient.caixas', JSON.stringify(caixas)); } catch(e){} emite('caixas'); }
  V.iDeck = a=>D.DECKS.findIndex(d=>d.arquivo === a); V.meu = ()=>{ const i = V.iDeck(H.localGet('meuDeck')); return i < 0 ? 0 : i; };
  // um deck pelo arquivo: seu, de chefe que já passou ou uma tribo pronta
  V.curto = curto; V.passados = []; const prontos = {};
  const tribo = a=>{ if (prontos[a]) return prontos[a]; const t = (H.tribos || []).find(x=>x.arquivo === a); return t ? prontos[a] = {...pose({nome:t.cmd}), id:a, arquivo:a, nome:t.tribo, cmd:t.cmd, cor:'', cartas:[], total:100} : null; };
  V.umArquivo = a=>!a ? null : D.DECKS.find(d=>d.arquivo === a) || V.passados.find(d=>d.arquivo === a) || tribo(a);
  V.lePassados = async ()=>{ const l = await Promise.resolve(H.passados()).catch(()=>[]); V.passados = (l || []).map(c=>({...pose(c.comandante), id:'@passado/'+c.arq, arquivo:'@passado/'+c.arq, nome:lim(c.nome), cmd:lim(frente((c.comandante || {}).nome)), cor:'', cartas:[], total:100, passado:true})); emite('passados'); };
  // a lista inteira de um deck, no formato das telas de carta: [quantas, chave, 'c' comandante | 's' reserva]
  V.lista = async arq=>{ const l = await pega('/api/deck/ver?arquivo='+encodeURIComponent(arq), undefined, null); if (!Array.isArray(l)) return null; await V.cartas(l); return CARTAS.DECKS[arq] = l.map(c=>[c.qtd || 1, chave(c), ...(c.comandante ? ['c'] : c.side ? ['s'] : [])]); };
  // de volta para o formato do servidor
  V.paraServidor = l=>l.map(([q,k,m])=>({qtd:q, ...de(k), comandante:m === 'c', ...(m === 's' ? {side:true} : {})}));

  // ================================================================ perfil, amigos, ouro, coleção, campanha e eventos
  const P = D.PERFIL;
  V.lePerfil = async ()=>{ const p = await pega('/api/perfil', undefined, null); if (!p || p.erro) return; V.perfil = p; P.nome = p.nome || 'Você'; P.frase = p.frase || ''; P.avatar = p.avatar || ''; P.banner = p.banner || ''; P.cor = p.cor || '#a487c4'; P.partidas = (p.partidas || []).map(x=>({data:x.data || '', venceu:!!x.venceu, deck:x.deck || '', ops:x.oponentes || [], turnos:x.turnos || 0})); emite('perfil'); };
  // o deck de uma partida antiga pode ter mudado de nome ou sumido
  V.deckDe = nome=>{ const s = String(nome || '').replace(/\.(dck|txt)$/i,''), d = D.DECKS.find(x=>x.arquivo && (x.arquivo.replace(/\.(dck|txt)$/i,'') === s || x.nomeTodo === s)); const fora = /^@chefe\/campanha/.test(s) ? 'Deck da campanha' : /^@chefe\/deckdia/.test(s) ? 'Deck do dia' : /^@/.test(s) ? curto(s.split('/').pop()) : curto(s); return d || {...pose(null), id:s, nome:lim(fora) || 'Outro deck', cmd:'', cor:'', cartas:[], sumiu:true}; };
  let saldoEm = 0;   // a foto dos amigos chega com alguns segundos de atraso: logo depois de uma compra, vale a resposta da compra
  V.poeFoto = a=>{ if (!a) return; V.amigos = a; window.naoTraduzir(Object.values(a).flatMap(l=>Array.isArray(l) ? l.map(x=>x && x.nome) : [])); const f = a.foto; if (f){ V.foto = f; if (f.nivel) V.nivel = f.nivel; if (V.C && f.ouro !== undefined && !V.segura && Date.now()-saldoEm > 12000) V.saldoNovo(f, true); } emite('amigos', a); };
  V.leAmigos = async ()=>V.poeFoto(await pega('/api/amigos', undefined, null));
  V.saldoNovo = (s, foto)=>{ const B = V.C && V.C.B; if (!B) return; if (!foto) saldoEm = Date.now(); for (const k of ['boosters','boostersAbismo']) if (s[k] !== undefined) B[k] = +s[k]; if (s.ouro !== undefined && +s.ouro !== B.ouro) V.C.mexeOuro(+s.ouro-B.ouro); emite('saldo'); };
  V.leSaldo = async ()=>{ const s = await pega('/api/loja', {acao:'saldo'}, null); if (!s || s.erro) return s; Object.assign(V.saldo, s); if (V.C) V.saldoNovo(s); return s; };
  // a coleção inteira. As novas ficam guardadas no navegador até a pessoa passar o rato nelas
  let lendo = null; V.leColecao = de0=>lendo && !de0 ? lendo : lendo = (async()=>{ const r = await pega('/api/loja', {acao:'colecao'}, null, 30000), l = r && r.colecao; if (!l){ lendo = null; return false; } l.forEach(c=>{ const k = chave(c); DB[k] = DB[k] || {n:c.nome, t:'', mc:'', ci:''}; DB[k].f = c.faixa; DB[k].sf = 1; }); await V.cartas(l); const B = V.C.B; B.col.clear(); l.forEach(c=>{ const k = chave(c); if (DB[k]){ DB[k].f = c.faixa; B.col.set(k, c.qtd || 1); } }); V.temColecao = true; V.colecaoEm = Date.now(); emite('colecao'); return true; })();
  // foil: o servidor guarda, pelo nome da carta, as versões que a pessoa tem e a que está ligada (nada = normal)
  const nomeK = k=>(DB[k] ? DB[k].n : ''), acha = (m,k)=>{ const n = nomeK(k); return m && n ? m[n] || m[frente(n)] : undefined; };
  V.foilDe = k=>acha(V.saldo.foilAtivo, k) || ''; V.foilsDe = k=>acha(V.saldo.minhasFoils, k) || [];
  V.poeFoil = async (k,tipo)=>{ const n = nomeK(k), m = V.saldo.minhasFoils || {}, r = await pega('/api/loja', {acao:'foil', nome:m[n] ? n : frente(n), tipo}); if (r && !r.erro) Object.assign(V.saldo, r); return r; };
  V.leCamp = async ()=>{ const r = await pega('/api/campanha', {acao:'estado'}, null); if (r && !r.erro) V.poeCamp(r); return r; };
  V.poeCamp = r=>{ delete r.livre; if (!(r.campanha && r.campanha.batalha > 15)) delete r.abismo; V.camp = r; const c = r.campanha; if (c){ const l = [c.comandante, ...(c.deck || [])]; CARTAS.CAMP = l.map((x,i)=>[1, chave(x), ...(i ? [] : ['c'])]); l.forEach(x=>{ const k = chave(x); if (!DB[k]) DB[k] = {n:x.nome, t:'', mc:'', ci:'', mv:0}; }); } else CARTAS.CAMP = []; if (r.ouro !== undefined && V.C) V.saldoNovo({ouro:r.ouro}); emite('campanha', r); };
  // os três cartazes da direita
  const data = ms=>new Date(+ms), falta = ms=>{ const h = (ms-Date.now())/36e5; return h < 0 ? 'trocando' : h < 1 ? `troca em ${Math.max(1, Math.ceil(h*60))} min` : `troca em ${Math.floor(h)}h`; }, rank = l=>(l || []).slice(0,6).map(a=>[a.eu ? 'Você' : lim(a.nome), `turno ${+a.turnos}, ${+a.vida} de vida`]);
  // forca = sem a cópia de um minuto da Mesa. O placar muda a cada vitória, então é lido de novo depois de cada partida e ao abrir o cartaz
  let vezEv = 0; V.leEventos = async forca=>{ const eu = ++vezEv, q = forca ? '?forcar=1' : '', [ch, nt, dd] = await Promise.all([pega('/api/chefe'+q, undefined, null), pega('/api/natal', undefined, null), pega('/api/deckDia'+q, undefined, null)]), l = [];
    await V.cartas([ch, dd].filter(x=>x && x.comandante).map(x=>x.comandante));
    if (ch && ch.comandante){ const c = GENTE[frente(ch.comandante.nome)] || pose(ch.comandante); l.push({id:'chefe', tipo:'Chefe do dia', nome:lim(frente(ch.comandante.nome)), ...c, pos:`${(c.rosto || [.5,.3])[0]*100}% ${(c.rosto || [.5,.3])[1]*80}%`, tempo:falta(ch.fim), oque:lim([ch.nome, ch.descricao].filter(Boolean).map(s=>window.t(s)).join('. '))+' '+window.t('Um contra um.')+' '+window.t(ch.euVenci ? 'Você já venceu este chefe hoje.' : 'A primeira vitória dá 250 XP.'), bt:ch.euVenci ? 'Enfrentar de novo' : 'Enfrentar', premio:'Às 20h, o primeiro lugar ganha mais 100 XP.', rank:rank(ch.ranking), rota:'/api/chefe', quem:'Chefe do dia', cmd:lim(frente(ch.comandante.nome)), feito:ch.euVenci}); }
    if (nt && nt.ativo){ const r = D.RIVAIS.noel; l.push({id:'natal', tipo:'Evento de Natal', nome:'Papai Noel', url:r.url, mini:MP+'noel.webp', x:r.rosto[0], y:r.rosto[1], zoom:1, rosto:r.rosto, pos:'50% 34%', tempo:window.t('até {d}', {d:data(nt.fim).toLocaleDateString(window.LOCAL,{day:'numeric', month:'long'})}), oque:window.t('Ele sabe quem se comportou este ano.')+' '+window.t(nt.euVenci ? 'Você já salvou o Natal: vença mais rápido para subir no ranking.' : 'A primeira vitória dá 2.500 de ouro, 5 boosters, 300 XP, a carta dele, o playmat Noite de Neve e o deck.'), bt:nt.euVenci ? 'Enfrentar de novo' : 'Enfrentar', premio:'No fim do evento, o primeiro lugar leva o título Rei do Polo Norte, o playmat Neve Dourada e 1.500 de ouro.', rank:rank(nt.ranking), rota:'/api/natal', quem:'Evento de Natal', cmd:'Papai Noel', feito:nt.euVenci}); }
    if (dd && dd.comandante){ const c = GENTE[frente(dd.comandante.nome)] || pose(dd.comandante); l.push({id:'dia', tipo:'Deck do dia', nome:lim(frente(dd.comandante.nome)), ...c, pos:`${(c.rosto || [.5,.3])[0]*100}% ${(c.rosto || [.5,.3])[1]*80}%`, tempo:falta(dd.fim), oque:lim(window.t(dd.descricao || dd.nome || '')), estrategia:lim(dd.estrategia || ''), bt:'Jogar com ele', premio:'Um deck diferente todo dia, contra um bot normal.', rank:null, rota:'/api/deckDia', cmd:lim(frente(dd.comandante.nome))}); }
    if (eu !== vezEv) return; [[ch,'chefe'],[nt,'natal'],[dd,'dia']].forEach(([r,id],i)=>{ const era = (!r || r.erro) && D.CARTAZES.find(c=>c.id === id); if (era) l.splice(i, 0, era); });   // sem resposta, fica o cartaz que já estava
    V.eventosEm = Date.now(); if (l.length) D.CARTAZES.splice(0, D.CARTAZES.length, ...l); const fim = Math.min(...[ch && +ch.fim, dd && +dd.fim].filter(x=>x > Date.now())); if (isFinite(fim)) clearTimeout(V.leEventos.t), V.leEventos.t = setTimeout(()=>V.leEventos(true), Math.min(fim-Date.now()+4000, 2e9)); emite('eventos'); };

  // ================================================================ o estado da partida, que a página de fora repassa a cada mudança
  V.estado = E=>{ const antes = V.fase; V.E = E; V.fase = E.fase; if (E.fase === 'jogo' && E.jogo){ if (antes !== 'jogo' || V.jogoDe !== E.eu){ V.cmds = {}; V.euNome = null; V.jogoDe = E.eu; } const m = H.comandantes(), eu = (E.jogo.jogadores || []).find(j=>j.eu); for (const n in m) if (m[n].length) V.cmds[n] = m[n]; if (eu && !E.assistindo) V.euNome = eu.nome; V.jogam = (E.jogo.jogadores || []).map(j=>j.nome); } emite('estado', {E, antes}); };
  // a atualização automática espera: recarregar no meio disso perderia o que a pessoa está fazendo
  V.ocupado = ()=>['editor','draft','exata','negocia'].includes((window.CLIENT || {est:{}}).est.sub) || !!document.querySelector('#abrir,#recado,.cenaF,#premioC') || !!(window.CLIENT && (CLIENT.lutando || CLIENT.passando));
  V.pede = oque=>emite('pede', oque); V.premios = l=>{ emite('premios', l); return true; }; V.erroMesa = (m,t)=>V.C.erroMesa(m,t); V.troca = id=>!!(V.C && V.C.troca && !V.C.lutando && V.C.troca(id));

  // ================================================================ começa: busca o que a primeira tela precisa e carrega as telas
  const TELAS = ['cartas','pacote','loja','vitrine','bancada','campanha','inicio','fim','analise','outras','video/maleta','bazar','partida','natal','amigo','premio','escolhe','maestria','client'];
  const poe = u=>new Promise((ok, no)=>{ const s = document.createElement('script'); s.src = `client/${u}.js?v=47`; s.async = false; s.onload = ok; s.onerror = ()=>no(new Error('não carregou '+u)); document.body.append(s); });
  (async()=>{ D.CARTAZES.length = 0; CARTAS.DECKS = {}; D.AMIGOS.length = 0; D.SALAS.length = 0; D.DECKS.length = 0;
    const lento = ms=>new Promise(k=>setTimeout(k, ms));
    await Promise.all([V.leDecks(), V.lePerfil(), V.leSaldo(), V.leCamp(), Promise.race([V.leEventos(), lento(2500)]), Promise.race([V.leAmigos(), lento(2500)]), Promise.race([pega('/api/playmat', undefined, {}).then(r=>{ V.mat = r || {}; emite('playmat'); }), lento(2500)])]);
    // telas que se mexem: nada é pintado com o menu escondido, e a opção de reduzir animações deixa tudo parado
    Tentaculos.pausa = ()=>!H.visivel; Tentaculos.parado = ()=>!!(H.cfg || {}).reduzir;
    if (!D.DECKS.length) D.DECKS.push(VAZIO); V.mat = V.mat || {}; await Promise.all(TELAS.map(poe)); H.liga(V); V.lePassados(); })().catch(e=>console.error('client novo:', e));
  return V;
})();
