// TintaJogo: liga os efeitos de tinta (tinta.js + magias.js) às cartas de verdade da partida.
// A carta que saiu vira um "fantasma" (cópia parada no lugar) até a cena tomar conta dela; as que ficaram são movidas no lugar, por
// translate/rotate/scale, sem encostar no transform que o resto da tela usa. A tinta é uma tela só, por cima da mesa inteira, e só
// trabalha enquanto houver algum efeito. Sem WebGL 2, sem placa de vídeo ou se algo falhar, pode() devolve false e a tela usa os efeitos antigos.
const TintaJogo = (()=>{
  const Z = 8390, PI = Math.PI;
  const D = s=>document.querySelector(s);
  let cv = null, pintor = null, caixaF = null, raf = 0, falhas = 0, desligado = false, semente = Math.floor(Math.random()*900), antes = 0;
  const cenas = [], mexidos = new Map();

  // ------------------------------------------------------------------ ligar, desligar e o tamanho do desenho
  let qual = Math.max(.5, Math.min(1, +localStorage.getItem('tintaQualidade') || 1)), dts = [], lentas = 0;
  const escala = ()=>Math.max(.4, Math.min(window.devicePixelRatio || 1, Math.sqrt(3.7e6/(innerWidth*innerHeight)))*qual);
  function pode(){ return !desligado && !document.hidden && animLigada('tinta') && !checarGpu() && abre(); }
  function abre(){
    if (pintor) return true;
    try {
      cv = document.createElement('canvas'); cv.id = 'tintaJogo'; cv.style.cssText = `position:fixed;left:0;top:0;width:100vw;height:100vh;pointer-events:none;z-index:${Z};display:none`; document.body.appendChild(cv);
      pintor = new Tinta.Pintor(cv, escala());
      cv.addEventListener('webglcontextlost', ev=>{ ev.preventDefault(); fechaPintor(); if (++falhas >= 3) desligado = true; });
      if (!caixaF){
        caixaF = document.createElement('div'); caixaF.id = 'tintaCartas'; caixaF.className = 'm3d'; caixaF.style.cssText = `position:fixed;left:0;top:0;width:0;height:0;pointer-events:none;z-index:${Z-5}`; document.body.appendChild(caixaF);
        document.body.insertAdjacentHTML('beforeend', '<svg width="0" height="0" style="position:absolute" aria-hidden="true"><filter id="tresTintas" color-interpolation-filters="sRGB"><feColorMatrix type="matrix" values=".5 .4 .1 0 0 .5 .4 .1 0 0 .5 .4 .1 0 0 0 0 0 1 0"/><feComponentTransfer><feFuncR type="discrete" tableValues=".10 .10 .93 .93 1 1 1 1 1"/><feFuncG type="discrete" tableValues=".07 .07 .20 .20 .93 .93 .93 .93 .93"/><feFuncB type="discrete" tableValues=".18 .18 .25 .25 .77 .77 .77 .77 .77"/></feComponentTransfer></filter></svg>');
      }
      return true;
    } catch(e){ console.info('tinta: usando os efeitos antigos ('+e.message+')'); desligado = true; if (cv) cv.remove(); cv = pintor = null; return false; }
  }
  function fechaPintor(){ para(); if (cv) cv.remove(); cv = pintor = null; }
  // compila os desenhos e baixa os sons com a partida já aberta, aos poucos: a primeira mágica não engasga
  let pronto = false;
  function prepara(){
    if (pronto) return; pronto = true;
    setTimeout(()=>{
      if (!pode()){ if (!desligado) pronto = false; return; }
      // o Windows só monta de verdade cada desenho na primeira vez que ele aparece: passa um pedaço de cada efeito com a tela da tinta escondida
      const nomes = pintor.nomes(), img = document.createElement('canvas'); img.width = 63; img.height = 88; const r = (x, y)=>({x, y, w:63, h:88, rot:0, img}), cenasP = [];
      const cena = f=>{ const c = new Tinta.Cena({W:63, sem:1, w:640, h:400}); f(c); const d = c.dura(), t = batida(c); for (const u of [t*.5, t+.03, t+.16, t+(d-t)*.45]) cenasP.push([c, u]); };
      for (const k of 'RWUGBCM'){ const o = ()=>({de:{x:60,y:340}, alvo:r(400,150), vizinhos:[r(480,150)], cor:k, pilha:r(60,340)}); cena(c=>Magias.destruir(k)(c, o())); cena(c=>Magias.exilar(k)(c, o())); cena(c=>Magias.acerto(k)(c, o())); cena(c=>Magias.limpar(k)(c, {meio:{x:320,y:200}, alvos:[r(200,150), r(400,250)]})); }
      cena(c=>Magias.combate(c, {atk:r(100,300), alvos:[{ref:r(400,120), morre:true}]})); cena(c=>Magias.morre(c, {alvos:[r(200,150)]})); cena(c=>Magias.anular('U')(c, {de:{x:60,y:340}, alvo:r(400,150), cor:'U'})); cena(c=>Magias.danoGrande(c, {atk:r(100,300), painel:r(400,120), dano:12})); cena(c=>Magias.marcador(c, {cartas:[{ref:r(200,150), n:1}]}));
      const um = ()=>{ if (!pintor || desligado) return; if (raf || cenas.length){ setTimeout(um, 400); return; }
        try { if (nomes.length) pintor._prog(nomes.shift()); else { const p = cenasP.shift(); if (!p){ pintor.solta(img); pintor.limpa(); return; } pintor.escala = escala(); pintor.tamanho(innerWidth, innerHeight); pintor.pinta([{cena:p[0], t:p[1], x:0, y:0, corta:[0,0,640,400], mascara:[r(480,150)]}]); } }
        catch(e){ console.error('tinta:', e); desligado = true; fechaPintor(); return; } setTimeout(um, 45); }; um();
      if (cfgApp.somFx !== false) SonsTinta.prepara(['golpe','morre','na-pilha','mana-1','mana-2','mana-3','ficha-uma-1','ficha-uma-2','ficha-uma-3','ficha-foi','marcador','golpe-mata',...'RBWUGCM'.split('').flatMap(k=>['destruir-'+k,'exilar-'+k,'acerto-'+k]),'anular-U','dano-grande','exila-sozinho','transforma','golpe-segundo','comandante','mana-4','mana-5','golpe-duplo','anular-R',...'WBRUGCM'.split('').map(k=>'limpar-'+k),'eliminacao','vitoria']);
    }, 1500);
  }

  // ------------------------------------------------------------------ sons: o volume dos efeitos em 50 é o da prévia
  const ultimo = {};
  function som(id, contato=0, forca=1){
    if (cfgApp.somFx === false) return; const v = (cfgApp.volFx ?? 50)/50; if (v <= 0) return;
    const t = performance.now(); if (t - (ultimo[id]||-1e9) < 70 || SonsTinta.tocando >= 9) return; ultimo[id] = t;
    SonsTinta.volume(.7*Math.min(1.7, v)); SonsTinta.toca(id, {contato, so:false, forca});
  }
  const batida = c=>c.contatoT ? c.noReal(c.contatoT) : c.sons.length ? c.noReal((c.sons.find(x=>x[1] !== 'lancar') || c.sons[0])[0]) : 0;

  // ------------------------------------------------------------------ onde cada carta está na tela
  // Mesa 3D: a mesa é um plano inclinado; daqui sai quanto e para onde aponta 1 px da carta naquele ponto
  // (guardada até o fim da função que chamou: medir a tela a cada carta criada custa caro)
  let camG;
  function camera3(){ if (camG === undefined){ camG = medeCamera(); queueMicrotask(()=>{ camG = undefined; }); } return camG; }
  function medeCamera(){
    const c = D('#mesa .cam3d'); if (!c || !c.__tr || !usar3dAgora()) return null;
    const n = c.__tr.match(/-?[\d.]+(?=px|deg|,|\))/g).map(Number), m = D('#mesa').getBoundingClientRect();
    return {oy:n[1], s:n[3], t:n[6]*PI/180, g:n[7]*PI/180, cx:m.left+m.width/2, cy:m.top+m.height/2};
  }
  function eixos(q, X, Y){
    const P = PERSP3, x = X-q.cx, y = Y-q.cy, sn = Math.sin(q.t), cs = Math.cos(q.t), v = P*(y-q.oy)/(P*cs+y*sn), k = P-v*sn, f = P/k, u = x/f, f1 = P*sn/(k*k), dv = cs*f+(q.oy+v*cs)*f1;
    const J = (a, b)=>[f*a+u*f1*b, dv*b], c = Math.cos(q.g)*q.s, s = Math.sin(q.g)*q.s; return [J(c, s), J(-s, c)];
  }
  // carta rolada para fora do campo (mesa cheia): some com a borda do campo; a pancada nela acontece na beirada
  const escondida = p=>!!p.clip && p.clip.height > 10 && (p.y < p.clip.top-4 || p.y > p.clip.bottom+4);
  const naBeira = p=>escondida(p) ? Object.assign({}, p, {y:Math.max(p.clip.top+p.rh/2, Math.min(p.clip.bottom-p.rh/2, p.y))}) : p;
  // p = flipPos(el); devolve centro, tamanho e giro da carta na tela, e como levar um deslocamento da tela para dentro dela
  function lugar(p, cam=camera3()){
    const cw = p.cw || p.ow, ch = p.ch || p.oh;
    if (cam && p.zona === 'mesa'){
      const [ax, ay] = eixos(cam, p.x, p.y), a = p.vir ? ay : ax, cruz = Math.abs(ax[0]*ay[1]-ax[1]*ay[0]), la = Math.hypot(...a), det = ax[0]*ay[1]-ax[1]*ay[0] || 1;
      return {x:p.x, y:p.y, w:la*cw, h:cruz/la*ch, rot:Math.atan2(a[1], a[0]), dentro:(x, y)=>[(x*ay[1]-y*ay[0])/det, (y*ax[0]-x*ax[1])/det]};
    }
    let k = (p.vir ? p.rh : p.rw)/(cw||1); if (!(k > 0) || (visao !== 'livre' && Math.abs(k-1) < .25)) k = 1;
    return {x:p.x, y:p.y, w:cw*k, h:ch*k, rot:p.vir ? PI/2 : 0, dentro:(x, y)=>[x/k, y/k]};
  }
  // imagem que a tinta usa no lugar da carta; sem imagem (carta sem arte, sem internet) desenha uma com o nome
  function desenhada(el){
    const c = document.createElement('canvas'), x = c.getContext('2d'); c.width = 252; c.height = 352; const costas = el.classList.contains('costas');
    x.fillStyle = costas ? '#3a2413' : '#17110d'; x.fillRect(0,0,252,352); x.strokeStyle = '#c0982f'; x.lineWidth = 6; x.strokeRect(12,12,228,328);
    if (costas){ x.fillStyle = '#7a4a1e'; x.beginPath(); x.ellipse(126,176,78,112,0,0,7); x.fill(); return c; }
    const nome = ((el.querySelector('.txt .n span')||{}).textContent || '').split(' '); x.fillStyle = '#e9dcc0'; x.font = '600 26px "EB Garamond",Georgia,serif'; x.textAlign = 'center'; let l = '', y = 62; for (const p of nome){ if (x.measureText(l+' '+p).width > 200){ x.fillText(l, 126, y); y += 30; l = p; } else l = l ? l+' '+p : p; } x.fillText(l, 126, y); return c;
  }
  function imagemDe(ref, el, src){
    const im = el.querySelector('img.arte'), s = src || (im && im.src);
    if (im && !src && im.complete && im.naturalWidth) return im;
    if (s){ const n = new Image(); n.onload = ()=>{ if (!ref.fechado) ref.img = n; }; n.src = s; if (n.complete && n.naturalWidth) return n; }
    return desenhada(el);
  }
  // a textura do tamanho que vai aparecer, preparada fora do quadro: subir 20 cartas inteiras de uma vez travaria a tela
  function encolhe(ref, maior=1){
    const i = ref.img; if (!i || !window.createImageBitmap || !i.naturalWidth || ref.pequena || ref.vindo) return; const W = Math.round(Math.min(i.naturalWidth, Math.max(120, ref.w*escala()*1.25*maior)));
    ref.vindo = true; fetch(i.src, {cache:'force-cache'}).then(r=>r.blob()).then(b=>createImageBitmap(b, {resizeWidth:W, resizeHeight:Math.round(W*i.naturalHeight/i.naturalWidth), resizeQuality:'medium'})).then(b=>{ if (ref.fechado || !pintor || pintor.texs.has(i)){ b.close(); return; } ref.pequena = b; ref.img = b; aSubir.push(b); }).catch(()=>{});
  }
  const aSubir = [];
  function fantasma(p, {src}={}){
    const c = lugar(p), g = p.el.cloneNode(true), prop = (p.ch||p.oh)/(p.cw||p.ow) || 1.397; ['jog','alvo','atk','blk','escolhido','zoomMesa','pulaCmd'].forEach(k=>g.classList.remove(k));
    Object.assign(g.style, {position:'fixed', left:0, top:0, width:c.w+'px', height:c.w*prop+'px', margin:0, zIndex:'', pointerEvents:'none', transition:'none', animation:'none', translate:'none', rotate:'none', scale:'none', opacity:1, visibility:'', filter:p.vir ? 'brightness(.6) saturate(.8)' : ''}); g.style.setProperty('--w', c.w+'px');
    caixaF.appendChild(g); const ref = Object.assign(c, {fant:g, alt:c.w*prop, ky:c.h/(c.w*prop), id:p.id}); ref.img = imagemDe(ref, p.el, src); poeFantasma(ref, 0, 0, 0, 1, false); return ref;
  }
  function poeFantasma(r, x, y, rot, e, some, apaga=0){ const s = r.fant.style; s.visibility = some ? 'hidden' : ''; if (!some) s.transform = `translate(${r.x+(r.ox||0)+x-r.w/2}px,${r.y+(r.oy||0)+y-r.alt/2}px) rotate(${r.rot+rot}rad) scale(${Math.max(0,e)},${Math.max(0,e*r.ky)})`; if (apaga) s.filter = `grayscale(${apaga}) brightness(${1-apaga*.65})`; }
  const seletor = (id, onde='#mesa')=>`${onde} .carta[data-id="${id}"]`;
  // num monte de cartas iguais (Goblin x14) só a de cima está na tela: ela responde pelas outras
  const acha = (id, onde)=>D(seletor(id, onde)) || (onde ? null : cartaNaMesa(id));
  function vivo(id, onde, cam){
    const el = acha(id, onde); if (!el) return null; const p = naBeira(flipPos(el)); if (!p.rw) return null;
    const ref = Object.assign(lugar(p, cam === undefined ? camera3() : cam), {id, chave:(onde||'')+id, el, busca:()=>acha(id, onde)}); ref.img = imagemDe(ref, el); return ref;
  }
  // um pedaço da tela que não é carta (vida, cabeçalho do jogador)
  function painel(busca, chave){ const el = busca(); if (!el) return null; const r = el.getBoundingClientRect(); if (!r.width) return null; const k = r.width/(el.offsetWidth||r.width); return {painel:true, chave, el, busca, x:r.left+r.width/2, y:r.top+r.height/2, w:r.width, h:r.height, rot:0, dentro:(x, y)=>[x/k, y/k]}; }
  function painelDe(nome){
    const p = ((E.jogo||{}).jogadores||[]).find(j=>j.nome === nome); if (!p) return null; const q = painel(()=>D(`#mesa .cab[data-jog="${p.id}"]`), 'cab'+p.id); if (q) return q;
    const r = epTab(nome); return r && {painel:true, x:r.left+r.width/2, y:r.top+r.height/2, w:Math.min(220,r.width*.6), h:90, rot:0};
  }

  // ------------------------------------------------------------------ a mesa em volta: o que é desenhado "no chão" passa por baixo das cartas
  let base = null, baseEm = 0;
  function chaoDaMesa(){
    if (base && !(baseEm < seguraAte+360 && performance.now() > seguraAte+360)) return base; base = []; baseEm = performance.now(); const cam = camera3(), ja = new Set();
    document.querySelectorAll('#mesa .carta[data-id], #pilhaF .topoPilha .carta[data-id]').forEach(el=>{ if (el.closest('.cmd, .pilhaGrim')) return; const p = flipPos(el); if (!p.rw || escondida(p) || p.x < -80 || p.y < -80 || p.x > innerWidth+80 || p.y > innerHeight+80) return; const na = p.zona === 'pilha', c = lugar(p, cam); c.chave = (na ? '#pilhaF .topoPilha' : '')+el.dataset.id; c.id = el.dataset.id; c.pilha = na; if (ja.has(c.chave)) c.chave += '*'; ja.add(c.chave); base.push(c); });
    return base;
  }
  // o lugar das vizinhas é o de antes: elas só andam para fechar o buraco depois do golpe
  function perto(ref, W, n=5, alc=2.4){ const cam = camera3(), v = ref.fant && typeof flipAnt !== 'undefined' ? flipAnt : null; return chaoDaMesa().map(c=>{ const a = v && !c.pilha && v.get(c.id); return a && a.zona === 'mesa' ? Object.assign({}, c, lugar(a, cam)) : c; }).filter(c=>!c.pilha && c.id !== ref.id && !c.chave.endsWith('*')).map(c=>[Math.hypot(c.x-ref.x, c.y-ref.y), c]).filter(q=>q[0] > 4 && q[0] < W*alc+c0(q[1])).sort((a,b)=>a[0]-b[0]).slice(0,n).map(q=>Object.assign({}, q[1], {el:null, busca:()=>acha(q[1].id)})); }
  const c0 = c=>c.w*.4;

  // ------------------------------------------------------------------ rodar as cenas
  // {cria(cena), W, w, h, ox, oy (canto da região), corta, espera (s), treme (0..1), id do som ou sons:[[id, quando, contato]], fim, refs extras, maior}
  function lanca(a){
    if (!pintor) return null; const s = Object.assign({espera:0, treme:1, W:92, ox:0, oy:0, w:innerWidth, h:innerHeight, refs:[], t0:null}, a);
    if (!s.tarde) try { monta(s); } catch(e){ console.error(e); solta(s); return null; }
    cenas.push(s); if (!raf) raf = requestAnimationFrame(quadro); return s;
  }
  // as cartas que ficaram só fecham o buraco depois que a que morreu sumiu (o flipAnimar pergunta quanto esperar)
  let seguraAte = 0;
  const segura = ()=>Math.max(0, Math.min(1900, seguraAte-performance.now()));
  function monta(s){
    if (s.tarde){ const x = s.tarde(); if (!x) { s.dura = 0; return; } Object.assign(s, x); }
    const c = s.cena = new Tinta.Cena({W:s.W, w:s.w, h:s.h, sem:++semente}); s.cria(c); s.dura = c.dura(); const R = new Set(s.refs); c.corpos.forEach(b=>R.add(b.ref)); c.escondidas.forEach(e=>{ R.add(e[0]); encolhe(e[0], s.maior); }); s.refs = [...R];
    for (const [r, a, z] of c.escondidas) if (r.fant && !(z < 60)) seguraAte = Math.max(seguraAte, performance.now()+(Math.max(0,s.espera)+c.noReal(a)+.1)*1000);
    s.fila = (s.sons || (s.som ? [[s.som, 0, batida(c)]] : [])).slice();
  }
  function solta(s){ for (const r of s.refs||[]){ if (r.guarda) continue; r.fechado = true; if (r.fant) r.fant.remove(); if (r.pequena && pintor){ pintor.solta(r.pequena); r.pequena.close(); r.pequena = null; } else if (r.img && pintor) pintor.solta(r.img); } }
  function termina(s){ const i = cenas.indexOf(s); if (i >= 0) cenas.splice(i, 1); solta(s); if (s.fim) try { s.fim(); } catch(e){ console.error(e); } }

  function aplica(s, real, acc, claros){
    const c = s.cena, t = c.tempo(real);
    for (const r of s.refs){
      let x = 0, y = 0, rot = 0, e = 1, claro = 0, cor = null, ap = 0;
      for (const b of c.corpos) if (b.ref === r){ const d = t-b.t0; if (d < 0 || d > b.dur) continue; const q = b.f(d/b.dur, d); x += q.x||0; y += q.y||0; rot += q.rot||0; e *= q.esc ?? 1; if ((q.claro||0) > claro){ claro = q.claro; cor = q.cor; } ap = Math.max(ap, q.apaga||0); }
      let some = false; for (const [q, a, z] of c.escondidas) if (q === r && t >= a && t < z){ some = true; break; }
      if (r.fant) poeFantasma(r, x, y, rot, e, some, ap);
      else if (r.chave){ let m = acc.get(r.chave); if (!m) acc.set(r.chave, m = {r, x:0, y:0, rot:0, e:1, some:false}); m.x += x; m.y += y; m.rot += rot; m.e *= e; m.some = m.some || some; }
      if (claro > .02 && !some) claros.push([r.x+(r.ox||0)+x, r.y+(r.oy||0)+y, r.w/2*e, r.h/2*e, r.rot+rot, Math.min(1,claro), cor || Tinta.CORES.W]);
    }
  }
  function poeVivos(acc){
    for (const [k, r] of mexidos) if (!acc.has(k)){ limpaEl(r.el); mexidos.delete(k); }
    for (const [k, m] of acc){ const r = m.r; if (!r.el || !r.el.isConnected) r.el = r.busca ? r.busca() : null; const el = r.el; if (!el) continue; const s = el.style, q = r.dentro ? r.dentro(m.x, m.y) : [m.x, m.y];
      const quieta = !m.some && !m.x && !m.y && !m.rot && m.e === 1; if (quieta){ if (mexidos.has(k)){ limpaEl(el); mexidos.delete(k); } continue; }
      s.visibility = m.some ? 'hidden' : ''; s.translate = `${q[0].toFixed(2)}px ${q[1].toFixed(2)}px`; s.rotate = m.rot.toFixed(4)+'rad'; s.scale = Math.max(.001, m.e).toFixed(4); if (m.x || m.y || m.e > 1) s.zIndex = 40; const ant = mexidos.get(k); if (ant && ant.el !== el) limpaEl(ant.el); mexidos.set(k, {el}); }
  }
  function limpaEl(el){ if (!el) return; const s = el.style; s.visibility = s.translate = s.rotate = s.scale = ''; if (s.zIndex === '40') s.zIndex = ''; }
  let mesaMexida = false;
  function mexeMesa(x, y, flash){
    const m = D('#mesaWrap'), liga = !!(x || y || flash); if (!m || (!liga && !mesaMexida)) return; mesaMexida = liga;
    const v = liga ? `${x.toFixed(2)}px ${y.toFixed(2)}px` : ''; m.style.translate = v; caixaF.style.translate = v; m.classList.toggle('quadroTinta', flash); caixaF.classList.toggle('quadroTinta', flash);
  }

  function quadro(agora){
    raf = 0; if (!pintor) return;
    try {
      const lista = [], acc = new Map(); let tx = 0, ty = 0, flash = false; const claros = [];
      for (const s of cenas.slice()){
        if (s.t0 === null) s.t0 = agora+s.espera*1000; let real = (agora-s.t0)/1000;
        if (real < 0){ if (s.cena) aplica(s, 0, acc, []); for (const r of s.presos||[]){ if (!acc.has(r.chave)) acc.set(r.chave, {r, x:0, y:0, rot:0, e:1, some:true}); } continue; }
        if (!s.cena){ s.presos = null; monta(s); }
        if (real >= s.dura){ termina(s); continue; }
        while (s.fila.length && real >= s.fila[0][1]){ const [id, , contato, f] = s.fila.shift(); som(id, contato, f); }
        const meus = []; aplica(s, real, acc, meus); claros.push(...meus);
        if (s.treme){ const [a, b] = s.cena.tremor(real, s.treme*Math.min(1, 92/s.W)); tx += a; ty += b; }
        if (s.treme >= 1) for (const [a, d] of s.cena.quadros){ const q = real-s.cena.noReal(a); if (q >= 0 && q < d) flash = true; }
        lista.push({cena:s.cena, t:real, s, meus});
      }
      const L = Math.hypot(tx, ty); if (L > 18){ tx *= 18/L; ty *= 18/L; }
      poeVivos(acc); mexeMesa(tx, ty, flash);
      if (lista.length){
        if (cv.style.display) cv.style.display = ''; pintor.escala = escala(); pintor.tamanho(innerWidth, innerHeight);
        for (let k=0; k<2 && aSubir.length; k++){ const b = aSubir.shift(); if (b.width) pintor.textura(b); }
              const masc = []; for (const c of chaoDaMesa()){ const m = acc.get(c.chave); if (!m) masc.push(c); else if (!m.some) masc.push({x:c.x+m.x, y:c.y+m.y, w:c.w, h:c.h, rot:c.rot+m.rot, esc:m.e}); }
        for (const {s} of lista) if (!s.semMesa) for (const r of s.refs) if (r.fant && r.fant.style.visibility !== 'hidden') masc.push({x:r.x+(r.ox||0), y:r.y+(r.oy||0), w:r.w, h:r.h, rot:r.rot});
        pintor.pinta(lista.map(({cena, t, s, meus})=>({cena, t, tranco:0, x:s.ox+tx, y:s.oy+ty, mx:tx, my:ty, corta:s.corta, mascara:s.semMesa ? s.refs.map(r=>({x:r.x, y:r.y, w:r.w, h:r.h, rot:0})) : masc, antes:R=>{ for (const [x,y,w,h,g,a,c] of meus) R.q('chapa', x, y, w, h, g, a, w, h, 0, 0, c); }})));
        mede(agora);
      } else if (!cv.style.display){ pintor.limpa(); cv.style.display = 'none'; }
      antes = lista.length ? agora : 0;
      if (cenas.length) raf = requestAnimationFrame(quadro); else { base = null; aSubir.length = 0; }
    } catch(e){ console.error('tinta:', e); para(); if (++falhas >= 2){ desligado = true; fechaPintor(); } }
  }
  // computador que não dá conta: o desenho fica mais grosso e, se nem assim, voltam os efeitos antigos nesta partida
  function mede(agora){
    if (!antes) { dts = []; return; } const d = agora-antes; if (d > 260) return; dts.push(d); if (dts.length < 24) return;
    const m = dts.sort((a,b)=>a-b)[12]; dts = []; if (m < 30){ lentas = 0; return; }
    if (++lentas < 2) return; lentas = 0; if (qual > .5){ qual = Math.max(.5, qual*.72); localStorage.setItem('tintaQualidade', qual.toFixed(2)); } else if (m > 70){ console.info('tinta: computador lento, usando os efeitos antigos'); desligado = true; }
  }
  function para(){ for (const s of cenas.splice(0)){ solta(s); if (s.fim) try { s.fim(); } catch(e){} } for (const m of mortos.values()) if (m.ref.fant) m.ref.fant.remove(); mortos.clear(); for (const r of mexidos.values()) limpaEl(r.el); mexidos.clear(); if (caixaF){ caixaF.innerHTML = ''; mexeMesa(0, 0, false); } if (cv && !cv.style.display){ try { pintor.limpa(); } catch(e){} cv.style.display = 'none'; } base = null; aSubir.length = 0; }
  addEventListener('resize', ()=>{ if (cenas.length) para(); });

  // ------------------------------------------------------------------ mágicas
  // a cor da mágica; habilidade usa a cor da carta de onde veio; várias cores = dourada
  function corDe_(it){
    if (!it) return 'C'; if (it.custo && /[WUBRG]/.test(it.custo)) return corCarta(it);
    if (it.origem) for (const j of E.jogo.jogadores) for (const z of ['campo','cemiterio','exilio','comando']){ const c = (j[z]||[]).find(c=>c.nome === it.origem); if (c) return corCarta(c); }
    return corCarta(it);
  }
  const donoCem = (id, nome)=>{ for (const j of E.jogo.jogadores){ const l = j.cemiterio||[]; if (l.some(c=>c.id === id) || (nome && l.length && l[l.length-1].nome === nome)) return j.id; } return null; };
  // a carta só aparece em cima do cemitério quando o efeito termina de levá-la
  function chega(dono, s){
    const p = dono && D(`#mesa .pilhaCem[data-cem="${dono}"]`), t = p && p.querySelector('.topoCem'); if (!p || !p.getBoundingClientRect().width) return; if (t) t.style.opacity = 0;
    setTimeout(()=>{ if (t) t.style.opacity = ''; const q = D(`#mesa .pilhaCem[data-cem="${dono}"]`); if (q) q.animate([{transform:'scale(1)'}, {transform:'scale(1.08)'}, {transform:'scale(1)'}], {duration:260}); }, s*1000);
  }
  const batem = new Map();   // carta -> quando a mágica que mirou nela bate
  function magia(e, acao, k, primeira){
    let alvo = acao === 'acerto' ? vivo(e.id) : fantasma(naBeira(e.pos)); if (!alvo) return false;
    const cor = corDe_(e.item), W = Math.max(alvo.w, 62), o = {de:e.de, alvo, vizinhos:acao === 'anular' ? [] : perto(alvo, W), cor};
    if (primeira && acao !== 'anular' && e.magiaPos && !D(seletor(e.magia)) && !D(seletor(e.magia, '#pilhaF'))){ o.pilha = fantasma(e.magiaPos); chega(donoCem(e.magia, e.nomeMagia), .6); }
    if (acao === 'destruir') chega(donoCem(e.id), .95);
    const s = lanca({W, espera:k*.12, refs:[alvo, ...(o.pilha ? [o.pilha] : [])], som:acao === 'anular' ? (cor === 'R' ? 'anular-R' : 'anular-U') : `${acao}-${cor}`, treme:acao === 'acerto' ? .6 : 1, cria:c=>Magias[acao](cor)(c, o)}); if (s && acao === 'acerto') batem.set(e.id, performance.now()+(s.espera+batida(s.cena))*1000); return true;
  }

  // ------------------------------------------------------------------ permanentes que saíram sem ninguém mirar nelas
  const mortos = new Map(); let pares = new Map(), atacando = new Set(), luta = '', ultPilha = null, varreu = 0, elimAgora = null, turnoAnt = 0;
  // quem bloqueou quem: na atualização do dano os mortos já não aparecem mais no combate
  function anotaCombate(){
    const j = E.jogo, k = j.turno+'|'; if (!luta.startsWith(k) || /Begin Combat/i.test(j.passo||'') || (/Declare Attackers/i.test(j.passo||'') && !/Declare Attackers/i.test(luta))){ pares = new Map(); atacando = new Set(); }
    luta = k+(j.passo||''); for (const g of j.combate||[]) for (const a of g.atacantes){ atacando.add(a); if (!pares.has(a)) pares.set(a, new Set()); g.bloqueadores.forEach(b=>pares.get(a).add(b)); }
  }
  const lutou = id=>atacando.has(id) || [...pares.values()].some(s=>s.has(id));
  const unicos = l=>{ const v = new Set(); return l.filter(a=>!v.has(a.el) && v.add(a.el)); };   // um monte de fichas iguais é uma carta só na tela
  // l = cartas que saíram do campo; destino: id -> ['cem'|'exi', dono]. Devolve os ids de que a tinta cuidou
  function saidas(l, destino, daPilha, fichaAnt){
    anotaCombate(); const feitos = new Set(), agora = performance.now(), j = E.jogo, voltou = j.turno < turnoAnt; elimAgora = null; turnoAnt = j.turno;
    if (voltou){ ultPilha = null; return new Set(l.map(a=>a.id)); }   // outra partida começou, ou voltaram o turno: ninguém morreu
    if (daPilha) ultPilha = {cor:corDe_(daPilha), quando:agora}; if (!l.length && !(j.eliminacoes||[]).length) return feitos;
    const fica = a=>feitos.add(a.id), cem = a=>{ const d = destino.get(a.id); return d && d[0] === 'cem' ? d[1] : null; };
    // jogador eliminado: a mesa dele desaba inteira
    const novo = epLigado() && epEstado && (j.eliminacoes||[]).find(x=>!epEstado.elims.has(x.nome)), r = novo && epTab(novo.nome);
    if (r){
      const dele = l.filter(a=>epEstado.perm.get(a.id) === novo.nome); dele.forEach(fica); const refs = unicos(dele).filter(a=>!escondida(a)).slice(0,40).map(a=>fantasma(a)); refs.forEach(q=>{ q.x -= r.left; q.y -= r.top; q.ox = r.left; q.oy = r.top; });
      const p = painelDe(novo.nome); if (p){ p.x -= r.left; p.y -= r.top; p.ox = r.left; p.oy = r.top; }
      lanca({W:Math.max(46, Math.min(r.width/9.1, r.height/4.6)), w:r.width, h:r.height, ox:r.left, oy:r.top, refs, som:'eliminacao', cria:c=>Magias.eliminacao(c, {meio:{x:r.width/2, y:r.height*.52}, alvos:refs, painel:p})}); elimAgora = novo.nome;
    }
    let resta = l.filter(a=>!feitos.has(a.id)); if (!resta.length) return feitos;
    // limpa-campo: 3 ou mais de uma vez por causa de uma mágica ou habilidade que acabou de resolver
    const donos = new Set(resta.map(a=>epEstado && epEstado.perm.get(a.id))), porMagia = ultPilha && agora-ultPilha.quando < 2500 && !/Damage/i.test(j.passo||'');
    if (resta.length >= 3 && porMagia && (animLigada('limpa') || (epLigado() && resta.length >= 4 && donos.size >= 2))){
      resta.forEach(a=>{ fica(a); chega(cem(a), 1.7); }); const m = D('#mesa').getBoundingClientRect(), refs = unicos(resta).filter((a,i,l)=>!escondida(a) || l.every(escondida)).slice(0,60).map(a=>fantasma(naBeira(a))), xs = refs.map(q=>q.x), ys = refs.map(q=>q.y), x0 = Math.min(...xs), x1 = Math.max(...xs), y0 = Math.min(...ys), y1 = Math.max(...ys), w = Math.max(...refs.map(q=>q.w));
      const W = Math.max(w, Math.min(m.width/8.65, m.height/5.4, Math.max(m.height/10, (x1-x0)/6.2, (y1-y0)/2.5))), cor = ultPilha.cor; refs.forEach(q=>{ q.x -= m.left; q.y -= m.top; q.ox = m.left; q.oy = m.top; });
      lanca({W, w:m.width, h:m.height, ox:m.left, oy:m.top, corta:[m.left,m.top,m.width,m.height], refs, som:'limpar-'+cor, cria:c=>Magias.limpar(cor)(c, {meio:{x:(x0+x1)/2-m.left, y:(y0+y1)/2-m.top}, alvos:refs})}); varreu = agora; return feitos;
    }
    if (!animLigada('movimento')) return feitos;
    // morreu lutando: fica na mesa até o golpe chegar nela (animarAtaques roda logo depois)
    if (/Damage|End Combat/i.test(j.passo||'') && animLigada('ataque') && animLigada('golpe')){
      const espera = golpes.feito ? Math.max(0, (golpes.ate-agora)/1000-.45) : 0;
      resta.filter(a=>lutou(a.id)).forEach(a=>{ fica(a); const ref = fantasma(naBeira(a)); ref.guarda = true; chega(cem(a), 1.5+espera); mortos.set(a.id, {ref, espera, ficha:fichaAnt(a.id), some:(destino.get(a.id)||[])[0] === 'exi'}); });
      if (mortos.size){ setTimeout(sobras, 3500); seguraAte = Math.max(seguraAte, agora+(espera+.8)*1000); }
    }
    if (!animLigada('saidas')) return feitos;   // desligado: a carta só desliza para o cemitério
    resta = unicos(resta.filter(a=>!feitos.has(a.id))); const some = [], exi = [], pó = [];
    for (const a of resta){ const d = destino.get(a.id); if (escondida(a)){ fica(a); continue; } if (fichaAnt(a.id)) some.push(a); else if (d && d[0] === 'exi') exi.push(a); else if (d || (j.jogadores.some(p=>(p.comando||[]).some(c=>c.id === a.id)))) pó.push(a); }
    saem(some.map(a=>fantasma(a)), 'fichaSome'); saem(exi.map(a=>fantasma(a)), 'exilaSozinho'); saem(pó.map(a=>fantasma(a)), 'morre'); [...some, ...exi, ...pó].forEach(fica); pó.forEach(a=>chega(cem(a), .85));
    l.forEach(a=>{ if (!feitos.has(a.id) && resta.every(b=>b !== a) && [...some,...exi,...pó].some(b=>b.el === a.el)) fica(a); }); return feitos;
  }
  const passoDe = (n, p, max)=>Math.min(p, max/Math.max(1,n));
  function saem(refs, qual, espera=0){
    if (!refs.length) return; refs.forEach(r=>r.guarda = false); const n = refs.length, W = Math.max(...refs.map(r=>r.w));
    if (qual === 'fichaSome'){ const passo = passoDe(n,.08,.7); lanca({W, espera, treme:0, refs, sons:refs.slice(0,6).map((_,i)=>['ficha-foi', i*passo, .06+i*passo]).map(([a,t])=>[a,Math.max(0,t-.05),.11]), cria:c=>Magias.fichaSome(c, {fichas:refs, passo})}); }
    else if (qual === 'morre'){ const passo = passoDe(n,.12,.9); lanca({W, espera, treme:.4, refs, sons:refs.slice(0,4).map((_,i)=>['morre', i*passo, .05]), cria:c=>Magias.morre(c, {alvos:refs, passo})}); }
    else { const passo = passoDe(n,.15,.9); lanca({W, espera, treme:0, refs, sons:refs.slice(0,3).map((_,i)=>['exila-sozinho', i*passo, .08]), cria:c=>Magias.exilaSozinho(c, {alvos:refs, passo})}); }
  }
  // quem morreu no combate e ninguém bateu na tela (atacante escondido, golpe já mostrado): vira pó
  function sobras(){ if (!mortos.size || golpes.espera) return; const g = {}; for (const m of mortos.values()) (g[(m.ficha ? 'fichaSome' : m.some ? 'exilaSozinho' : 'morre')+'|'+m.espera.toFixed(1)] ||= []).push(m.ref); mortos.clear(); if (!pintor || !animLigada('saidas')){ for (const l of Object.values(g)) l.forEach(r=>{ if (r.fant) r.fant.remove(); }); return; } for (const [k, l] of Object.entries(g)){ const [q, e] = k.split('|'); saem(l, q, +e); } }

  // ------------------------------------------------------------------ combate
  let grande = null;
  // a = {g, id, duplo, atropela}; devolve 0 se não há o que mostrar
  function bater(a, espera, wrap, {segundo, juntos}){
    const el = D(seletor(a.id)), meu = mortos.get(a.id), atk = el && visivelNaMesa(el) ? vivo(a.id) : meu ? meu.ref : null; if (!atk) return 0;
    const alvos = [], bl = new Set([...(a.g.bloqueadores||[]), ...(pares.get(a.id)||[])]), usa = id=>{ const m = mortos.get(id); if (!m) return null; mortos.delete(id); m.ref.guarda = false; return m.ref; };
    for (const id of bl){ const v = mortos.has(id) ? null : vivo(id); if (v) alvos.push({ref:v}); else { const m = usa(id); if (m) alvos.push({ref:m, morre:true}); } }
    alvos.sort((x,y)=>(y.morre?1:0)-(x.morre?1:0));
    if (!alvos.length){ const m = usa(a.g.defensorId); if (m) alvos.push({ref:m, morre:true}); else { const achaEl = ()=>alvoDoGolpe(a.g, wrap, a.atropela)[0], d = achaEl(); if (!d) return 0; const v = d.dataset.id && d.classList.contains('carta') ? vivo(d.dataset.id) : painel(achaEl, 'def'+a.g.defensorId); if (!v) return 0; alvos.push({ref:v}); } }
    const morri = usa(a.id), W = Math.max(56, Math.min(atk.w, 150)), g = grande, forte = g && alvos[0].ref.painel && g.vitimaId === a.g.defensorId && g.atk === a.id;
    if (forte){ grande = null; const p = painelDe(g.vitima) || alvos[0].ref; lanca({W:Math.max(W,84), espera:espera/1000, refs:morri ? [morri] : [], sons:[['dano-grande', 0, .33]], cria:c=>Magias.danoGrande(c, {atk, atkMorre:!!morri, painel:p, dano:g.n, sente:g.eu})}); return 1; }
    const o = {atk, atkMorre:!!morri, alvos, segundo, duplo:juntos}; let s; s = lanca({W, espera:espera/1000, refs:[...(morri ? [morri] : []), ...alvos.filter(x=>x.morre).map(x=>x.ref)], sons:[[juntos ? 'golpe-duplo' : alvos[0].morre ? 'golpe-mata' : segundo ? 'golpe-segundo' : 'golpe', 0, .33]], cria:c=>Magias.combate(c, o)});
    if (s && s.cena && s.cena.morteT) s.fila.push(['morre', s.cena.noReal(s.cena.morteT)-.03, .05]); return 1;
  }
  // golpe grande num jogador: se foi no combate, é o golpe do atacante mais forte; senão a pancada vem da mesa de quem bateu
  function danoGrande(g){
    const js = E.jogo.jogadores, v = js.find(p=>p.nome === g.vitima); if (!v || !painelDe(g.vitima)) return false; const no = [...(E.jogo.combate||[]), ...(combateVisto.get(E.jogo.turno)||[])].filter(x=>x.defensorId === v.id && !(x.bloqueadores||[]).length).flatMap(x=>x.atacantes).filter(id=>D(seletor(id)));
    const q = grande = {n:g.n, vitima:g.vitima, vitimaId:v.id, eu:!!v.eu, atk:no.sort((a,b)=>+((cacheCartas.get(b)||{}).poder||0) - +((cacheCartas.get(a)||{}).poder||0))[0] || null};
    setTimeout(()=>{ if (grande !== q || !pintor) return; grande = null; const p = painelDe(g.vitima), r0 = epTab(g.quem); if (!p) return; const de = r0 && g.quem !== g.vitima ? {x:r0.left+r0.width/2, y:r0.top+r0.height/2} : {x:innerWidth/2, y:innerHeight*.3}; if (Math.hypot(de.x-p.x, de.y-p.y) < 60) de.y -= 200; lanca({W:92, refs:[], sons:[['dano-grande', 0, .33]], cria:c=>Magias.danoGrande(c, {de, painel:p, dano:g.n, sente:q.eu})}); }, q.atk ? 60 : 0); return true;
  }

  // ------------------------------------------------------------------ o resto do campo
  function fichas(l){ // [{id, cor}]
    const cam = camera3(), refs = l.map(q=>vivo(q.id, undefined, cam)).filter((r,i,a)=>r && a.findIndex(q=>q && q.el === r.el) === i); if (!refs.length) return; const passo = passoDe(refs.length,.10,.8), cor = l[0].cor;
    lanca({W:refs[0].w, treme:0, sons:refs.slice(0,8).map((_,i)=>['ficha-uma-'+(i%3+1), i*passo, .08]), cria:c=>Magias.fichaEntra(c, {fichas:refs, passo, cor})});
  }
  // carta que já estava na mesa e ganhou +1/+1: l = [{id, n}]. Só cresce depois que a mágica que mirou nela bate. Num monte de fichas iguais só a de cima cresce; em mesa cheia, até 24 e três sons
  function marcadores(l){
    const agora = performance.now(), espera = Math.max(0, Math.min(2, Math.max(...l.map(q=>((batem.get(q.id)||0)-agora)/1000-.06)))); batem.clear();
    lanca({espera, treme:0, tarde:()=>{
      const cam = camera3(), por = new Map(); for (const q of l){ const el = acha(q.id); if (!el || !visivelNaMesa(el)) continue; const a = por.get(el); if (!a || q.n > a.n) por.set(el, q); }
      const cartas = [...por.values()].slice(0,24).map(q=>({ref:vivo(q.id, undefined, cam), n:q.n})).filter(q=>q.ref); if (!cartas.length) return null;
      const passo = passoDe(cartas.length,.09,.6), W = Math.max(...cartas.map(q=>q.ref.w)), tres = [...new Set([0, Math.floor((cartas.length-1)/2), cartas.length-1])];
      return {W, sons:tres.map((k,i)=>['marcador', k*passo, .22, i ? .6 : 1]), cria:c=>Magias.marcador(c, {cartas, passo, vizinhos:cartas.length === 1 ? perto(cartas[0].ref, W) : null})}; }});
  }
  function transforma(id, a, r){ const b = vivo(id); if (!b) return false; const p = Object.assign({}, a, {x:r.left+r.width/2, y:r.top+r.height/2}), v = fantasma(p, {src:new URL(a.face.split('|')[1]||'', location.href).href}); lanca({W:b.w, treme:.6, refs:[v], som:'transforma', cria:c=>Magias.transforma(c, {alvo:v, verso:b, cor:corPorId(id)})}); return true; }
  function mana(l){ // [{id, cor, dono}]
    const por = new Map(); l.forEach(q=>{ if (!por.has(q.dono)) por.set(q.dono, []); por.get(q.dono).push(q); });
    for (const [dono, ts] of por){ const j = E.jogo.jogadores.find(p=>p.id === dono), cab = `#mesa .cab[data-jog="${dono}"]`, alvo = [cab+' .pool', cab+' .vidaBox', cab].map(D).find(x=>x && x.getBoundingClientRect().width); if (!j || !alvo) continue; const r = alvo.getBoundingClientRect(), cam = camera3();
      const terras = ts.slice(0,14).map(q=>{ const v = vivo(q.id, undefined, cam); return v && Object.assign(v, {cor:q.cor}); }).filter(Boolean), passo = passoDe(terras.length,.13,.9); if (!terras.length) continue;
      lanca({W:Math.max(56,terras[0].w), treme:0, sons:terras.slice(0,7).map((_,i)=>['mana-'+(i%5+1), i*passo, .40]), cria:c=>Magias.manaSobe(c, {terras, passo, poco:{x:r.left+r.width/2, y:r.top+r.height/2}})}); }
  }
  // falta = ms até a carta pousar na pilha, se ela ainda vem voando da mão
  function naPilha(topo, cor, falta){
    const v = vivo(topo.id, '#pilhaF .topoPilha'); if (!v) return false; const p = E.jogo.jogadores.find(q=>q.nome === topo.dono || q.id === topo.dono), r = p && epTab(p.nome); let vem = null; if (r && falta <= 0){ const dx = r.left+r.width/2-v.x, dy = r.top+r.height/2-v.y, d = Math.hypot(dx,dy)||1; vem = [dx/d, dy/d]; }
    const voa = falta > 0; lanca({W:v.w*.8, treme:.3, espera:voa ? Math.max(0, falta/1000-.26) : 0, som:'na-pilha', cria:c=>Magias.naPilha(c, {alvo:v, cor, chega:!voa, vem})}); return true;
  }
  // o comandante cai do meio da tela (onde a apresentação o deixou) no lugar dele; até lá a carta da mesa fica escondida
  function comandante(id, cor, espera, deOnde){
    const v = vivo(id); if (!v || !visivelNaMesa(v.el)) return false;
    lanca({espera, presos:[v], maior:2.4, tarde:()=>{ const a = vivo(id); if (!a) return null; const vem = deOnde(), W = Math.max(a.w, 78); return {W, som:'comandante', cria:c=>Magias.comandante(c, {alvo:a, cor, vem, vizinhos:perto(a, W, 16, 5)})}; }}); return true;
  }
  // vitória: fundo escuro atrás, a carta do(s) comandante(s), a tinta por cima e o letreiro acima de tudo
  function vitoria(imgs, dura){
    const f = document.createElement('div'); f.className = 'tintaVit'; f.style.zIndex = Z-8; document.body.appendChild(f); const n = imgs.length, W = Math.min(innerHeight*.24, innerWidth*.2/Math.max(1,n*.7)), cy = innerHeight*.42, passo = W*1.5;
    const refs = imgs.map((u,i)=>{ const g = document.createElement('div'); g.className = 'tintaVitCarta'; g.style.backgroundImage = `url('${u}')`; caixaF.appendChild(g); const r = {fant:g, x:innerWidth/2+(i-(n-1)/2)*passo, y:cy, w:W, h:W*88/63, alt:W*88/63, ky:1, rot:0}; g.style.width = W+'px'; g.style.height = r.h+'px'; return r; });
    lanca({W, refs, treme:0, semMesa:true, som:'vitoria', cria:c=>Magias.vitoria(c, {alvo:{x:innerWidth/2, y:cy, w:W, h:W*88/63}, cartas:refs, fica:dura})}); setTimeout(()=>f.classList.add('sai'), dura*1000-900); setTimeout(()=>f.remove(), dura*1000); return cy+W*88/63*.675;
  }

  // atacantes que morreram no dano: o XMage já os tirou do combate
  const mortosAtacando = ja=>[...mortos.keys()].filter(id=>pares.has(id) && !ja.includes(id)).map(id=>[id, [...pares.get(id)]]);

  return {pode, segura, prepara, para, corMagia:corDe_, mortosAtacando, magia, saidas, bater, sobras, danoGrande, fichas, marcadores, transforma, mana, naPilha, comandante, vitoria, desenhou(){ base = null; if (typeof cfgApp !== 'undefined') prepara(); }, varreu:()=>performance.now()-varreu < 400, eliminou:n=>elimAgora === n,
    get ativos(){ return cenas.length; }, get estado(){ return {qual, escala:pintor && pintor.escala, desligado, falhas, mortos:mortos.size, cenas:cenas.map(s=>[s.som||(s.sons&&s.sons[0]&&s.sons[0][0]), s.dura])}; }};
})();
