// Efeitos de magia desenhados em código (sem vídeos). Uso:
//   Efeitos.lancar({de:{x,y}, para:{x,y}, cor:'W'|'U'|'B'|'R'|'G'|'C', acao:'destruir'|'exilar'|'anular', alvo: elementoDaCarta})
// Devolve uma Promise que resolve quando a animação termina.
const Efeitos = (()=>{
  const PALETA = {
    W:{nucleo:'#fffdf0', halo:'#ffe08a', part:['#fff6c8','#ffd75e','#ffffff'], brilho:'#ffcf4a'},
    U:{nucleo:'#e8fbff', halo:'#3fa9ff', part:['#9fe3ff','#4fb6ff','#d8f6ff'], brilho:'#2d8cff'},
    B:{nucleo:'#f0d8ff', halo:'#7a2bd1', part:['#3a0f5c','#8f45e8','#1a0626'], brilho:'#9b4dff'},
    R:{nucleo:'#fff1c2', halo:'#ff4a12', part:['#ff8a1f','#ffcf3a','#d61f0a'], brilho:'#ff3a00'},
    G:{nucleo:'#f2ffd8', halo:'#3fd14a', part:['#7dff6a','#2e9e33','#c9ff8a'], brilho:'#2fe04a'},
    C:{nucleo:'#ffffff', halo:'#b8c4d0', part:['#e6ecf2','#9aa6b2','#ffffff'], brilho:'#c9d6e2'},
    M:{nucleo:'#fff6d8', halo:'#e8b84a', part:['#ffe08a','#d4a032','#fff4c8'], brilho:'#ffc94a'},   // multicolorida: dourado
  };
  let cv, ctx, parts = [], ativos = [], rodando = false;
  function tela(){
    if (cv) return;
    cv = document.createElement('canvas');
    cv.style.cssText = 'position:fixed;inset:0;pointer-events:none;z-index:9000';
    document.body.appendChild(cv); ctx = cv.getContext('2d');
    const aj = ()=>{ const d = devicePixelRatio||1; cv.width = innerWidth*d; cv.height = innerHeight*d; ctx.setTransform(d,0,0,d,0,0); };
    aj(); addEventListener('resize', aj);
  }
  const rnd = (a,b)=>a+Math.random()*(b-a), pick = a=>a[Math.floor(Math.random()*a.length)];
  function particula(o){ parts.push(Object.assign({vx:0,vy:0,g:0,atr:.96,vida:1,max:1,tam:3,cor:'#fff',forma:'bola',rot:0,vr:0}, o)); }

  function brilho(x,y,r,cor,a){
    const g = ctx.createRadialGradient(x,y,0,x,y,r);
    g.addColorStop(0, cor); g.addColorStop(1, 'transparent');
    ctx.globalAlpha = a; ctx.fillStyle = g; ctx.beginPath(); ctx.arc(x,y,r,0,7); ctx.fill();
  }
  function raio(x1,y1,x2,y2,cor,larg,desvio){
    ctx.strokeStyle = cor; ctx.lineWidth = larg; ctx.beginPath(); ctx.moveTo(x1,y1);
    const n = 6; for (let k=1;k<n;k++){ const t=k/n; ctx.lineTo(x1+(x2-x1)*t+rnd(-desvio,desvio), y1+(y2-y1)*t+rnd(-desvio,desvio)); }
    ctx.lineTo(x2,y2); ctx.stroke();
  }

  function quadro(){
    ctx.clearRect(0,0,cv.width,cv.height);
    ctx.globalCompositeOperation = 'lighter';
    const agora = performance.now();
    ativos = ativos.filter(a=>a.passo(agora)!==false);
    // partículas
    parts = parts.filter(p=>{
      p.vida -= 1/60/p.max; if (p.vida<=0) return false;
      p.vx*=p.atr; p.vy=p.vy*p.atr+p.g; p.x+=p.vx; p.y+=p.vy; p.rot+=p.vr;
      ctx.globalAlpha = Math.min(1,p.vida*1.6);
      if (p.escuro){ ctx.globalCompositeOperation='source-over'; }
      ctx.fillStyle = p.cor;
      if (p.forma==='folha'){ ctx.save(); ctx.translate(p.x,p.y); ctx.rotate(p.rot); ctx.beginPath(); ctx.ellipse(0,0,p.tam*1.6,p.tam*.7,0,0,7); ctx.fill(); ctx.restore(); }
      else if (p.forma==='cristal'){ ctx.save(); ctx.translate(p.x,p.y); ctx.rotate(p.rot); ctx.beginPath(); ctx.moveTo(0,-p.tam*1.8); ctx.lineTo(p.tam*.7,0); ctx.lineTo(0,p.tam*1.8); ctx.lineTo(-p.tam*.7,0); ctx.fill(); ctx.restore(); }
      else if (p.forma==='risco'){ ctx.strokeStyle=p.cor; ctx.lineWidth=p.tam*.6; ctx.beginPath(); ctx.moveTo(p.x,p.y); ctx.lineTo(p.x-p.vx*3,p.y-p.vy*3); ctx.stroke(); }
      else { ctx.beginPath(); ctx.arc(p.x,p.y,p.tam*(p.encolhe?p.vida:1),0,7); ctx.fill(); }
      ctx.globalCompositeOperation='lighter';
      return true;
    });
    ctx.globalAlpha = 1;
    if (ativos.length || parts.length) requestAnimationFrame(quadro); else { rodando = false; ctx.clearRect(0,0,cv.width,cv.height); }
  }
  function girar(){ if (!rodando){ rodando = true; requestAnimationFrame(quadro); } }

  // ---------- voo do projétil ----------
  function voo(cor, de, para, ms){
    const P = PALETA[cor]||PALETA.C;
    const dx = para.x-de.x, dy = para.y-de.y, dist = Math.hypot(dx,dy);
    const curva = Math.min(140, dist*.25) * (dx>0?-1:1);   // arco suave
    const mx = (de.x+para.x)/2 + (-dy/dist)*curva, my = (de.y+para.y)/2 + (dx/dist)*curva;
    const t0 = performance.now();
    return new Promise(fim=>{
      ativos.push({passo(t){
        let u = Math.min(1,(t-t0)/ms); const e = u*u*(3-2*u)*.4 + u*.6; // acelera no fim
        const x = (1-e)*(1-e)*de.x + 2*(1-e)*e*mx + e*e*para.x;
        const y = (1-e)*(1-e)*de.y + 2*(1-e)*e*my + e*e*para.y;
        const pul = 1+Math.sin(t/45)*.12, r = 16*pul;
        if (cor==='W'){ // raio de luz: feixe da origem até a ponta
          ctx.lineCap='round';
          ctx.globalAlpha=.35; raio(de.x,de.y,x,y,P.halo,14,3);
          ctx.globalAlpha=.9; raio(de.x,de.y,x,y,P.nucleo,4,2);
        }
        if (cor==='B'){ ctx.globalCompositeOperation='source-over'; brilho(x,y,r*3.4,'#12001fcc',.8); ctx.globalCompositeOperation='lighter'; }
        brilho(x,y,r*3,P.halo,.55); brilho(x,y,r*1.5,P.brilho,.8); brilho(x,y,r*.8,P.nucleo,1);
        // rastro
        for (let k=0;k<3;k++) particula({x:x+rnd(-5,5),y:y+rnd(-5,5),vx:rnd(-1,1),vy:rnd(-1,1)+(cor==='R'?.6:0),tam:rnd(2,5.5),cor:pick(P.part),max:rnd(.35,.7),encolhe:true,escuro:cor==='B'&&Math.random()<.4});
        if (cor==='G' && Math.random()<.35) particula({x,y,vx:rnd(-2,2),vy:rnd(-2,1),g:.06,tam:rnd(3,5),cor:pick(P.part),forma:'folha',vr:rnd(-.2,.2),max:.9});
        if (cor==='U' && Math.random()<.3) particula({x,y,vx:rnd(-2,2),vy:rnd(-2,2),tam:rnd(2,4),cor:pick(P.part),forma:'cristal',vr:rnd(-.15,.15),max:.6});
        if (cor==='R' && Math.random()<.5) particula({x,y,vx:rnd(-1.5,1.5),vy:rnd(0,1.5),g:.12,tam:rnd(1.5,2.5),cor:'#ffd36a',max:.8,forma:'risco'});
        // faíscas elétricas
        if (Math.random()<.25){ ctx.globalAlpha=.8; const a=rnd(0,7), L=rnd(14,30); raio(x,y,x+Math.cos(a)*L,y+Math.sin(a)*L,P.nucleo,1.4,4); }
        if (u>=1){ fim(); return false; }
      }});
      girar();
    });
  }

  // ---------- impacto ----------
  function impacto(cor, p, acao){
    const P = PALETA[cor]||PALETA.C, t0 = performance.now();
    const n = acao==='destruir'?70:45;
    for (let k=0;k<n;k++){ const a=rnd(0,7), v=rnd(2,acao==='destruir'?11:7);
      particula({x:p.x,y:p.y,vx:Math.cos(a)*v,vy:Math.sin(a)*v,g:cor==='R'?.15:.04,atr:.93,tam:rnd(2,5),cor:pick(P.part),max:rnd(.5,1.1),encolhe:true,
        forma: cor==='G'&&k%3===0?'folha' : cor==='U'&&k%3===0?'cristal' : k%4===0?'risco':'bola', vr:rnd(-.3,.3), escuro:cor==='B'&&k%2===0}); }
    ativos.push({passo(t){
      const u = (t-t0)/550; if (u>=1) return false;
      brilho(p.x,p.y,40+u*160,P.brilho,(1-u)*.9);
      brilho(p.x,p.y,30*(1-u)+4,P.nucleo,1-u);
      ctx.globalAlpha=(1-u)*.9; ctx.strokeStyle=P.halo; ctx.lineWidth=6*(1-u)+1;
      ctx.beginPath(); ctx.arc(p.x,p.y,20+u*120,0,7); ctx.stroke();
      if (u<.35){ for(let k=0;k<5;k++){ const a=rnd(0,7),L=rnd(40,110); ctx.globalAlpha=.7*(1-u*2.5); raio(p.x,p.y,p.x+Math.cos(a)*L,p.y+Math.sin(a)*L,P.nucleo,2,8); } }
    }});
    girar();
  }

  // faíscas soltas: num ponto (ang/abertura em radianos dão a direção) ou saindo das bordas de um retângulo
  function faiscas({x, y, ret=null, cor='C', n=24, ang=null, abertura=Math.PI*2, vel=[2,7], g=.08, tam=[1.5,3.5], cores=null}){
    tela(); const P = PALETA[cor]||PALETA.C, lista = cores || P.part;
    for (let k=0;k<n;k++){
      let px = x, py = y, a;
      if (ret){ const lado = k%4, t = Math.random();   // nasce numa borda e sai para fora
        px = lado===0 ? ret.left + ret.width*t : lado===1 ? ret.right : lado===2 ? ret.left + ret.width*t : ret.left;
        py = lado===0 ? ret.top : lado===1 ? ret.top + ret.height*t : lado===2 ? ret.bottom : ret.top + ret.height*t;
        a = [-Math.PI/2, 0, Math.PI/2, Math.PI][lado] + rnd(-.6,.6);
      } else a = (ang===null ? rnd(0,7) : ang + rnd(-abertura/2, abertura/2));
      const v = rnd(vel[0], vel[1]);
      particula({x:px, y:py, vx:Math.cos(a)*v, vy:Math.sin(a)*v, g, atr:.94, tam:rnd(tam[0],tam[1]), cor:pick(lista), max:rnd(.35,.8), encolhe:true, forma:k%3===0?'risco':'bola'});
    }
    girar();
  }
  // mágica anulada: treme enquanto as rachaduras se espalham, parte nos pedaços entre elas, que caem girando; só a poeira some
  function quebrar(f){
    const r = f.getBoundingClientRect(), w = r.width, h = r.height, cx = w*rnd(.4,.6), cy = h*rnd(.38,.55);
    // pontos na borda, em volta (sentido horário a partir do canto de cima à esquerda): cada pedaço é um triângulo centro-borda-borda
    const borda = [[0,0],[w*rnd(.3,.7),0],[w,0],[w,h*rnd(.3,.6)],[w,h],[w*rnd(.3,.7),h],[0,h],[0,h*rnd(.3,.6)]];
    const svg = `<svg width="${w}" height="${h}" style="position:absolute;inset:0;z-index:20;overflow:visible">${borda.map(([x,y])=>{
      const mx = (cx+x)/2 + rnd(-10,10), my = (cy+y)/2 + rnd(-10,10), L = Math.hypot(x-cx,y-cy)+30;
      return `<path d="M${cx},${cy} L${mx},${my} L${x},${y}" fill="none" stroke="#fff" stroke-width="2.2" stroke-linecap="round" style="filter:drop-shadow(0 0 3px #ff5a4a);stroke-dasharray:${L};stroke-dashoffset:${L};animation:efRacha .45s ${rnd(0,.15).toFixed(2)}s ease-out forwards"/>`; }).join('')}</svg>`;
    if (!document.getElementById('efRachaCss')){ const st = document.createElement('style'); st.id = 'efRachaCss'; st.textContent = '@keyframes efRacha{to{stroke-dashoffset:0}}'; document.head.appendChild(st); }
    f.insertAdjacentHTML('beforeend', svg);
    if (typeof Sons !== 'undefined') Sons.tocar('impacto', 'C');
    const treme = f.animate([{transform:'translate(0,0)'},{transform:'translate(-3px,1px) rotate(-.6deg)'},{transform:'translate(3px,-1px) rotate(.6deg)'},{transform:'translate(-2px,0)'},{transform:'translate(2px,1px)'},{transform:'translate(0,0)'}],
      {duration:600, easing:'linear'});
    return treme.finished.then(()=>{
      const pecas = borda.map((p, i)=>{
        const q = borda[(i+1)%borda.length], pc = f.cloneNode(true);
        pc.style.clipPath = `polygon(${cx}px ${cy}px, ${p[0]}px ${p[1]}px, ${q[0]}px ${q[1]}px)`;
        document.body.appendChild(pc);
        const mx = (cx+p[0]+q[0])/3 - cx, my = (cy+p[1]+q[1])/3 - cy, d = Math.hypot(mx,my)||1;
        const vx = mx/d * rnd(30,70), giro = rnd(-70,70);
        return pc.animate([{transform:'translate(0,0) rotate(0)', opacity:1},
          {transform:`translate(${vx*.4}px,${my/d*20 - 10}px) rotate(${giro*.2}deg)`, opacity:1, offset:.25},
          {transform:`translate(${vx}px,${h*.9}px) rotate(${giro}deg)`, opacity:0, filter:'brightness(.5)'}],
          {duration:rnd(1100,1500), easing:'cubic-bezier(.4,0,.8,.6)', fill:'forwards'}).finished.then(()=>pc.remove());
      });
      f.style.visibility = 'hidden';
      // poeira
      for (let k=0;k<40;k++) particula({x:r.left+rnd(0,w), y:r.top+rnd(0,h), vx:rnd(-.6,.6), vy:rnd(-.3,.8), g:.03, atr:.98, tam:rnd(1.5,3.5), cor:pick(['#d9cfb8','#a89c84','#fff4dc']), max:rnd(.8,1.5), encolhe:true});
      girar();
      return Promise.all(pecas).then(()=>f.remove());
    });
  }

  // ---------- o que acontece com a carta ----------
  function fantasma(el, ret){
    if (!el) return null;
    const r = ret || el.getBoundingClientRect(), f = el.cloneNode(true);
    f.style.cssText += `;position:fixed;left:${r.left}px;top:${r.top}px;width:${r.width}px;height:${r.height}px;margin:0;z-index:8999;pointer-events:none;transition:none;visibility:visible`;
    document.body.appendChild(f); return f;
  }
  function destinoCarta(f, cor, acao){
    if (!f) return Promise.resolve();
    const P = PALETA[cor]||PALETA.C;
    const anim = {
      destruir: [ {transform:'translate(0,0) rotate(0)',filter:'none',opacity:1},
                  {transform:'translate(-7px,2px) rotate(-3deg)',filter:`brightness(2.2) drop-shadow(0 0 18px ${P.brilho})`,opacity:1,offset:.12},
                  {transform:'translate(6px,-2px) rotate(3deg)',filter:'brightness(1.4) grayscale(.5)',opacity:1,offset:.25},
                  {transform:'translate(0,40px) rotate(8deg) scale(.85)',filter:'brightness(.3) grayscale(1)',opacity:0} ],
      exilar:   [ {transform:'scale(1)',filter:'none',opacity:1},
                  {transform:'scale(1.06)',filter:`brightness(2.6) saturate(0) drop-shadow(0 0 24px ${P.brilho})`,opacity:1,offset:.3},
                  {transform:'scale(1.25) translateY(-20px)',filter:'brightness(4) saturate(0) blur(6px)',opacity:0} ],
      anular:   [ {transform:'scale(1) rotate(0)',filter:'none',opacity:1},
                  {transform:'scale(1.05) rotate(-2deg)',filter:`brightness(2) drop-shadow(0 0 16px ${P.brilho})`,opacity:1,offset:.15},
                  {transform:'scale(.6) rotate(12deg)',filter:'brightness(.5) blur(2px)',opacity:0} ],
    }[acao] || [];
    // exilar solta "pó de luz" subindo da carta
    if (acao==='exilar'){ const r=f.getBoundingClientRect();
      for (let k=0;k<60;k++) particula({x:rnd(r.left,r.right),y:rnd(r.top,r.bottom),vx:rnd(-.5,.5),vy:rnd(-2.5,-.5),atr:.99,tam:rnd(1.5,3.5),cor:pick(P.part),max:rnd(.7,1.4),encolhe:true}); girar(); }
    if (acao==='anular' && (typeof animLigada !== 'function' || animLigada('anulada'))) return quebrar(f);
    if (acao==='anular'){ const r=f.getBoundingClientRect(), cx=(r.left+r.right)/2, cy=(r.top+r.bottom)/2;
      for (let k=0;k<26;k++){ const a=rnd(0,7),v=rnd(2,7); particula({x:cx,y:cy,vx:Math.cos(a)*v,vy:Math.sin(a)*v,g:.2,atr:.97,tam:rnd(3,6),cor:'#d9cfb8',forma:'cristal',vr:rnd(-.3,.3),max:.9}); } girar(); }
    return f.animate(anim,{duration:acao==='exilar'?900:700,easing:'ease-in',fill:'forwards'}).finished.then(()=>f.remove());
  }

  async function lancar({de, para, cor='C', acao='destruir', alvo=null, ret=null, ms}){
    tela();
    const f = fantasma(alvo, ret);
    if (alvo && !para){ const r = (f||alvo).getBoundingClientRect(); para = {x:(r.left+r.right)/2, y:(r.top+r.bottom)/2}; }
    const dist = Math.hypot(para.x-de.x, para.y-de.y);
    if (typeof Sons !== 'undefined') Sons.tocar('lancar', cor);
    await voo(cor, de, para, ms || Math.max(380, Math.min(750, dist*1.1)));
    if (typeof Sons !== 'undefined') Sons.tocar('impacto', cor);
    impacto(cor, para, acao);
    await destinoCarta(f, cor, acao);
  }
  return { lancar, faiscas, quebrar, cores: Object.keys(PALETA), PALETA };
})();
