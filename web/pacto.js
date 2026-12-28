// Mundo 2, batalha 9: O Pacto. No começo do turno do jogador, duas mãos de osso trazem dois presentes: ele fica com um, e o outro vai para o chefe.
// A regra mora no plugin do XMage (MesaChefePacto); aqui se leem o pedido e o registro, e se desenham as mãos. Nada disto roda fora desta luta.
(function(){
  const en = ()=> window.LINGUA === 'en', T = (pt, ing)=> en() ? ing : pt;
  const jogs = ()=> (typeof E !== 'undefined' && E && E.jogo && E.jogo.jogadores) || [];
  const naLuta = ()=> E && E.fase === 'jogo' && jogs().length === 2 && jogs().some(p=>/O Pacto/.test(p.nome||''));
  const calmo = ()=> typeof cfgApp !== 'undefined' && cfgApp.reduzir;
  const limpo = s=> (typeof semHtml === 'function' ? semHtml(s||'') : String(s||'').replace(/<[^>]+>/g, '')).replace(/\s+/g, ' ').trim();
  const eu = ()=> jogs().find(p=>p.eu) || jogs()[0], ele = ()=> jogs().find(p=>!p.eu) || jogs()[1];
  const dorme = ms=> new Promise(r=>setTimeout(r, ms));
  let jogoLido = null, entendi = false, cena = null, pactos = 0, ultimo = null;

  // ---------------- os presentes ----------------
  // a mais forte, na mesma ordem do plugin (poder, depois resistência)
  const forte = (l, n)=> (l||[]).filter(c=>c.criatura).sort((a, b)=> (b.poder|0) - (a.poder|0) || (b.resist|0) - (a.resist|0)).slice(0, n).map(c=>c.nome).join(T(' e ', ' and '));
  const P = {   // nome, selo, o que acontece se for meu, o que acontece se for do chefe
    cartas: q=>[T(q + ' cartas', q + ' cards'), q, T(`você compra ${q} cartas`, `you draw ${q} cards`), T(`o chefe compra ${q} cartas`, `the boss draws ${q} cards`)],
    demonio: q=>[T('Um demônio', 'A demon'), q + '/' + q, T(`você ganha um demônio ${q}/${q} voador`, `you get a ${q}/${q} flying Demon`), T(`o chefe ganha um demônio ${q}/${q} voador`, `the boss gets a ${q}/${q} flying Demon`)],
    vida: q=>[T(q + ' de vida', q + ' life'), '+' + q, T(`você ganha ${q} de vida`, `you gain ${q} life`), T(`o chefe ganha ${q} de vida`, `the boss gains ${q} life`)],
    tesouros: q=>[T(q + ' Tesouros', q + ' Treasures'), q, T(`você cria ${q} Tesouros`, `you create ${q} Treasures`), T(`o chefe cria ${q} Tesouros`, `the boss creates ${q} Treasures`)],
    caca: q=>{ const a = forte(ele().campo, q), b = forte(eu().campo, q); return [T('A caça', 'The hunt'), q > 1 ? q : '', a ? T(`o chefe perde ${a}`, `the boss loses ${a}`) : T('o chefe não tem criatura agora', 'the boss has no creature right now'), b ? T(`você perde ${b}`, `you lose ${b}`) : T('você não tem criatura para perder', 'you have no creature to lose')]; },
    volta: q=>{ const a = forte(eu().cemiterio, q), b = forte(ele().cemiterio, q); return [T('A volta', 'The return'), q > 1 ? q : '', a ? T(`do seu cemitério volta ${a}`, `${a} back from your graveyard`) : T('seu cemitério não tem criatura', 'your graveyard has no creature'), b ? T(`do cemitério dele volta ${b}`, `${b} back from the boss's graveyard`) : T('o cemitério dele não tem criatura', 'the boss\'s graveyard has no creature')]; },
    marcas: q=>[T('A coroa', 'The crown'), `+${q}/+${q}`, T(`+${q}/+${q} em todas as suas criaturas`, `+${q}/+${q} on all your creatures`), T(`+${q}/+${q} em todas as criaturas dele`, `+${q}/+${q} on all the boss's creatures`)],
    dreno: q=>[T('O cálice', 'The chalice'), '-' + q, T(`o chefe perde ${q} de vida`, `the boss loses ${q} life`), T(`você perde ${q} de vida`, `you lose ${q} life`)],
    horda: q=>[T(q + ' zumbis', q + ' Zombies'), q, T(`você cria ${q} zumbis 2/2`, `you create ${q} 2/2 Zombies`), T(`o chefe cria ${q} zumbis 2/2`, `the boss creates ${q} 2/2 Zombies`)],
    descarte: q=>{ const n = T(q > 1 ? q + ' cartas' : 'uma carta', q > 1 ? q + ' cards' : 'a card'); return [T('O esquecimento', 'Oblivion'), q > 1 ? q : '', T(`o chefe descarta ${n}`, `the boss discards ${n}`), T(`você descarta ${n}`, `you discard ${n}`)]; }
  };
  const LUZ = {cartas:'#8f7bff', demonio:'#ff4a3a', vida:'#ff5c78', tesouros:'#ffc64a', caca:'#ff5a3c', volta:'#7dff9a', marcas:'#ffd06a', dreno:'#e02a48', horda:'#9ee070', descarte:'#ff9a4a'};

  // ---------------- desenho ----------------
  const DEFS = `<defs>
    <linearGradient id="pcOsso" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#8a6b48"/><stop offset=".32" stop-color="#fbf0d4"/><stop offset=".62" stop-color="#dcc79e"/><stop offset="1" stop-color="#6b4f35"/></linearGradient>
    <linearGradient id="pcManga" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#150a1c"/><stop offset=".35" stop-color="#4a2a58"/><stop offset=".6" stop-color="#2e1838"/><stop offset="1" stop-color="#0d0612"/></linearGradient>
    <linearGradient id="pcOuro" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff0b8"/><stop offset=".45" stop-color="#e2ab42"/><stop offset="1" stop-color="#7c4c12"/></linearGradient>
    <linearGradient id="pcSangue" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ff6a6a"/><stop offset=".45" stop-color="#b9152a"/><stop offset="1" stop-color="#4a0512"/></linearGradient>
    <linearGradient id="pcCarta" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#6a4a86"/><stop offset="1" stop-color="#23122f"/></linearGradient>
    <linearGradient id="pcAsa" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#8e2230"/><stop offset="1" stop-color="#2a0710"/></linearGradient>
    <linearGradient id="pcAco" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset=".5" stop-color="#a9aebd"/><stop offset="1" stop-color="#4d5162"/></linearGradient>
    <linearGradient id="pcPedra" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#b9b2bf"/><stop offset="1" stop-color="#4b4456"/></linearGradient></defs>`;
  const TR = 'stroke="#24130f" stroke-width="1.6" stroke-linejoin="round"';
  const osso = (l, w)=>`<path d="M${-w} 0C${-w*1.45} ${-l*.12} ${-w*.55} ${-l*.26} ${-w*.55} ${-l*.5}C${-w*.55} ${-l*.76} ${-w*1.35} ${-l*.86} ${-w} ${-l}Q0 ${-l - w*.8} ${w} ${-l}C${w*1.35} ${-l*.86} ${w*.55} ${-l*.76} ${w*.55} ${-l*.5}C${w*.55} ${-l*.26} ${w*1.45} ${-l*.12} ${w} 0Q0 ${w*.8} ${-w} 0Z" fill="url(#pcOsso)" ${TR}/>`;
  const garra = (l, w, d)=>`<path d="M${-w} 0C${-w*1.2} ${-l*.4} ${-w*.6 + d*3} ${-l*.75} ${d*8} ${-l}C${w*.6 + d*4} ${-l*.7} ${w*1.2} ${-l*.35} ${w} 0Q0 ${w*.8} ${-w} 0Z" fill="url(#pcOsso)" ${TR}/>`;
  const entre = (x1, y1, x2, y2, w)=>{ const l = Math.hypot(x2 - x1, y2 - y1); return `<g transform="translate(${x1} ${y1}) rotate(${Math.atan2(x2 - x1, y1 - y2)*180/Math.PI})">${osso(l, w)}</g>`; };
  // dedo: três ossos em corrente; a = ângulos da mão aberta, f = da mão fechada
  const dedo = (x, y, l, w, a, f, d)=>`<g transform="translate(${x} ${y})"><g class="j" style="--a:${a[0]}deg;--f:${f[0]}deg">${osso(l[0], w)}<g transform="translate(0 ${-l[0]})"><g class="j" style="--a:${a[1]}deg;--f:${f[1]}deg">${osso(l[1], w*.86)}<g transform="translate(0 ${-l[1]})"><g class="j" style="--a:${a[2]}deg;--f:${f[2]}deg">${garra(l[2], w*.76, d)}</g></g></g></g></g></g>`;
  const VB = 'viewBox="-140 -170 280 400" aria-hidden="true"';
  const ATRAS = `<svg ${VB}>${dedo(-26, 40, [62, 46, 40], 8.5, [-15, 9, 14], [-9, 44, 74], 1)}${dedo(3, 34, [68, 50, 42], 9, [1, 3, 5], [-4, -38, -76], 0)}${dedo(30, 42, [60, 44, 38], 8.5, [17, -9, -15], [12, -46, -74], -1)}</svg>`;
  const FRENTE = `<svg ${VB}>${entre(-13, 122, -18, 226, 10)}${entre(14, 122, 17, 226, 9)}${entre(-14, 112, -56, 62, 9)}${entre(-6, 108, -26, 40, 8.5)}${entre(3, 108, 3, 34, 8.5)}${entre(11, 110, 30, 42, 8.5)}${entre(16, 114, 58, 72, 9.5)}
    <g fill="url(#pcOsso)" ${TR}><ellipse cx="-15" cy="116" rx="11" ry="9"/><ellipse cx="2" cy="113" rx="10" ry="8.5"/><ellipse cx="17" cy="117" rx="11" ry="9"/></g>
    ${dedo(-56, 62, [54, 42, 36], 8.5, [-34, 26, 26], [-12, 58, 62], 1)}${dedo(58, 72, [50, 42, 0.1], 10, [42, -34, 0], [18, -66, 0], -1).replace(/<g transform="translate\(0 -42\)">.*?<\/g><\/g>/, `<g transform="translate(0 -42)">${garra(16, 7, -.4)}</g>`)}
    <path d="M-50 158L-34 171L-22 156L-8 173L6 157L20 172L35 157L52 168C60 190 74 214 92 240H-92C-74 214 -60 188 -50 158Z" fill="url(#pcManga)" stroke="#0c0510" stroke-width="2"/><path d="M-50 158L-34 171L-22 156L-8 173L6 157L20 172L35 157L52 168" fill="none" stroke="url(#pcOuro)" stroke-width="3.500"/><path d="M-26 180C-32 200 -42 220 -50 238M4 178C4 200 2 220 0 238M30 180C36 200 46 220 54 238" fill="none" stroke="#0c0510" stroke-width="2" opacity=".7"/></svg>`;
  const caveira = (cor, k=1)=>`<g transform="scale(${k})"><path d="M0 -30C-22 -30 -29 -12 -26 3C-25 11 -17 12 -16 18L-14 29H14L16 18C17 12 25 11 26 3C29 -12 22 -30 0 -30Z" fill="${cor}" ${TR}/><path d="M-18 -3C-18 -12 -5 -11 -5 -2C-6 6 -16 7 -18 -3ZM18 -3C18 -12 5 -11 5 -2C6 6 16 7 18 -3Z" fill="#1a0a10"/><path d="M0 6L-4 14H4ZM-7 20V28M0 20V28M7 20V28" fill="#1a0a10" stroke="#1a0a10" stroke-width="2"/></g>`;
  const D = {
    cartas: q=>Array.from({length:Math.min(4, q)}, (_, i)=>`<g transform="rotate(${(i - (Math.min(4, q) - 1)/2)*19} 0 60)"><rect x="-25" y="-46" width="50" height="72" rx="5" fill="url(#pcCarta)" stroke="url(#pcOuro)" stroke-width="3"/><path d="M0 -30L12 -10L0 10L-12 -10Z" fill="none" stroke="#e2ab42" stroke-width="2"/><circle cy="-10" r="4" fill="#ffe7a6"/></g>`).join(''),
    demonio: ()=>{ const asa = `<path d="M10 -6C26 -34 46 -46 66 -44C60 -34 62 -26 68 -18C56 -18 52 -10 53 0C43 -6 36 0 34 10C27 4 18 6 12 14Z" fill="url(#pcAsa)" ${TR}/><path d="M14 0C34 -22 48 -36 64 -42M15 4C32 -8 42 -14 52 -2M14 8C24 2 28 4 33 9" fill="none" stroke="#e0616a" stroke-width="1.6" opacity=".7"/>`; return `${asa}<g transform="scale(-1 1)">${asa}</g><path d="M-12 -18C-30 -26 -30 -46 -20 -56C-22 -42 -12 -36 -3 -28ZM12 -18C30 -26 30 -46 20 -56C22 -42 12 -36 3 -28Z" fill="url(#pcOsso)" ${TR}/>${caveira('#7d1522', .86)}<path d="M-13 -4L-5 0M13 -4L5 0" stroke="#ffc64a" stroke-width="4" stroke-linecap="round"/>`; },
    vida: ()=>`<path d="M0 44C-54 6 -46 -40 -18 -40C-6 -40 0 -31 0 -24C0 -31 6 -40 18 -40C46 -40 54 6 0 44Z" fill="url(#pcSangue)" stroke="url(#pcOuro)" stroke-width="4"/><path d="M-31 -14C-30 -26 -22 -30 -15 -29" fill="none" stroke="#ffd9d9" stroke-width="5" stroke-linecap="round"/>`,
    tesouros: q=>[[-26, 30], [0, 33], [26, 30], [-14, 18], [14, 18], [0, 5]].map(([x, y])=>`<g transform="translate(${x} ${y})"><path d="M-19 -3V4A19 8 0 0 0 19 4V-3Z" fill="#8c5a18" ${TR}/><ellipse cy="-3" rx="19" ry="8" fill="url(#pcOuro)" ${TR}/><ellipse cy="-3" rx="11" ry="4" fill="none" stroke="#8c5a18" stroke-width="1.500"/></g>`).join('') + `<path d="M0 -40L17 -25L0 0L-17 -25Z" fill="#c8324a" ${TR}/><path d="M-17 -25H17M0 -40L-6 -25L0 0L6 -25Z" fill="none" stroke="#ffb3bd" stroke-width="1.500"/>`,
    caca: ()=>`<g transform="rotate(38)"><path d="M-9 14C-20 -14 -12 -44 14 -62C10 -38 16 -14 9 14Z" fill="url(#pcAco)" ${TR}/><path d="M2 8C-5 -14 0 -36 12 -56" fill="none" stroke="#fff" stroke-width="2" opacity=".8"/><path d="M-21 13H21L15 22H-15Z" fill="url(#pcOuro)" ${TR}/><rect x="-6" y="22" width="12" height="29" rx="3" fill="#4a1c22" ${TR}/><circle cy="55" r="7" fill="url(#pcOuro)" ${TR}/></g><path d="M44 -44C50 -34 53 -29 47 -25C41 -23 37 -29 44 -44ZM33 -22C37 -14 39 -11 35 -8C30 -7 28 -12 33 -22Z" fill="url(#pcSangue)" ${TR}/>`,
    volta: ()=>`<path d="M-33 40V-14C-33 -58 33 -58 33 -14V40Z" fill="url(#pcPedra)" ${TR}/><path d="M-24 38V-12C-24 -45 24 -45 24 -12V38" fill="none" stroke="#2c2634" stroke-width="2"/><g transform="translate(0 -9)">${caveira('#8ff0a4', .52)}</g><path d="M12 38L5 24L12 15" fill="none" stroke="#2c2634" stroke-width="2.500"/><path d="M-48 44C-40 30 -30 34 -24 38C-14 26 -4 32 2 38C12 28 22 30 28 38C36 32 44 36 48 44Z" fill="#3a2a22" ${TR}/>`,
    marcas: ()=>`<path d="M-42 20C-50 -8 -48 -26 -52 -44C-36 -34 -32 -18 -27 0C-26 -20 -24 -32 -20 -48C-10 -34 -10 -18 -8 -4C-6 -24 -4 -40 0 -58C4 -40 6 -24 8 -4C10 -18 10 -34 20 -48C24 -32 26 -20 27 0C32 -18 36 -34 52 -44C48 -26 50 -8 42 20Z" fill="url(#pcOsso)" ${TR}/><path d="M-44 14Q0 30 44 14V33Q0 49 -44 33Z" fill="url(#pcOuro)" ${TR}/><path d="M0 24L7 32L0 40L-7 32Z" fill="url(#pcSangue)" ${TR}/><circle cx="-24" cy="29" r="4" fill="#5b2a78" ${TR}/><circle cx="24" cy="29" r="4" fill="#5b2a78" ${TR}/>`,
    dreno: ()=>`<path d="M-34 -26C-34 8 -18 16 -6 19V36C-12 40 -22 41 -24 48H24C22 41 12 40 6 36V19C18 16 34 8 34 -26Z" fill="url(#pcOuro)" ${TR}/><ellipse cy="-26" rx="34" ry="11" fill="#6b0c1c" ${TR}/><ellipse cy="-24" rx="27" ry="7" fill="url(#pcSangue)"/><path d="M22 -20C25 -2 29 2 25 8C20 11 17 4 18 -16ZM-24 -20C-24 -8 -21 -6 -24 -1C-29 0 -30 -8 -29 -22Z" fill="url(#pcSangue)"/><path d="M0 -62C10 -46 12 -42 6 -37C-2 -33 -11 -40 0 -62Z" fill="url(#pcSangue)" ${TR}/>`,
    horda: ()=>`<g transform="translate(-25 6)">${caveira('#7f9a5a', .82)}</g><g transform="translate(25 6)">${caveira('#8ca866', .82)}</g><g transform="translate(0 -6)">${caveira('#b7cf8a', 1.02)}</g>`,
    descarte: ()=>`<g transform="rotate(-9 0 40) translate(-9 0)"><path d="M-32 -46H2L-6 -30L3 -16L-7 0L2 14L-5 30H-32Z" fill="url(#pcCarta)" stroke="url(#pcOuro)" stroke-width="3"/></g><g transform="rotate(12 0 40) translate(11 0)"><path d="M6 -46H34V30H-1L6 14L-3 0L7 -16L-2 -30Z" fill="url(#pcCarta)" stroke="url(#pcOuro)" stroke-width="3"/></g><path d="M-3 -52C3 -44 1 -40 5 -34C-1 -30 -8 -36 -3 -52ZM4 34C10 42 6 48 0 50C-6 46 -2 40 4 34Z" fill="#ff9a4a"/>`
  };
  const presente = (k, q)=>`<svg class="pres" viewBox="-80 -75 160 150" aria-hidden="true">${D[k](q)}</svg>`;
  const mao = (k, q)=>`<span class="mao"><i class="luz" style="--c:${LUZ[k]}"></i>${ATRAS}<span class="pousa">${presente(k, q)}</span>${FRENTE}${P[k](q)[1] !== '' ? `<b class="selo">${P[k](q)[1]}</b>` : ''}</span>`;

  const css = document.createElement('style');
  css.textContent = `
.lutaPacto #mesa.m3d{background:linear-gradient(#0f051480,#0c041066 45%,#060208e0),url(pacto/ceu.jpg) 50% 40%/cover no-repeat}
#pcMini{position:fixed;z-index:20;width:210px;text-align:center;pointer-events:none;color:#ecdcf0;font-family:'EB Garamond',Georgia,serif;text-shadow:0 1px 3px #000,0 0 10px #000;transform:translateX(-50%);transition:opacity .3s}
#pcMini::before{content:'';position:absolute;inset:-8% -12%;z-index:-1;background:radial-gradient(closest-side,#0a0410d9,#0a04108c 60%,transparent)}
#pcMini .par{display:flex;justify-content:center;gap:10px}#pcMini .par svg{width:62px;height:58px;overflow:visible;filter:drop-shadow(0 3px 4px #000a)}#pcMini .um{display:flex;flex-direction:column;align-items:center;width:84px;font-size:16px;line-height:1.1}#pcMini .um i{font-style:normal;color:#ffdf9a}#pcMini .um+.um i{color:#ff9f94}
#pcMini .txt{font-size:16px;line-height:1.2;margin-top:4px}#pcMini .txt b{display:block;color:#ffdf9a;font-weight:600}
#pcCena{position:fixed;z-index:8800;display:flex;align-items:center;justify-content:center;color:#f3e6f5;font-family:'EB Garamond',Georgia,serif;opacity:0;transition:opacity .3s;overflow:hidden;background:radial-gradient(70% 85% at 50% 48%,#0e0514f2,#0e0514e0 55%,#0e05148f 88%,#0e051459)}
#pcCena.on{opacity:1}#pcCena.on.olhar{opacity:0;pointer-events:none;visibility:hidden;transition:opacity .25s,visibility 0s .25s}#pcCena.sai{pointer-events:none}
body:has(#pcCena:not(.olhar)) #faixaTurno{display:none}
#pcCena .palco{position:relative;width:820px;height:640px;flex:none;text-align:center}
#pcCena h2{margin:0;font:700 31px/1.2 'Cinzel',Georgia,serif;color:#ffe3a8;text-shadow:0 2px 8px #000}#pcCena .sub{font-size:20px;margin-top:4px;text-shadow:0 1px 5px #000}
#pcCena .op{position:absolute;top:78px;width:380px;height:505px;padding:0;border:0;background:none;color:inherit;font:inherit;cursor:pointer}#pcCena .op.a{left:12px}#pcCena .op.b{right:12px}#pcCena .op:focus{outline:none}#pcCena .op:focus-visible .dito{box-shadow:0 0 0 2px #ffe3a8}
#pcCena .mao{position:absolute;left:62px;top:0;width:256px;height:366px;transition:transform .25s}#pcCena .mao>svg{position:absolute;inset:0;width:100%;height:100%;overflow:visible;filter:drop-shadow(0 8px 12px #000a)}
#pcCena .op.b .mao{transform:scaleX(-1)}#pcCena .op.b .pousa,#pcCena .op.b .selo{transform:scaleX(-1)}
#pcCena .j{transform:rotate(var(--a));transition:transform .42s cubic-bezier(.5,0,.3,1.2)}#pcCena .op.levou .j{transform:rotate(var(--f))}#pcCena .op:hover .j,#pcCena .op:focus-visible .j{transform:rotate(calc(var(--a)*1.16))}#pcCena .op.levou .j{transform:rotate(var(--f))!important}
#pcCena .pousa{position:absolute;left:48px;top:54px;width:160px;height:150px}#pcCena .pres{width:160px;height:150px;overflow:visible;filter:drop-shadow(0 5px 8px #000b);animation:pcBoia 3.2s ease-in-out infinite}#pcCena .op.b .pres{animation-delay:-1.5s}@keyframes pcBoia{50%{transform:translateY(-7px)}}
#pcCena .selo{position:absolute;left:0;top:176px;min-width:46px;transition:opacity .2s;padding:1px 9px 4px;background:#1b0a24;box-shadow:0 0 0 2px #e2ab42;font:700 24px 'Cinzel',Georgia,serif;color:#fff3cf}
#pcCena .luz{position:absolute;left:-52px;top:-60px;width:360px;height:360px;background:radial-gradient(closest-side,var(--c),transparent);opacity:.3;transition:opacity .25s}#pcCena .op:hover .luz,#pcCena .op:focus-visible .luz{opacity:.62}
#pcCena .dito{position:absolute;left:0;right:0;top:362px;padding:8px 12px 12px;background:#150820d9}#pcCena .op:hover .dito{background:#2a1238f2}
#pcCena .dito b{display:block;font:700 23px/1.2 'Cinzel',Georgia,serif;color:#ffe3a8;margin-bottom:3px}#pcCena .dito span{display:block;font-size:19px;line-height:1.28}#pcCena .dito .meu{color:#fff}#pcCena .dito .dele{color:#ff9f94}
#pcCena .ver{position:absolute;left:50%;bottom:0;transform:translateX(-50%);border:0;background:none;color:#d9c4e2;font:18px 'EB Garamond',Georgia,serif;min-height:40px;padding:0 16px;cursor:pointer;text-shadow:0 1px 4px #000}#pcCena .ver:hover{color:#fff;text-decoration:underline}#pcCena .ver:focus-visible{outline:2px solid #ffe3a8}
#pcCena.sai .op{cursor:default}#pcCena.sai .ver,#pcCena.sai .pcTit{visibility:hidden}#pcCena.sai .selo{opacity:0}
#pcCena .fala{position:absolute;left:0;right:0;font:700 28px/1.2 'Cinzel',Georgia,serif;color:#ffe3a8;text-shadow:0 2px 8px #000,0 0 18px #000;opacity:0}#pcCena .fala.c{top:8px;color:#ffa79c}#pcCena .fala.m{bottom:22px}
#pcRegra{position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:9200;width:min(540px,calc(100vw - 32px));background:#120619f5;color:#eadff0;padding:22px 30px 24px;font-family:'EB Garamond',Georgia,serif;font-size:19px;line-height:1.45;box-shadow:0 24px 70px #000}
#pcRegra .fila{display:flex;justify-content:center;gap:26px;margin:0 0 8px}#pcRegra .fila svg{width:104px;height:98px;overflow:visible}#pcRegra h2{margin:0 0 8px;font:700 27px 'Cinzel',Georgia,serif;color:#ffd88a}#pcRegra p{margin:0 0 9px}#pcRegra b{color:#ffe7b8}
#pcRegra button{margin-top:8px;font:inherit;background:#e2cda2;color:#1d0f24;border:0;padding:10px 24px;min-height:44px;cursor:pointer}#pcRegra button:hover{background:#f6e6c4}
@media (prefers-reduced-motion:reduce){#pcCena .pres{animation:none}}`;
  document.head.appendChild(css);
  const tintas = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); tintas.setAttribute('width', 0); tintas.setAttribute('height', 0); tintas.style.position = 'absolute'; tintas.setAttribute('aria-hidden', 'true'); tintas.innerHTML = DEFS;
  function som(arq, vol, vel, espera){ setTimeout(()=>{ try { if (typeof cfgApp !== 'undefined' && cfgApp.somFx === false) return; const a = new Audio('tinta/sons/' + arq + '.ogg'); a.volume = Math.min(1, ((typeof cfgApp !== 'undefined' && cfgApp.volFx) ?? 50) / 100 * vol); a.playbackRate = vel; a.play().catch(()=>{}); } catch(e){} }, espera||0); }

  // ---------------- a lembrança em cima do pano ----------------
  const mini = document.createElement('div'); mini.id = 'pcMini'; mini.hidden = true; mini.setAttribute('data-sem-traducao', ''); mini.innerHTML = '<div class="par"></div><div class="txt"></div>';
  function situar(){
    const mesa = document.querySelector('#mesa'), t3 = mesa && mesa.classList.contains('m3d'), emb = t3 && mesa.querySelector('.tampo3 .emb'), pano = t3 && mesa.querySelector('.tampo3 .pano'); let x = '125px', y = '104px';
    if (emb && pano){ const m = mesa.getBoundingClientRect(), r = emb.getBoundingClientRect(), pw = pano.getBoundingClientRect().width, h = mini.offsetHeight || 130; x = Math.max(m.left + 120, Math.min(m.right - 120, r.left + r.width/2 + pw*.2)) + 'px'; y = Math.max(m.top + 8, Math.min(m.bottom - h - 8, r.top + r.height/2 - h/2)) + 'px'; }
    if (mini.style.left !== x || mini.style.top !== y){ mini.style.left = x; mini.style.top = y; }
  }
  function lembrar(){
    const k = (ultimo ? ultimo.join() : '-') + pactos + en(); if (mini.dataset.k === k) return; mini.dataset.k = k; const [par, txt] = mini.children;
    par.style.display = ultimo ? '' : 'none'; par.innerHTML = ultimo ? [[ultimo[0], ultimo[1]], [ultimo[2], ultimo[3]]].map(([a, q], i)=>`<span class="um">${presente(a, q)}<i>${i ? T('chefe', 'boss') : T('você', 'you')}</i></span>`).join('') : ''; txt.innerHTML = '<b></b><span></span>';
    txt.firstChild.textContent = T('No começo do seu turno', 'At the start of your turn');
    txt.lastChild.textContent = !ultimo ? T('você escolhe um de dois presentes', 'you choose one of two gifts') : pactos === 3 || pactos === 6 ? T('os próximos presentes serão maiores', 'the next gifts will be bigger') : T('vêm mais dois presentes', 'two more gifts come');
  }

  // ---------------- a cena ----------------
  const lugar = el=>{ const m = (document.querySelector('#mesa') || document.body).getBoundingClientRect(); Object.assign(el.style, {left:m.left+'px', top:m.top+'px', width:m.width+'px', height:(innerHeight - m.top)+'px'});
    const k = Math.min(1, (innerHeight - m.top - 14)/650, (m.width - 12)/830); el.querySelector('.palco').style.transform = k < 1 ? `scale(${k})` : ''; };
  const ler = t=>{ const m = t.match(/^O Pacto (\d+): \[(\w+) (\d+)\].*? ou \[(\w+) (\d+)\]/); return m && P[m[2]] && P[m[4]] ? {n:+m[1], a:[m[2], +m[3]], b:[m[4], +m[5]]} : null; };
  const fecha = s=>{ if (!s || s.fim) return; s.fim = true; s.el.classList.remove('on'); setTimeout(()=>{ s.el.remove(); if (cena === s) cena = null; }, 320); };
  function oferecer(p){
    const o = ler(limpo(p.msg)); if (!o) return false; const ch = String(p.seq) + o.n;
    if (cena && cena.chave === ch){ if (!cena.usado) cena.el.classList.remove('olhar'); return true; }
    if (typeof fecharModal === 'function') fecharModal(); if (cena) cena.el.remove();
    const el = document.createElement('div'); el.id = 'pcCena'; el.setAttribute('role', 'dialog'); el.setAttribute('aria-label', T('O Pacto', 'The Pact')); el.setAttribute('data-sem-traducao', '');
    const op = (l, m)=>`<button type="button" class="op ${l}">${mao(...m)}<span class="dito"><b></b><span class="meu"></span><span class="dele"></span></span></button>`;
    el.innerHTML = `<div class="palco"><div class="pcTit"><h2>${T('Fique com um', 'Keep one')}</h2><div class="sub">${T('O outro vai para o chefe.', 'The other goes to the boss.')}</div></div>${op('a', o.a)}${op('b', o.b)}<div class="fala c"></div><div class="fala m"></div><button type="button" class="ver">${T('Olhar a mesa antes', 'Look at the table first')}</button></div>`;
    document.body.appendChild(el); const s = cena = {el, chave:ch}, bs = [...el.querySelectorAll('.op')];
    [[bs[0], o.a, o.b], [bs[1], o.b, o.a]].forEach(([b, m, d], i)=>{ const x = b.querySelector('.dito').children, pm = P[m[0]](m[1]), pd = P[d[0]](d[1]); x[0].textContent = pm[0]; x[1].textContent = maiuscula(pm[2]); x[2].textContent = T('e ', 'and ') + pd[3]; b.setAttribute('aria-label', `${pm[0]}: ${pm[2]}, ${x[2].textContent}`); b.onclick = ()=>escolhi(s, i, o); });
    el.querySelector('.ver').onclick = ()=>el.classList.add('olhar');   // o botão do canto traz a cena de volta
    lugar(el); el.offsetWidth; el.classList.add('on');
    if (!calmo()){ som('exilar-B', .45, .55); som('na-pilha', .5, .6, 260); bs.forEach((b, i)=>{ b.querySelector('.mao').animate([{translate:'0 420px', opacity:0}, {translate:'0 -14px', opacity:1, offset:.8}, {translate:'0 0'}], {duration:720, delay:i*130, easing:'cubic-bezier(.2,.7,.3,1)', fill:'backwards'}); b.querySelector('.dito').animate([{opacity:0}, {opacity:1}], {duration:300, delay:520 + i*130, fill:'backwards'}); }); }
    return true;
  }
  const maiuscula = s=> s.charAt(0).toUpperCase() + s.slice(1);
  async function escolhi(s, i, o){
    if (s.usado) return; s.usado = Date.now(); const [m, d] = i ? [o.b, o.a] : [o.a, o.b], bs = [...s.el.querySelectorAll('.op')], b1 = bs[i], b2 = bs[1 - i]; pactos = o.n; ultimo = [...m, ...d];
    const fc = s.el.querySelector('.fala.c'), fm = s.el.querySelector('.fala.m'); fc.textContent = T('Chefe: ', 'Boss: ') + P[d[0]](d[1])[0]; fm.textContent = T('Você: ', 'You: ') + P[m[0]](m[1])[0];
    s.el.classList.add('sai'); [b1, b2].forEach(b=>{ b.disabled = true; b.querySelector('.dito').style.visibility = 'hidden'; }); responder('bool', !i);
    som('ficha-entra', .8, .8); som('destruir-C', .7, .7, 260);
    if (calmo()){ fc.style.opacity = fm.style.opacity = 1; b2.classList.add('levou'); await dorme(900); fecha(s); return; }
    [fc, fm].forEach(f=>f.animate([{opacity:0}, {opacity:1}], {duration:220, delay:180, fill:'forwards'}));
    // a sua mão entrega: o presente desce para o seu lado. A outra se fecha e leva o dela para cima
    const m1 = b1.querySelector('.mao'), m2 = b2.querySelector('.mao'), pr = b1.querySelector('.pousa'), vira = i ? 'scaleX(-1) ' : '';
    pr.animate([{transform:vira + 'translateY(0)'}, {transform:vira + 'translateY(-46px) scale(1.22)', offset:.35}, {transform:vira + `translate(${150}px,430px) scale(.5)`, opacity:0}], {duration:1050, easing:'cubic-bezier(.45,0,.6,1)', fill:'forwards'});
    m1.querySelectorAll(':scope>svg').forEach(x=>x.animate([{translate:'0 0', opacity:1}, {translate:'0 30px', opacity:1, offset:.5}, {translate:'0 420px', opacity:0}], {duration:1150, easing:'ease-in', fill:'forwards'})); m1.querySelector('.luz').style.opacity = 0;
    b2.classList.add('levou'); m2.animate([{translate:'0 0'}, {translate:'0 18px', offset:.42}, {translate:'0 -620px'}], {duration:1250, easing:'cubic-bezier(.6,0,.7,.4)', fill:'forwards'});
    await dorme(1350); fecha(s);
  }
  (window.LUTAS_CENA = window.LUTAS_CENA || []).push({
    msg: m=> /^O Pacto \d+: \[/.test(m) ? T('Com qual presente você fica?', 'Which gift do you keep?') : '',
    cena: p=> p.tipo === 'ask' && /^O Pacto \d+: \[/.test(limpo(p.msg)) && oferecer(p)});

  // ---------------- a cada instante ----------------
  // o nome do presente no registro -> [chave, quanto]; serve para lembrar o último pacto depois de recarregar a página
  const doRegistro = t=>{ const n = +(t.match(/\d+/)||[1])[0]; const k = /demônio/.test(t) ? 'demonio' : /zumbis/.test(t) ? 'horda' : /Tesouros/.test(t) ? 'tesouros' : /esquecimento/.test(t) ? 'descarte' : /a caça/.test(t) ? 'caca' : /a volta/.test(t) ? 'volta' : /próprias criaturas/.test(t) ? 'marcas' : /cálice/.test(t) ? 'dreno' : /cartas/.test(t) ? 'cartas' : /de vida/.test(t) ? 'vida' : null; return k && [k, n]; };
  function lerRegistro(){
    const id = E.jogo.id || E.jogoId || (eu()||{}).id; if (jogoLido !== id){ jogoLido = id; pactos = 0; ultimo = null; entendi = localGet('pcRegra') === String(id); }
    const ls = (E.log||[]).map(l=>limpo(l.msg)).map(t=>t.match(/^O Pacto: (.+) fica com (.+)\.$/)).filter(Boolean), dele = ls.filter(m=>m[1] === 'o chefe'), meus = ls.filter(m=>m[1] !== 'o chefe'); pactos = Math.max(pactos, dele.length);
    if (meus.length && dele.length === meus.length && !(cena && cena.usado)){ const a = doRegistro(meus[meus.length - 1][2]), b = doRegistro(dele[dele.length - 1][2]); if (a && b) ultimo = [...a, ...b]; }
  }
  function passo(){
    if (!naLuta()){ if (!mini.hidden || cena || document.body.classList.contains('lutaPacto')){ mini.hidden = true; document.body.classList.remove('lutaPacto'); if (cena){ cena.el.remove(); cena = null; } const c = $('#pcRegra'); if (c) c.remove(); } return; }
    if (!mini.isConnected) document.body.append(tintas, mini);
    document.body.classList.add('lutaPacto'); lerRegistro(); lembrar();
    if (cena){ lugar(cena.el); if (!cena.usado && !(E.prompt && ler(limpo(E.prompt.msg)))) fecha(cena); }
    mini.hidden = false; mini.style.opacity = cena && !cena.el.classList.contains('olhar') ? 0 : ''; situar();
    if (!entendi && !$('#pcRegra') && !cena && !document.querySelector('#vsChefe.on')) regra();
  }
  function regra(){
    const c = document.createElement('div'); c.id = 'pcRegra'; c.setAttribute('data-sem-traducao', '');
    c.innerHTML = `<div class="fila">${presente('demonio', 3)}${presente('tesouros', 2)}</div><h2>${T('O Pacto', 'The Pact')}</h2><p>${T('No começo do seu turno, o Abismo oferece <b>dois presentes</b>. Você fica com um, e <b>o outro vai para o chefe</b>.', 'At the start of your turn, the Abyss offers <b>two gifts</b>. You keep one, and <b>the other goes to the boss</b>.')}</p>
      <p>${T('Os presentes ficam maiores no 4º e no 7º pacto.', 'The gifts get bigger on the 4th and 7th pact.')}</p><button type="button">${T('Entendi', 'Got it')}</button>`;
    document.body.appendChild(c); c.querySelector('button').onclick = ()=>{ entendi = true; localSet('pcRegra', String(jogoLido)); c.remove(); };
  }
  setInterval(()=>{ try { passo(); } catch(e){ console.error(e); } }, 250);
})();
