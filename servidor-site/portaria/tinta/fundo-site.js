// O fundo vivo das páginas de fora (início e entrar) e a pincelada que passa de uma página para a outra.
// Usa o mesmo motor do client (palco.js). Sem placa de vídeo, fica a imagem parada que já está no #semGL.
const Site = (()=>{
  const $ = s=>document.querySelector(s), html = document.documentElement, calmo = matchMedia('(prefers-reduced-motion:reduce)'), ARTE = '/portaria/arte/';
  let fundo = null, cortina = null, ant = 0, lento = 17, revisa = 0, sujo = 0, atual = null; const FOCO = {};
  const dePe = ()=>innerWidth < 760 || innerWidth < innerHeight*.9, anima = ()=>!calmo.matches;
  // em pé (celular) a arte fica em cima e o texto embaixo; deitado, a arte fica à direita
  function arruma(c){ if (!fundo) return; const p = dePe(); fundo.foco = p ? [.5, .30] : (c.foco || [.665, .47]); fundo.larg = p ? .72 : (c.larg || 1); fundo.texto = p ? -.2 : (c.texto ?? .56); fundo.lateral = p ? 0 : .3; fundo.baixo = p ? .96 : (c.baixo ?? .5); fundo.abafaAlvo = c.abafa ?? 0; fundo.vivo = anima() ? 1 : 0; sujo = 3; }
  const nome = c=>typeof c === 'string' ? c : c.arte;
  async function pinta(c, dur=1.5){ if (!fundo){ if (c.arte) $('#semGL').style.backgroundImage = `url(${ARTE}${c.arte}.webp)`; atual = c.arte; return; } arruma(c); if (c.arte === atual) return; atual = c.arte;
    try { await fundo.mostra({url:ARTE+c.arte+'.webp', x:c.x ?? .5, y:c.y ?? .4, zoom:c.zoom ?? 1}, anima() ? dur : 0); sujo = 3; html.classList.add('pintado'); } catch(e){ console.info('fundo:', e.message); } }
  function laco(a){ requestAnimationFrame(laco); if (!fundo || document.hidden || Site.pausa && fundo.prog >= 1){ ant = a; return; } const dt = a-ant, trocando = fundo.prog < 1;
    if (!trocando && !sujo && (!anima() || dt < 30)) return;   // parado gasta metade
    ant = a; if (sujo) sujo--; fundo.quadro(a);
    if (dt < 400){ lento = lento*.95+dt*.05; if (lento > 45 && a > revisa && fundo.escala > .4){ fundo.escala = Math.max(.4, fundo.escala*.78); revisa = a+2500; lento = 30; } } }
  function liga(primeira){
    try { fundo = new Palco.Fundo($('#palco')); fundo.escala = Math.min(1, dePe() ? .8 : 1500/innerWidth); } catch(e){ html.classList.add('semGL'); console.info('sem fundo vivo:', e.message); fundo = null; }
    if (fundo){ $('#palco').addEventListener('webglcontextlost', e=>{ e.preventDefault(); fundo = null; html.classList.add('semGL'); html.classList.remove('pintado'); }); addEventListener('resize', ()=>{ if (Site.cena) arruma(Site.cena); }); }
    Site.cena = primeira; revisa = performance.now()+5000; pinta(primeira, 0); requestAnimationFrame(laco); chega(); }
  // ---------- de uma página para a outra
  function abreCortina(){ if (cortina || !anima()) return cortina; try { cortina = new Palco.Cortina($('#cortina')); cortina.escala = .7; } catch(e){ cortina = null; } return cortina; }
  const passo = (seg, f)=>new Promise(ok=>{ let t0 = 0; const q = a=>{ t0 = t0 || a-8; const u = Math.min(1, (a-t0)/1000/seg); cortina.g.tamanho(cortina.escala); f(u); u < 1 ? requestAnimationFrame(q) : ok(); }; requestAnimationFrame(q); });
  let saindo = false;
  async function sai(url){ if (saindo) return; saindo = true; if (!abreCortina()){ location.href = url; return; } const s = Math.random()*50; try { sessionStorage.setItem('mesaPassa','1'); } catch(e){} $('#cortina').style.display = ''; await passo(.36, u=>cortina._cortina(u, 0, 1, s)); location.href = url; }
  async function chega(){ if (!html.classList.contains('coberto')) return; if (!abreCortina()){ html.classList.remove('coberto'); return; } const s = Math.random()*50; $('#cortina').style.display = ''; cortina.g.tamanho(cortina.escala); cortina._cortina(1, 0, 1, s); html.classList.remove('coberto');
    await Promise.race([document.fonts.ready, new Promise(k=>setTimeout(k, 700))]); await passo(.55, u=>cortina._cortina(1, u, 1, s)); $('#cortina').style.display = 'none'; }
  addEventListener('pageshow', e=>{ if (e.persisted){ saindo = false; html.classList.remove('coberto'); $('#cortina').style.display = 'none'; try { sessionStorage.removeItem('mesaPassa'); } catch(x){} } });
  document.addEventListener('click', e=>{ const a = e.target.closest('a[data-passa]'); if (!a || e.ctrlKey || e.metaKey || e.shiftKey || e.button) return; e.preventDefault(); sai(a.href); });
  document.addEventListener('pointerover', e=>{ if (e.target.closest && e.target.closest('a[data-passa]')) abreCortina(); }, {passive:true});   // compila antes do clique
  return {liga, abre:chega, pinta:(c,d)=>{ Site.cena = c; return pinta(c, d); }, sai, anima, dePe, prepara:c=>{ if (fundo) fundo.arte(ARTE+c+'.webp').catch(()=>{}); }, get fundo(){ return fundo; }, cena:null};
})();
