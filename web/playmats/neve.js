// Playmat animado "Noite de Neve" (prêmio do evento de Natal) e "Neve dourada" (1º lugar do evento).
// Flocos desenhados em SVG caindo devagar, com balanço; as animações usam atraso negativo pelo relógio,
// então continuam do mesmo ponto quando a mesa é redesenhada.
(function(){
  const css = `
.pmFx.neve{background:radial-gradient(ellipse 120% 60% at 50% 115%,#cfe6ff22,transparent 60%),radial-gradient(ellipse at 50% 35%,#1c2e4a 0%,#0e1a2c 55%,#060b14 100%)}
.pmFx.neve.ouro{background:radial-gradient(ellipse 120% 60% at 50% 115%,#ffe8a033,transparent 60%),radial-gradient(ellipse at 50% 35%,#2e2414 0%,#1a140a 55%,#0a0805 100%)}
.pmFx.neve .aurora{position:absolute;left:-20%;right:-20%;top:-10%;height:55%;opacity:.35;filter:blur(26px);
   background:linear-gradient(100deg,transparent 10%,#5affc844 30%,#5ab8ff55 50%,#b88aff33 70%,transparent 90%);animation:pmAurora 18s ease-in-out infinite;animation-delay:var(--f18)}
.pmFx.neve.ouro .aurora{background:linear-gradient(100deg,transparent 10%,#ffe08a44 30%,#ffb84a55 50%,#fff2c033 70%,transparent 90%)}
@keyframes pmAurora{0%,100%{transform:translateX(-6%) skewX(-8deg)}50%{transform:translateX(6%) skewX(8deg);opacity:.5}}
.pmFx.neve .monte{position:absolute;left:-5%;right:-5%;bottom:-6%;height:22%;background:radial-gradient(ellipse 30% 70% at 20% 100%,#dfeeff 0,#9cb8d8 60%,transparent 62%),radial-gradient(ellipse 34% 80% at 65% 100%,#e8f2ff 0,#a8c2e0 60%,transparent 62%),radial-gradient(ellipse 26% 60% at 95% 100%,#dfeeff 0,#9cb8d8 60%,transparent 62%);opacity:.22}
.pmFx.neve.ouro .monte{opacity:.18;filter:sepia(1) saturate(2.2) hue-rotate(-10deg)}
.pmFx.neve .estrela{position:absolute;left:50%;top:50%;width:min(36%,260px);aspect-ratio:1;transform:translate(-50%,-50%);opacity:.32;animation:pmEstrela 8s ease-in-out infinite;animation-delay:var(--f8)}
@keyframes pmEstrela{50%{opacity:.55;filter:drop-shadow(0 0 12px #bfe0ff)}}
.pmFx.neve.ouro .estrela{animation-name:pmEstrelaOuro}
@keyframes pmEstrelaOuro{50%{opacity:.6;filter:drop-shadow(0 0 14px #ffd070)}}
.pmFx.neve .estrela svg{width:100%;height:100%;animation:pmGiraEstrela 200s linear infinite;animation-delay:var(--f200)}
@keyframes pmGiraEstrela{to{transform:rotate(360deg)}}
.pmFx.neve .f{position:absolute;top:-24px;animation:pmCai var(--d) linear infinite;animation-delay:var(--a)}
.pmFx.neve .f svg{display:block;width:100%;height:100%;animation:pmBalanca var(--b) ease-in-out infinite alternate;animation-delay:var(--a)}
@keyframes pmCai{0%{transform:translateY(0);opacity:0}6%{opacity:var(--o)}92%{opacity:var(--o)}100%{transform:translateY(calc(100vh + 30px));opacity:0}}
@keyframes pmBalanca{from{transform:translateX(calc(var(--x) * -1)) rotate(-40deg)}to{transform:translateX(var(--x)) rotate(40deg)}}
.pmFx.neve .p{position:absolute;top:-6px;border-radius:50%;background:#fff;animation:pmCai var(--d) linear infinite;animation-delay:var(--a)}
.pmFx.neve.ouro .p{background:#ffe8a0;box-shadow:0 0 4px #ffd060}
.pmFx.neve .vinheta{position:absolute;inset:0;box-shadow:inset 0 0 80px 20px #000b}
/* Krampus: campo do chefe na fase 2 */
.pmFx.krampus{background:radial-gradient(ellipse 120% 60% at 50% 115%,#ff3a0a44,transparent 60%),radial-gradient(ellipse at 50% 40%,#3a0a0c 0%,#1a0406 55%,#070102 100%)}
.pmFx.krampus .selo{position:absolute;left:50%;top:50%;width:min(40%,280px);aspect-ratio:1;transform:translate(-50%,-50%);opacity:.38;animation:pmKrSelo 2.4s ease-in-out infinite;animation-delay:var(--f24)}
@keyframes pmKrSelo{0%,100%{opacity:.3;filter:drop-shadow(0 0 4px #ff2a0a)}50%{opacity:.6;filter:drop-shadow(0 0 18px #ff2a0a)}}
.pmFx.krampus .corrente{position:absolute;top:-4%;width:16px;height:46%;opacity:.4;background:repeating-linear-gradient(180deg,transparent 0 6px,#5a524c 6px 10px,transparent 10px 18px),repeating-linear-gradient(180deg,#3a3430 0 3px,transparent 3px 18px);
   transform-origin:50% 0;animation:pmBalancaCorrente 6s ease-in-out infinite alternate;animation-delay:var(--a)}
@keyframes pmBalancaCorrente{from{transform:rotate(-4deg)}to{transform:rotate(4deg)}}
.pmFx.krampus .b{position:absolute;bottom:-8px;border-radius:50%;background:radial-gradient(circle,#fff0b0 0%,#ff9a3a 40%,#ff2a0a 70%,transparent 72%);
   box-shadow:0 0 6px 1px #ff4a1a;animation:pmKrSobe var(--d) linear infinite;animation-delay:var(--a)}
@keyframes pmKrSobe{0%{transform:translate(0,0);opacity:0}8%{opacity:1}100%{transform:translate(var(--x),-110vh);opacity:0}}
.pmFx.krampus .vinheta{position:absolute;inset:0;box-shadow:inset 0 0 90px 26px #000d}
`;
  const st = document.createElement('style'); st.textContent = css; document.head.appendChild(st);
  // floco de neve de seis braços (cor pelo stroke)
  const floco = cor => `<svg viewBox="-12 -12 24 24"><g stroke="${cor}" stroke-width="1.4" stroke-linecap="round" fill="none">${[0,60,120].map(r=>
      `<g transform="rotate(${r})"><path d="M0 -10 V10"/><path d="M0 -6 l-3 -3 M0 -6 l3 -3 M0 6 l-3 3 M0 6 l3 3"/></g>`).join('')}</g></svg>`;
  const estrela = cor => `<svg viewBox="0 0 200 200"><g fill="none" stroke="${cor}" stroke-width="1.6"><circle cx="100" cy="100" r="92"/><circle cx="100" cy="100" r="84" stroke-width=".7"/>
      ${[0,30,60,90,120,150].map(r=>`<g transform="rotate(${r} 100 100)"><path d="M100 22 V178"/><path d="M100 48 l-12 -12 M100 48 l12 -12 M100 152 l-12 12 M100 152 l12 12 M100 74 l-8 -8 M100 74 l8 -8 M100 126 l-8 8 M100 126 l8 8"/></g>`).join('')}
      <circle cx="100" cy="100" r="16"/></g><text x="100" y="108" text-anchor="middle" font-family="Metamorphous,serif" font-size="22" fill="${cor}">M</text></svg>`;
  let semente = 23; const r = () => (semente = (semente * 9301 + 49297) % 233280) / 233280;
  const flocos = Array.from({length: 26}, () => ({l: r()*100, t: 9 + r()*14, d: 12 + r()*14, b: 2.5 + r()*3, x: 6 + r()*22, o: .45 + r()*.5, a: r()*26}));
  const pontos = Array.from({length: 40}, () => ({l: r()*100, t: 1.5 + r()*2.5, d: 8 + r()*10, o: .3 + r()*.5, a: r()*18}));
  const fase = (dur) => `-${((performance.now() / 1000) % dur).toFixed(2)}s`;
  const montar = (ouro) => {
    const agora = performance.now() / 1000, cor = ouro ? '#ffe08a' : '#e8f4ff';
    const vars = `--f18:${fase(18)};--f8:${fase(8)};--f200:${fase(200)}`;
    return `<div class="pmFx neve${ouro ? ' ouro' : ''}" style="${vars}"><div class="aurora"></div><div class="estrela">${estrela(ouro ? '#ffd070' : '#bfe0ff')}</div><div class="monte"></div>
      ${pontos.map(p => `<i class="p" style="left:${p.l.toFixed(1)}%;width:${p.t.toFixed(1)}px;height:${p.t.toFixed(1)}px;--d:${p.d.toFixed(1)}s;--o:${p.o.toFixed(2)};--a:-${((agora + p.a) % p.d).toFixed(2)}s"></i>`).join('')}
      ${flocos.map(f => `<i class="f" style="left:${f.l.toFixed(1)}%;width:${f.t.toFixed(0)}px;height:${f.t.toFixed(0)}px;--d:${f.d.toFixed(1)}s;--b:${f.b.toFixed(1)}s;--x:${f.x.toFixed(0)}px;--o:${f.o.toFixed(2)};--a:-${((agora + f.a) % f.d).toFixed(2)}s">${floco(cor)}</i>`).join('')}
      <div class="vinheta"></div></div>`;
  };
  const seloKrampus = `<svg viewBox="0 0 200 200"><g fill="none" stroke="#ff4a2a" stroke-width="2"><circle cx="100" cy="100" r="90"/><circle cx="100" cy="100" r="82" stroke-width=".8"/>
      <path d="M62 120 C40 90 42 52 62 30 C58 60 70 82 88 92"/><path d="M138 120 C160 90 158 52 138 30 C142 60 130 82 112 92"/>
      <path d="M100 150 L80 110 L100 96 L120 110 Z"/><circle cx="90" cy="112" r="3" fill="#ff4a2a"/><circle cx="110" cy="112" r="3" fill="#ff4a2a"/>
      <path d="M40 100 H24 M176 100 H160 M100 24 V14 M100 186 V176"/></g></svg>`;
  const montarKrampus = () => {
    const agora = performance.now() / 1000;
    const brasas = flocos.map((f, i) => ({l: f.l, t: 1.5 + (i % 5) * .7, d: 6 + (f.d % 8), x: (f.x - 14) * 2, a: f.a}));
    return `<div class="pmFx krampus" style="--f24:${fase(2.4)}"><div class="selo">${seloKrampus}</div>
      ${[8, 27, 73, 92].map((l, i) => `<i class="corrente" style="left:${l}%;--a:-${((agora + i * 1.7) % 6).toFixed(2)}s"></i>`).join('')}
      ${brasas.map(b => `<i class="b" style="left:${b.l.toFixed(1)}%;width:${b.t.toFixed(1)}px;height:${b.t.toFixed(1)}px;--d:${b.d.toFixed(1)}s;--x:${b.x.toFixed(0)}px;--a:-${((agora + b.a) % b.d).toFixed(2)}s"></i>`).join('')}
      <div class="vinheta"></div></div>`;
  };
  window.playmatAnimado = Object.assign(window.playmatAnimado || {}, {
    neve: {nome: 'Noite de Neve', bg: 'radial-gradient(ellipse at 50% 35%,#1c2e4a 0%,#0e1a2c 55%,#060b14 100%)', html: () => montar(false)},
    krampus: {nome: 'Krampus', bg: 'radial-gradient(ellipse at 50% 40%,#3a0a0c 0%,#1a0406 55%,#070102 100%)', html: montarKrampus},
    neveOuro: {nome: 'Neve dourada', bg: 'radial-gradient(ellipse at 50% 35%,#2e2414 0%,#1a140a 55%,#0a0805 100%)', html: () => montar(true)}
  });
})();
