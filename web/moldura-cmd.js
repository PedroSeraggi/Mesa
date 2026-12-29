// Os níveis de comandante, no que o menu e a mesa usam juntos: a conta dos níveis, os postos, a moldura desenhada à mão e o selo.
// A moldura é uma imagem (SVG) montada uma vez só: na mesa ela é fundo de CSS, para não pesar a cada redesenho.
window.MolduraCmd = (()=>{
  const custo = n=>100+10*(n-1), conta = xp=>{ let n = 1; xp = Math.max(0, +xp || 0); while (xp >= custo(n)){ xp -= custo(n); n++; } return {n, tem:xp, falta:custo(n)}; };
  const POSTOS = [[5,'Aliado'],[10,'Veterano'],[20,'Mestre'],[30,'Lorde'],[50,'Lenda']], posto = n=>[...POSTOS].reverse().find(p=>n >= p[0]), faixa = n=>{ const p = (posto(n) || [0])[0]; return p < 10 ? 0 : p === 20 ? 10 : p; };   // Mestre ganha o título: a moldura continua a de Veterano
  const sorte = s=>{ let h = 7; for (const c of s) h = (h*31+c.charCodeAt(0))>>>0; return ()=>{ h = (h*1103515245+12345)>>>0; return (h>>>8)/16777216; }; };
  // pinceladas de nanquim, bronze e fios de ouro em volta da carta (250 x 350, com 40 de folga em cada lado)
  const svgs = {}; let vez = 0;
  function svg(n){ const p = faixa(n); if (!p) return ''; if (svgs[p]) return svgs[p]; const r = sorte('m'+p), z = (a,b)=>a+(b-a)*r();
    const risco = (x1,y1,x2,y2,g,cor,op=1)=>{ const L = Math.hypot(x2-x1,y2-y1), ux = (x2-x1)/L, uy = (y2-y1)/L, P = (s,k)=>`${(x1+ux*s-uy*k).toFixed(1)} ${(y1+uy*s+ux*k).toFixed(1)}`, a = [], b = []; for (let s = 0; s <= L; s += 9){ const f = Math.min(1, s/26+.35, (L-s)/60+.12); a.push(P(s, g*f*z(.42,.56))); b.push(P(s, -g*f*z(.42,.56))); } let h = `<path d="M${a.join('L')}L${b.reverse().join('L')}Z" fill="${cor}" opacity="${op}"/>`; for (let i = 0; i < 5; i++){ const k = z(-.5,.5)*g; h += `<path d="M${P(L-z(6,30),k)}L${P(L+z(4,24),k*1.050)}" stroke="${cor}" stroke-width="${z(.8,2.200).toFixed(1)}" stroke-linecap="round" opacity="${op}"/>`; } return h; };
    const volta = (d,g,cor,op)=>risco(-d-14,-d+z(-2,2),250+d+8,-d+z(-2,2),g,cor,op)+risco(250+d,-d-12,250+d+z(-2,2),350+d+10,g,cor,op)+risco(250+d+14,350+d,-d-8,350+d+z(-2,2),g,cor,op)+risco(-d,350+d+12,-d+z(-2,2),-d-10,g,cor,op);
    const fio = (d,am,fase,ond,cor,gr,cl='')=>{ const pt = []; const lado = (x1,y1,x2,y2)=>{ const L = Math.hypot(x2-x1,y2-y1), ux = (x2-x1)/L, uy = (y2-y1)/L; for (let s = 0; s < L; s += 5){ const k = Math.sin(s/L*Math.PI*2*ond*(L > 300 ? 1.400 : 1)+fase)*am; pt.push(`${(x1+ux*s+uy*k).toFixed(1)} ${(y1+uy*s-ux*k).toFixed(1)}`); } }; lado(-d,-d,250+d,-d); lado(250+d,-d,250+d,350+d); lado(250+d,350+d,-d,350+d); lado(-d,350+d,-d,-d); return `<path class="${cl}" pathLength="100" d="M${pt.join('L')}Z" fill="none" stroke="${cor}" stroke-width="${gr}" stroke-linejoin="round"/>`; };
    let h = volta(9,30,'#070403')+volta(4,8,'#8a5a26',.95)+volta(16,4,'#c08a45',.75);
    if (p >= 30){ h += fio(9,6.500,0,5,'url(#cmO)',2.600)+fio(9,6.500,Math.PI,5,'url(#cmO)',2.200)+[[-9,-9],[259,-9],[259,359],[-9,359]].map(([x,y])=>`<g transform="translate(${x} ${y}) rotate(45)"><rect x="-10" y="-10" width="20" height="20" fill="#0a0604" stroke="url(#cmO)" stroke-width="2.600"/><rect x="-4.500" y="-4.500" width="9" height="9" fill="url(#cmO)"/></g>`).join(''); }
    if (p >= 50) h += fio(9,6.500,0,5,'#fff6d2',3,'corre')+fio(21,3,1,7,'url(#cmO)',1.400);
    return svgs[p] = `<svg xmlns="http://www.w3.org/2000/svg" class="cmM m${p}" viewBox="-40 -40 330 430" aria-hidden="true"><defs><linearGradient id="cmO" gradientUnits="userSpaceOnUse" x1="-20" y1="-20" x2="270" y2="370"><stop offset="0" stop-color="#fbe7a6"/><stop offset=".25" stop-color="#d79f3c"/><stop offset=".45" stop-color="#f6d583"/><stop offset=".7" stop-color="#9a6420"/><stop offset="1" stop-color="#f3cd78"/></linearGradient></defs>${h}</svg>`; }
  const url = n=>{ const s = svg(n); return s ? 'data:image/svg+xml,'+encodeURIComponent(s.replace(/ class="corre"/g, ' stroke-dasharray="5 20" stroke-linecap="round"')) : ''; };
  // na tela do menu, com o fio de luz correndo; cada uma com o seu próprio degradê
  const viva = n=>{ const k = 'cmO'+(++vez); return svg(n).replace(/cmO/g, k); };
  const selo = n=>`<i class="cmN ${n >= 30 ? 'alto' : ''}"><b>${+n || 1}</b></i>`;
  // na mesa: a moldura da faixa e o selo com o nível
  let feito = false; function estilo(){ if (feito) return; feito = true; const st = document.createElement('style'); st.textContent = [10,30,50].map(p=>`.cmMm.m${p}{background-image:url("${url(p)}")}`).join(''); document.head.appendChild(st); }
  function mesa(n){ n = +n || 0; if (n < 5) return ''; estilo(); const p = faixa(n); return `${p ? `<i class="cmMm m${p}"></i>` : ''}<i class="cmN naMesa ${n >= 30 ? 'alto' : ''}" title="${window.t ? window.t('Comandante nível {n}', {n}) : n}"><b>${n}</b></i>`; }
  return {custo, conta, POSTOS, posto, faixa, svg, url, viva, selo, mesa};
})();
