// Tentáculos desenhados em canvas: a mesma peça serve à moldura do 100, ao playmat do Abismo, às sleeves e à entrada pelo portal.
// Também guarda o relógio de tudo o que se mexe assim: <canvas class="abVivo" data-k="nome"> é pintado por Tentaculos.desenhos[nome].
(function(){
  const TAU = Math.PI*2, cv = (w,h=w)=>{ const c = document.createElement('canvas'); c.width = w; c.height = h; return c; };
  const PAL = {
    abismo:{fundo:'#0a0212', corpo:'#3a1259', meio:'#6a2f97', luz:'#a869de', brilho:'#f0dcff', borda:'#b873ff', vent:'#f0c4e4', furo:'#3b0f38'},
    sombra:{fundo:'#06010b', corpo:'#1d0b30', meio:'#331650', luz:'#4f2a75', brilho:'#76509c', borda:'#5a2d8a', vent:'#6d4676', furo:'#160718'},
  };
  const cache = {};
  function ventosa(p){ const c = cv(64), g = c.getContext('2d'); let r = g.createRadialGradient(26,24,2,32,32,31); r.addColorStop(0,'#fff'); r.addColorStop(.3,p.vent); r.addColorStop(1,p.corpo); g.beginPath(); g.arc(32,32,30,0,TAU); g.fillStyle = r; g.fill(); r = g.createRadialGradient(35,36,3,32,32,17); r.addColorStop(0,'#000'); r.addColorStop(.8,p.furo); r.addColorStop(1,p.furo+'00'); g.beginPath(); g.arc(32,32,18,0,TAU); g.fillStyle = r; g.fill(); return c; }
  const pecas = n=>cache[n] || (cache[n] = {v:ventosa(PAL[n]), c:PAL[n]});
  /** pts = [[x,y],...] da base à ponta; larg(s) = meia largura; de = começa a desenhar daqui (0 a 1); lado = onde ficam as ventosas */
  function tubo(g, pts, larg, o={}){ const p = pecas(o.pal || 'abismo'), N = pts.length-1, i0 = Math.floor((o.de || 0)*N), ci = Math.max(3, Math.round(N/15));
    // camadas de tinta chapada, da sombra ao brilho: cada uma mais fina e mais para o lado da luz
    const camada = (cor,k,dx,mais=0,falha)=>{ g.beginPath(); for (let i=i0;i<=N;i++){ if (falha && (i*7%19 < 6 || i > N*.86)) continue; const w = larg(i/N), r = w*k+mais; if (w < .12 || r <= 0) continue; const x = pts[i][0]-w*dx*.62, y = pts[i][1]-w*dx*.78; g.moveTo(x+r,y); g.arc(x,y,r,0,TAU); } g.fillStyle = cor; g.fill(); }, c = p.c, e = Math.min(1.6, larg(.3)*.16);
    camada(c.fundo,1,0,e); camada(c.borda,1,0); camada(c.corpo,.91,.13); camada(c.meio,.62,.30); camada(c.luz,.33,.47); camada(c.brilho,.12,.62,0,true);
    g.lineCap = 'round'; g.strokeStyle = c.fundo+'88'; for (let i=i0+ci;i<N*.9;i+=ci){ const w = larg(i/N), q = Math.atan2(pts[i][1]-pts[i-1][1], pts[i][0]-pts[i-1][0]); g.lineWidth = w*.11; g.beginPath(); g.ellipse(pts[i][0]-Math.cos(q)*w*.5, pts[i][1]-Math.sin(q)*w*.5, w*.5, w*.8, q, -1.0, 1.0); g.stroke(); }
    if (o.lado === 0) return; let ac = 0; const L = o.lado || 1;
    for (let i=Math.max(1,i0);i<N;i++){ const s = i/N, w = larg(s), dx = pts[i][0]-pts[i-1][0], dy = pts[i][1]-pts[i-1][1], d = Math.hypot(dx,dy) || 1; ac += d; if (ac < w*.74 || s < (o.ventDe || .08) || s > .96) continue; ac = 0; const nx = -dy/d*L, ny = dx/d*L, q = w*.36;
      g.save(); g.translate(pts[i][0]+nx*w*.62, pts[i][1]+ny*w*.62); g.rotate(Math.atan2(ny,nx)); g.scale(.62,1); g.drawImage(p.v,-q,-q,q*2,q*2); g.restore(); } }
  /** espinha viva: sai de (x,y) para ang, ondula com o tempo e enrola na ponta. enrola: + ou -, em radianos */
  function espinha(o){ const n = o.n || 46, cresce = o.cresce === undefined ? 1 : o.cresce, len = o.len*cresce, ds = len/n, f = o.fase || 0, v = o.vel || 1, t = o.t*v, pts = [[o.x,o.y]]; let x = o.x, y = o.y;
    for (let i=1;i<=n;i++){ const s = i/n, a = o.ang + (o.dobra || 0)*s + (o.enrola || 0)*s*s*s*(.82+.18*Math.sin(t*.9+f*2)) + (o.onda === undefined ? .55 : o.onda)*s*Math.sin(t*1.5 - s*4.6 + f) + .16*s*Math.sin(t*2.7 - s*8 + f*1.7); x += Math.cos(a)*ds; y += Math.sin(a)*ds; pts.push([x,y]); } return pts; }
  const afina = (w,ponta=.06)=>s=>w*(ponta+(1-ponta)*Math.pow(1-s,.82))*(1-.12*Math.exp(-s*14));
  function tentaculo(g,o){ const cr = o.cresce === undefined ? 1 : o.cresce; if (cr <= .01) return; tubo(g, espinha(o), afina(o.w*Math.min(1,.35+cr*.65)), {pal:o.pal, lado:o.lado === undefined ? ((o.enrola || o.dobra || 1) > 0 ? 1 : -1) : o.lado, ventDe:o.ventDe}); }
  // curva suave por 4 pontos (para o que agarra a carta)
  const bez = (a,b,c,d,n=44)=>Array.from({length:n+1},(_,i)=>{ const u = i/n, k = 1-u; return [0,1].map(j=>k*k*k*a[j]+3*k*k*u*b[j]+3*k*u*u*c[j]+u*u*u*d[j]); });

  // ---- um relógio só para tudo o que se mexe na página (molduras e playmat): 30 quadros por segundo, parado com a aba escondida
  const vivos = document.getElementsByClassName('abVivo'), desenhos = {}; let ult = 0, pares = 0;
  let api = {};
  const parado = ()=>!!(api.parado && api.parado());
  function laco(t){ requestAnimationFrame(laco); if (document.hidden || !vivos.length || t-ult < 31 || (api.pausa && api.pausa())) return; ult = t; pares++; pinta(t, false); }
  function pinta(t, soNovos){ const quieto = parado();
    for (const c of vivos){ if (soNovos && c.pintado) continue; const d = desenhos[c.dataset.k]; if (!d) continue; const k = Math.min(2, devicePixelRatio || 1)*(d.nitidez || 1), w = Math.round(c.offsetWidth*k), h = Math.round(c.offsetHeight*k); if (!w || !h) continue; const novo = c.width !== w || c.height !== h; if (novo){ c.width = w; c.height = h; }
      if (!novo && (d.parado || quieto)) continue; if (!novo && d.lento && pares%2) continue; const r = c.getBoundingClientRect(); if (r.bottom < -60 || r.top > innerHeight+60) { if (!novo) continue; } const g = c.getContext('2d'); g.setTransform(1,0,0,1,0,0); g.clearRect(0,0,w,h); d(g, w, h, t/1000, c); c.pintado = true; } }
  // a mesa é redesenhada a cada jogada: o que acabou de entrar já nasce pintado, sem piscar
  new MutationObserver(l=>{ if (vivos.length && l.some(m=>m.addedNodes.length)) pinta(performance.now(), true); }).observe(document.documentElement, {childList:true, subtree:true});
  requestAnimationFrame(laco);
  // pausa() = não pinta nada (tela escondida); parado() = pinta uma vez e deixa quieto (opção de reduzir animações)
  api = window.Tentaculos = {tubo, espinha, tentaculo, afina, bez, PAL, desenhos, TAU, pausa:null, parado:null};
})();
