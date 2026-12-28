// A mesa da página inicial: uma foto da mesa 3D com os efeitos de tinta de verdade por cima.
// mesa.webp tem as cartas, mesa-vazia.webp é o mesmo lugar sem elas; a carta atingida é um recorte da própria foto.
window.MesaViva = (el, P, {som=()=>false, aoAcabar=()=>{}}={})=>{
  const LW = P.larg, LH = P.alt, [vx,vy,vx2,vy2] = P.vazia, FOTO = 'url(/portaria/fotos/mesa.webp)', VAZIA = 'url(/portaria/fotos/mesa-vazia.webp)', SOBRA = 90;
  const chao = el.querySelector('.mvChao'), cv = el.querySelector('canvas'), foto = chao.querySelector('img'); let pintor = null, falhou = false, vivo = null, raf = 0, vez = 0, bmp = null;
  const caixa = q=>{ const X = q.map(p=>p[0]), Y = q.map(p=>p[1]), x = Math.min(...X), y = Math.min(...Y); return [x, y, Math.max(...X)-x, Math.max(...Y)-y]; };
  const poli = (q, x, y, w, h, k=0)=>{ const mx = q.reduce((s,p)=>s+p[0],0)/4, my = q.reduce((s,p)=>s+p[1],0)/4; return 'polygon('+q.map(p=>`${((p[0]+Math.sign(p[0]-mx)*k-x)/w*100).toFixed(2)}% ${((p[1]+Math.sign(p[1]-my)*k-y)/h*100).toFixed(2)}%`).join(',')+')'; };
  const cartas = new Map(P.cartas.map(c=>[c.id, c]));
  // tudo em porcentagem da foto: acompanha qualquer tamanho de tela
  function pedaco(cls, x, y, w, h, img, ix, iy, iw, ih){ const d = document.createElement('div'); d.className = cls; d.style.cssText = `left:${x/LW*100}%;top:${y/LH*100}%;width:${w/LW*100}%;height:${h/LH*100}%;background-image:${img};background-size:${iw/w*100}% ${ih/h*100}%;background-position:${iw === w ? 0 : (x-ix)/(iw-w)*100}% ${ih === h ? 0 : (y-iy)/(ih-h)*100}%`; chao.insertBefore(d, null); return d; }
  function peca(c, tudo){ const [x,y,w,h] = caixa(c.q), f = c.p ? 15 : 4, X = x-6, Y = y-f, W = w+12, H = h+f+6; const r = {x:x+w/2, y:y+h/2, w:w*.93, h, rot:0};
    if (!tudo){ r.falta = pedaco('mvP', X, Y, W, H, VAZIA, vx, vy, vx2-vx, vy2-vy); r.falta.style.clipPath = poli(c.q, X, Y, W, H, 5); r.falta.style.visibility = 'hidden'; }
    r.el = pedaco('mvP', X, Y, W, H, FOTO, 0, 0, LW, LH); if (!c.p) r.el.style.clipPath = poli(c.q, X, Y, W, H, 1); r.luz = document.createElement('i'); r.luz.style.clipPath = poli(c.q, X, Y, W, H, 0); r.el.append(r.luz); r.img = recorte(x, y, w, h); return r; }
  function recorte(x, y, w, h){ const k = document.createElement('canvas'), z = 2; k.width = Math.round(w*z); k.height = Math.round(h*z); k.getContext('2d').drawImage(bmp || foto, x*foto.naturalWidth/LW, y*foto.naturalHeight/LH, w*foto.naturalWidth/LW, h*foto.naturalHeight/LH, 0, 0, k.width, k.height); return k; }
  const escala = ()=>chao.clientWidth/LW;
  function liga(){ if (pintor || falhou) return !!pintor; try { pintor = new Tinta.Pintor(cv, 1); cv.addEventListener('webglcontextlost', e=>{ e.preventDefault(); pintor = null; falhou = true; para(); }); } catch(e){ falhou = true; return false; }
    const l = pintor.nomes(), um = ()=>{ if (!pintor || !l.length) return; if (!vivo) pintor._prog(l.shift()); setTimeout(um, vivo ? 300 : 60); }; um(); return true; }   // compila aos poucos, para o primeiro clique não engasgar
  const limpaPecas = ()=>chao.querySelectorAll('.mvP').forEach(p=>p.remove());
  function para(){ cancelAnimationFrame(raf); raf = 0; vivo = null; chao.style.transform = ''; if (pintor) pintor.limpa(); limpaPecas(); }
  async function toca(tipo, cor, idAlvo){ const eu = ++vez; if (!foto.complete || !foto.naturalWidth) await foto.decode().catch(()=>{}); if (eu !== vez) return; para(); if (!liga()) return aoAcabar(false);
    const lote = tipo === 'limpar', W = 104; let refs, o;
    if (lote){ const v = pedaco('mvP', vx, vy, vx2-vx, vy2-vy, VAZIA, vx, vy, vx2-vx, vy2-vy); refs = P.cartas.map(c=>peca(c, true)); refs.unshift(); o = {meio:{x:(vx+vx2)/2-40, y:(vy+vy2)/2-10}, alvos:refs}; refs.fundo = v; }
    else { const a = peca(cartas.get(idAlvo)), viz = P.cartas.filter(c=>c.id !== idAlvo).map(c=>{ const [x,y,w,h] = caixa(c.q); return {x:x+w/2, y:y+h/2, w, h, rot:0}; }).filter(c=>Math.hypot(c.x-a.x, c.y-a.y) < 170); refs = [a]; o = {de:{x:P.de[0], y:P.de[1]}, pilha:{x:P.de[0], y:P.de[1], w:W, h:W*1.39, rot:0, img:a.img}, alvo:a, vizinhos:viz}; }
    const cena = new Tinta.Cena({W, sem:vez*7+3, w:LW, h:LH}); (lote ? Magias.limpar(cor) : Magias.destruir(cor))(cena, o); const dura = cena.dura(); let t0 = 0, soou = false; vivo = {cena};
    const quadro = agora=>{ if (eu !== vez || !vivo) return; t0 = t0 || agora; const real = (agora-t0)/1000, t = cena.tempo(real), tr = cena.tremor(real), e = escala(); if (!soou){ soou = true; som((lote ? 'limpar-' : 'destruir-')+cor); }
      chao.style.transform = tr[0] || tr[1] ? `translate(${(tr[0]*e).toFixed(1)}px,${(tr[1]*e).toFixed(1)}px)` : '';
      const masc = []; for (const r of refs){ let x = 0, y = 0, rot = 0, esc = 1, claro = 0, c = null, ap = 0; for (const b of cena.corpos) if (b.ref === r){ const d = t-b.t0; if (d < 0 || d > b.dur) continue; const s = b.f(d/b.dur, d); x += s.x||0; y += s.y||0; rot += s.rot||0; esc *= s.esc ?? 1; if ((s.claro||0) > claro){ claro = s.claro; c = s.cor; } ap = Math.max(ap, s.apaga||0); }
        const some = cena.escondidas.some(([q,a,z])=>q === r && t >= a && t < z), mexe = x || y || rot || esc !== 1, st = r.el.style; st.visibility = some ? 'hidden' : ''; if (r.falta) r.falta.style.visibility = some || mexe ? '' : 'hidden'; st.transform = mexe ? `translate(${x*e}px,${y*e}px) rotate(${rot}rad) scale(${Math.max(0, esc)})` : ''; st.filter = ap ? `grayscale(${ap}) brightness(${1-ap*.65})` : ''; r.luz.style.opacity = claro; r.luz.style.background = c ? c.claro : '#fff6e0'; if (!some) masc.push({x:r.x+x, y:r.y+y, w:r.w, h:r.h, rot, esc}); }
      if (real < dura){ const b = cv.getBoundingClientRect(), pw = cv.offsetWidth, ph = cv.offsetHeight; pintor.escala = Math.min(1.5, devicePixelRatio||1, 1700/pw); pintor.tamanho(pw, ph); pintor.pinta([{cena, t:real, tranco:1, x:(chao.offsetLeft-cv.offsetLeft), y:(chao.offsetTop-cv.offsetTop), esc:e, mascara:masc}]); raf = requestAnimationFrame(quadro); return; }
      pintor.limpa(); chao.style.transform = ''; refs.forEach(r=>{ r.el.style.visibility = 'hidden'; }); setTimeout(()=>{ if (eu !== vez) return; volta(refs, lote, eu); }, lote ? 900 : 650); };
    raf = requestAnimationFrame(quadro); }
  // as cartas voltam para a próxima pessoa ver de novo
  function volta(refs, lote, eu){ refs.forEach((r,i)=>{ const s = r.el.style; s.transform = 'scale(.86)'; s.filter = ''; r.luz.style.opacity = 0; s.opacity = 0; s.visibility = ''; void r.el.offsetWidth; s.transition = `opacity .28s ${lote ? i*34 : 0}ms, transform .36s ${lote ? i*34 : 0}ms cubic-bezier(.2,.9,.3,1.35)`; s.opacity = 1; s.transform = ''; }); setTimeout(()=>{ if (eu !== vez) return; para(); aoAcabar(true); }, lote ? refs.length*34+420 : 420); }
  return {toca, liga, get tocando(){ return !!vivo; }};
};
