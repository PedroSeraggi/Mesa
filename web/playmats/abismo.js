// Playmat animado "O Abismo" (prêmio do nível 60), no mesmo formato dos outros: playmatAnimado.abismo.html()
(function(){
  const {tentaculo, desenhos, TAU} = Tentaculos, BG = 'radial-gradient(ellipse at 50% 45%,#22103a 0%,#10071d 55%,#05020a 100%)', fase = d=>`-${((performance.now()/1000)%d).toFixed(2)}s`;
  const st = document.createElement('style'); st.textContent = `
.pmFx.abismo{position:absolute;inset:0;overflow:hidden;pointer-events:none;z-index:0;border-radius:inherit;background:radial-gradient(ellipse 90% 60% at 50% 118%,#a24bff2e,transparent 65%),${BG}}
.pmFx.abismo .nev{position:absolute;width:75%;height:60%;border-radius:50%;filter:blur(26px);animation:pmNevoa 46s linear infinite}
.pmFx.abismo .nev.a{top:4%;background:radial-gradient(ellipse,#6a2ab03d,transparent 70%);animation-delay:var(--f46)}.pmFx.abismo .nev.b{top:42%;background:radial-gradient(ellipse,#2c5a8a30,transparent 70%);animation-duration:63s;animation-delay:var(--f63)}
@keyframes pmNevoa{from{left:-80%}to{left:110%}}
.pmFx.abismo canvas{position:absolute;inset:0;width:100%;height:100%}
.pmFx.abismo .vin{position:absolute;inset:0;box-shadow:inset 0 0 90px 24px #000c}`; document.head.appendChild(st);
  const P = Array.from({length:34},(_,i)=>{ const r = k=>{ const v = Math.sin((i+1)*k)*43758.5; return v-Math.floor(v); }; return {x:r(12.9), v:.035+r(7.7)*.05, t:.8+r(3.3)*1.7, f:r(5.1), b:r(9.9)}; });
  desenhos.pmAbismo = (g,w,h,t)=>{ const u = Math.min(w,h*1.8)/100, cx = w/2, cy = h/2, R = Math.min(h*.36,w*.19);
    // o poço no meio: um eclipse apagado, com o selo girando devagar
    g.save(); g.translate(cx,cy); let l = g.createRadialGradient(0,0,R*.4,0,0,R*1.5); l.addColorStop(0,'#04010a'); l.addColorStop(.42,'#0a0316'); l.addColorStop(.50,'#a564f2'); l.addColorStop(.56,'#5a24a066'); l.addColorStop(1,'#5a24a000'); g.globalAlpha = .55+.12*Math.sin(t*.8); g.fillStyle = l; g.beginPath(); g.arc(0,0,R*1.5,0,TAU); g.fill();
    g.globalAlpha = .34; g.strokeStyle = '#c9a0ff'; g.lineWidth = Math.max(1,u*.13); g.rotate(t*.03); [1.12,1.2].forEach(q=>{ g.beginPath(); g.arc(0,0,R*q,0,TAU); g.stroke(); }); g.beginPath(); for (let i=0;i<48;i++){ const a = i/48*TAU, q = i%4 ? 1.16 : 1.28; g.moveTo(Math.cos(a)*R*1.12,Math.sin(a)*R*1.12); g.lineTo(Math.cos(a)*R*q,Math.sin(a)*R*q); } g.stroke(); g.beginPath(); for (let i=0;i<=7;i++){ const a = i*3/7*TAU; g[i?'lineTo':'moveTo'](Math.cos(a)*R*1.1,Math.sin(a)*R*1.1); } g.globalAlpha = .13; g.stroke(); g.restore();
    // tentáculos na sombra, saindo dos cantos: o meio fica livre para as cartas
    g.globalAlpha = .78; [[-.02,1.06,-1.0,1,2.6,30],[.13,1.08,-1.35,-1,2.2,20],[1.02,1.06,-2.14,-1,-2.6,30],[.87,1.08,-1.8,1,-2.2,20],[-.02,-.06,.75,-1,-2.4,22],[1.02,-.06,2.4,1,2.4,22]].forEach(([x,y,a,s,e,len],i)=>tentaculo(g,{x:x*w,y:y*h,ang:a,dobra:s*.35,enrola:e,len:len*u*1.05,w:(i<4?2.7:2.0)*u,t,fase:i*1.7,vel:.42,onda:.42,n:52,pal:'sombra'})); g.globalAlpha = 1;
    P.forEach(p=>{ const k = (t*p.v+p.f)%1, x = (p.x+.02*Math.sin(t*.6+p.b*9))*w, y = h*(1.04-k*1.1), r = p.t*u*.22, al = Math.sin(k*Math.PI)*.75; l = g.createRadialGradient(x,y,0,x,y,r*3); l.addColorStop(0,`rgba(240,215,255,${al})`); l.addColorStop(.3,`rgba(170,90,255,${al*.6})`); l.addColorStop(1,'rgba(120,40,220,0)'); g.fillStyle = l; g.fillRect(x-r*3,y-r*3,r*6,r*6); }); };
  desenhos.pmAbismo.lento = true; desenhos.pmAbismo.nitidez = .7;
  window.playmatAnimado = Object.assign(window.playmatAnimado || {}, {abismo:{nome:'O Abismo', bg:BG, html:()=>`<div class="pmFx abismo" style="--f46:${fase(46)};--f63:${fase(63)}"><div class="nev a"></div><div class="nev b"></div><canvas class="abVivo" data-k="pmAbismo"></canvas><div class="vin"></div></div>`}});
})();
