// Mundo 2, batalha 6: A Forja, um leilão às escuras. A criatura mais forte que morreu cai na bigorna; os dois apostam vida em segredo e quem
// aposta mais paga e fica com ela, em metal. A regra mora no plugin do XMage (MesaChefeForja); aqui se lê a partida (E), o pedido de número e
// o registro, e se desenham a bigorna na mesa, a cena do leilão e as cartas de metal. Nada disto roda fora desta luta.
(function(){
  const en = ()=> window.LINGUA === 'en', T = (pt, ing)=> en() ? ing : pt;
  const jogs = ()=> (typeof E !== 'undefined' && E && E.jogo && E.jogo.jogadores) || [];
  const naLuta = ()=> E && E.fase === 'jogo' && jogs().length === 2 && jogs().some(p=>/Forja/.test(p.nome||''));
  const calmo = ()=> typeof cfgApp !== 'undefined' && cfgApp.reduzir;
  const vd = n=> T(n + (n === 1 ? ' de vida' : ' de vida'), n + ' life');
  const nomeChefe = ()=> T('A Forja', 'The Forge');
  const GOLEM = {nome:'Golem', p:2, r:2};
  let jogoLido = null, lidas = null, bigorna = null, entendi = false, cena = null, chaveMini = '', marcaTxt = '';

  // ---------------- desenho ----------------
  const DEFS = `<defs>
    <linearGradient id="fjAco" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#c3ccd6"/><stop offset=".16" stop-color="#7c8792"/><stop offset=".5" stop-color="#414952"/><stop offset="1" stop-color="#15181c"/></linearGradient>
    <linearGradient id="fjTopo" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#5d666f"/><stop offset=".45" stop-color="#eef3f8"/><stop offset="1" stop-color="#77818b"/></linearGradient>
    <linearGradient id="fjOuro" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff2c4"/><stop offset=".35" stop-color="#e2b75c"/><stop offset=".72" stop-color="#8d6121"/><stop offset="1" stop-color="#54350f"/></linearGradient>
    <linearGradient id="fjPau" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#1c0f08"/><stop offset=".3" stop-color="#6b4324"/><stop offset=".55" stop-color="#4b2d17"/><stop offset="1" stop-color="#150b06"/></linearGradient>
    <linearGradient id="fjCabo" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#8a5a30"/><stop offset=".5" stop-color="#5a3719"/><stop offset="1" stop-color="#26140a"/></linearGradient>
    <linearGradient id="fjF1" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#ff7a1e"/><stop offset=".6" stop-color="#d8290e"/><stop offset="1" stop-color="#7a0f12" stop-opacity="0"/></linearGradient>
    <linearGradient id="fjF2" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#ffd35a"/><stop offset=".65" stop-color="#ff8a1f"/><stop offset="1" stop-color="#ff4d12" stop-opacity="0"/></linearGradient>
    <linearGradient id="fjF3" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#fffbe0"/><stop offset=".7" stop-color="#ffdf70"/><stop offset="1" stop-color="#ffb52e" stop-opacity="0"/></linearGradient>
    <radialGradient id="fjBrasa"><stop offset="0" stop-color="#ff9a35" stop-opacity=".85"/><stop offset=".5" stop-color="#e2420f" stop-opacity=".35"/><stop offset="1" stop-color="#7a0f12" stop-opacity="0"/></radialGradient></defs>`;
  // 260 x 190: tampo com chifre, corpo de aço com friso dourado e o toco de madeira
  const BIGORNA = `<path d="M62 146h154l10 40H52z" fill="url(#fjPau)" stroke="#0c0705" stroke-width="1.500"/><path d="M58 163h162M88 147l-7 38M126 147v38M166 147l5 38M196 147l9 38" stroke="#0c0705" stroke-width="1" opacity=".55"/><path d="M56 152h166l2 8H54z" fill="#262b31" stroke="#0a0c0e"/>
    <path d="M72 38H248V63L216 67C197 73 191 84 191 97C191 111 205 119 224 126V146H84V126C104 119 118 111 118 97C118 84 110 74 92 68L72 65C45 63 20 55 4 41C26 43 51 43 72 38Z" fill="url(#fjAco)" stroke="#0a0c0e" stroke-width="1.600"/>
    <path d="M4 41C26 43 51 43 72 38H248V45H74C52 50 26 48 4 41Z" fill="url(#fjTopo)"/><path d="M96 130H212" stroke="url(#fjOuro)" stroke-width="4"/><path d="M96 137H212" stroke="url(#fjOuro)" stroke-width="1.400"/>
    <path d="M154 78l11 14-11 16-11-16z" fill="url(#fjOuro)" stroke="#0a0c0e" stroke-width="1"/><path d="M154 85l5.500 7-5.500 8-5.500-8z" fill="#ff6a1f"/><path d="M122 98c0 13-10 21-24 27M187 98c0 13 10 21 24 27" fill="none" stroke="#aab4be" stroke-width="1" opacity=".5"/>`;
  const LABAREDA = 'M0 0C-60 -18 -64 -78 -28 -118C-31 -94 -13 -88 -9 -106C-5 -138 -15 -158 4 -192C10 -152 52 -132 45 -88C53 -94 57 -106 55 -116C80 -76 62 -18 0 0Z';
  const chama = (x, y, k, d)=>`<g transform="translate(${x} ${y}) scale(${k})"><g class="fjL" style="animation-delay:-${d}s"><path d="${LABAREDA}" fill="url(#fjF1)"/><g class="fjL" style="animation-delay:-${d + .4}s"><path d="${LABAREDA}" fill="url(#fjF2)" transform="scale(.7)"/><path d="${LABAREDA}" fill="url(#fjF3)" transform="translate(2 0) scale(.4)"/></g></g></g>`;
  const css = document.createElement('style');
  css.textContent = `
.lutaForja #mesa.m3d{background:linear-gradient(#1a0803a0,#12060290 45%,#070302e0),url(forja/forja.jpg) 50% 40%/cover no-repeat}
.fjL{transform-origin:0 0;animation:fjTremula 1.1s ease-in-out infinite alternate}
@keyframes fjTremula{0%{transform:scale(1,.93) skewX(-3deg)}35%{transform:scale(.95,1.05) skewX(2deg)}70%{transform:scale(1.04,.97) skewX(4deg)}100%{transform:scale(.97,1.07) skewX(-2deg)}}
#fjMini{position:fixed;z-index:20;width:230px;text-align:center;pointer-events:none;color:#f0dcb8;font-family:'EB Garamond',Georgia,serif;text-shadow:0 1px 3px #000,0 0 10px #000;transform:translateX(-50%);transition:opacity .3s}
#fjMini::before{content:'';position:absolute;inset:-4% -12%;z-index:-1;background:radial-gradient(closest-side,#0c0503cc,#0c050380 55%,transparent)}
#fjMini svg{display:block;width:100%;height:auto;overflow:visible;filter:drop-shadow(0 4px 5px #000b)}
#fjMini .txt{font-size:16px;line-height:1.2;white-space:pre-line}#fjMini .txt b{color:#ffcf7a;font-weight:600}
.fjCarta{border-radius:4.6%/3.3%;background:#15100c center/cover no-repeat;overflow:hidden;position:relative}
.fjCarta.golem{background-color:#2b3036;box-shadow:inset 0 0 0 .3em #0c0e10}.fjCarta.golem i{position:absolute;inset:14% 7% 38%;background:center/cover no-repeat}.fjCarta.golem b{position:absolute;left:8%;top:4%;font:600 1.05em 'EB Garamond',Georgia,serif;color:#f0e6d0}.fjCarta.golem em{position:absolute;right:7%;bottom:4%;font:700 1.3em 'Cinzel',Georgia,serif;color:#f0e6d0}
#fjMini .fjCarta{position:absolute;left:37%;top:3%;width:27%;aspect-ratio:63/88;font-size:9px;transform:perspective(420px) rotateX(48deg) rotateZ(-7deg);transform-origin:50% 100%;box-shadow:0 0 18px #ff6a1f99,0 3px 6px #000}
#fjMini .fjCarta.cai{animation:fjCai .7s cubic-bezier(.5,0,.8,1.3)}@keyframes fjCai{from{transform:perspective(420px) translateY(-150px) rotateX(20deg) rotateZ(25deg);opacity:0}}
#fjCena{position:fixed;z-index:8800;display:flex;align-items:center;justify-content:center;color:#f3e3c4;font-family:'EB Garamond',Georgia,serif;opacity:0;transition:opacity .35s;background:radial-gradient(60% 75% at 50% 48%,#140603f2,#140603d8 55%,#14060370 85%,#14060330)}
#fjCena.on{opacity:1}#fjCena.on.olhar{opacity:0;pointer-events:none;visibility:hidden;transition:opacity .25s,visibility 0s .25s}#fjCena .palco{position:relative;width:640px;height:590px;flex:none}
#fjCena .fundo{position:absolute;left:0;top:0;width:640px;height:430px;overflow:visible;pointer-events:none}
#fjCena .fogo{transition:transform .8s,opacity .8s;transform-origin:320px 372px}#fjCena[data-fogo="1"] .fogo{transform:scale(.6,.5)}#fjCena[data-fogo="2"] .fogo{transform:scale(.88,.86)}#fjCena[data-fogo="3"] .fogo{transform:scale(1.14,1.2)}
#fjCena .fogo g.lado,#fjCena .fogo g.ponta{transition:opacity .6s}#fjCena[data-fogo="1"] .lado,#fjCena[data-fogo="1"] .ponta,#fjCena[data-fogo="2"] .ponta{opacity:0}
#fjCena .fjCarta{position:absolute;left:234px;top:34px;width:172px;height:240px;font-size:15px;box-shadow:0 0 34px #ff6a1f88,0 14px 30px #000c;transition:filter .25s}
#fjCena .fjCarta.metal::after{content:'';position:absolute;inset:0;background:linear-gradient(115deg,transparent 35%,#fff9 48%,#ffe2a8aa 52%,transparent 65%);background-size:300% 100%;animation:fjBrilho 1.1s ease-out both}
@keyframes fjBrilho{from{background-position:120% 0}to{background-position:-60% 0}}
.fjCarta.metal{filter:grayscale(1) sepia(.34) hue-rotate(172deg) saturate(1.5) contrast(1.22) brightness(1.1)}
#fjCena .med{position:absolute;top:118px;width:136px;text-align:center;font-size:18px;transition:opacity .4s,transform .4s}#fjCena .med.eu{left:22px}#fjCena .med.ele{right:22px}
#fjCena .med svg{display:block;width:118px;height:118px;margin:0 auto 6px;filter:drop-shadow(0 6px 10px #000c)}#fjCena .med span{display:inline-block;background:#140603d9;padding:1px 12px 3px}#fjCena .med .n{font:700 44px 'Cinzel',Georgia,serif;fill:#fff0c9;stroke:#1a0d06;stroke-width:5px;paint-order:stroke;text-anchor:middle}
#fjCena .med.ganhou{transform:scale(1.16)}#fjCena .med.perdeu{opacity:.45;transform:scale(.92)}#fjCena .med.vira svg{animation:fjVira .5s ease-out}@keyframes fjVira{from{transform:rotateY(180deg)}}
#fjCena .baixo{position:absolute;left:0;right:0;top:424px;text-align:center;text-shadow:0 2px 6px #000}
#fjCena h2{margin:0;font:700 25px/1.15 'Cinzel',Georgia,serif;color:#f6dca0}#fjCena .sub{font-size:18px;line-height:1.3;margin:2px 0 8px}#fjCena .sub b{color:#ffcf7a}
#fjCena .ap{display:flex;align-items:center;gap:12px;width:430px;margin:0 auto 10px}#fjCena .ap input{flex:1;height:30px;margin:0;accent-color:#e8a53c;cursor:pointer}
#fjCena .ap button{width:44px;height:44px;border:0;background:#3a2114;color:#ffe2ab;font:700 24px/1 'Cinzel',Georgia,serif;cursor:pointer}#fjCena .ap button:hover{background:#573119}
#fjCena .bater{border:0;background:#e0a63f;color:#1c0f05;font:700 19px 'Cinzel',Georgia,serif;padding:0 30px;min-height:46px;cursor:pointer}#fjCena .bater:hover{background:#f3c05c}#fjCena .ver{display:block;margin:4px auto 0;border:0;background:none;color:#e9cf9d;font:18px 'EB Garamond',Georgia,serif;min-height:40px;padding:0 16px;cursor:pointer;text-shadow:0 1px 4px #000}#fjCena .ver:hover{color:#fff2cf;text-decoration:underline}#fjCena button:focus-visible,#fjCena input:focus-visible{outline:2px solid #fff2cf;outline-offset:3px}
#fjCena .martelo{position:absolute;left:268px;top:22px;width:300px;height:150px;transform-origin:92% 78%;opacity:0;pointer-events:none;filter:drop-shadow(0 12px 12px #000a)}
#fjCena .clarao{position:absolute;left:20px;top:-40px;width:600px;height:480px;opacity:0;pointer-events:none;background:radial-gradient(closest-side,#fff8dc,#ffb84a99 35%,transparent)}
.fjFaisca{position:fixed;z-index:8850;pointer-events:none;border-radius:50%;background:#ffe9a8;box-shadow:0 0 8px 2px #ff8a2a}
#fjBrasas{position:fixed;z-index:2;pointer-events:none;overflow:hidden}#fjBrasas i{position:absolute;bottom:-8px;width:4px;height:4px;border-radius:50%;background:#ffb14a;box-shadow:0 0 7px 2px #ff6a1f99;animation:fjSobe linear infinite}
@keyframes fjSobe{0%{transform:none;opacity:0}12%{opacity:.9}70%{opacity:.6}100%{transform:translate(var(--dx),calc(-1*var(--alt)));opacity:0}}
#fjRegra{position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:9200;width:min(540px,calc(100vw - 32px));background:#170c07f0;color:#efe2c4;padding:26px 30px 24px;font-family:'EB Garamond',Georgia,serif;font-size:19px;line-height:1.45;box-shadow:0 24px 80px #000}
#fjRegra h2{margin:0 0 10px;font:700 27px 'Cinzel',Georgia,serif;color:#f0b85a}#fjRegra p{margin:0 0 10px}#fjRegra b{color:#ffdc9a}#fjRegra button{margin-top:8px;font:inherit;background:#e0a63f;color:#17110a;border:0;padding:10px 24px;min-height:44px;cursor:pointer}#fjRegra button:hover{background:#f3c05c}
@media (prefers-reduced-motion:reduce){.fjL,#fjBrasas i,#fjMini .fjCarta.cai{animation:none}}`;
  document.head.appendChild(css);
  const marca = document.createElement('style'); document.head.appendChild(marca);

  function cartaHtmlF(c, extra){
    if (c.nome === 'Golem') return `<div class="fjCarta golem ${extra||''}"><b>Golem</b><i style="background-image:url('${joSf('Stone Golem')}')"></i><em>${c.p}/${c.r}</em></div>`;
    return `<div class="fjCarta ${extra||''}" style="background-image:url('${imgCarta({nome:c.nome, set:c.set, num:c.num})}')"></div>`;
  }
  const limpo = s=> (typeof semHtml === 'function' ? semHtml(s||'') : String(s||'').replace(/<[^>]+>/g, '')).replace(/\s+/g, ' ').trim();
  const leCarta = t=>{ const m = t.match(/^(.+?) \((\d+)\/(\d+)\)(?: \[(\w+):([^\]]+)\])?/); return m ? {nome:m[1], p:+m[2], r:+m[3], set:m[4], num:m[5]} : null; };
  function som(arq, vol, vel, espera){ setTimeout(()=>{ try { if (typeof cfgApp !== 'undefined' && cfgApp.somFx === false) return; const a = new Audio('tinta/sons/' + arq + '.ogg'); a.volume = Math.min(1, ((typeof cfgApp !== 'undefined' && cfgApp.volFx) ?? 50) / 100 * vol); a.playbackRate = vel; a.play().catch(()=>{}); } catch(e){} }, espera||0); }

  // ---------------- a bigorna em cima do pano ----------------
  const mini = document.createElement('div'); mini.id = 'fjMini'; mini.hidden = true; mini.setAttribute('role', 'status');
  mini.innerHTML = `<svg viewBox="0 0 260 190" aria-hidden="true">${DEFS}<ellipse cx="156" cy="60" rx="120" ry="62" fill="url(#fjBrasa)"/>${chama(96, 44, .2, .1)}${chama(222, 44, .24, .6)}${BIGORNA}</svg><div class="onde"></div><div class="txt"></div>`;
  const brasas = document.createElement('div'); brasas.id = 'fjBrasas'; brasas.hidden = true;
  brasas.innerHTML = Array.from({length:18}, (_, i)=>`<i style="left:${(i*37 % 100)}%;--dx:${(i*53 % 120) - 60}px;--alt:${300 + (i*71 % 420)}px;animation-duration:${(6 + i*1.7 % 7).toFixed(1)}s;animation-delay:-${(i*2.3 % 11).toFixed(1)}s"></i>`).join('');
  function situar(){
    const mesa = document.querySelector('#mesa'), t3 = mesa && mesa.classList.contains('m3d'), emb = t3 && mesa.querySelector('.tampo3 .emb'), pano = t3 && mesa.querySelector('.tampo3 .pano'); let x = '128px', y = '104px', w = 180;
    if (emb && pano){ const m = mesa.getBoundingClientRect(), r = emb.getBoundingClientRect(), pw = pano.getBoundingClientRect().width; w = Math.round(Math.max(170, Math.min(236, pw*.165))); mini.style.width = w + 'px'; const h = mini.offsetHeight || 190;
      x = Math.max(m.left + 125, Math.min(m.right - 125, r.left + r.width/2 + pw*.18)) + 'px'; y = Math.max(m.top + 8, Math.min(m.bottom - h - 8, r.top + r.height/2 - h/2)) + 'px'; }
    if (mini.style.width !== w + 'px') mini.style.width = w + 'px'; if (mini.style.left !== x || mini.style.top !== y){ mini.style.left = x; mini.style.top = y; }
    if (mesa){ const m = mesa.getBoundingClientRect(), k = [m.left, m.top, m.width, m.height].map(Math.round).join('|'); if (brasas.dataset.k !== k){ brasas.dataset.k = k; Object.assign(brasas.style, {left:m.left+'px', top:m.top+'px', width:m.width+'px', height:m.height+'px'}); } }
    brasas.hidden = !t3 || !!calmo();
  }

  // ---------------- a cena do leilão ----------------
  const MED = ouro=>`<svg viewBox="0 0 118 118" aria-hidden="true"><circle cx="59" cy="59" r="56" fill="url(#fjOuro)" stroke="#1a0d06" stroke-width="2"/><circle cx="59" cy="59" r="47" fill="${ouro ? '#3a1d10' : '#1d2126'}" stroke="#1a0d06" stroke-width="2"/><circle cx="59" cy="59" r="42" fill="none" stroke="#e2b75c" stroke-width="1" opacity=".6"/>${Array.from({length:12}, (_, i)=>`<circle cx="${(59 + 51.500*Math.cos(i*Math.PI/6)).toFixed(1)}" cy="${(59 + 51.500*Math.sin(i*Math.PI/6)).toFixed(1)}" r="1.800" fill="#54350f"/>`).join('')}<text class="n" x="59" y="75"></text></svg>`;
  const lugar = el=>{ const m = (document.querySelector('#mesa') || document.body).getBoundingClientRect(); Object.assign(el.style, {left:m.left+'px', top:m.top+'px', width:m.width+'px', height:(innerHeight - m.top)+'px'});
    const k = Math.min(1, (innerHeight - m.top - 12)/600, (m.width - 12)/650); el.querySelector('.palco').style.transform = k < 1 ? `scale(${k})` : ''; };
  const FOGO = ()=> ['', T('Fogo baixo: ela parece querer pouco.', 'Low fire: they seem barely interested.'), T('Fogo médio: ela parece interessada.', 'Medium fire: they seem interested.'), T('Fogo alto: ela parece querer muito!', 'High fire: they seem to want it badly!')];
  function montar(c, fogo){
    if (cena) cena.el.remove();
    const el = document.createElement('div'); el.id = 'fjCena'; el.dataset.fogo = fogo; el.setAttribute('role', 'dialog'); el.setAttribute('aria-label', T('Leilão da forja', 'Forge auction')); el.setAttribute('data-sem-traducao', '');
    el.innerHTML = `<div class="palco"><svg class="fundo" viewBox="0 0 640 430" aria-hidden="true"><ellipse cx="320" cy="250" rx="330" ry="220" fill="url(#fjBrasa)"/>
        <g class="fogo"><g class="ponta">${chama(120, 372, 1.05, .2)}${chama(520, 372, 1.05, .9)}</g><g class="lado">${chama(196, 374, 1.45, .5)}${chama(446, 374, 1.45, .1)}</g>${chama(262, 376, 1.6, .7)}${chama(382, 376, 1.6, .3)}${chama(320, 378, 1.85, 0)}</g>
        <g transform="translate(124 222) scale(1.27)">${BIGORNA}</g></svg>
      ${cartaHtmlF(c)}<div class="clarao"></div>
      <div class="med eu">${MED(true)}<span>${T('Você', 'You')}</span></div><div class="med ele">${MED(false)}<span>${nomeChefe()}</span></div>
      <svg class="martelo" viewBox="0 0 300 150" aria-hidden="true"><path d="M70 62L286 112l-4 16L66 80z" fill="url(#fjCabo)" stroke="#0c0705" stroke-width="1.500"/><path d="M232 100l34 8-4 16-34-8z" fill="#2a1710"/><g transform="rotate(13 60 70)"><path d="M22 22h72l6 14v66l-6 14H22l-6-14V36z" fill="url(#fjAco)" stroke="#0a0c0e" stroke-width="1.600"/><path d="M17 38h82v7H17zM17 93h82v7H17z" fill="url(#fjOuro)"/><path d="M58 54l12 15-12 15-12-15z" fill="url(#fjOuro)" stroke="#0a0c0e"/></g></svg>
      <div class="baixo"></div></div>`;
    document.body.appendChild(el); lugar(el); el.querySelector('.ele .n').textContent = '?'; el.querySelector('.eu .n').textContent = '0'; el.offsetWidth; el.classList.add('on');
    return cena = {el, c, nasceu:Date.now(), passo:'aposta'};
  }
  const volta = c=>`<b>${c.p}/${c.r}</b> ${T('vira', 'becomes')} <b>${c.p + 2}/${c.r + 2}</b> ${T('de metal', 'in metal')}`;
  // o pedido de número do XMage: abre a cena; devolve true para a Mesa não abrir a janela comum
  const leilao = p=>{
    if (p.tipo !== 'amount') return false;
    const t = limpo(p.msg), m = t.match(/^A Forja: quanto de vida você aposta por (.+)\? Fogo (\d) de 3/); if (!m) return false;
    const c = leCarta(m[1]) || GOLEM, max = p.max|0, chave = String(p.seq ?? t);
    if (cena && cena.passo === 'aposta' && cena.chave === chave){ cena.el.classList.remove('olhar'); return true; }
    if (typeof fecharModal === 'function') fecharModal();
    const s = montar(c, +m[2]), b = s.el.querySelector('.baixo'); s.chave = chave;
    b.innerHTML = `<h2></h2><div class="sub">${volta(c)}. ${FOGO()[+m[2]]}</div><div class="ap"><button type="button" class="menos" aria-label="${T('Apostar menos', 'Bid less')}">&minus;</button><input type="range" min="0" max="${max}" step="1" value="${Math.min(3, max)}" aria-label="${T('Quanto de vida você aposta', 'How much life you bid')}"><button type="button" class="mais" aria-label="${T('Apostar mais', 'Bid more')}">+</button></div><button type="button" class="bater"></button><button type="button" class="ver">${T('Olhar a mesa antes', 'Look at the table first')}</button>`;
    b.querySelector('h2').textContent = c.nome; const r = b.querySelector('input'), bt = b.querySelector('.bater');
    const ver = ()=>{ s.el.querySelector('.eu .n').textContent = r.value; bt.textContent = T(`Apostar ${r.value} e bater o martelo`, `Bid ${r.value} and strike`); }; r.oninput = ver; ver();
    b.querySelector('.ver').onclick = ()=>s.el.classList.add('olhar');   // o botão Responder, no canto, traz a cena de volta
    b.querySelector('.menos').onclick = ()=>{ r.stepDown(); ver(); }; b.querySelector('.mais').onclick = ()=>{ r.stepUp(); ver(); };
    bt.onclick = ()=>{ s.passo = 'espera'; s.quando = Date.now(); b.innerHTML = ''; responder('int', +r.value); }; r.onkeydown = ev=>{ if (ev.key === 'Enter') bt.click(); }; r.focus({preventScroll:true});
    som('na-pilha', .5, .7); return true;
  };
  (window.LUTAS_CENA = window.LUTAS_CENA || []).push({msg: m=> /^A Forja: quanto de vida/.test(m) ? T('Quanto de vida você aposta?', 'How much life do you bid?') : '', cena: leilao});
  function faiscas(n){
    const r = cena.el.querySelector('.fjCarta').getBoundingClientRect(), x = r.left + r.width/2, y = r.bottom - 6;
    for (let i = 0; i < n; i++){ const f = document.createElement('div'), d = 2 + Math.random()*4, a = -Math.PI*(.08 + Math.random()*.84), v = 120 + Math.random()*330; f.className = 'fjFaisca'; f.style.cssText = `left:${x + (Math.random() - .5)*r.width}px;top:${y}px;width:${d}px;height:${d}px`; document.body.appendChild(f);
      f.animate([{transform:'none', opacity:1}, {transform:`translate(${Math.cos(a)*v}px,${Math.sin(a)*v}px)`, opacity:1, offset:.45, easing:'cubic-bezier(.4,0,.9,.6)'}, {transform:`translate(${Math.cos(a)*v*1.5}px,${Math.sin(a)*v*.3 + 210}px) scale(.3)`, opacity:0}], {duration:700 + Math.random()*700, easing:'cubic-bezier(.1,.7,.4,1)'}).onfinish = ()=>f.remove(); }
  }
  // l: {eu, ele, meu (quem levou), nome, mentiu}
  function martelada(l){
    const s = cena && cena.passo !== 'martelo' ? cena : montar(bigorna && bigorna.nome === l.nome ? bigorna : l.nome === 'Golem' ? GOLEM : {nome:l.nome, p:0, r:0}, 2), el = s.el, q = x=> el.querySelector(x); s.passo = 'martelo';
    q('.eu .n').textContent = l.eu; q('.baixo').innerHTML = ''; const rapido = calmo();
    const bate = ()=>{
      const cd = q('.fjCarta'); cd.classList.add('metal'); const pr = cd.querySelector('em'); if (pr) pr.textContent = (s.c.p + 2) + '/' + (s.c.r + 2); if (!rapido){ faiscas(46); q('.clarao').animate([{opacity:0}, {opacity:.95, offset:.12}, {opacity:0}], 620); q('.palco').animate([0, 9, -7, 5, -3, 0].map(y=>({translate:`0 ${y}px`})), 420); }
      som('golpe-mata', 1, .7); som('destruir-C', .8, .9, 60);
      q('.ele .n').textContent = l.ele; q('.ele').classList.add('vira'); q(l.meu ? '.eu' : '.ele').classList.add('ganhou'); q(l.meu ? '.ele' : '.eu').classList.add('perdeu');
      const pago = l.meu ? l.eu : l.ele, b = q('.baixo'); b.innerHTML = '<h2></h2><div class="sub"></div>';
      b.firstChild.textContent = l.meu ? T(`${l.nome} é sua!`, `${l.nome} is yours!`) : T(`A Forja levou ${l.nome}`, `The Forge takes ${l.nome}`); if (l.meu && l.nome === 'Golem') b.firstChild.textContent = T('O golem é seu!', 'The golem is yours!');
      b.lastChild.innerHTML = (l.meu ? pago ? T(`Você pagou <b>${pago}</b> de vida.`, `You paid <b>${pago}</b> life.`) : T('E saiu de graça.', 'And it was free.') : T(`Ela pagou <b>${pago}</b> de vida. Você não paga nada.`, `They paid <b>${pago}</b> life. You pay nothing.`)) + (l.mentiu ? ' ' + T('O fogo mentiu!', 'The fire lied!') : '');
    };
    const sair = ()=>{ if (s.fim) return; s.fim = true; const cd = q('.fjCarta'); if (!rapido) cd.animate([{transform:'none'}, {transform:`translateY(${l.meu ? 340 : -420}px) scale(.45) rotate(${l.meu ? 6 : -6}deg)`, opacity:.2}], {duration:520, easing:'cubic-bezier(.5,0,.8,.5)', fill:'forwards'}); setTimeout(()=>el.classList.remove('on'), rapido ? 0 : 260); setTimeout(()=>{ el.remove(); if (cena === s) cena = null; }, 700); };
    if (rapido) bate(); else { q('.martelo').animate([{opacity:0, transform:'rotate(62deg)'}, {opacity:1, transform:'rotate(70deg)', offset:.38, easing:'cubic-bezier(.7,0,1,.6)'}, {opacity:1, transform:'rotate(-14deg)', offset:.6}, {opacity:1, transform:'rotate(-6deg)', offset:.72}, {opacity:0, transform:'rotate(30deg)'}], {duration:1150}); setTimeout(bate, 715); }
    setTimeout(()=>{ el.onclick = sair; }, 1100); setTimeout(sair, 3900);
  }

  // ---------------- registro ----------------
  function lerRegistro(){
    const id = E.jogo.id || E.jogoId || (jogs().find(p=>p.eu)||jogs()[0]||{}).id; if (jogoLido !== id){ jogoLido = id; lidas = null; bigorna = null; entendi = localGet('fjRegra') === String(id); }
    const eu = jogs().find(p=>p.eu) || jogs()[0], linhas = (E.log||[]).map(l=>({t:limpo(l.msg), l})).filter(x=>/^A Forja: (na bigorna|o martelo)/.test(x.t)), base = linhas.map(x=> (x.l.turno || '') + '|' + x.t);
    const chaves = base.map((k, i)=> k + '#' + base.slice(0, i).filter(q=>q === k).length), primeira = !lidas;
    linhas.forEach(({t}, i)=>{ if (lidas && lidas.has(chaves[i])) return; let m;
      if ((m = t.match(/^A Forja: na bigorna: (.+)$/))){ const c = leCarta(m[1]); bigorna = c && c.nome !== 'Golem' ? c : null; if (bigorna && !primeira) som('ficha-entra', .5, .7); }
      else if ((m = t.match(/^A Forja: o martelo desce: (.+?) apostou (\d+), (.+?) apostou (\d+)\. (.+?)\.( O fogo mentiu\.)?$/))){ const meu = !m[5].startsWith(m[3] + ' leva '); if (!primeira) martelada({eu:+m[2], ele:+m[4], meu, nome:m[5].slice((meu ? m[1] : m[3]).length + 6), mentiu:!!m[6]}); bigorna = null; } });
    lidas = new Set(chaves);
  }

  function passo(){
    if (!naLuta()){ if (!mini.hidden || cena || document.body.classList.contains('lutaForja')){ mini.hidden = brasas.hidden = true; marca.textContent = marcaTxt = ''; document.body.classList.remove('lutaForja'); if (cena){ cena.el.remove(); cena = null; } const c = $('#fjRegra'); if (c) c.remove(); } return; }
    if (!mini.isConnected) document.body.append(brasas, mini);
    document.body.classList.add('lutaForja'); lerRegistro();
    if (cena){ lugar(cena.el); if (cena.passo === 'aposta' && !(E.prompt && /A Forja: quanto/.test(limpo(E.prompt.msg))) || cena.passo === 'espera' && Date.now() - cena.quando > 6000){ cena.el.remove(); cena = null; } }
    // cartas de metal: o plugin escreve "Forjada em metal" nas regras delas
    const mt = jogs().flatMap(p=>p.campo||[]).filter(c=>(c.regras||[]).some(r=>/Forjada em metal/.test(r))).map(c=>`#mesa .carta[data-id="${CSS.escape(c.id)}"]`), tx = mt.length ? mt.map(s=>s + ' img').join(',') + '{filter:grayscale(1) sepia(.34) hue-rotate(172deg) saturate(1.5) contrast(1.22) brightness(1.1)}' + mt.join(',') + '{box-shadow:0 0 0 2px #cfd6dd,0 0 16px 3px #ff8a2a99!important}' : '';
    if (tx !== marcaTxt) marca.textContent = marcaTxt = tx;
    const c = bigorna || GOLEM, k = [c.nome, c.p, c.r, en()].join('|');
    if (k !== chaveMini){ chaveMini = k; mini.querySelector('.onde').innerHTML = cartaHtmlF(c, bigorna ? 'cai' : ''); const x = mini.querySelector('.txt'); x.innerHTML = '<b></b>\n<span></span>'; x.firstChild.textContent = bigorna ? c.nome : T('Golem da forja', 'Forge golem');
      x.lastChild.textContent = bigorna ? T(`volta ${c.p + 2}/${c.r + 2} no próximo leilão`, `returns ${c.p + 2}/${c.r + 2} at the next auction`) : T('se nenhuma criatura morrer', 'if no creature dies'); }
    mini.hidden = false; mini.style.opacity = cena && !cena.el.classList.contains('olhar') ? 0 : ''; situar();
    if (!entendi && !$('#fjRegra') && !cena && !document.querySelector('#vsChefe.on')) regra();
  }
  function regra(){
    const c = document.createElement('div'); c.id = 'fjRegra';
    c.innerHTML = `<h2>${nomeChefe()}</h2><p>${T('A criatura <b>mais forte que morrer</b>, de qualquer lado, cai na bigorna.', 'The <b>strongest creature that dies</b>, from either side, lands on the anvil.')}</p>
      <p>${T('No começo do seu turno, você e o chefe apostam vida em segredo. <b>Quem aposta mais paga e fica com ela</b>, em metal e com +2/+2. Quem perde não paga nada.', 'At the start of your turn, you and the boss bid life in secret. <b>The higher bid pays and takes it</b>, in metal and with +2/+2. The loser pays nothing.')}</p>
      <p>${T('O <b>fogo</b> mostra o quanto o chefe quer. Mas às vezes ele mente.', 'The <b>fire</b> shows how much the boss wants it. But sometimes it lies.')}</p><button>${T('Entendi', 'Got it')}</button>`;
    document.body.appendChild(c); c.querySelector('button').onclick = ()=>{ entendi = true; localSet('fjRegra', String(jogoLido)); c.remove(); };
  }
  setInterval(()=>{ try { passo(); } catch(e){ console.error(e); } }, 250);
})();
