// Mundo 2, batalha 3: A Balança, um jogo de arriscar como o 21. Pesar mais dá carta; pesar demais vira a mesa. Mostra o peso de cada lado
// e quanto falta, inclina a mesa 3D e, quando ela vira, tomba a mesa e joga as criaturas no abismo.
// A regra mora no plugin do XMage (MesaChefeBalanca); aqui só se lê a partida (E) e o registro. Nada disto roda fora desta luta.
(function(){
  const en = ()=> window.LINGUA === 'en', T = (pt, ing)=> en() ? ing : pt;
  const jogs = ()=> (typeof E !== 'undefined' && E && E.jogo && E.jogo.jogadores) || [];
  const chefe = ()=> jogs().find(p=>/Balan/.test(p.nome||''));
  const naLuta = ()=> E && E.fase === 'jogo' && jogs().length === 2 && !!chefe();
  const num = v=> parseInt(v, 10) || 0;
  const peso = p=> (p.campo||[]).reduce((s, c)=> s + (c.criatura ? Math.max(0, num(c.poder)) : 0), 0);
  const calmo = ()=> typeof cfgApp !== 'undefined' && cfgApp.reduzir;

  let lidas = null, jogoLido = null, premio = 5, limite = 10, ultimas = {}, entendi = false, alvoGrau = 0, alvoRola = 0, virando = 0, chaveMed = '', pedrasEm = 0, naMao = null;
  window.balancaMesa = {grau: 0, rola: 0, desce: 0};   // lido por aplicarCam3: quantos graus a mesa pende (positivo = para o seu lado) e rola para a esquerda ou direita

  // ---------------- medidor: uma balança de dois pratos ----------------
  const css = document.createElement('style');
  css.textContent = `
#balMed{transition:opacity .3s;position:fixed;left:50%;top:58px;transform:translateX(-50%);z-index:20;width:230px;text-align:center;color:#f3e6c8;font-family:'EB Garamond',Georgia,serif;pointer-events:none;text-shadow:0 1px 3px #000,0 0 10px #000}
#balMed::before{content:'';position:absolute;inset:-6% -14% -4%;z-index:-1;background:radial-gradient(closest-side,#07040ccc,#07040c80 55%,transparent)}
#balMed .bal{display:block;width:100%;height:auto;overflow:visible;filter:drop-shadow(0 4px 5px #000b)}
#balMed .trave,#balMed .prato{transition:transform 1.2s cubic-bezier(.3,1.5,.4,1)}#balMed .trave,#balMed .agulha,#balMed .fan{transform-origin:170px 80px}
#balMed .agulha,#balMed .fan{transition:transform 1s cubic-bezier(.3,1.7,.4,1)}#balMed .fan{opacity:0}#balMed.prevendo .fan{opacity:.55}
#balMed .n{font:700 25px 'Cinzel',Georgia,serif;fill:#fff0c9;stroke:#140c06;stroke-width:4px;paint-order:stroke;text-anchor:middle}
#balMed .q{font:600 17px 'EB Garamond',Georgia,serif;fill:#e6d3a6;stroke:#0a060d;stroke-width:3px;paint-order:stroke;text-anchor:middle}
#balMed .zona{opacity:.74;transition:opacity .5s,filter .5s}#balMed .zona.acesa{opacity:1;filter:drop-shadow(0 0 5px currentColor) drop-shadow(0 0 11px currentColor)}
#balMed .gema{transition:fill .6s}#balMed.balPende .gema{fill:#ffcf5a}#balMed.balPerigo .gema{fill:#ff5a36}
#balMed .pedra{opacity:0;transform:translateY(-16px);transition:opacity .35s,transform .55s cubic-bezier(.4,0,.7,1.6)}#balMed .pedra.on{opacity:1;transform:none}
#balMed .st{display:block;position:static;width:auto;max-width:none;margin:1px -20px 0;padding:0;text-align:center;font-size:16px;line-height:1.2;min-height:20px;white-space:pre-line;color:#e6d7b2;text-wrap:balance}
.lutaBalanca #mesa.m3d{background:linear-gradient(#0a0610a8,#06040899 45%,#040306e0),url(balanca/abismo.jpg) 50% 30%/cover no-repeat}
.balPedra{position:fixed;z-index:3;pointer-events:none;background:linear-gradient(150deg,#8a6a4c,#3a291c 60%,#1c130c)}
#balMed.balPende .st{color:#ffd58a;font-weight:600}#balMed.balPerigo .st{color:#ffb09a;font-weight:700}
#balMed.balPerigo .bal{animation:balTreme .5s ease-in-out infinite}
@keyframes balTreme{0%,100%{transform:none}25%{transform:rotate(-1.6deg)}75%{transform:rotate(1.6deg)}}
.balTit{position:fixed;left:50%;top:42%;z-index:9100;pointer-events:none;transform:translate(-50%,-50%);text-align:center;font-family:'EB Garamond',Georgia,serif;font-size:22px;color:#f3e6c8;text-shadow:0 2px 10px #000,0 0 30px #000}
.balTit b{display:block;font:700 clamp(38px,6vw,84px)/1 'Cinzel',Georgia,serif;color:#e8c26a}
.balMais{position:fixed;z-index:9000;pointer-events:none;font:700 24px 'Cinzel',Georgia,serif;color:#f0cd78;text-shadow:0 2px 8px #000,0 0 18px #000}
.balCai{position:fixed;z-index:9000;pointer-events:none;border-radius:4.5%/3.2%;background:#111 center/cover no-repeat;box-shadow:0 18px 40px #000c}
#balRegra{position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:9200;width:min(520px,calc(100vw - 32px));background:#15100ce8;color:#efe2c4;padding:26px 30px 24px;font-family:'EB Garamond',Georgia,serif;font-size:19px;line-height:1.45;box-shadow:0 24px 80px #000}
#balRegra h2{margin:0 0 10px;font:700 27px 'Cinzel',Georgia,serif;color:#e4bf69}#balRegra p{margin:0 0 10px}#balRegra b{color:#f6e0ac}
#balRegra button{margin-top:8px;font:inherit;background:#d8b45c;color:#17110a;border:0;padding:10px 24px;min-height:44px;cursor:pointer}#balRegra button:hover{background:#e8c878}
@media (prefers-reduced-motion:reduce){#balMed .trave,#balMed .prato,#balMed .agulha,#balMed .fan,#balMed .pedra{transition:none}#balMed.balPerigo .bal{animation:none}}`;
  document.head.appendChild(css);
  const marca = document.createElement('style'); document.head.appendChild(marca);
  const med = document.createElement('div'); med.id = 'balMed'; med.hidden = true; med.setAttribute('role', 'status');
  // desenho: coluna e travessão de metal trabalhado, dois pratos em correntes e, em cima, o mostrador em arco por onde o ponteiro anda.
  // o ponteiro vai para o lado que pesa mais; você é o prato da esquerda (pepitas de ouro) e o chefe o da direita (cristais do abismo)
  const PILHA = [[0,43],[-13,43],[13,43],[-25,42],[25,42],[-6,36],[7,36],[-18,36],[19,35],[0,29],[-11,29],[12,28]];
  const pepita = ([x, y], i, dele)=>{ const r = 7.4 - (i % 3)*.7, f = [[-1,-.1],[-.55,-.85],[.3,-1],[.95,-.35],[.8,.6],[-.1,.9],[-.8,.6]].map(([a, b], k)=>`${(x + a*r*(1 + ((i*7 + k*5) % 4 - 1.5)*.07)).toFixed(1)},${(y + b*r*(dele ? 1.25 : .86)).toFixed(1)}`);
    return `<g class="pedra" style="transition-delay:${i*45}ms"><polygon points="${f.join(' ')}" fill="url(#${dele ? 'balCristal' : 'balPepita'})" stroke="#150c12" stroke-width=".9"/><polygon points="${f[1]} ${f[2]} ${x.toFixed(1)},${(y - r*.15).toFixed(1)}" fill="#fff" opacity="${dele ? .38 : .5}"/></g>`; };
  const prato = (lado, x)=>`<g class="prato ${lado}"><g class="pende" style="transform-origin:${x}px 84px"><g transform="translate(${x} 84)">
      <path d="M0 3L-36 45M0 3L36 45" stroke="#140c06" stroke-width="4.6" opacity=".65"/><path d="M0 3L-36 45M0 3L36 45" stroke="url(#balOuroU)" stroke-width="3" stroke-linecap="round" stroke-dasharray=".1 4.7"/>
      <circle r="4.6" fill="none" stroke="url(#balOuro)" stroke-width="2.2"/><ellipse cy="46" rx="39" ry="6.4" fill="url(#balOuro)"/><ellipse cy="46.4" rx="35.5" ry="4.4" fill="#120a0c"/>${PILHA.map((q, i)=>pepita(q, i, lado === 'd')).join('')}
      <path d="M-39 46A39 6.4 0 0 0 39 46C37 66 21 79 0 79S-37 66-39 46z" fill="url(#balBronze)" stroke="#140c06" stroke-width=".8"/><path d="M-39 46A39 6.4 0 0 0 39 46" fill="none" stroke="url(#balOuroU)" stroke-width="2.6"/>
      <path d="M-35.500 55.500A36 6 0 0 0 35.500 55.500" fill="none" stroke="#e9c36c" stroke-width=".8" opacity=".55"/><path d="M-8 78.500h16l-4 5h-8z" fill="url(#balOuro)"/><circle cy="85.500" r="2.300" fill="url(#balOuro)"/>
      <text class="n" y="75"></text><text class="q" y="104"></text></g></g></g>`;
  med.innerHTML = `<svg class="bal" viewBox="0 0 340 209" aria-hidden="true"><defs>
      <linearGradient id="balOuro" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff2c4"/><stop offset=".35" stop-color="#e2b75c"/><stop offset=".72" stop-color="#8d6121"/><stop offset="1" stop-color="#54350f"/></linearGradient>
      <linearGradient id="balOuroU" gradientUnits="userSpaceOnUse" x1="-39" y1="0" x2="39" y2="0"><stop offset="0" stop-color="#9a6c28"/><stop offset=".35" stop-color="#ffedb6"/><stop offset=".6" stop-color="#e0b255"/><stop offset="1" stop-color="#7d551d"/></linearGradient>
      <linearGradient id="balColuna" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#6b4717"/><stop offset=".38" stop-color="#fbe3a0"/><stop offset=".62" stop-color="#c9973f"/><stop offset="1" stop-color="#4d3110"/></linearGradient>
      <linearGradient id="balBronze" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#24150a"/><stop offset=".3" stop-color="#7d5624"/><stop offset=".48" stop-color="#5a3b18"/><stop offset="1" stop-color="#1b0f08"/></linearGradient>
      <linearGradient id="balPepita" x1="0" y1="0" x2=".6" y2="1"><stop offset="0" stop-color="#ffe9a0"/><stop offset=".5" stop-color="#e0a63a"/><stop offset="1" stop-color="#7a4b12"/></linearGradient>
      <linearGradient id="balCristal" x1="0" y1="0" x2=".6" y2="1"><stop offset="0" stop-color="#e3b8ff"/><stop offset=".45" stop-color="#8b3fd0"/><stop offset="1" stop-color="#2d0f55"/></linearGradient>
      <radialGradient id="balLuz"><stop offset="0" stop-color="#fff" stop-opacity=".9"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient></defs>
    <g class="mostra"></g>
    <path d="M165 90L166.500 164h7L175 90z" fill="url(#balColuna)" stroke="#140c06" stroke-width=".8"/><ellipse cx="170" cy="112" rx="8.500" ry="4" fill="url(#balOuro)" stroke="#140c06" stroke-width=".6"/><ellipse cx="170" cy="118" rx="6" ry="2.600" fill="url(#balOuro)"/><ellipse cx="170" cy="156" rx="9" ry="4" fill="url(#balOuro)" stroke="#140c06" stroke-width=".6"/>
    <path d="M138 180c6-11 16-15 26-17h12c10 2 20 6 26 17z" fill="url(#balColuna)" stroke="#140c06" stroke-width=".8"/><path d="M150 175c5-5 11-7 20-7s15 2 20 7" fill="none" stroke="#fff0bd" stroke-width=".9" opacity=".6"/><rect x="131" y="179" width="78" height="6.500" rx="3" fill="url(#balOuro)" stroke="#140c06" stroke-width=".8"/>
    ${prato('e', 58)}${prato('d', 282)}
    <g class="trave"><path d="M170 72C142 69 104 73 66 78.500V84C104 83 142 87 170 90C198 87 236 83 274 84V78.500C236 73 198 69 170 72z" fill="url(#balOuro)" stroke="#140c06" stroke-width=".9"/>
      ${[1, -1].map(l=>`<g transform="${l < 0 ? 'translate(340 0) scale(-1 1)' : ''}"><path d="M68 81.500C56 83.500 47 77 50 69.500C52.500 63.500 61.500 65 60 71C59.200 74 55.500 73.500 55.800 71" fill="none" stroke="#140c06" stroke-width="5" stroke-linecap="round"/><path d="M68 81.500C56 83.500 47 77 50 69.500C52.500 63.500 61.500 65 60 71C59.200 74 55.500 73.500 55.800 71" fill="none" stroke="url(#balOuro)" stroke-width="3.400" stroke-linecap="round"/>
        <path d="M106 77C100 70 92 69 85 71C90 73 92 77 98 78.500z" fill="url(#balOuro)" stroke="#140c06" stroke-width=".6"/><path d="M80 81C110 79 140 80 158 81" stroke="#fff4cf" stroke-width=".8" fill="none" opacity=".7"/></g>`).join('')}</g>
    <path class="fan" d="M170 80L167 68L169.300 25L170 17L170.700 25L173 68z" fill="#fff"/><path class="agulha" d="M170 80L166.600 68L169.100 25L170 16L170.900 25L173.400 68z" fill="#fff3cd" stroke="#1a0f08" stroke-width="1"/>
    <circle cx="170" cy="81" r="10.500" fill="url(#balOuro)" stroke="#140c06" stroke-width=".9"/><path class="gema" d="M170 73.500L176.500 81L170 88.500L163.500 81z" fill="#a45cf0" stroke="#140c06" stroke-width=".8"/><circle cx="167.800" cy="78.800" r="2.600" fill="url(#balLuz)"/></svg><div class="st"></div>`;
  const por = ()=>{ if (!med.isConnected && document.body) document.body.appendChild(med); };
  // na Mesa 3D a balança fica sobre o pano, entre a moeda na vez do chefe (centro) e na sua vez (direita); nas outras visões, no canto esquerdo, embaixo do nome do chefe
  function situar(){   // o tamanho acompanha o pano
    const mesa = document.querySelector('#mesa.m3d'), emb = mesa && mesa.querySelector('.tampo3 .emb'), pano = mesa && mesa.querySelector('.tampo3 .pano'); let x = '128px', y = '104px'; if (!emb || !pano) med.style.width = '200px';
    if (emb && pano){ const m = mesa.getBoundingClientRect(), r = emb.getBoundingClientRect(), w = pano.getBoundingClientRect().width; med.style.width = Math.round(Math.max(196, Math.min(286, w*.205))) + 'px'; const h = med.offsetHeight || 180;
      x = Math.max(m.left + 125, Math.min(m.right - 125, r.left + r.width/2 + w*.18)) + 'px'; y = Math.max(m.top + 8, Math.min(m.bottom - h - 8, r.top + r.height/2 - h/2 + 2)) + 'px'; }
    if (med.style.left !== x || med.style.top !== y){ med.style.left = x; med.style.top = y; }
  }
  // pedrinhas que se soltam da borda do lado pesado
  function pedras(n, meu){
    const mesa = document.querySelector('#mesa.m3d'), ab = mesa && mesa.querySelector('.tampo3 .aba'); if (!ab || calmo()) return;
    const m = mesa.getBoundingClientRect(), r = ab.getBoundingClientRect(), base = Math.min(m.bottom - 4, meu ? r.bottom : r.top + 26);
    for (let i = 0; i < n; i++){ const p = document.createElement('div'), d = 5 + Math.random()*13, x = Math.max(m.left, r.left) + Math.random()*(Math.min(m.right, r.right) - Math.max(m.left, r.left)); p.className = 'balPedra';
      p.style.cssText = `left:${x}px;top:${base}px;width:${d}px;height:${d*.8}px;clip-path:polygon(${[[12,20],[55,0],[95,28],[88,78],[42,100],[0,64]].map(q=>`${Math.max(0, Math.min(100, q[0] + Math.random()*16 - 8))}% ${Math.max(0, Math.min(100, q[1] + Math.random()*16 - 8))}%`).join(',')})`;
      document.body.appendChild(p); const lado = (Math.random() - .5)*90, cai = meu ? 260 : -30;
      p.animate(meu ? [{transform:'none', opacity:1}, {transform:`translate(${lado}px,${cai}px) rotate(${lado*6}deg)`, opacity:0}] : [{transform:'none', opacity:1}, {transform:`translate(${lado*.4}px,${cai}px) rotate(${lado*2}deg)`, opacity:1, offset:.25, easing:'cubic-bezier(.5,0,.9,.6)'}, {transform:`translate(${lado}px,70px) scale(.4) rotate(${lado*6}deg)`, opacity:0}], {duration:900 + Math.random()*700, delay:Math.random()*420, fill:'both', easing:'cubic-bezier(.4,0,.9,.6)'}).onfinish = ()=>p.remove(); }
  }

  // mostrador: faixa dourada = carta, faixa vermelha = a mesa vira; um risco para cada ponto de poder
  const GRAU = d=> Math.max(-1.3, Math.min(1.3, d / limite)) * 60, PT = (g, r)=>{ const a = g * Math.PI / 180; return `${(170 - r*Math.sin(a)).toFixed(2)} ${(80 - r*Math.cos(a)).toFixed(2)}`; };
  function mostrador(){
    const arco = (a, b, r)=>`M${PT(a, r)}A${r} ${r} 0 0 ${a > b ? 1 : 0} ${PT(b, r)}`, m = med.querySelector('.mostra'), fim = 1.3*60, z1 = GRAU(premio - .5), z2 = GRAU(limite - .5);
    const raios = Array.from({length:23}, (_, i)=>{ const g = (i - 11) * 7, c = i % 2 ? 82 : 75; return `<path d="M${PT(g - 1.9, 67)}L${PT(g, c)}L${PT(g + 1.9, 67)}z" fill="url(#balOuro)" stroke="#140c06" stroke-width=".4"/>`; }).join('');
    const zona = (l, a, b, cor, n)=>`<path class="zona ${n} ${l > 0 ? 'e' : 'd'}Z" d="${arco(l*a, l*b, 60)}" fill="none" stroke="${cor}" stroke-width="9" style="color:${cor}"/>`;
    const riscos = Array.from({length:limite*2 + 1}, (_, i)=> i - limite).map(d=>{ const g = d / limite * 60, forte = !d || Math.abs(d) === premio || Math.abs(d) === limite; return `<path d="M${PT(g, forte ? 54 : 56.5)}L${PT(g, 64)}" stroke="#140c06" stroke-width="${forte ? 1.7 : .8}" opacity="${forte ? .95 : .55}"/>`; }).join('');
    m.innerHTML = `${raios}<path d="${arco(fim, -fim, 60)}" fill="none" stroke="#140c06" stroke-width="16"/><path d="${arco(fim, -fim, 60)}" fill="none" stroke="#3b3148" stroke-width="9"/>${[1, -1].map(l=> zona(l, z1, z2, '#eab94c', 'zC') + zona(l, z2, fim, '#d63a20', 'zV')).join('')}${riscos}
      <path d="${arco(fim, -fim, 66)}M${PT(fim, 54)}A54 54 0 0 1 ${PT(-fim, 54)}" fill="none" stroke="url(#balOuro)" stroke-width="2.200"/>${[1, -1].map(l=>{ const [x, y] = PT(l*fim, 60).split(' '); return `<circle cx="${x}" cy="${y}" r="6" fill="url(#balOuro)" stroke="#140c06" stroke-width=".8"/>`; }).join('')}`;
    m.dataset.k = premio + '|' + limite;
  }
  const oscila = el=>{ if (!calmo()) el.animate([0, 5, -3.6, 2.2, -1, 0].map(g=>({transform:`rotate(${g}deg)`})), {duration:1900, easing:'ease-in-out'}); };

  // ---------------- registro: cartas de prêmio e viradas ----------------
  const limpo = l=> (typeof semHtml === 'function' ? semHtml(l.msg||'') : String(l.msg||'').replace(/<[^>]+>/g, '')).replace(/\s+/g, ' ').trim();
  function lerRegistro(){
    const id = E.jogo.id || E.jogoId || (jogs().find(p=>p.eu)||jogs()[0]||{}).id; if (jogoLido !== id){ jogoLido = id; lidas = null; entendi = localGet('balRegra') === String(id); alvoGrau = alvoRola = virando = 0; ultimas = {}; }
    const linhas = (E.log||[]).map(l=>({t:limpo(l), l})).filter(x=>/^A Balança: /.test(x.t)), base = linhas.map(x=> (x.l.turno || '') + '|' + x.t);
    const chaves = base.map((k, i)=> k + '#' + base.slice(0, i).filter(q=>q === k).length), novas = lidas ? linhas.filter((x, i)=>!lidas.has(chaves[i])) : [];
    lidas = new Set(chaves);
    for (const {t} of novas){ let m; if ((m = t.match(/a mesa vira: (.+?), com \d+/))) virar(m[1]); else if ((m = t.match(/compra uma carta: (.+?), com \d+/))) ganhar(m[1]); }
  }
  function som(arq, vol, vel, espera){ setTimeout(()=>{ try { if (typeof cfgApp !== 'undefined' && cfgApp.somFx === false) return; const a = new Audio('tinta/sons/' + arq + '.ogg'); a.volume = Math.min(1, ((typeof cfgApp !== 'undefined' && cfgApp.volFx) ?? 50) / 100 * vol); a.playbackRate = vel; a.play().catch(()=>{}); } catch(e){} }, espera||0); }

  function ganhar(nome){
    const r = med.getBoundingClientRect(), eu = jogs().find(p=>p.eu), meu = !!eu && eu.nome === nome; if (!r.width) return;
    const d = document.createElement('div'); d.className = 'balMais'; d.textContent = meu ? T('+1 carta', '+1 card') : T('+1 carta para o chefe', '+1 card for the boss'); document.body.appendChild(d);
    d.style.left = Math.max(8, r.left + r.width/2 - d.offsetWidth/2) + 'px'; d.style.top = (meu ? r.bottom + 8 : r.top - 52) + 'px';   // fora da faixa "Vez de…", que aparece na mesma hora
    d.animate([{opacity:0, transform:'translateY(10px)'}, {opacity:1, transform:'none', offset:.2}, {opacity:1, transform:`translateY(${meu ? 26 : -26}px)`, offset:.75}, {opacity:0, transform:`translateY(${meu ? 60 : -60}px)`}], {duration:1700, fill:'forwards', easing:'ease-out'}).onfinish = ()=>d.remove();
  }

  // a mesa tomba para o lado pesado, as criaturas dele deslizam todas para fora e ela volta balançando
  function virar(nome){
    const eu = jogs().find(p=>p.eu), meu = !!eu && eu.nome === nome, u = ultimas[nome], cartas = u && Date.now() - u.em < 5000 ? u.l : [];
    const d = document.createElement('div'); d.className = 'balTit'; d.innerHTML = `<b></b><span></span>`; d.firstChild.textContent = T('A mesa virou!', 'The table flips!'); d.lastChild.textContent = meu ? T('Suas criaturas voltam para a mão.', 'Your creatures return to your hand.') : T('As criaturas do chefe caíram todas.', "All of the boss's creatures fell.");
    document.body.appendChild(d); som('dano-grande', .9, .62); som('dano-grande-2', .7, .75, 380); som('dano-grande', .5, .5, 820);
    if (calmo()){ setTimeout(()=>d.remove(), 2400); return; }
    d.animate([{opacity:0, transform:'translate(-50%,-50%) scale(1.5)'}, {opacity:1, transform:'translate(-50%,-50%) scale(1)', offset:.12, easing:'linear'}, {opacity:1, transform:'translate(-50%,-50%) scale(1.03)', offset:.8}, {opacity:0, transform:'translate(-50%,-50%) scale(1.06)'}], {duration:2500, fill:'forwards', easing:'cubic-bezier(.2,.9,.3,1)'}).onfinish = ()=>d.remove();
    pedras(34, meu); virando = meu ? 58 : -36; med.style.opacity = 0; inclinar(); setTimeout(()=>pedras(20, meu), 400); setTimeout(()=>{ virando = 0; inclinar(); }, 1150);
    const ab = document.querySelector('#mesa.m3d .tampo3 .aba'), borda = ab ? ab.getBoundingClientRect().top : 60;
    cartas.forEach((r, i)=>{
      const g = document.createElement('div'); g.className = 'balCai'; g.style.cssText = `left:${r.x}px;top:${r.y}px;width:${r.w}px;height:${r.h}px;background-image:url("${r.src}")`; document.body.appendChild(g);
      const lado = (r.x + r.w/2 - innerWidth*.42) / innerWidth * 2, gira = (Math.random() - .5)*70 + lado*30, y = meu ? innerHeight - r.y + 90 : borda - r.y - r.h;
      g.animate(meu ? [{transform:'none'}, {transform:`translate(${lado*20}px,${y*.12}px) rotate(${gira*.12}deg)`, offset:.25, easing:'cubic-bezier(.6,0,.9,.55)'}, {transform:`translate(${lado*190}px,${y}px) rotate(${gira}deg) scale(1.25)`}]
        : [{transform:'none', opacity:1}, {transform:`translate(${lado*40}px,${y}px) rotate(${gira*.4}deg) scale(.82)`, opacity:1, offset:.6, easing:'cubic-bezier(.4,0,1,.7)'}, {transform:`translate(${lado*90}px,${y + 60}px) rotate(${gira}deg) scale(.3)`, opacity:0}], {duration:950 + Math.random()*350, delay:90 + i*55, fill:'both'}).onfinish = ()=>g.remove();
    });
  }

  // ---------------- mesa 3D ----------------
  function inclinar(){
    const g = calmo() ? 0 : virando || alvoGrau, rl = calmo() ? 0 : virando ? (virando > 0 ? 13 : -7) : alvoRola, ds = virando > 0 ? Math.round(innerHeight*.13) : 0; if (Math.abs(g - balancaMesa.grau) < .05 && Math.abs(rl - balancaMesa.rola) < .3) return;
    balancaMesa.grau = g; balancaMesa.rola = rl; balancaMesa.desce = ds;
    if (typeof aplicarCam3 !== 'function' || !document.querySelector('#mesa.m3d .cam3d')) return;
    aplicarCam3(true); const c = document.querySelector('#mesa .cam3d'); if (c) c.style.transition = `transform ${virando ? '.75s cubic-bezier(.55,0,.35,1)' : '1.15s cubic-bezier(.3,1.45,.4,1)'}`;
  }
  // para que lado (esquerda ou direita) o peso puxa: a média da posição das criaturas do lado pesado
  function puxa(p){
    const mesa = document.querySelector('#mesa.m3d'); if (!mesa || !p) return 0;
    const m = mesa.getBoundingClientRect(); let s = 0, n = 0;
    for (const c of p.campo||[]){ const w = c.criatura ? Math.max(0, num(c.poder)) : 0, el = w && cartaEl(c.id), r = el && el.getBoundingClientRect(); if (r && r.width){ s += w*((r.left + r.width/2 - m.left)/m.width*2 - 1); n += w; } }
    return n ? Math.max(-1, Math.min(1, s/n)) : 0;
  }
  const cartaEl = id=> document.querySelector(`#mesa .carta[data-id="${CSS.escape(id)}"]`);

  // carta da mão sob o mouse: a régua mostra onde a mesa ficaria se ela entrasse
  addEventListener('mouseover', ev=>{ const el = ev.target.closest && ev.target.closest('#mao [data-id]'); naMao = el ? el.dataset.id : null; }, true);

  function passo(){
    por();
    if (!naLuta()){ if (!med.hidden){ med.hidden = true; marca.textContent = ''; alvoGrau = alvoRola = virando = 0; balancaMesa.grau = balancaMesa.rola = 0; document.body.classList.remove('lutaBalanca'); const c = $('#balRegra'); if (c) c.remove(); } return; }
    const eu = jogs().find(p=>p.eu) || jogs()[0], ele = jogs().find(p=>p !== eu); if (!eu || !ele) return;
    const emb = jogs().flatMap(p=>p.comando||[]).find(c=>/Balança/.test(c.nome||'')), rg = emb ? (emb.regras||[]).join(' ') : '', r1 = rg.match(/com (\d+) a \d+ de poder/), r2 = rg.match(/com (\d+) ou mais/); if (r1) premio = +r1[1]; if (r2) limite = +r2[1];
    lerRegistro();
    if (med.querySelector('.mostra').dataset.k !== premio + '|' + limite) mostrador();
    const a = peso(eu), b = peso(ele), dif = a - b, q = Math.abs(dif), dono = dif > 0 ? eu : ele, meu = dif > 0, perigo = q >= limite, ganha = q >= premio && !perigo;
    alvoGrau = Math.sign(dif) * (perigo ? 15 : q / limite * 12); alvoRola = q < 2 || virando ? 0 : puxa(dono) * Math.min(1, q/limite) * 5; if (!virando) inclinar();
    document.body.classList.add('lutaBalanca'); if (perigo && Date.now() - pedrasEm > 1500){ pedrasEm = Date.now(); pedras(5, meu); }
    // todas as que vão cair ficam marcadas; guarda onde as criaturas estão, para animar a queda depois que elas já saíram
    marca.textContent = perigo ? (dono.campo||[]).filter(c=>c.criatura).map(c=>`#mesa .carta[data-id="${CSS.escape(c.id)}"]`).join(',') + '{outline:4px solid #ff7a4a!important;outline-offset:3px;animation:balPulsa .9s ease-in-out infinite alternate}@keyframes balPulsa{to{outline-color:#ffd9a0;outline-offset:7px}}' : '';
    if (!virando) for (const p of [eu, ele]){ const l = (p.campo||[]).filter(c=>c.criatura).map(c=>{ const el = cartaEl(c.id), r = el && el.getBoundingClientRect(), im = el && el.querySelector('img'); return r && r.width ? {x:r.x, y:r.y, w:r.width, h:r.height, src: im ? im.currentSrc || im.src : ''} : null; }).filter(Boolean); if (l.length) ultimas[p.nome] = {l, em:Date.now()}; }
    const cm = naMao && (E.jogo.mao||[]).find(c=>c.id === naMao && c.criatura), prev = cm ? dif + Math.max(0, num(cm.poder)) : null;
    const st = prev !== null ? (prev >= limite ? T(`Com ela você fica com ${prev} a mais: a mesa vira!`, `With it you'd be ${prev} ahead: the table flips!`) : prev >= premio ? T(`Com ela, ${prev} a mais: ganha carta.`, `With it, ${prev} ahead: you get a card.`) : T(`Com ela, ${prev > 0 ? prev + ' a mais' : 'ainda sem carta'}.`, prev > 0 ? `With it, ${prev} ahead.` : 'With it, still no card.'))
      : perigo ? (meu ? T('Sua mesa vira no fim do seu turno!', 'Your table flips at the end of your turn!') : T('A mesa do chefe vira no fim do turno dele!', "The boss's table flips at the end of their turn!"))
      : ganha ? (meu ? T(`Carta no fim do seu turno\n${limite - q === 1 ? 'Falta 1' : 'Faltam ' + (limite - q)} para virar`, `A card at the end of your turn\n${limite - q} more and it flips`) : T(`O chefe vai ganhar carta\n${limite - q === 1 ? 'Falta 1' : 'Faltam ' + (limite - q)} para virar`, `The boss will get a card\n${limite - q} more and it flips`))
      : T(`${premio} a mais: ganha carta\n${limite} a mais: a mesa vira`, `${premio} ahead: get a card\n${limite} ahead: it flips`);
    const k = [a, b, st, en()].join('|'); if (k !== chaveMed){ chaveMed = k;
      const g = Math.max(-1, Math.min(1, dif / limite)) * 10, dy = Math.sin(g * Math.PI / 180) * 112, e = med.querySelector('.prato.e'), d = med.querySelector('.prato.d');
      med.querySelector('.trave').style.transform = `rotate(${-g}deg)`; e.style.transform = `translateY(${dy}px)`; d.style.transform = `translateY(${-dy}px)`;
      for (const [el, v, q] of [[e, a, T('você', 'you')], [d, b, T('chefe', 'boss')]]){ const n = el.querySelector('.n'); if (n.textContent !== String(v)) oscila(el.querySelector('.pende')); n.textContent = v; el.querySelector('.q').textContent = q;
        el.querySelectorAll('.pedra').forEach((x, i)=> x.classList.toggle('on', i < Math.ceil(v * .6))); }
      med.querySelector('.agulha').style.transform = `rotate(${-GRAU(dif)}deg)`; const fan = med.querySelector('.fan'); fan.style.transform = `rotate(${-GRAU(prev === null ? dif : prev)}deg)`; fan.style.fill = prev >= limite ? '#ff7a55' : prev >= premio ? '#ffd45e' : '#fff';
      const lz = meu ? 'eZ' : 'dZ'; med.querySelectorAll('.zona').forEach(z=> z.classList.toggle('acesa', z.classList.contains(lz) && (z.classList.contains('zV') ? perigo : ganha)));
      med.querySelector('.st').textContent = st; med.className = (perigo ? 'balPerigo' : ganha ? 'balPende' : '') + (prev !== null ? ' prevendo' : ''); }
    med.hidden = false; med.style.opacity = virando ? 0 : ''; situar();   // some enquanto a mesa vira, para não brigar com o título
    if (!entendi && E.fase === 'jogo' && !$('#balRegra') && !document.querySelector('#vsChefe.on')) regra();
  }
  function regra(){
    const c = document.createElement('div'); c.id = 'balRegra';
    c.innerHTML = `<h2>${T('A Balança', 'The Balance')}</h2><p>${T('A mesa pende para o lado com <b>mais poder em criaturas</b>. No fim do seu turno:', 'The table tips toward the side with <b>more creature power</b>. At the end of your turn:')}</p>
      <p>${T(`<b>${premio} a ${limite - 1} a mais</b> que o outro lado: você compra uma carta.`, `<b>${premio} to ${limite - 1} ahead</b> of the other side: you draw a card.`)}</p>
      <p>${T(`<b>${limite} ou mais</b>: a mesa vira e todas as suas criaturas voltam para a mão.`, `<b>${limite} or more</b>: the table flips and all your creatures return to your hand.`)}</p>
      <p>${T('Vale igual para o chefe.', 'The same goes for the boss.')}</p><button>${T('Entendi', 'Got it')}</button>`;
    document.body.appendChild(c); c.querySelector('button').onclick = ()=>{ entendi = true; localSet('balRegra', String(jogoLido)); c.remove(); };
  }
  setInterval(()=>{ try { passo(); } catch(e){ if (!passo.erro){ passo.erro = 1; console.error('balanca.js', e); } } }, 220);
})();
