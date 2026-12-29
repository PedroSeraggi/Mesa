// Mundo 2, batalha 15: Sheoldred. Quatro Vozes na mesa; enquanto uma viver, ela não perde vida. No começo de cada turno dela canta uma, sempre na mesma
// ordem; quem cala uma Voz usa o canto dela. A regra mora no plugin do XMage (MesaChefeSheoldred); aqui se leem a partida (E) e o registro, e se desenham
// as máscaras, o canto, a quebra e a fúria. Cada Voz é também uma nota do coro: calada a Voz, some a nota. Nada disto roda fora desta luta.
// As quatro máscaras de osso. o: {boca:0..1 (abertura), rachas:0..5, brilho:'' | 'prox' | 'canta', anim:true}
(function(){
  const DEFS = `<defs>
    <linearGradient id="o" x1=".1" y1="0" x2=".9" y2="1"><stop offset="0" stop-color="#fff6df"/><stop offset=".38" stop-color="#e3cfa6"/><stop offset=".72" stop-color="#a98a60"/><stop offset="1" stop-color="#5a3d2a"/></linearGradient>
    <linearGradient id="o2" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#f4e5c2"/><stop offset=".55" stop-color="#b3946a"/><stop offset="1" stop-color="#4b3022"/></linearGradient>
    <linearGradient id="ch" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#6b1a1e"/><stop offset=".5" stop-color="#a5322c"/><stop offset="1" stop-color="#2c090d"/></linearGradient>
    <radialGradient id="fu" cx=".5" cy=".42" r=".62"><stop offset="0" stop-color="#0a0204"/><stop offset=".7" stop-color="#1d0508"/><stop offset="1" stop-color="#4a1013"/></radialGradient>
    <radialGradient id="br"><stop offset="0" stop-color="#ff5b3a"/><stop offset=".45" stop-color="#c01f22"/><stop offset="1" stop-color="#5a0710" stop-opacity="0"/></radialGradient>
    <radialGradient id="ha"><stop offset=".3" stop-color="#ffcf6e" stop-opacity=".85"/><stop offset=".62" stop-color="#ff9a3c" stop-opacity=".38"/><stop offset="1" stop-color="#ff7a2a" stop-opacity="0"/></radialGradient>
    <linearGradient id="so" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#2a100c" stop-opacity=".62"/><stop offset=".3" stop-color="#2a100c" stop-opacity="0"/><stop offset=".68" stop-color="#2a100c" stop-opacity="0"/><stop offset="1" stop-color="#2a100c" stop-opacity=".72"/></linearGradient>
    <filter id="gr" x="0" y="0" width="1" height="1"><feTurbulence type="fractalNoise" baseFrequency=".09 .05" numOctaves="3" seed="7"/><feColorMatrix values="0 0 0 0 .22  0 0 0 0 .11  0 0 0 0 .06  0 0 0 1.500 -.62"/><feComposite in2="SourceGraphic" operator="in"/></filter></defs>`;
  const esp = (d, a)=> `<path d="${d}" ${a}/><path d="${d}" ${a} transform="matrix(-1 0 0 1 200 0)"/>`, T = 'stroke="#23100b" stroke-width="2" stroke-linejoin="round"';
  const osso = (d, g)=> `<path d="${d}" fill="url(#${g||'o'})" ${T}/><path d="${d}" fill="url(#so)"/><path d="${d}" fill="#000" filter="url(#gr)" opacity=".55"/>`;
  const olho = (d, x, y)=> esp(d, `fill="url(#fu)" ${T}`) + [x, 200 - x].map(q=>`<circle class="ol" cx="${q}" cy="${y}" r="9" fill="url(#br)"/><circle class="ol" cx="${q}" cy="${y}" r="2.200" fill="#ffd9a0"/>`).join('');
  const dentes = (y, n, l, h, cima)=> Array.from({length:n}, (_, i)=>{ const p = l*2/n, x = 100 - l + i*p, k = 1 - Math.abs(i - (n - 1)/2)/n*.7; return `<path d="M${x + .8} ${y}h${p - 1.600}l${-.8} ${(cima ? 1 : -1)*h*k}q${-(p - 3)/2} ${(cima ? 3 : -3)} ${-(p - 3.200)} 0z" fill="url(#o2)" stroke="#23100b" stroke-width="1"/>`; }).join('');

  const V = [
    // Dor: rosto comprido, olhos caídos, lágrimas de sangue, coroa de espinhos fincada
    b=> esp('M62 62C44 50 34 30 38 6C48 26 60 36 78 46Z', `fill="url(#ch)" ${T}`) + esp('M80 46C74 34 72 20 78 4C84 20 90 30 96 40Z', `fill="url(#ch)" ${T}`)
      + `<g class="qx" transform="translate(0 ${b*26})">${osso('M64 158C66 192 82 220 100 224C118 220 134 192 136 158C124 172 76 172 64 158Z', 'o2')}</g><path d="M68 150C70 ${166 + b*34} 84 ${180 + b*40} 100 ${182 + b*42}C116 ${180 + b*40} 130 ${166 + b*34} 132 150Z" fill="url(#fu)"/>${b > .05 ? dentes(178 + b*36, 6, 22, 9 + b*4, false) : ''}`
      + osso('M100 34C66 34 48 60 48 98C48 128 56 148 68 162C76 152 88 148 100 148C112 148 124 152 132 162C144 148 152 128 152 98C152 60 134 34 100 34Z') + dentes(148, 7, 27, 9 + b*4, true)
      + olho('M54 116C54 100 70 86 90 84C95 96 88 114 72 121C62 124 54 124 54 116Z', 74, 104) + `<path d="M100 104C95 116 91 126 94 131C97 134 103 134 106 131C109 126 105 116 100 104Z" fill="#2a0c0a"/>`
      + esp('M52 98C60 82 76 72 93 67', 'fill="none" stroke="#5a3d2a" stroke-width="4" stroke-linecap="round"') + esp('M60 122C57 138 60 150 58 166C56 174 63 174 63 166C66 150 65 138 69 121Z', 'fill="#b3202a"') + esp('M79 118C78 128 80 136 78 146', 'fill="none" stroke="#b3202a" stroke-width="3" stroke-linecap="round"'),
    // Sacrifício: elmo rachado por uma lâmina, chifres de carneiro, boca costurada que se rasga ao abrir
    b=> esp('M58 74C24 70 6 92 14 122C20 144 44 146 50 128C54 114 42 106 34 114C30 100 44 92 62 98Z', `fill="url(#ch)" ${T}`) + esp('M22 118C20 100 32 86 54 84M30 134C22 130 18 124 17 114', 'fill="none" stroke="#e08a5a" stroke-width="1.500" opacity=".55"')
      + `<g class="qx" transform="translate(0 ${b*24})">${osso('M58 156C62 192 80 214 100 220C120 214 138 192 142 156C126 168 74 168 58 156Z', 'o2')}</g><path d="M62 152C68 ${162 + b*36} 82 ${170 + b*46} 100 ${172 + b*48}C118 ${170 + b*46} 132 ${162 + b*36} 138 152Z" fill="url(#fu)"/>`
      + osso('M100 40C70 38 50 58 48 94C47 122 52 142 60 158C74 150 88 152 100 156C112 152 126 150 140 158C148 142 153 122 152 94C150 58 130 38 100 40Z')
      + olho('M56 100L92 108C90 118 78 122 68 118C61 115 57 108 56 100Z', 76, 111) + esp('M52 92L95 103L93 109L54 100Z', `fill="url(#o2)" ${T}`)
      + `<path d="M93 6L100 -6L107 6L109 84L100 106L91 84Z" fill="#d8d2c4" ${T}/><path d="M100 -6L107 6L109 84L100 106Z" fill="#7d7468"/><path d="M91 84L82 98M109 84L119 96M100 106L97 124L103 138" fill="none" stroke="#23100b" stroke-width="2.500"/><path d="M92 82C96 92 94 104 90 112M108 82C106 92 110 98 108 108" stroke="#b3202a" stroke-width="4" fill="none" stroke-linecap="round"/>`
      + [72, 86, 100, 114, 128].map((x, i)=>`<path d="M${x - 3} ${144 + (i%2)*2}L${x + 3 + b*(i%2 ? 3 : -3)} ${168 + b*(i%2 ? 12 : 32)}" stroke="#e8d6b0" stroke-width="2.600" stroke-linecap="round"/><circle cx="${x - 3}" cy="${144 + (i%2)*2}" r="2.200" fill="#23100b"/>`).join(''),
    // Mortos: caveira, órbitas enormes, nariz aberto, mandíbula que cai, coroa de dedos de osso
    b=> [-42, -21, 0, 21, 42].map((x, i)=>`<g transform="translate(${100 + x} ${52 + Math.abs(x)*.34}) rotate(${x*.62})"><path d="M-6 4L-7 -16Q0 -21 7 -16L6 4ZM-5.500 -19L-6 -34Q0 -39 6 -34L5.500 -19Q0 -24 -5.500 -19ZM-5 -37L0 -56L5 -37Q0 -42 -5 -37Z" fill="url(#o2)" stroke="#23100b" stroke-width="1.600"/></g>`).join('')
      + `<g class="qx" transform="translate(0 ${b*30})">${osso('M56 146C56 178 70 208 86 212L114 212C130 208 144 178 144 146L134 150C132 164 126 172 118 174L82 174C74 172 68 164 66 150Z', 'o2')}${dentes(176, 7, 23, 12, false)}</g>`
      + `<path d="M68 146L132 146L128 ${166 + b*24}Q100 ${174 + b*28} 72 ${166 + b*24}Z" fill="url(#fu)"/>`
      + osso('M100 42C62 42 42 68 44 102C45 120 52 128 58 134C62 140 66 148 72 154L128 154C134 148 138 140 142 134C148 128 155 120 156 102C158 68 138 42 100 42Z') + dentes(153, 8, 26, 13, true)
      + olho('M52 100C54 84 72 80 86 88C94 94 92 112 84 118C74 124 56 120 52 100Z', 71, 103) + `<path d="M100 112L90 132Q95 137 99 131L100 126L101 131Q105 137 110 132Z" fill="#1d0508" ${T}/>` + esp('M50 126C58 130 64 134 68 144', 'fill="none" stroke="#5a3d2a" stroke-width="3" stroke-linecap="round"'),
    // Esquecimento: rosto liso, sem olhos, uma espiral apagando as feições e pedaços do rosto indo embora
    b=> esp('M66 58C52 40 52 20 66 2C66 22 74 34 88 46Z', `fill="url(#ch)" ${T}`)
      + `<g class="qx" transform="translate(0 ${b*18})">${osso('M66 160C70 190 84 212 100 218C116 212 130 190 134 160C120 170 80 170 66 160Z', 'o2')}</g><path d="M74 152L126 152L130 ${168 + b*18}Q100 ${178 + b*20} 70 ${168 + b*18}Z" fill="url(#fu)"/><ellipse cx="100" cy="${166 + b*14}" rx="${13 + b*7}" ry="${3 + b*25}" fill="url(#fu)" ${T}/>`
      + osso('M100 38C66 36 46 62 46 102C46 132 58 152 76 164C82 ' + (160 - b*8) + ' 90 ' + (156 - b*10) + ' 100 ' + (156 - b*10) + 'C110 ' + (156 - b*10) + ' 118 ' + (160 - b*8) + ' 124 164C136 156 144 144 149 130L141 122L153 112C154 106 154 100 153 94L139 88L149 74C140 50 122 37 100 38Z')
      + `<path d="M100 104C104 100 110 104 108 111C105 120 92 119 89 109C85 94 100 84 113 89C130 96 130 122 113 131C90 142 68 124 70 101C73 74 104 62 127 74" fill="none" stroke="#4a2a1c" stroke-width="5" stroke-linecap="round"/><path d="M100 104C104 100 110 104 108 111C105 120 92 119 89 109C85 94 100 84 113 89C130 96 130 122 113 131C90 142 68 124 70 101C73 74 104 62 127 74" fill="none" stroke="#c8313f" stroke-width="1.600" class="ol"/>`
      + [[162, 84, 9, 20], [170, 104, 7, -15], [160, 126, 8, 40], [180, 92, 5, 60], [182, 118, 4, 10], [172, 72, 5, 30], [191, 104, 3, 0]].map(([x, y, r, g], i)=>`<path class="cc" style="animation-delay:${-i*.5}s" d="M${x - r} ${y}L${x} ${y - r*.8}L${x + r} ${y + r*.2}L${x + r*.1} ${y + r}Z" fill="url(#o2)" stroke="#23100b" stroke-width="1.200" transform="rotate(${g} ${x} ${y})"/>`).join('')
  ];
  const RACHAS = ['M128 46L118 62L126 76L112 90', 'M54 124L70 128L74 142L88 146', 'M148 100L132 106L126 122L112 126L114 140', 'M74 48L82 66L72 80L84 92L78 106', 'M100 46L94 62L106 78L96 96L104 114L98 146'];
  window.mascaraVoz = (i, o={})=>{
    const b = o.boca || 0, r = o.rachas || 0, c = V[i](b), rs = RACHAS.slice(0, r);
    const css = o.anim === false ? '' : `<style>.ol{animation:p 2.600s ease-in-out infinite}@keyframes p{50%{opacity:.55}}.cc{animation:v 3.500s ease-in-out infinite}@keyframes v{50%{translate:4px -5px}}.ha{transform-origin:100px 110px;animation:h 1.800s ease-in-out infinite}@keyframes h{50%{transform:scale(1.08);opacity:.75}}${o.brilho === 'canta' ? '.tu{animation:t .09s linear infinite}@keyframes t{25%{translate:.9px -.7px}75%{translate:-.9px .6px}}' : ''}@media(prefers-reduced-motion:reduce){*{animation:none!important}}</style>`;
    return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 -14 200 279" width="400" height="558">${css}${DEFS}${o.brilho ? `<ellipse class="ha" cx="100" cy="110" rx="92" ry="112" fill="url(#ha)"/>` : ''}<ellipse cx="100" cy="246" rx="52" ry="9" fill="#000" opacity=".45"/><g class="tu">${c}${rs.map(d=>`<path d="${d}" fill="none" stroke="#1a0705" stroke-width="3.400" stroke-linejoin="bevel"/><path d="${d}" fill="none" stroke="#d2302f" stroke-width="1.100" stroke-linejoin="bevel"/>`).join('')}</g></svg>`;
  };
})();
(function(){
  const en = ()=> window.LINGUA === 'en', T = (pt, ing)=> en() ? ing : pt;
  const jogs = ()=> (typeof E !== 'undefined' && E && E.jogo && E.jogo.jogadores) || [];
  const ela = ()=> jogs().find(p=>/Sheoldred$/.test(p.nome||'')), eu = ()=> jogs().find(p=>p.eu) || jogs()[0];
  const naLuta = ()=> E && E.fase === 'jogo' && jogs().length === 2 && !!ela();
  const calmo = ()=> typeof cfgApp !== 'undefined' && cfgApp.reduzir;
  const limpo = s=> (typeof semHtml === 'function' ? semHtml(s||'') : String(s||'').replace(/<[^>]+>/g, '')).replace(/\s+/g, ' ').trim();
  const dorme = ms=> new Promise(r=>setTimeout(r, ms));
  const VOZES = ['Voz da Dor', 'Voz do Sacrifício', 'Voz dos Mortos', 'Voz do Esquecimento'], VOICES = ['Voice of Pain', 'Voice of Sacrifice', 'Voice of the Dead', 'Voice of Oblivion'];
  const nome = i=> T(VOZES[i], VOICES[i]), curto = i=> T(['Dor', 'Sacrifício', 'Mortos', 'Esquecimento'][i], ['Pain', 'Sacrifice', 'The Dead', 'Oblivion'][i]);
  const efeito = i=> T(['cada carta que você comprar tira 2 de vida', 'você sacrifica uma criatura', 'a criatura mais forte dos cemitérios volta do lado dela', 'você descarta uma carta'][i],
    ['each card you draw costs you 2 life', 'you sacrifice a creature', 'the strongest creature in any graveyard returns on her side', 'you discard a card'][i]);
  const troco = i=> T(['cada carta que você comprar até o fim do seu próximo turno te dá 2 de vida', 'você escolhe uma criatura dela para ser sacrificada', 'a criatura mais forte dos cemitérios volta do seu lado', 'ela descarta uma carta e você compra uma'][i],
    ['each card you draw until the end of your next turn gives you 2 life', 'you choose one of her creatures to be sacrificed', 'the strongest creature in any graveyard returns on your side', 'she discards a card and you draw one'][i]);
  const qual = c=> c ? VOZES.indexOf(c.nome) : -1, vozes = ()=> ((ela()||{}).campo||[]).filter(c=>qual(c) >= 0);
  let jogoLido = null, lidas = null, entendi = false, fila = [], tocando = false, prox = 0, caladas = 0, cantando = -1, furia = false, marcaTxt = '';
  const rects = new Map(), vidas = new Map();

  // ---------------- as máscaras como imagem ----------------
  const imgs = new Map();
  function masc(i, o){ const k = [i, o.boca||0, o.rachas||0, o.brilho||''].join('|'); if (!imgs.has(k)) imgs.set(k, 'data:image/svg+xml,' + encodeURIComponent(mascaraVoz(i, o)).replace(/'/g, '%27')); return imgs.get(k); }
  // a carta inteira (ampliada ao passar o mouse): a máscara e o texto do canto. index.html chama por fichaNatal
  window.imgVoz = c=>{ const i = c && c.pw ? qual(c) : -1; if (i < 0) return ''; const k = 'carta|' + i + (en() ? 'en' : ''); if (!imgs.has(k)){
    const m = mascaraVoz(i, {boca:.35, brilho:'prox', anim:false}).replace(/width="400" height="558">/, 'x="135" y="70" width="360" height="502">').replace('<svg ', '<svg preserveAspectRatio="xMidYMid meet" ');
    imgs.set(k, 'data:image/svg+xml,' + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 630 880" width="630" height="880"><defs><radialGradient id="fd" cx=".5" cy=".35" r=".8"><stop offset="0" stop-color="#5b1a22"/><stop offset=".6" stop-color="#1e080d"/><stop offset="1" stop-color="#0b0306"/></radialGradient></defs><rect width="630" height="880" rx="30" fill="#0b0306"/><rect x="16" y="16" width="598" height="848" rx="18" fill="url(#fd)"/>${m}<foreignObject x="40" y="584" width="550" height="272"><div xmlns="http://www.w3.org/1999/xhtml" style="font:27px/1.25 Georgia,serif;color:#f1dfc6;text-align:center"><div style="font-size:40px;color:#ffd9a0;margin-bottom:10px">${nome(i)}</div><div><b style="color:#ff9f8a">${T('Canta:', 'Sings:')}</b> ${efeito(i)}.</div><div style="margin-top:12px"><b style="color:#f3d58a">${T('Calada:', 'Silenced:')}</b> ${troco(i)}.</div></div></foreignObject></svg>`).replace(/'/g, '%27')); }
    return imgs.get(k); };

  const css = document.createElement('style');
  css.textContent = `
.lutaSheoldred #mesa.m3d{background:linear-gradient(#0d030880,#0d03084d 40%,#080103d9),url(sheoldred/torre.jpg) 50% 12%/cover no-repeat}
body:has(#shCena) #faixaTurno{display:none}body:has(#shCena) #entCmd{visibility:hidden}
.lutaSheoldred.furia #mesa.m3d{background:linear-gradient(#3a080a59,#24050833 40%,#120204d9),url(sheoldred/torre.jpg) 50% 12%/cover no-repeat}
#shMini{position:fixed;z-index:20;width:230px;text-align:center;pointer-events:none;color:#f0dcc4;font-family:'EB Garamond',Georgia,serif;text-shadow:0 1px 3px #000,0 0 10px #000;transform:translateX(-50%);transition:opacity .3s}
#shMini::before{content:'';position:absolute;inset:-6% -10%;z-index:-1;background:radial-gradient(closest-side,#0c0204d9,#0c02048c 60%,transparent)}
#shMini .fila{display:flex;justify-content:center;gap:4px}#shMini .fila img{width:44px;height:61px;object-fit:contain;transition:transform .4s,filter .4s,opacity .4s;filter:brightness(.72)}
#shMini .fila img.prox{transform:scale(1.28);filter:none;margin:0 6px}#shMini .fila img.calada{filter:grayscale(1) brightness(.45);opacity:.5}
#shMini .txt{font-size:16px;line-height:1.2;margin-top:5px}#shMini .txt b{display:block;color:#ffb3a0;font-weight:600}
#shCena{position:fixed;z-index:8800;pointer-events:none;color:#f6e7cf;font-family:'EB Garamond',Georgia,serif;text-align:center;overflow:hidden}
#shCena .veu{position:absolute;inset:0;background:radial-gradient(46% 62% at 50% 44%,#170307eb,#170307b3 50%,transparent);opacity:0;transition:opacity .3s}#shCena.on .veu{opacity:1}
#shCena .rosto{position:absolute;width:290px;height:405px;transform-origin:0 0}#shCena .rosto img{position:absolute;inset:0;width:100%;height:100%;opacity:0}#shCena .rosto img.v{opacity:1}
#shCena .onda{position:absolute;border:3px solid #ffb36a;border-radius:50%;opacity:0}
#shCena .faixa{position:absolute;left:50%;transform:translateX(-50%);width:min(680px,94%);opacity:0;transition:opacity .25s;text-shadow:0 2px 8px #000,0 0 22px #000}#shCena .faixa.on{opacity:1}
#shCena h2{margin:0;font:700 34px/1.15 'Cinzel',Georgia,serif;color:#ffd9a8}#shCena .sub{font-size:23px;line-height:1.3;margin-top:6px}
#shCena .caco{position:absolute;background-size:100% 100%}
#shCena.furia{z-index:9100;pointer-events:auto;cursor:pointer;background:#080103}#shCena.furia .quadro{position:absolute;inset:0;background:url(sheoldred/torre.jpg) 50% 0/cover no-repeat;transform-origin:50% 0}#shCena.furia .quadro::after{content:'';position:absolute;inset:0;background:radial-gradient(70% 90% at 50% 25%,transparent 40%,#080103d9)}#shCena.furia h2{font-size:46px;color:#ffe2b0}#shCena.furia .sub{font-size:26px}
#shRegra{position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:9200;width:min(560px,calc(100vw - 32px));background:#170307f5;color:#efdfcc;padding:22px 30px 24px;font-family:'EB Garamond',Georgia,serif;font-size:19px;line-height:1.42;box-shadow:0 24px 70px #000}
#shRegra .fila{display:flex;justify-content:center;gap:12px;margin:0 0 8px}#shRegra .fila img{width:76px;height:106px}#shRegra h2{margin:0 0 8px;font:700 27px 'Cinzel',Georgia,serif;color:#f3a08c}#shRegra p{margin:0 0 9px}#shRegra b{color:#ffd2b8}
#shRegra button{margin-top:8px;font:inherit;background:#e2cda2;color:#22100a;border:0;padding:10px 24px;min-height:44px;cursor:pointer}#shRegra button:hover{background:#f6e6c4}`;
  document.head.appendChild(css);
  const marca = document.createElement('style'); document.head.appendChild(marca);
  function som(arq, vol, vel, espera){ setTimeout(()=>{ try { if (typeof cfgApp !== 'undefined' && cfgApp.somFx === false) return; const a = new Audio('tinta/sons/' + arq + '.ogg'); a.volume = Math.min(1, ((typeof cfgApp !== 'undefined' && cfgApp.volFx) ?? 50) / 100 * vol); a.playbackRate = vel; a.play().catch(()=>{}); } catch(e){} }, espera||0); }
  // ---------------- o coro ----------------
  const NOTAS = [146.83, 174.61, 220, 311.13]; let ac = null, saida = null;
  function voz(f, dur, vol, o={}){
    try {
      if (typeof cfgApp !== 'undefined' && cfgApp.somFx === false) return; const g0 = ((typeof cfgApp !== 'undefined' && cfgApp.volFx) ?? 50) / 100 * vol; if (g0 <= 0) return;
      if (!ac){ ac = new (window.AudioContext || window.webkitAudioContext)(); saida = ac.createDynamicsCompressor(); saida.connect(ac.destination); const d = ac.createDelay(1), r = ac.createGain(), l = ac.createBiquadFilter(); d.delayTime.value = .19; r.gain.value = .42; l.type = 'lowpass'; l.frequency.value = 1500; saida.eco = d; d.connect(l); l.connect(r); r.connect(d); r.connect(saida); }
      if (ac.state === 'suspended') ac.resume(); const t = ac.currentTime + (o.espera||0), env = ac.createGain(), lfo = ac.createOscillator(), lg = ac.createGain(); lfo.frequency.value = 4.6 + Math.random()*.8; lg.gain.value = f*.007; lfo.connect(lg);
      env.gain.setValueAtTime(0, t); env.gain.linearRampToValueAtTime(g0*.5, t + Math.min(.28, dur*.3)); env.gain.setValueAtTime(g0*.5, t + dur*.62); env.gain.exponentialRampToValueAtTime(.0008, t + dur);
      const forms = [[f < 200 ? 620 : 730, 1, 6], [1090, .5, 9], [2440, .16, 11]].map(([q, g, Q])=>{ const b = ac.createBiquadFilter(), h = ac.createGain(); b.type = 'bandpass'; b.frequency.value = q; b.Q.value = Q; h.gain.value = g; b.connect(h); h.connect(env); return b; });
      [-9, 0, 8].forEach(c=>{ const s = ac.createOscillator(); s.type = 'sawtooth'; s.frequency.setValueAtTime(f, t); s.detune.value = c; if (o.cai) s.frequency.exponentialRampToValueAtTime(f*o.cai, t + dur); lg.connect(s.frequency); forms.forEach(b=>s.connect(b)); s.start(t); s.stop(t + dur + .05); });
      lfo.start(t); lfo.stop(t + dur + .05); env.connect(saida); env.connect(saida.eco);
    } catch(e){}
  }

  // ---------------- a fila das Vozes em cima do pano ----------------
  const mini = document.createElement('div'); mini.id = 'shMini'; mini.hidden = true; mini.setAttribute('data-sem-traducao', ''); mini.innerHTML = '<div class="fila"><img alt=""><img alt=""><img alt=""><img alt=""></div><div class="txt"><b></b><span></span></div>';
  function situar(){
    const mesa = document.querySelector('#mesa'), t3 = mesa && mesa.classList.contains('m3d'), emb = t3 && mesa.querySelector('.tampo3 .emb'), pano = t3 && mesa.querySelector('.tampo3 .pano'); let x = '132px', y = '104px';
    if (emb && pano){ const m = mesa.getBoundingClientRect(), r = emb.getBoundingClientRect(), pw = pano.getBoundingClientRect().width, h = mini.offsetHeight || 130;
      x = Math.max(m.left + 125, Math.min(m.right - 125, r.left + r.width/2 + pw*.19)) + 'px'; y = Math.max(m.top + 8, Math.min(m.bottom - h - 8, r.top + r.height/2 - h/2)) + 'px'; }
    if (mini.style.left !== x || mini.style.top !== y){ mini.style.left = x; mini.style.top = y; }
  }
  function desenharMini(){
    const vivas = new Set(vozes().map(qual)); if (!vivas.size && !furia && !caladas) [0, 1, 2, 3].forEach(i=>vivas.add(i));   // na mão inicial elas ainda não entraram
    const chave = [en(), prox, [...vivas].sort(), furia, furia ? (ela()||{}).vida : ''].join('|'); if (mini.dataset.k === chave) return; mini.dataset.k = chave;
    [...mini.querySelectorAll('img')].forEach((m, i)=>{ const v = vivas.has(i), src = masc(i, v ? i === prox ? {boca:.35, brilho:'prox'} : {} : {rachas:5}); if (m.src !== src) m.src = src; m.className = !v ? 'calada' : i === prox ? 'prox' : ''; });
    const b = mini.querySelector('b'), s = mini.querySelector('span');
    if (furia || !vivas.size){ b.textContent = T('O coro acabou', 'The choir is over'); s.textContent = T(`A Sheoldred tem ${(ela()||{}).vida} de vida`, `Sheoldred has ${(ela()||{}).vida} life`); }
    else if (vivas.has(prox)){ b.textContent = T('Próxima: ', 'Next: ') + nome(prox); s.textContent = efeito(prox); }
    else { b.textContent = T('No próximo turno dela, ninguém canta', 'No one sings on her next turn'); s.textContent = nome(prox) + T(' já se calou', ' has been silenced'); }
  }

  // ---------------- cenas ----------------
  const area = el=>{ const m = (document.querySelector('#mesa') || document.body).getBoundingClientRect(); Object.assign(el.style, {left:m.left + 'px', top:m.top + 'px', width:m.width + 'px', height:(innerHeight - m.top) + 'px'}); return {x:m.left, y:m.top, w:m.width, h:innerHeight - m.top}; };
  function nova(cls){ const a = document.querySelector('#shCena'); if (a) a.remove(); const el = document.createElement('div'); el.id = 'shCena'; el.className = cls||''; el.setAttribute('data-sem-traducao', ''); el.setAttribute('role', 'status'); document.body.append(el); return el; }
  const faixa = (el, y, h, s)=>{ const f = document.createElement('div'); f.className = 'faixa'; f.style.top = y + 'px'; f.innerHTML = '<h2></h2><div class="sub"></div>'; f.firstChild.textContent = h; f.lastChild.textContent = s; el.append(f); f.offsetWidth; f.classList.add('on'); return f; };
  const maiuscula = s=> s.charAt(0).toUpperCase() + s.slice(1) + '.';

  async function cenaCanta(l){
    const i = l.i, el = nova(), a = area(el), rapido = calmo(), k = Math.min(1, a.h/720), W = 290*k, H = 405*k, cx = a.w/2 - W/2, cy = a.h*.40 - H/2, r = rects.get(i); cantando = i; marcar();
    el.innerHTML = '<div class="veu"></div><div class="rosto"></div>'; const ro = el.querySelector('.rosto'); Object.assign(ro.style, {left:cx + 'px', top:cy + 'px', width:W + 'px', height:H + 'px'});
    const qs = [0, .3, .6, 1].map((b, n)=>{ const m = new Image(); m.src = masc(i, {boca:b, rachas:l.rachas, brilho:n === 3 ? 'canta' : 'prox'}); if (!n) m.className = 'v'; ro.append(m); return m; }); await Promise.all(qs.map(m=>m.decode().catch(()=>{})));
    el.offsetWidth; el.classList.add('on'); const de = r ? `translate(${r.left - a.x - cx}px,${r.top - a.y - cy}px) scale(${r.width/W},${r.height/H})` : 'translate(0,40px) scale(1)';
    if (!rapido) await ro.animate([{transform:de, opacity:r ? 1 : 0}, {transform:'none', opacity:1}], {duration:380, easing:'cubic-bezier(.2,.8,.3,1.1)', fill:'backwards'}).finished;
    voz(NOTAS[i], 2.2, .9); vozes().map(qual).filter(q=>q !== i).forEach((q, n)=>voz(NOTAS[q], 1.9, .22, {espera:.25 + n*.08})); som('exilar-B', .35, .6);
    for (let n = 1; n < 4; n++){ qs[n].classList.add('v'); qs[n - 1].classList.remove('v'); if (!rapido) await dorme(60); }
    if (!rapido) for (let n = 0; n < 5; n++){ const o = document.createElement('div'); o.className = 'onda'; const d = 90*k; Object.assign(o.style, {width:d + 'px', height:d + 'px', left:a.w/2 - d/2 + 'px', top:cy + H*.66 - d/2 + 'px'}); el.append(o); o.animate([{opacity:.85, transform:'scale(.5)'}, {opacity:0, transform:'scale(9)'}], {duration:1300, delay:n*230, easing:'ease-out'}); }
    faixa(el, cy + H + 2, nome(i), l.sub); await dorme(fila.length ? 1300 : 1900);
    el.classList.remove('on'); el.querySelector('.faixa').classList.remove('on'); if (!rapido) await ro.animate([{transform:'none', opacity:1}, {transform:r ? de : 'scale(.8)', opacity:r ? 1 : 0}], {duration:300, easing:'ease-in', fill:'forwards'}).finished;
    el.remove(); setTimeout(()=>{ if (cantando === i){ cantando = -1; marcar(); } }, 900);
  }
  async function cenaCalou(l){
    const i = l.i, el = nova(), a = area(el), r = rects.get(i), rapido = calmo(); el.innerHTML = '<div class="veu" style="display:none"></div>'; el.classList.add('on');
    const w = r ? r.width : 150, h = r ? r.height : 209, x = r ? r.left - a.x : a.w/2 - 75, y = r ? r.top - a.y : a.h*.3; rects.delete(i);
    voz(NOTAS[i], 1.7, .85, {cai:.42}); som('destruir-C', 1, .85); som('destruir-B', .7, .8, 90);
    if (!rapido){ const src = `url("${masc(i, {boca:.6, rachas:5})}")`, pts = [[0, 0], [38, 0], [70, 0], [100, 0], [100, 34], [100, 68], [100, 100], [64, 100], [30, 100], [0, 100], [0, 66], [0, 30]], m = [46 + Math.random()*10, 42 + Math.random()*10];
      pts.forEach((p, n)=>{ const q = pts[(n + 1) % pts.length], c = document.createElement('div'), dx = (p[0] + q[0])/2 - 50, dy = (p[1] + q[1])/2 - 45; c.className = 'caco'; Object.assign(c.style, {left:x + 'px', top:y + 'px', width:w + 'px', height:h + 'px', backgroundImage:src, clipPath:`polygon(${m[0]}% ${m[1]}%,${p[0]}% ${p[1]}%,${q[0]}% ${q[1]}%)`}); el.append(c);
        c.animate([{transform:'scale(1.12)', filter:'brightness(2.2)'}, {transform:'scale(1.12)', filter:'brightness(1)', offset:.12}, {transform:`translate(${dx*3.4 + (Math.random() - .5)*60}px,${dy*2.6 + 150 + Math.random()*90}px) rotate(${(Math.random() - .5)*300}deg) scale(.7)`, opacity:0, filter:'brightness(.6)'}], {duration:1150 + Math.random()*350, easing:'cubic-bezier(.25,.6,.6,1)', fill:'forwards'}); }); }
    faixa(el, a.h*.40, T(`A ${VOZES[i]} se calou`, `${VOICES[i]} is silenced`), l.sub); await dorme(fila.length ? 1250 : 2000); el.querySelector('.faixa').classList.remove('on'); await dorme(250); el.remove();
  }
  async function cenaFuria(){
    furia = true; const el = nova('furia'), a = area(el), rapido = calmo(); el.innerHTML = '<div class="quadro"></div>'; let pular; const clique = new Promise(r=>pular = r); el.onclick = pular;
    som('eliminacao', .8, .7); som('dano-grande', 1, .6, 500); NOTAS.forEach((f, n)=>voz(f/2, 3, .4, {cai:.7, espera:.5 + n*.05}));
    el.animate([{opacity:0}, {opacity:1}], {duration:rapido ? 1 : 500}); if (!rapido) el.firstChild.animate([{transform:'scale(1.02)'}, {transform:'scale(1.42)'}], {duration:4600, easing:'cubic-bezier(.3,0,.5,1)', fill:'forwards'});
    faixa(el, a.h*.68, T('O coro acabou', 'The choir is over'), T('A Sheoldred desceu da torre. Agora você pode matar ela.', 'Sheoldred has come down from her tower. Now you can kill her.')); await Promise.race([dorme(4000), clique]);
    if (!rapido) await el.animate([{opacity:1}, {opacity:0}], {duration:400, fill:'forwards'}).finished; el.remove();
  }
  async function toca(){
    if (tocando) return; tocando = true;
    try { while (fila.length && naLuta()){ const l = fila.shift(); await (l.k === 'canta' ? cenaCanta : l.k === 'calou' ? cenaCalou : cenaFuria)(l); } } catch(e){ console.error(e); } finally { tocando = false; if (!naLuta()) fila = []; const a = document.querySelector('#shCena'); if (a) a.remove(); }
  }

  // ---------------- registro ----------------
  function lerRegistro(){
    const id = E.jogo.id || E.jogoId || (eu()||{}).id; if (jogoLido !== id){ jogoLido = id; lidas = null; fila = []; prox = 0; caladas = 0; furia = false; cantando = -1; rects.clear(); vidas.clear(); mini.dataset.k = ''; entendi = localGet('shRegra') === String(id); }
    const linhas = (E.log||[]).map(l=>({t:limpo(l.msg), l})).filter(x=>/^Sheoldred: a (Voz |última Voz)/.test(x.t)), base = linhas.map(x=>(x.l.turno || '') + '|' + x.t), chaves = base.map((k, i)=> k + '#' + base.slice(0, i).filter(q=>q === k).length);
    linhas.forEach(({t}, n)=>{ if (lidas && lidas.has(chaves[n])) return; const novo = !!lidas;
      if (/^Sheoldred: a última Voz se calou/.test(t)){ if (novo) fila.push({k:'furia'}); else furia = true; return; }
      const m = t.match(/^Sheoldred: a (Voz d.+?) (canta|está calada|se calou): (.*)$/), i = m ? VOZES.indexOf(m[1]) : -1; if (i < 0) return;
      if (m[2] !== 'se calou') prox = (i + 1) % 4; else caladas++; if (!novo || m[2] === 'está calada') return;
      const x = m[3], volta = (x.match(/^(.+) volta do lado de /)||[])[1], nada = /não /.test(x), canta = m[2] === 'canta';
      const sub = volta ? volta + (canta ? T(' volta do lado dela.', ' returns on her side.') : T(' volta do seu lado.', ' returns on your side.')) : !nada ? maiuscula((canta ? efeito : troco)(i)) : i === 1 ? canta ? T('Você não tem criatura para sacrificar.', 'You have no creature to sacrifice.') : T('Ela não tem criatura para sacrificar.', 'She has no creature to sacrifice.') : i === 2 ? T('Não há criatura em nenhum cemitério.', 'There is no creature in any graveyard.') : T('Você não tem carta para descartar.', 'You have no card to discard.');
      const v = vozes().find(c=>qual(c) === i); fila.push({k:canta ? 'canta' : 'calou', i, sub, rachas:v ? rachas(v) : 0}); });
    lidas = new Set(chaves); if (fila.length && !tocando) toca();
  }
  const rachas = c=> Math.max(0, Math.min(5, Math.ceil((15 - (+c.lealdade || 15))/3)));   // 15 de vida: uma rachadura a cada 3 perdidos
  // as Vozes na mesa: a máscara no lugar da carta, com a vida embaixo; a próxima a cantar fica acesa
  function marcar(){
    const tx = vozes().map(c=>{ const i = qual(c), s = `.carta[data-id="${CSS.escape(c.id)}"]`, p = i === prox, m = masc(i, i === cantando ? {boca:1, rachas:rachas(c), brilho:'canta'} : p ? {boca:.35, rachas:rachas(c), brilho:'prox'} : {rachas:rachas(c)});
      return `#mesa ${s}{background:none!important;box-shadow:none!important;border:0!important;overflow:visible!important}#mesa ${s} img.arte{content:url("${m}");object-fit:contain;transform:scale(1.16);background:none!important}#mesa ${s} :is(.txt,.seloFicha,.badges){display:none}
#mesa ${s} .pt{left:50%;right:auto;bottom:3%;transform:translateX(-50%);border:0;border-radius:0;background:#2a070de6;color:#ffe2b0!important;font:700 calc(var(--w)*.2) 'Cinzel',Georgia,serif;padding:0 10%;box-shadow:0 0 0 2px #d9c39a}
#mesa ${s}::after{content:"${curto(i)}"!important;position:absolute;left:-20%;right:-20%;top:101%;text-align:center;font:600 calc(var(--w)*.15)/1.1 'EB Garamond',Georgia,serif;color:${p ? '#ffcf8a' : '#e6d3b6'};text-shadow:0 1px 3px #000,0 0 8px #000;background:none;inset-block-end:auto}
#mesa ${s}:is(.alvo,:hover) img.arte{filter:drop-shadow(0 0 7px #ffd98a) drop-shadow(0 0 16px #ff9a3c)}#mesa ${s}.escolhido img.arte{filter:drop-shadow(0 0 8px #9fd0ff) drop-shadow(0 0 16px #6f9fc4)}`; }).join('');
    if (tx !== marcaTxt) marca.textContent = marcaTxt = tx;
  }
  function apanhou(){
    vozes().forEach(c=>{ const i = qual(c), v = +c.lealdade, a = vidas.get(c.id); vidas.set(c.id, v); const el = document.querySelector(`#mesa .carta[data-id="${CSS.escape(c.id)}"]`);
      if (el && !tocando){ const r = el.getBoundingClientRect(); if (r.width) rects.set(i, {left:r.left - r.width*.08, top:r.top - r.height*.08, width:r.width*1.16, height:r.height*1.16}); }
      if (a > v){ som('acerto-C', .8, .8); voz(NOTAS[i]*1.5, .5, .35, {cai:.8}); if (el && !calmo()) el.animate([0, -7, 6, -4, 3, 0].map(d=>({translate:d + 'px 0'})), {duration:320}); } });
  }

  (window.LUTAS_CENA = window.LUTAS_CENA || []).push({
    msg: m=> !naLuta() ? '' : /criatura da Sheoldred para sacrificar/.test(m) ? T('Escolha uma criatura dela para sacrificar', 'Choose one of her creatures to sacrifice') : /planeswalker.* to attack|defender/i.test(m) && vozes().length ? T('Qual Voz você ataca?', 'Which Voice do you attack?') : '',
    cena: ()=> false});

  function passo(){
    if (!naLuta()){ if (!mini.hidden || document.body.classList.contains('lutaSheoldred')){ mini.hidden = true; marca.textContent = marcaTxt = ''; fila = []; document.body.classList.remove('lutaSheoldred', 'furia'); document.querySelectorAll('#shCena,#shRegra').forEach(x=>x.remove()); } return; }
    if (!mini.isConnected) document.body.append(mini);
    document.body.classList.add('lutaSheoldred'); document.body.classList.toggle('furia', furia); lerRegistro(); marcar(); apanhou(); desenharMini(); mini.hidden = false; mini.style.opacity = document.querySelector('#shCena') ? 0 : ''; situar();
    if (!entendi && !document.querySelector('#shRegra') && !tocando && !document.querySelector('#vsChefe.on')) regra();
  }
  function regra(){
    const c = document.createElement('div'); c.id = 'shRegra'; c.setAttribute('data-sem-traducao', '');
    c.innerHTML = `<div class="fila">${[0, 1, 2, 3].map(i=>`<img alt="${nome(i)}" src='${masc(i, {})}'>`).join('')}</div><h2>${T('As quatro Vozes', 'The four Voices')}</h2><p>${T('Enquanto uma Voz viver, a Sheoldred <b>não perde vida</b>. <b>Ataque as Vozes</b> para calar elas: só dano funciona.', 'While a Voice lives, Sheoldred <b>can\'t lose life</b>. <b>Attack the Voices</b> to silence them: only damage works.')}</p>
      <p>${T('No começo de cada turno dela <b>canta uma Voz</b>, sempre na mesma ordem. A próxima fica acesa.', 'At the start of each of her turns <b>one Voice sings</b>, always in the same order. The next one glows.')}</p><p>${T('Quem cala uma Voz <b>usa o canto dela</b>. Quando a última cair, a Sheoldred desce para a mesa, e aí você pode matar ela.', 'Silence a Voice and <b>its song is yours</b>. When the last one falls, Sheoldred comes down to the table, and then you can kill her.')}</p><button>${T('Entendi', 'Got it')}</button>`;
    document.body.appendChild(c); c.querySelector('button').onclick = ()=>{ entendi = true; localSet('shRegra', String(jogoLido)); c.remove(); };
  }
  setInterval(()=>{ try { passo(); } catch(e){ console.error(e); } }, 250);
})();
