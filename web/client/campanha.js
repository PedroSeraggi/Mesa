// Campanha: os mapas dos dois mundos dentro da aba. As pinturas e o motor moram em mapas/ (copiados do jogo por Commander/mundo1-mapa/leva_previa.py); aqui fica o que liga o mapa ao client.
window.MODULOS = window.MODULOS || [];
MODULOS.push(C=>{
  const {$, est, guarda, Som, avisa, anima, fechaTudo, B} = C, D = DADOS, X = VIVO, H = X.H, html = document.documentElement;
  // retratos dos chefes do Abismo, com o ponto que a tinta do duelo procura
  const FOCO = [[.50,.24],[.46,.24],[.62,.30],[.52,.26],[.50,.18],[.55,.36],[.50,.42],[.42,.30],[.52,.24],[.38,.30],[.42,.26],[.46,.34],[.50,.28],[.58,.28],[.52,.20]];
  // em que batalha a pessoa está em cada mundo (16 = mundo terminado) e de que cor começou: tudo do servidor. Só o mundo que está aberto na tela fica guardado aqui
  let olha = guarda.le('campMundo', 0); const camp = ()=>(X.camp || {}).campanha, abis = ()=>(X.camp || {}).abismo, aberto = ()=>!!(X.camp || {}).livre || !!camp() && camp().batalha > 15;
  const batalha = m=>m === 2 ? +(abis() || {}).batalha || 1 : +(camp() || {}).batalha || 1, venceu = m=>((m === 2 ? abis() : camp()) || {}).vencidas || Array.from({length:batalha(m)-1},(_,i)=>i+1);
  // sem escolha, abre no mundo em que a pessoa está jogando
  const mundo = ()=>aberto() && (olha || (camp().batalha > 15 ? 2 : 1)) === 2 ? 2 : 1, poeMundo = m=>{ olha = m; guarda.poe('campMundo', m); };
  let fr = null, vez = 0, dito = null;   // dito = o que o mapa aberto está mostrando
  const cfg = ()=>({embutido:true, topo:$('#barra').offsetHeight, limpo:est.visual === 'limpo', reduzir:!anima(), som:est.som > 0, vol:100*Math.min(1, est.som*est.som*.9)});
  const manda = m=>{ if (fr && fr.contentWindow) fr.contentWindow.postMessage(m, '*'); };
  // op: mundo = o da batalha que acabou (vencer a 15 abre o Abismo, e o fim é nas Terras de Origem); venceu = batalha que acabou de cair; batalha = qual mostrar; concluido, chegou = telas de fim e de chegada; espera = só começa quando isto terminar (a cutscene por cima)
  function montaCampanha(op={}){ fechaMapa(); if (!X.camp || X.camp.erro){ $('#v-campanha').innerHTML = `<div class="semCamp"><h1>Campanha</h1><p class="sub">${X.limpo((X.camp || {}).erro || 'A Mesa ainda não falou com o servidor.')}</p><button class="bt ouro" data-x="campTenta">Tentar de novo</button></div>`; return; } if (!camp()) return C.montaInicio(); if (op.mundo) poeMundo(op.mundo); const m = mundo(), eu = ++vez, f = document.createElement('iframe'); f.className = 'mapaF'; f.title = m === 2 ? 'Mapa do Abismo' : 'Mapa das Terras de Origem'; f.allow = 'autoplay'; f.src = `client/mapas/campanha-${m === 2 ? 'abismo' : 'mundo'}.html?v=46`; fr = f; $('#v-campanha').replaceChildren(f);
    return new Promise(ok=>{ f.aoAbrir = async ()=>{ const img = f.contentDocument.querySelector('#mapa'); await Promise.all([img && img.decode().catch(()=>{}), op.espera]); if (eu !== vez) return ok(); const b = batalha(m); dito = {m, b, v:venceu(m)};
        manda({estado:{batalha:b, vencidas:venceu(m)}, livre:!!X.camp.livre, ouro:B.ouro, cfg:cfg(), venceu:op.venceu || 0, batalha:op.batalha || 0, concluido:!!op.concluido, chegou:!!op.chegou}); if (!$('#veu').classList.contains('on')) f.contentWindow.focus({preventScroll:true}); setTimeout(()=>{ if (eu === vez && fr) est.pausa = true; }, 1200); ok(); }; setTimeout(ok, 4000); }); }
  function fechaMapa(){ vez++; dito = null; if (fr){ fr.remove(); fr = null; est.pausa = false; } }
  // cutscene a tinta por cima de tudo
  function cena(nome){ return new Promise(ok=>{ const c = document.createElement('iframe'); c.className = 'cenaF'; c.title = 'Cutscene'; c.allow = 'autoplay'; c.src = 'client/mapas/cutscene-tinta.html?c='+nome; manda({pausa:true}); const fim = e=>{ if (e.source !== c.contentWindow || !e.data || e.data.acao !== 'fim') return; removeEventListener('message', fim); c.remove(); manda({pausa:false}); if (fr) fr.contentWindow.focus(); ok(); }; addEventListener('message', fim); c.onload = ()=>c.contentWindow.focus(); document.body.append(c); }); }
  // duas ou mais cutscenes seguidas, sem aparecer o que está atrás no meio
  async function cenas(l){ const p = document.createElement('div'); p.className = 'cenaF'; document.body.append(p); for (const n of l) await cena(n); p.remove(); }
  C.acoes.campTenta = async ()=>{ await X.leCamp(); montaCampanha(); };
  // o primeiro deck foi escolhido: a abertura, a chegada ao mundo e o mapa na batalha 1
  async function comecaCampanha(cor){ const r = await X.pega('/api/campanha', {acao:'escolher', cor}); if (r && r.erro){ avisa(X.limpo(r.erro)); return false; } X.poeCamp(Object.assign({}, X.camp, r)); poeMundo(1); X.leColecao(true); const c = cenas(['abertura','mundo1-entrada']); setTimeout(()=>montaCampanha({chegou:true, espera:c}), 700); return true; }
  async function entraAbismo(){ if (!aberto()) return avisa('Derrote o Krenko para abrir o portal.'); poeMundo(2); if ((abis() || {}).entrada) return C.cruza(1, ()=>montaCampanha()); X.pega('/api/campanha', {acao:'abismoVisto'}).then(()=>X.leCamp()); const c = cena('mundo2-entrada'); setTimeout(()=>montaCampanha({chegou:true, espera:c}), 700); }
  addEventListener('message', e=>{ const d = e.data; if (!fr || e.source !== fr.contentWindow || !d || !d.campanha) return; const a = d.acao;
    if (a === 'pronta') fr.aoAbrir(); if (C.passando || C.lutando) return;
    if (a === 'clique') C.respinga(d.x, d.y, .9); if (a === 'fechar') fechaTudo(); if (a === 'editar') C.acoes.campDeck(); if (a === 'cena') cena(d.nome); if (a === 'abismo') entraAbismo(); if (a === 'bazar') C.vai('loja'); if (a === 'mundo1'){ poeMundo(1); C.cruza(-1, ()=>montaCampanha()); }
    if (a === 'jogar') joga(d.batalha); });
  function joga(n){ const m = mundo(), f = D.FASES[n-1], quem = n === 15 ? 'Chefe do mundo' : 'Batalha '+n, no = fr.contentWindow.eval('BAT')[n-1];
    const rivais = m === 1 ? f.d : [{deck:no.d, cmd:no.c[0], url:D.G+`a-${String(n).padStart(2,'0')}.webp`, x:FOCO[n-1][0], y:FOCO[n-1][1], zoom:1}]; Som.toca('jogar'); manda({pausa:true}); const l = rivais.map(x=>Object.assign({quem}, x, m === 2 ? {rosto:[x.x, x.y]} : {}));
    C.luta({camp:{n, mundo:m}, lista:[{...comandanteCampanha(), quem:D.PERFIL.nome}, ...l], inicia:()=>X.pega('/api/campanha', {acao:'jogar', n:m === 2 ? 100+n : n}, undefined, 60000)}).then(foi=>{ if (!foi) manda({pausa:false}); }); }
  // quem comanda o deck da campanha: a arte grande quando é um dos iniciais, ou a da carta
  function comandanteCampanha(){ const c = camp(); if (!c) return {...X.pose(null), nome:'Deck da campanha', cmd:'', cor:'', cartas:[]}; const nome = X.limpo(String(c.comandante.nome).split(' // ')[0]), i = C.inicial(c.corInicial || c.cor), k = X.chave(c.comandante); return i && i.cmd === nome ? i : {...X.pose(c.comandante), id:'camp', nome:'Deck da campanha', cmd:nome, cor:(CARTAS.DB[k] || {}).ci || String(c.cor || '').replace(/[^WUBRG]/g,''), cartas:[], carta:X.img(k)}; }
  addEventListener('resize', ()=>manda({cfg:cfg()}));
  setTimeout(()=>['mundo1/mapa.jpg','abismo/mapa.jpg'].forEach(u=>{ new Image().src = 'client/mapas/'+u; }), 5000);   // deixa as pinturas no cache: a aba abre na hora
  // uma vitória que só chegou do servidor com o mapa já aberto entra nele na hora
  X.quando('campanha', ()=>{ if (!fr || !dito || !camp()) return; const {m, b, v} = dito, b2 = batalha(m), v2 = venceu(m), nova = v2.find(n=>!v.includes(n)) || 0; if (b2 === b && !nova) return; dito = {m, b:b2, v:v2}; manda({estado:{batalha:b2, vencidas:v2}, livre:!!X.camp.livre, ouro:B.ouro, cfg:cfg(), venceu:nova}); });
  X.quando('campanha', ()=>{ const a = camp() && camp().batalha > 15 || !!(X.camp || {}).livre; if (est.mundo1 !== a){ est.mundo1 = a; C.trocouMundo && C.trocouMundo(); } });
  est.mundo1 = !!X.camp && aberto();
  return {montaCampanha, fechaMapa, comecaCampanha, cutscene:cena, comandanteCampanha, cfgMapa:()=>manda({cfg:cfg()}), pausaMapa:v=>manda({pausa:v}), passaMapa:d=>manda({passa:d}), cenaCampanha:()=>{ const n = Math.min(15, batalha(1)); return Object.assign({}, D.FASES[n-1].d[0]); }};
});
