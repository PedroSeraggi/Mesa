// Mundo 1, Terras de Origem: abre o mapa (campanha-mundo.html) por cima da Mesa, começa as batalhas e volta ao mapa depois da partida. O par dele no mundo 2 é o abismo.js.
(()=>{
  let ultimo = null, aberto = null;   // ultimo = resultado da última batalha; aberto = o mapa na tela
  function fechar(){ if (aberto){ aberto.solta(); aberto = null; } }

  // op: venceu = batalha que acabou de cair (o mapa pinta o caminho até a próxima); batalha = qual mostrar; concluido = o Krenko caiu agora
  window.mostrarCampanha = function(c, op = {}){
    $('#campSub').textContent = `Batalha ${Math.min(c.batalha,15)} de 15`;
    fechar();
    const fr = document.createElement('iframe'); fr.id = 'frameCampanha'; fr.src = 'campanha-mundo.html'; fr.allow = 'autoplay';
    fr.style.cssText = 'position:fixed;inset:0;width:100vw;height:100vh;border:0;z-index:9300;background:#090705';
    const ouvir = e=>{
      if (!e.data || !e.data.campanha || e.source !== fr.contentWindow) return;
      const a = e.data.acao;
      if (a === 'pronta'){
        fr.contentWindow.postMessage({estado:c, ouro:((amigos && amigos.foto) || {}).ouro || 0, venceu:op.venceu || 0, batalha:op.batalha || 0, concluido:!!op.concluido,
          cfg:{limpo:cfgApp.visual === 'limpo', reduzir:!!cfgApp.reduzir, som:cfgApp.somFx !== false, vol:cfgApp.volFx ?? 50}}, '*');
        fr.contentWindow.focus();
      }
      if (a === 'fechar') fechar();
      if (a === 'editar'){ fechar(); abrirEditorDeck(); }
      if (a === 'bazar') abrirBazar();
      if (a === 'abismo'){ fechar(); abrirAbismo(); }
      if (a === 'cena') tocarCutscene(e.data.nome, ()=>fr.contentWindow && fr.contentWindow.focus());
      if (a === 'jogar') jogar(c, e.data);
    };
    window.addEventListener('message', ouvir);
    aberto = {solta(){ window.removeEventListener('message', ouvir); fr.remove(); }};
    document.body.appendChild(fr);
  };
  // mesma entrada do Chefe do dia: o seu comandante contra o da batalha, até a partida ficar pronta
  async function jogar(c, d){
    const ops = d.oponentes || [], n = d.batalha, papel = ops.length > 1 ? `${ops[0][0]} e mais ${ops.length - 1}` : ops[0] ? ops[0][0] : `Batalha ${n}`;
    const fim = telaVsChefe(c.comandante || {nome:''}, {nome:ops[0] ? ops[0][1] : ''}, papel);
    ultimo = null; fechar();
    const r = await post('/api/campanha', {acao:'jogar', n});
    if (r && r.erro){ fim(); avisoLocal(r.erro); mostrarCampanha(c, {batalha:n}); }
  }

  // o fim da partida: guarda o resultado, para o mapa pintar o caminho quando voltar
  window.mundo1FimHtml = function(c){
    ultimo = c;
    const b = `<button class="pri peq" onclick="voltarCampanha()">Voltar à campanha</button>`;
    if (!c.venceu) return `<div class="deckGanho">Batalha ${c.batalha} perdida. Ajuste o deck e tente de novo quando quiser. ${b}</div>`;
    return `<div class="deckGanho"><b>Batalha ${c.batalha} vencida!</b>${c.booster ? ' Você ganhou 1 booster.' : ''}${c.mundoConcluido ? ' Você completou o Mundo 1!' : c.liberou && c.liberou <= 15 ? ` A batalha ${c.liberou} foi liberada.` : ''} ${c.mundoConcluido ? '<button class="pri peq" onclick="fimDoMundo1()">Ver o que aconteceu</button>' : b}</div>`;
  };
  async function volta(extra){
    const c = ultimo; ultimo = null; post('/api/sair'); irPara('menu');
    const r = await post('/api/campanha', {acao:'estado'});
    if (r.erro || !r.campanha){ if (r.erro) avisoLocal(r.erro); return; }
    mostrarCampanha(r.campanha, Object.assign(c ? {venceu:c.liberou ? c.batalha : 0, batalha:c.venceu ? 0 : c.batalha} : {}, extra));
  }
  window.voltarCampanha = ()=>volta();
  // o Krenko caiu: cutscene de vitória, a tela de mundo concluído e o portal se abrindo no mapa
  let tocando = false;
  window.fimDoMundo1 = function(){ if (tocando) return; tocando = true; tocarCutscene('mundo1-vitoria', ()=>{ tocando = false; volta({venceu:0, batalha:0, concluido:true}); }); };
})();
