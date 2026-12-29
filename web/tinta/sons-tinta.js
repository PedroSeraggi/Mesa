// Toca os sons dos efeitos de tinta (web/tinta/sons).
// SonsTinta.toca('destruir-R', {vel, de, contato}) : vel = camera lenta, de = instante do desenho em que comeca, contato = instante da pancada
const SonsTinta = (()=>{
  const TOMADAS = {}; 'WUBRGCM'.split('').forEach(k=>{ TOMADAS['destruir-'+k] = TOMADAS['acerto-'+k] = 2; });
  Object.assign(TOMADAS, {golpe:3, morre:3, 'golpe-duplo':2, 'golpe-mata':2, 'dano-grande':2, 'exila-sozinho':2, 'ficha-entra':2, 'ficha-some':2, transforma:2, 'na-pilha':2, 'ficha-foi':2, 'golpe-segundo':2, marcador:3});
  // quanto o tom varia a cada vez, para o que toca muito nao cansar; o que tem melodia nao varia
  const VARIA = {golpe:.09, 'golpe-segundo':.05, 'ficha-foi':.08, 'golpe-duplo':.06, 'golpe-mata':.05, 'dano-grande':.03, morre:.13, 'ficha-some':.10, 'ficha-entra':.06, 'exila-sozinho':.06, 'na-pilha':.05, transforma:.04, marcador:.03, acerto:.05, destruir:.03};
  const PASTA = new URL('sons/', document.currentScript.src).href;
  let ctx = null, mestre = null, vol = .7; const bytes = new Map(), prontos = new Map(), ultima = {}, vivos = new Set();
  function abre(){
    if (!ctx){ try { ctx = new (window.AudioContext || window.webkitAudioContext)({latencyHint:'interactive'}); } catch(e){ return null; }
      const lim = ctx.createDynamicsCompressor(); lim.threshold.value = -4; lim.knee.value = 3; lim.ratio.value = 14; lim.attack.value = .002; lim.release.value = .12; mestre = ctx.createGain(); mestre.gain.value = vol; mestre.connect(lim).connect(ctx.destination); }
    return ctx; }
  const acorda = ()=>{ if (abre() && ctx.state === 'suspended') ctx.resume(); };   // o navegador so libera audio depois de um clique ou tecla
  ['pointerdown','keydown'].forEach(e=>addEventListener(e, acorda, {capture:true}));
  // cada som é baixado uma vez só e fica guardado no navegador; se trocar algum, suba o v
  const baixa = n=>{ if (!bytes.has(n)) bytes.set(n, fetch(PASTA+n+'.ogg?v=1', {cache:'force-cache'}).then(r=>{ if (!r.ok) throw new Error(n); return r.arrayBuffer(); }).catch(e=>{ bytes.delete(n); throw e; })); return bytes.get(n); };
  const carrega = n=>{ if (!prontos.has(n)) prontos.set(n, baixa(n).then(b=>abre().decodeAudioData(b.slice(0))).catch(e=>{ prontos.delete(n); throw e; })); return prontos.get(n); };
  const nomes = id=>Array.from({length:TOMADAS[id]||1}, (_,i)=>i ? `${id}-${i+1}` : id);
  function para(em=.12){ for (const v of vivos){ v.morto = true; if (v.g){ const t = ctx.currentTime; v.g.gain.cancelScheduledValues(t); v.g.gain.setValueAtTime(v.g.gain.value, t); v.g.gain.linearRampToValueAtTime(0, t+em); v.s.stop(t+em+.02); } } vivos.clear(); }
  async function toca(id, {vel=1, de=0, contato=0, so=true, forca=1}={}){
    if (so) para(); if (!abre()) return false; if (ctx.state !== 'running'){ acorda(); if (!(navigator.userActivation||{}).hasBeenActive) return false; }
    const n = TOMADAS[id]||1; let k = Math.floor(Math.random()*n); if (n > 1 && k === ultima[id]) k = (k+1)%n; ultima[id] = k;
    const v = {}, nasce = performance.now(); vivos.add(v); let b; try { b = await carrega(nomes(id)[k]); } catch(e){ vivos.delete(v); return false; } if (v.morto) return false;
    const am = VARIA[id] ?? VARIA[id.split('-')[0]] ?? 0, tom = Math.pow(2, (Math.random()*2-1)*Math.log2(1+am)), rit = vel*tom, atraso = Math.min(.12, (ctx.baseLatency||0)+(ctx.outputLatency||0)), t = de + ((performance.now()-nasce)/1000+atraso)*vel;
    const pos0 = contato + (t-contato)*tom, pos = de ? pos0 : Math.min(pos0, Math.max(0, contato-.012)), espera = pos < 0 ? -pos/rit : 0;   // o tom muda, mas a pancada continua caindo no contato do desenho, e nunca e cortada
    if (pos >= b.duration){ vivos.delete(v); return false; }
    const s = ctx.createBufferSource(), g = ctx.createGain(), q = ctx.currentTime+espera; s.buffer = b; s.playbackRate.value = rit; g.gain.setValueAtTime(pos > .01 ? 0 : forca, q); g.gain.linearRampToValueAtTime(forca, q+.006); s.connect(g).connect(mestre); s.start(q, Math.max(0, pos)); Object.assign(v, {s, g, inicio:q, pos, rit}); s.onended = ()=>vivos.delete(v); return {arquivo:nomes(id)[k], tom, pos, espera, atraso}; }
  return {toca, para, nomes, carrega, prepara:ids=>ids.reduce((p,id)=>p.then(()=>Promise.all(nomes(id).map(n=>baixa(n).catch(()=>{})))), Promise.resolve()), volume(v){ vol = v; if (mestre) mestre.gain.setTargetAtTime(v, ctx.currentTime, .02); }, livre:()=>!!ctx && ctx.state === 'running', get ctx(){ return ctx; }, get mestre(){ return mestre; }, get tocando(){ return vivos.size; }};
})();
