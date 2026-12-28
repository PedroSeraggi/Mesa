// Playmat animado "Brasas de Akros" (prêmio do nível 10). As peças ficam em web/playmats/brasas/:
//   rocha (lava apagada), lava (só as rachaduras acesas, transparente, no mesmo enquadramento da rocha), halo (o brilho da lava, borrado),
//   selo, fumaca, faiscas (8 brasas em fila, células de 96px), moldura (288px, cantos de 72) e as prévias do Perfil.
// Só se mexem opacidade e transform, que a placa de vídeo faz sozinha: nada de filtro ou mistura de cores animada por cima da mesa.
// As animações usam atraso negativo baseado no relógio, então continuam do mesmo ponto quando a mesa é redesenhada.
(function(){
  const A = 'playmats/brasas/';
  const css = `
.pmFx{position:absolute;inset:0;overflow:hidden;pointer-events:none;z-index:0;border-radius:inherit}
.pmFx.brasas{--mo:18px;--k:.85;container-type:size;background:#140a07}
#mesa.m3d .pmFx.brasas{--mo:36px;--k:1.8}
.pmFx.brasas>div{position:absolute}
/* rocha, lava e halo usam a mesma caixa (um pouco maior que a área, para a moldura da imagem ficar de fora) e por isso sempre se encaixam */
.pmFx.brasas .rocha,.pmFx.brasas .lava,.pmFx.brasas .halo{inset:-6%;background:center/cover no-repeat}
.pmFx.brasas .rocha{background-image:url('${A}rocha.webp')}
.pmFx.brasas .lava{background-image:url('${A}lava.webp')}
.pmFx.brasas .halo{background-image:url('${A}halo.webp');animation:pmHalo 5.5s ease-in-out infinite;animation-delay:var(--f55)}
.pmFx.brasas .lava.a{animation:pmRespira 5.5s ease-in-out infinite;animation-delay:var(--f55)}
@keyframes pmRespira{0%,100%{opacity:.5}45%{opacity:.95}62%{opacity:.78}}
@keyframes pmHalo{0%,100%{opacity:.25}45%{opacity:.8}62%{opacity:.55}}
/* a luz que corre pelas rachaduras: uma janela de bordas suaves anda para a direita e a lava dentro dela anda o mesmo tanto para a esquerda, então só a luz sai do lugar */
.pmFx.brasas .corre{inset:-6% auto -6% -6%;width:44.8%;overflow:hidden;-webkit-mask-image:linear-gradient(90deg,#0000,#000 45%,#000 55%,#0000);mask-image:linear-gradient(90deg,#0000,#000 45%,#000 55%,#0000);animation:pmCorre 9s linear infinite;animation-delay:var(--f90)}
.pmFx.brasas .corre i{position:absolute;top:0;bottom:0;left:0;width:250%;background:url('${A}lava.webp') center/cover no-repeat;animation:pmCorreDentro 9s linear infinite;animation-delay:var(--f90)}
@keyframes pmCorre{from{transform:translateX(-100%)}to{transform:translateX(250%)}}
@keyframes pmCorreDentro{from{transform:translateX(40%)}to{transform:translateX(-100%)}}
.pmFx.brasas .calor{left:-10%;right:-10%;bottom:-32%;height:70%;transform-origin:50% 100%;background:radial-gradient(ellipse at 50% 100%,#ff7a2a5c,#ff3a0a1f 45%,transparent 70%);animation:pmCalor 3.2s ease-in-out infinite;animation-delay:var(--f32)}
.pmFx.brasas .calor.b{left:8%;right:-26%;animation-duration:4.7s;animation-delay:var(--f47)}
@keyframes pmCalor{0%,100%{opacity:.9;transform:none}50%{opacity:.5;transform:translateX(3%) scaleY(1.12)}}
.pmFx.brasas .fumaca{left:0;width:90%;height:90%;background:url('${A}fumaca.webp') center/100% 100% no-repeat;animation:pmFumaca 38s linear infinite}
.pmFx.brasas .fumaca.a{top:-18%;opacity:.55;animation-delay:var(--f38)}
.pmFx.brasas .fumaca.b{top:30%;opacity:.4;animation-name:pmFumacaB;animation-duration:52s;animation-delay:var(--f52)}
@keyframes pmFumaca{from{transform:translateX(-105%)}to{transform:translateX(115%)}}
@keyframes pmFumacaB{from{transform:translateX(-105%) scaleX(-1)}to{transform:translateX(115%) scaleX(-1)}}
/* o selo gira para um lado, as runas para o outro e o M fica parado */
.pmFx.brasas .selo{left:50%;top:50%;width:min(46cqw,72cqh,460px);aspect-ratio:1;transform:translate(-50%,-50%);animation:pmSelo 7s ease-in-out infinite;animation-delay:var(--f70)}
.pmFx.brasas .selo>*{position:absolute;inset:0;width:100%;height:100%}
.pmFx.brasas .selo i{background:url('${A}selo.webp') center/100% 100%;animation:pmGira 160s linear infinite;animation-delay:var(--f160)}
.pmFx.brasas .selo .runas{animation:pmGira 240s linear infinite reverse;animation-delay:var(--f240)}
@keyframes pmSelo{0%,100%{opacity:.5}50%{opacity:.85}}
@keyframes pmGira{to{transform:rotate(360deg)}}
.pmFx.brasas .b,.pmFx.brasas .fa{position:absolute;width:calc(var(--t)*var(--k));height:calc(var(--t)*var(--k));background:url('${A}faiscas.webp') calc(var(--n)*100%/7) 0/800% 100%}
.pmFx.brasas .b{top:100%;animation:pmSobe var(--d) linear infinite;animation-delay:var(--a)}
@keyframes pmSobe{0%{transform:translate(0,0) rotate(0);opacity:0}8%{opacity:1}30%{opacity:.65}50%{transform:translate(var(--x),-58cqh) rotate(calc(var(--r)*.5));opacity:1}70%{opacity:.6}88%{opacity:.8}100%{transform:translate(calc(var(--x)*-.6),-116cqh) rotate(var(--r));opacity:0}}
.pmFx.brasas .fa{opacity:0;animation:pmFaisca var(--d) ease-out infinite;animation-delay:var(--a)}
@keyframes pmFaisca{0%,86%{opacity:0;transform:translate(0,0) rotate(var(--r)) scale(.5)}88%{opacity:1}100%{opacity:0;transform:translate(var(--x),-26cqh) rotate(var(--r)) scale(1)}}
.pmFx.brasas .veu{inset:0;box-shadow:inset 0 0 calc(var(--mo)*4) var(--mo) #0009}
#mesa.m3d .pmFx.brasas .veu,html.modoLimpo .pmFx.brasas .veu{background:#0b07052e}
.pmFx.brasas .moldura{inset:0;border:calc(var(--mo)*2) solid transparent;border-image:url('${A}moldura.webp') 72 round}
`;
  const st = document.createElement('style'); st.textContent = css; document.head.appendChild(st);
  // o que é desenhado por código no selo: o anel de runas e o M da Mesa
  const runas = 'ᚠᚢᚦᚨᚱᚲᚷᚹᚺᚾᛁᛃᛇᛈᛉᛊᛏᛒᛖᛗᛚᛜᛞᛟ';
  const LETRAS = `<svg class="runas" viewBox="0 0 200 200"><defs><path id="pmCirc" d="M100 100 m-61.5 0 a61.5 61.5 0 1 1 123 0 a61.5 61.5 0 1 1 -123 0"/></defs>
    <text font-family="serif" font-size="10.5" fill="#ffb050"><textPath href="#pmCirc" textLength="384" lengthAdjust="spacing">${runas}${runas}</textPath></text></svg>
    <svg viewBox="0 0 200 200"><defs><linearGradient id="pmSeloG" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffd070"/><stop offset="1" stop-color="#ff5a10"/></linearGradient></defs>
    <text x="100" y="112.5" text-anchor="middle" font-family="Metamorphous,serif" font-size="36" fill="url(#pmSeloG)">M</text></svg>`;
  // brasas e faíscas: sempre as mesmas posições (sorteio fixo), para não "pular" ao redesenhar. --n = qual das 8 figuras
  let semente = 11; const r = () => (semente = (semente * 9301 + 49297) % 233280) / 233280;
  const FIG = [0,1,2,4,5,6];
  const brasas = Array.from({length: 26}, (_, i) => { const t = i % 6 === 0 ? 15 + r()*8 : 5 + r()*7, d = 9 + r()*10; return {n: FIG[i % 6], l: 2 + r()*95, t, d, x: (r()-.5)*90, g: (r()-.5)*500, a: r()*d}; });
  const faiscas = Array.from({length: 7}, (_, i) => ({n: i % 2 ? 3 : 7, l: 8 + r()*84, b: 8 + r()*50, t: 20 + r()*16, d: 5 + r()*7, x: (r()-.5)*70, g: 180 + (r()-.5)*40, a: r()*8}));
  const fase = (dur) => `-${((performance.now() / 1000) % dur).toFixed(2)}s`;
  const montar = (comLava) => {
        const agora = performance.now() / 1000, px = v => v.toFixed(1) + 'px';
        const vars = `--f55:${fase(5.5)};--f90:${fase(9)};--f32:${fase(3.2)};--f47:${fase(4.7)};--f38:${fase(38)};--f52:${fase(52)};--f70:${fase(7)};--f160:${fase(160)};--f240:${fase(240)}`;
        return `<div class="pmFx brasas" style="${vars}"><div class="rocha"></div>
          ${comLava ? '<div class="halo"></div><div class="lava a"></div><div class="corre"><i></i></div>' : ''}<div class="calor"></div><div class="calor b"></div>
          <div class="selo"><i></i>${LETRAS}</div><div class="fumaca a"></div><div class="fumaca b"></div><div class="veu"></div>
          ${brasas.map(b => `<i class="b" style="--n:${b.n};left:${b.l.toFixed(1)}%;--t:${px(b.t)};--d:${b.d.toFixed(1)}s;--x:${b.x.toFixed(0)}px;--r:${b.g.toFixed(0)}deg;--a:-${((agora + b.a) % b.d).toFixed(2)}s"></i>`).join('')}
          ${faiscas.map(f => `<i class="fa" style="--n:${f.n};left:${f.l.toFixed(0)}%;bottom:${f.b.toFixed(0)}%;--t:${px(f.t)};--d:${f.d.toFixed(1)}s;--x:${f.x.toFixed(0)}px;--r:${f.g.toFixed(0)}deg;--a:-${((agora + f.a) % f.d).toFixed(2)}s"></i>`).join('')}
          <div class="moldura"></div></div>`;
  };
  const BG = n => `url('${A}${n}.webp') center/cover,#140a07`;
  window.playmatAnimado = {
    brasas: {nome: 'Brasas de Akros', bg: BG('previa'), html: () => montar(true)},                 // com a lava acesa
    brasasCalmas: {nome: 'Brasas de Akros (sem raios)', bg: BG('previa-calmas'), html: () => montar(false)}
  };
})();
