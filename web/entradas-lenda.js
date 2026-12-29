// A entrada de Lenda (comandante no nível 50): a tinta se abre, fios de ouro trançam a moldura em volta da carta e ela cai pronta na mesa.
// d = (abertura 0..1, raio do anel, some 0..1, força), e = (meia largura e meia altura da carta, clarão, 1 = vitória)
(function(){
  const {ent, sai3, suave, lim} = Entradas.ferramentas, PI = Math.PI, TAU = PI*2, sin = Math.sin, cos = Math.cos, {luz:brilho} = Cores;
  let mold = null; const moldura = ()=>{ if (!mold){ mold = new Image(); mold.src = MolduraCmd.url(50); } return mold.complete && mold.naturalWidth ? mold : null; };
  // um fio de ouro: contorno escuro, corpo e brilho
  function fio(g, pts, w, al){ if (pts.length < 2 || al <= .01) return; g.save(); g.globalAlpha *= al; for (const [l,c] of [[w*2.300,'#0b0603'],[w,'#c98f32'],[w*.42,'#fff0b8']]){ g.beginPath(); pts.forEach((p,i)=>g[i ? 'lineTo' : 'moveTo'](p[0],p[1])); g.lineWidth = l; g.strokeStyle = c; g.stroke(); } g.restore(); }
  // o caminho em volta da carta, começando embaixo no meio: u de 0 a 1, lado -1 ou 1, d = distância da borda
  const volta = (u,lado,w,h,d)=>{ const W = w/2+d, H = h/2+d, P = W+2*H+W, s = u*P; return s < W ? [lado*s,H] : s < W+2*H ? [lado*W,H-(s-W)] : [lado*(W-(s-W-2*H)),-H]; };
  Entradas.TIPOS.lenda = {cor:'#ffd98a', c1:'#fff2c4', c2:'#a8691c', sons:[['exilar-W',.65,.03],['limpar-W',.35,.55]], frag:`void main(){ vec2 p=(gl_FragCoord.xy-c)/R; float r=length(p),a=atan(p.y,p.x); vec2 k=vec2(cos(a),sin(a)); vec3 L=vec3(0.);
 // a mancha de nanquim, com cerdas na borda
 float cer=n(k*7.+3.)*.42+n(k*23.+9.)*.36+n(k*61.+vec2(r*3.,2.))*.22; float R1=(.62+.62*cer)*d.x; float den=tx(R1+.02,R1-.05,r); float seco=tx(.30,.62,n(k*46.+vec2(r*9.,5.))); den*=mix(1.,seco,tx(R1*.62,R1,r)*.85); vec3 col=mix(vec3(.020,.013,.008),vec3(.115,.066,.026),fb(p*3.+t*.06)*tx(.1,.95,r));
 float vei=fb(vec2(a*3.,r*4.-t*.35)); col+=vec3(.42,.25,.07)*pow(vei,3.)*tx(.2,.8,r)*.8; float al=den*.96;
 // raios secos de ouro atrás de tudo
 float q=a/6.28318*22.+.6*sin(floor(a/6.28318*22.)*7.); float ra=abs(fract(q)-.5)*2.; float len=(.95+.55*h(vec2(floor(q),3.)))*d.x; float rio=tx(.62,.98,1.-ra+.30*n(vec2(r*22.,floor(q))))*tx(len,len*.55,r)*tx(.42,.62,r); col=mix(col,mix(vec3(.62,.37,.09),vec3(1.,.86,.50),tx(1.1,.45,r)),rio*.85); al=max(al,rio*.80*d.x);
 L+=vec3(1.,.70,.28)*exp(-abs(r-.62)*3.)*.24*d.x+vec3(1.,.88,.6)*e.z*exp(-r*1.4)*.55; al*=d.w; L*=d.w; o=vec4(col*al+L*(1.-al),clamp(al+L.r*.35*(1.-al),0.,1.)); }`,
    carta:k=>({op:Math.min(1,k.nas*4), esc:1.140-.140*sai3(k.nas), luz:.25+.75*sai3(k.nas)+.7*Math.exp(-Math.abs(k.t-1.62)*8)}),
    pinta(k){ const g = k.b, tece = suave(ent(k.t,.55,1.55)), pronta = ent(k.t,1.42,1.66), w = k.cw, h = k.ch, s = Math.max(.02,k.esc*(1.140-.140*sai3(k.nas))); const vai = k.t < k.imp+.02 ? 1 : 0;
      // quatro fios chegam das bordas da tela e viram a trança
      if (k.t > .12 && pronta < 1){ [[-1,0],[1,0],[-1,PI],[1,PI]].forEach(([l,f],i)=>{ const pts = [], c = suave(ent(k.t,.12+i*.05,.72+i*.05)), x0 = k.cx+l*k.W*(.42+.12*k.sorte(i)), y0 = k.H*(i < 2 ? 1.06 : -.06), al = 1-ent(k.t,.95,1.4); if (al > 0) for (let j=0;j<=26;j++){ const u = j/26*c, a = [x0,y0], b = [k.cx+l*k.cw*1.1,k.cy+(i < 2 ? 1 : -1)*h*.9], z = [k.cx,k.cy+h*.5+h*.03], v = 1-u; pts.push([v*v*a[0]+2*v*u*b[0]+u*u*z[0]+sin(u*9+k.t*5+f)*h*.012, v*v*a[1]+2*v*u*b[1]+u*u*z[1]+cos(u*8+k.t*4+f)*h*.012]); } fio(g,pts,h*.0085,al); }); }
      if (tece > 0 && vai){ g.save(); g.translate(k.x,k.y); g.scale(s,s); const cai = k.cai ? -4*sin(k.cai*PI) : 0; g.rotate(cai*PI/180);
        if (pronta < 1) for (const l of [-1,1]) for (const f of [0,PI]){ const pts = [], n = 90; for (let j=0;j<=n*tece;j++){ const u = j/n, p = volta(u,l,w,h,w*.036), q = volta(Math.min(1,u+.004),l,w,h,w*.036), dx = q[0]-p[0], dy = q[1]-p[1], m = Math.hypot(dx,dy) || 1, o = sin(u*TAU*6+f)*w*.026; pts.push([p[0]-dy/m*o,p[1]+dx/m*o]); } fio(g,pts,w*.012,1-pronta); }
        const im = moldura(); if (im && pronta > 0){ g.globalAlpha = pronta; g.drawImage(im,-w*.660,-h*.6143,w*1.320,h*1.2286); if (pronta < 1 || k.t < 2){ g.globalCompositeOperation = 'lighter'; g.globalAlpha = .7*Math.exp(-Math.abs(k.t-1.62)*7); g.drawImage(im,-w*.660,-h*.6143,w*1.320,h*1.2286); g.globalCompositeOperation = 'source-over'; } g.globalAlpha = 1; }
        g.restore();
        // a ponta de cada fio brilha enquanto tece
        if (tece < 1){ g.globalCompositeOperation = 'lighter'; for (const l of [-1,1]){ const p = volta(tece,l,w*s,h*s,w*.04); brilho(g,k.x+p[0],k.y+p[1],h*.085,['#fffdf0','#ffd070aa','#ffb03000'],.95); } g.globalCompositeOperation = 'source-over'; } }
      // aparas de ouro que se soltam quando a moldura fecha
      g.globalCompositeOperation = 'lighter'; for (let i=0;i<46;i++){ const z = k.t-1.52-k.sorte(i+4)*.12, vd = .7+.8*k.sorte(i+9); if (z < 0 || z > vd) continue; const u = z/vd, a = k.sorte(i+17)*TAU, v = h*(.55+.75*k.sorte(i+25))*(1-Math.exp(-z*3)); brilho(g,k.cx+cos(a)*(w*.55+v*.8),k.cy+sin(a)*(h*.52+v*.55)+h*.30*z*z,h*(.008+.014*k.sorte(i+31)),['#fffbe0','#ffce6aaa','#ff9a2000'],(1-u)*k.sai); } g.globalCompositeOperation = 'source-over'; },
    bate({g,x,y,S,d,sorte}){ const u = lim(d/.6); if (u >= 1) return; for (let i=0;i<16;i++){ const q = i/16*TAU+sorte(i)*.3, r1 = S*(.55+1.5*sai3(u)), r0 = r1-S*(.75*(1-u))*(.6+.6*sorte(i+5)); fio(g,[[x+cos(q)*r0,y+sin(q)*r0*.8],[x+cos(q+.03)*r1,y+sin(q+.03)*r1*.8]],S*.035*(1-u*.6),1-u); } g.save(); g.globalCompositeOperation = 'lighter'; brilho(g,x,y,S*(1.1+.9*u),['#fff6d8','#ffc85c88','#ffa02000'],(1-u)*.9); g.restore(); }};
  moldura();
})();
