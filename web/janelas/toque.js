// A partida no toque: segurar uma carta mostra ela grande, a mão fechada abre no primeiro toque (em vez de já jogar a carta)
// e, em pé, a fila de oponentes acompanha de quem é a vez e onde estão os alvos. No mouse nada disto roda.
(()=>{
  const q = s=>document.querySelector(s), CELULAR = matchMedia('(max-width:700px),(max-height:480px)'), EM_PE = matchMedia('(max-width:700px) and (min-height:481px)');
  let toque = false, relogio = 0, ini = null, segurou = false, soltou = 0;
  window.ehToque = ()=>toque; window.noCelular = ()=>CELULAR.matches;

  const cartaDe = t=>t.closest && t.closest('.carta[data-id]'), solta = ()=>{ clearTimeout(relogio); ini = null; };
  const fechaMao = ()=>q('#mao').classList.remove('maoToque'), maoAberta = ()=>q('#mao').matches('.aberta,.maoToque');
  addEventListener('pointerdown', e=>{
    toque = e.pointerType === 'touch' || e.pointerType === 'pen'; if (!toque) return;
    esconderHover(); solta(); segurou = false;
    if (e.target.closest && !e.target.closest('#mao')) fechaMao();
    const c = cartaDe(e.target); if (!c) return;
    ini = {x:e.clientX, y:e.clientY};
    relogio = setTimeout(()=>{ if (!ini) return; segurou = true; cancelarArraste(); mostrarPreview(c.dataset.id); }, 380);
  }, true);
  addEventListener('pointermove', e=>{ if (ini && !segurou && Math.hypot(e.clientX-ini.x, e.clientY-ini.y) > 9) solta(); }, true);
  for (const f of ['pointerup','pointercancel']) addEventListener(f, ()=>{ if (segurou){ esconderHover(); soltou = performance.now(); } solta(); segurou = false; }, true);
  // o menu do botão direito também dispara ao segurar o dedo: no toque quem responde é a carta grande
  addEventListener('contextmenu', e=>{ if (toque && cartaDe(e.target)){ e.preventDefault(); e.stopImmediatePropagation(); } }, true);
  addEventListener('click', e=>{
    if (!toque) return;
    if (performance.now()-soltou < 350){ soltou = 0; e.preventDefault(); e.stopImmediatePropagation(); return; }   // só estava lendo a carta
    if (!e.target.closest || !e.target.closest('#mao .maoCartas')) return;
    if (!maoAberta()){ q('#mao').classList.add('maoToque'); e.preventDefault(); e.stopImmediatePropagation(); if (!localGet('dicaToque')){ localSet('dicaToque', '1'); avisoLocal(window.t('Segure uma carta para ver ela grande.')); } }
    else if (cartaDe(e.target) && cartaDe(e.target).classList.contains('jog')) setTimeout(fechaMao, 0);
  }, true);

  // câmera livre e Mesa 3D: um dedo no fundo move (ou gira) a câmera, dois dedos aproximam e afastam. A roda do mouse já sabe fazer o zoom: aqui só se pede
  const mesa = q('#mesa'), dedos = new Map(), camera = ()=>visao === 'livre' || visao === '3d'; let vao = 0, pinca = false;
  const vaoDe = ()=>{ const [a,b] = [...dedos.values()]; return Math.hypot(a.x-b.x, a.y-b.y); };
  mesa.addEventListener('pointerdown', e=>{
    if (!toque || !camera()) return; if (e.isPrimary){ dedos.clear(); pinca = false; }
    dedos.set(e.pointerId, {x:e.clientX, y:e.clientY, fundo:!e.target.closest('.carta,button,.stats,[data-zona],.mn,.placa3')});
    if (dedos.size === 2){ solta(); girando3 = null; vao = vaoDe(); pinca = true; }
    else if (visao === '3d' && dedos.get(e.pointerId).fundo) girando3 = {x:e.clientX, y:e.clientY, t:cam3.tilt, g:cam3.giro};
  });
  addEventListener('pointermove', e=>{
    const d = dedos.get(e.pointerId); if (!d) return; const dx = e.clientX-d.x, dy = e.clientY-d.y; d.x = e.clientX; d.y = e.clientY;
    if (dedos.size === 2){ const [a,b] = [...dedos.values()], v = vaoDe(), r = v/(vao||v); if (r > 1.09 || r < .92){ vao = v; mesa.dispatchEvent(new WheelEvent('wheel', {deltaY:r > 1 ? -100 : 100, clientX:(a.x+b.x)/2, clientY:(a.y+b.y)/2, bubbles:true, cancelable:true})); } }
    else if (visao === 'livre' && d.fundo && !pinca){ cam.x += dx; cam.y += dy; aplicarCamera(); }
  });
  for (const f of ['pointerup','pointercancel']) addEventListener(f, e=>{ if (dedos.delete(e.pointerId) && pinca) soltou = performance.now(); });

  // em pé os oponentes ficam numa fila que rola para o lado
  let vez = '', pediu = '', quadro = 0;
  const mesa0 = window.desenharMesa; window.desenharMesa = function(){
    mesa0(); if (!EM_PE.matches) return;
    const m = mesa, ops = [...m.querySelectorAll(':scope > .tab:not([data-eu])')], ativo = ops.find(t=>t.classList.contains('ativo')), nome = ativo ? ativo.dataset.jog : '';
    const leva = t=>m.scrollTo({left:t.offsetLeft, behavior:'smooth'});
    if (nome !== vez){ vez = nome; if (ativo) leva(ativo); }
    // alvo só em quem está fora da vista: vai até ele, uma vez por pedido (depois a pessoa rola como quiser)
    const com = [...m.querySelectorAll(':scope > .tab')].filter(t=>t.matches('.tabAlvo') || t.querySelector('.carta.alvo')), k = com.length && E.prompt ? E.prompt.tipo+'|'+E.prompt.msg : '';
    if (k !== pediu){ pediu = k; const w = m.clientWidth, vis = t=>t.hasAttribute('data-eu') || (t.offsetLeft < m.scrollLeft+w*.6 && t.offsetLeft+t.offsetWidth > m.scrollLeft+w*.4); if (k && !com.some(vis)) leva(com[0]); }
  };
  mesa.addEventListener('scroll', ()=>{ if (!EM_PE.matches || quadro) return; quadro = requestAnimationFrame(()=>{ quadro = 0; if (E && E.jogo) desenharSetas(); }); }, {passive:true});
  for (const m of [CELULAR, EM_PE]) m.addEventListener('change', ()=>{ if (CELULAR.matches) q('#lateral').classList.add('fechado'); if (E && E.jogo) desenhar(); });
})();
