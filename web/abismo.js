// Mundo 2, O Abismo: abre o mapa (campanha-abismo.html) por cima da Mesa, toca as cutscenes na hora certa e volta ao mapa depois da partida.
// As batalhas viajam com 100 somado (103 = batalha 3 do mundo 2). Na mesa de teste o servidor manda "livre": joga com um deck seu e tudo fica aberto.
(()=>{
  const TESTE = /[?&]luta=mundo2\b/.test(location.search);
  let ultimo = null, aberto = null, abrindo = false;   // ultimo = resultado da última batalha; aberto = o mapa na tela
  const nomeDeck = ()=>{ const d = (decks||[]).find(x=>x.arquivo === localGet('meuDeck')); return d ? nomeDeckCurto(d) : ''; };
  function fechar(){ if (aberto){ aberto.solta(); aberto = null; } }

  window.abrirAbismo = async function(op = {}){
    if (aberto || abrindo) return;
    abrindo = true;
    try { await abrir(op); } finally { abrindo = false; }
  };
  async function abrir(op){
    const r = op.r || await post('/api/campanha', {acao:'estado'});
    if (r.erro){ avisoLocal(r.erro); return; }
    if (!r.abismo){ avisoLocal('O Abismo ainda está fechado: derrote o Krenko primeiro.'); return; }
    if (r.livre && !(decks||[]).length) try { decks = await (await fetch('/api/decks')).json(); } catch(e){}
    if (r.livre && !nomeDeck()){ const d = (decks||[]).find(x=>!x.chefe); if (d) localSet('meuDeck', d.arquivo); }
    const fr = document.createElement('iframe'); fr.id = 'frameAbismo'; fr.src = 'campanha-abismo.html'; fr.allow = 'autoplay';
    fr.style.cssText = 'position:fixed;inset:0;width:100vw;height:100vh;border:0;z-index:9300;background:#070406';
    const mandar = m => fr.contentWindow && fr.contentWindow.postMessage(m, '*');
    const estado = ()=>({estado:r.abismo, livre:!!r.livre, soAbismo:!r.campanha, deck:nomeDeck(), ouro:r.ouro ?? (((amigos && amigos.foto) || {}).ouro || 0), venceu:op.venceu || 0, batalha:op.batalha || 0, concluido:!!op.concluido, chegou:!!op.chegou,
      cfg:{limpo:cfgApp.visual === 'limpo', reduzir:!!cfgApp.reduzir, som:cfgApp.somFx !== false, vol:cfgApp.volFx ?? 50}});
    // a primeira vez começa pela cutscene; o mapa carrega por baixo dela
    let cena = !r.abismo.entrada, carregou = false;
    const mostrar = ()=>{ if (!cena && carregou){ mandar(estado()); fr.contentWindow.focus(); } };
    const ouvir = e=>{
      if (!e.data || !e.data.campanha || e.source !== fr.contentWindow) return;
      const a = e.data.acao;
      if (a === 'pronta'){ carregou = true; mostrar(); }
      if (a === 'fechar') fechar();
      if (a === 'editar'){ fechar(); abrirEditorDeck(); }
      if (a === 'mundo1'){ fechar(); mostrarCampanha(r.campanha); }
      if (a === 'cena') tocarCutscene(e.data.nome, ()=>fr.contentWindow && fr.contentWindow.focus());
      if (a === 'trocarDeck') trocarDeck();
      if (a === 'jogar') jogar(e.data);
    };
    function trocarDeck(){
      fr.style.visibility = 'hidden'; let vigia = 0;
      const volta = ()=>{ clearInterval(vigia); fr.style.visibility = ''; mandar({deck:nomeDeck()}); };
      escolherDeckChefe({nome:'O Abismo', comandante:{nome:'O Abismo'}, aoEscolher:d=>{ localSet('meuDeck', d); volta(); }}, localGet('meuDeck'));
      vigia = setInterval(()=>{ if ($('#modal').classList.contains('oculto')) volta(); }, 250);
    }
    async function jogar(d){
      const deck = r.livre ? localGet('meuDeck') : null, meu = r.livre ? (((decks||[]).find(x=>x.arquivo === deck)||{}).comandantes||[])[0] || {nome:nomeDeck()} : r.campanha.comandante;
      if (r.livre && !localGet('lutaVisao')){ localSet('lutaVisao', '1'); visao = '3d'; localSet('visao', '3d'); }
      krampusJogo = false; ultimo = null;
      const fim = telaVsChefe(meu, d.comandante, `Mundo 2 · Batalha ${d.batalha}`);
      fechar();
      const x = await post('/api/campanha', Object.assign({acao:'jogar', n:100 + d.batalha}, deck ? {deck} : {}));
      if (x && x.erro){ fim(); avisoLocal(x.erro); abrirAbismo({batalha:d.batalha}); }
    }
    window.addEventListener('message', ouvir);
    aberto = {solta(){ window.removeEventListener('message', ouvir); fr.remove(); }};
    document.body.appendChild(fr);
    if (cena) tocarCutscene('mundo2-entrada', ()=>{ cena = false; op.chegou = true; r.abismo.entrada = true; post('/api/campanha', {acao:'abismoVisto'}); mostrar(); });
  }

  // o fim da partida: guarda o resultado, para o mapa pintar o caminho quando voltar
  window.abismoFimHtml = function(c){
    ultimo = c;
    const b = `<button class="pri peq" onclick="voltarAbismo()">Voltar ao Abismo</button>`;
    if (!c.venceu) return `<div class="deckGanho">Batalha ${c.batalha} perdida. Tente de novo quando quiser. ${b}</div>`;
    return `<div class="deckGanho"><b>Batalha ${c.batalha} vencida!</b>${c.booster ? ' Você ganhou 1 booster do Abismo.' : ''}${c.mundoConcluido ? ' Você completou o Mundo 2!' : c.liberou ? ` A batalha ${c.liberou} foi liberada.` : ''} ${c.mundoConcluido ? '<button class="pri peq" onclick="fimDoAbismo()">Ver o que aconteceu</button>' : b}</div>`;
  };
  const volta = extra => { const c = ultimo; ultimo = null; abrirAbismo(Object.assign(c ? {venceu:c.liberou ? c.batalha : 0, batalha:c.venceu ? 0 : c.batalha} : {}, extra)); };
  window.voltarAbismo = function(){ post('/api/sair'); irPara('menu'); volta(); };
  // Sheoldred caiu: cutscene de vitória e a tela de mundo concluído, já em cima do mapa
  let tocando = false;
  window.fimDoAbismo = function(){ if (tocando) return; tocando = true; tocarCutscene('mundo2-vitoria', ()=>{ tocando = false; fechar(); post('/api/sair'); irPara('menu'); volta({venceu:0, batalha:15, concluido:true}); }); };

  // mesa de teste (/?luta=mundo2): abre direto no mapa e volta para ele quando a partida acaba
  if (TESTE){
    let eraJogo = false;
    setInterval(()=>{ const f = E && E.fase;
      if (f === 'jogo') eraJogo = true;
      else if (f === 'lobby' && eraJogo && !tocando){ eraJogo = false; if (!aberto) volta(); } }, 700);
    addEventListener('load', ()=>setTimeout(()=>{ if (!E || !E.fase || E.fase === 'lobby') abrirAbismo(); else eraJogo = true; }, 700));
  }
})();
