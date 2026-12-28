// Motor do mapa de um mundo da campanha. A página define MAPA = {larg, alt, bat, trechos, especial, premio, fim...} antes de carregar este arquivo.
const $ = s => document.querySelector(s), MW = MAPA.larg, MH = MAPA.alt, BAT = MAPA.bat, ANDARES = MAPA.trechos, ULT = BAT.length;
let E = {batalha:1, vencidas:[]}, sel = 1, cfg = {}, livre = false, meuDeck = '', pronto = false, preso = false;
const pai = m => parent.postMessage(Object.assign({campanha:true}, m), '*');
const esp = n => n <= 15 && n % MAPA.especial === 0, andar = n => { let k = 0; ANDARES.forEach((a, i) => { if (n >= a.de) k = i; }); return k; }, venceu = n => (E.vencidas || []).includes(n);
const est = n => venceu(n) ? 'feita' : n === E.batalha ? 'atual' : n < E.batalha ? 'feita' : 'fecha';
const arte = b => b.img || `/img?s=${encodeURIComponent(b.c[1])}&n=${encodeURIComponent(b.c[2])}&nm=${encodeURIComponent(b.c[0]).replace(/'/g, '%27')}&v=art`;
const esc = s => String(s).replace(/[&<>"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));

// ---------- sons
const SONS = {}; function som(nome, v = 1, rit = 1){ if (cfg.som === false) return; const a = (SONS[nome] = SONS[nome] || new Audio(`abismo/sons/${nome}.ogg`)).cloneNode(); a.volume = Math.min(1, v * (cfg.vol ?? 50) / 100); a.playbackRate = rit; a.play().catch(() => {}); }

// ---------- a trilha pintada
const P0 = i => [BAT[i].x, BAT[i].y], acaso = s => { const x = Math.sin(s * 127.1) * 43758.5453; return x - Math.floor(x); };
const ruido = (a, b) => { const i = Math.floor(b), f = b - i, k = f * f * (3 - 2 * f); return acaso(a * 57.3 + i) * (1 - k) + acaso(a * 57.3 + i + 1) * k; };
const TR = BAT.slice(0, -1).map((b, i) => { const [ax, ay] = P0(i), [bx, by] = P0(i + 1), dx = bx - ax, dy = by - ay, l = Math.hypot(dx, dy), w = (i % 2 ? -1 : 1) * l * .13, nx = -dy / l * w, ny = dx / l * w;
  const c1 = [ax + dx * .12 + nx, ay + dy * .46 + ny], c2 = [ax + dx * .88 - nx, ay + dy * .54 - ny], pts = [];
  for (let k = 0; k <= 130; k++){ const t = k / 130, u = 1 - t; pts.push([u*u*u*ax + 3*u*u*t*c1[0] + 3*u*t*t*c2[0] + t*t*t*bx, u*u*u*ay + 3*u*u*t*c1[1] + 3*u*t*t*c2[1] + t*t*t*by]); }
  const xs = pts.map(p => p[0]), ys = pts.map(p => p[1]), x0 = Math.min(...xs) - 40, y0 = Math.min(...ys) - 40, cv = document.createElement('canvas');
  cv.className = 'trilha'; cv.width = Math.max(...xs) + 40 - x0; cv.height = Math.max(...ys) + 40 - y0;
  Object.assign(cv.style, {left:x0 / MW * 100 + '%', top:y0 / MH * 100 + '%', width:cv.width / MW * 100 + '%', height:cv.height / MH * 100 + '%'});
  pts.forEach((p, k) => { const q = pts[Math.min(130, k + 1)], o = pts[Math.max(0, k - 1)], d = Math.hypot(q[0] - o[0], q[1] - o[1]) || 1; p.push(-(q[1] - o[1]) / d, (q[0] - o[0]) / d); p[0] -= x0; p[1] -= y0; });
  return {cv, pts, i}; });
function pinta(s, prog){ const c = s.cv.getContext('2d'), P = s.pts; c.clearRect(0, 0, s.cv.width, s.cv.height); c.lineCap = 'round';
  // o caminho que falta: batidas secas de pincel
  c.fillStyle = '#e2cda2'; c.shadowColor = '#000'; c.shadowBlur = 7;
  for (let d = 0, k = 1, ult = -99; k < 129; k++){ d += Math.hypot(P[k][0] - P[k-1][0], P[k][1] - P[k-1][1]); if (d - ult < 34) continue; ult = d; if (k / 130 < prog) continue; const p = P[k], a = acaso(k + s.i * 31), t = [p[3], -p[2]], g = 7.5 + a * 3, w = 2.1 + a * 1.1, j = (a - .5) * 6, x = p[0] + p[2] * j, y = p[1] + p[3] * j;
    c.globalAlpha = .74; c.beginPath(); c.moveTo(x - t[0] * g, y - t[1] * g); c.quadraticCurveTo(x + p[2] * w * 1.7, y + p[3] * w * 1.7, x + t[0] * g * 1.25, y + t[1] * g * 1.25); c.quadraticCurveTo(x - p[2] * w, y - p[3] * w, x - t[0] * g, y - t[1] * g); c.fill(); }
  c.shadowBlur = 0;
  if (prog <= 0) return;
  // o caminho andado: uma pincelada de ouro sobre nanquim, com os pelos aparecendo
  const fio = (B, larg, cores, lw, al, seca) => { for (let j = 0; j < B; j++){ const o = (j / (B - 1) - .5) * larg, r = acaso(j * 3.3 + s.i * 7.7), ate = Math.min(1, prog) * 130 - r * 7 * (prog < 1 ? 1 : .3); c.strokeStyle = cores[Math.floor(r * cores.length)]; c.lineWidth = lw * (.7 + r * .7); c.globalAlpha = al; c.beginPath(); let solto = true;
    for (let k = Math.floor(r * 3); k < ate; k++){ const p = P[k], seco = ruido(j + s.i * 40, k * .16) < seca * (.45 + .75 * Math.abs(j / (B - 1) - .5) * 2), v = o + (ruido(j + 90, k * .06) - .5) * 5 + (ruido(s.i + 7, k * .045) - .5) * 9; if (seco){ solto = true; continue; } const x = p[0] + p[2] * v, y = p[1] + p[3] * v; solto ? c.moveTo(x, y) : c.lineTo(x, y); solto = false; } c.stroke(); } };
  fio(11, 21, ['#070405', '#120a06'], 4.6, .9, .16); fio(15, 11, ['#d6a03c', '#e4c874', '#f3dc98', '#b87f28', '#e8b84a'], 1.7, .95, .34); c.globalAlpha = 1; }

// ---------- montagem
const mundo = $('#mundo'); TR.forEach(s => mundo.append(s.cv));
ANDARES.forEach(({n, x, y}) => { if (!x) return; const e = document.createElement('div'); e.className = 'andar'; e.textContent = n; e.style.left = x / MW * 100 + '%'; e.style.top = y / MH * 100 + '%'; mundo.append(e); });
const NOS = BAT.map(b => { const e = document.createElement('button'); e.type = 'button'; e.innerHTML = `<span class="cx"><span class="im"></span></span><em></em><b>${esc(b.d)}</b>`; e.style.left = b.x / MW * 100 + '%'; e.style.top = b.y / MH * 100 + '%'; e.onclick = () => vai(b.n); mundo.append(e); return e; });
const PTS = BAT.map(b => { const e = document.createElement('button'); e.type = 'button'; e.innerHTML = '<i></i>'; e.title = b.passa ? b.d : `${b.n}. ${window.t ? t(b.d) : b.d}`; e.setAttribute('aria-label', e.title); e.onclick = () => vai(b.n); $('#fundura').append(e); return e; });
function classes(){ BAT.forEach((b, i) => { const c = `${est(b.n)}${esp(b.n) ? ' esp' : ''}${b.n === 15 ? ' fim' : ''}${b.passa ? ' passa' : ''}${b.n === sel ? ' on' : ''}`; const abre = NOS[i].classList.contains('abre'); NOS[i].className = 'no ' + c + (abre ? ' abre' : ''); PTS[i].className = c;
    const em = NOS[i].querySelector('em'), h = b.passa ? (est(b.n) === 'fecha' ? '<svg><use href="#cad"/></svg>' : '') : est(b.n) === 'fecha' ? `<svg><use href="#cad"/></svg>${b.n}` : est(b.n) === 'feita' ? `${b.n}<svg><use href="#ok"/></svg>` : b.n; if (em.dataset.h !== String(h)){ em.dataset.h = h; em.innerHTML = h; } NOS[i].setAttribute('aria-current', b.n === sel); }); }
function texto(){ const b = BAT[sel - 1], e = est(b.n), pode = e !== 'fecha', ouro = esp(b.n) ? 500 : 250;
  if (b.passa){ $('#tx').innerHTML = `<p class="onde"><span>${b.onde}</span></p><h2>${esc(b.d)}</h2><p class="lore">${esc(pode ? b.lore : b.antes)}</p><div class="bts">${pode ? `<button class="bt ouro" id="bJoga">${b.botao}</button>` : `<span class="tranca"><svg><use href="#cad"/></svg><span>${b.falta}</span></span>`}</div>`; if (pode) $('#bJoga').onclick = () => { som('bz_tinta', .9); pai({acao:b.passa}); }; return; }
  $('#tx').innerHTML = `<p class="onde"><span>${ANDARES[andar(b.n)].n}</span> · <span>Batalha ${b.n} de 15</span>${e === 'feita' ? '<i>vencida</i>' : ''}</p><h2>${esc(b.d)}</h2>${b.c[0].startsWith(b.d) ? '' : `<p class="cmd" data-sem-traducao>${(b.o || [[0, b.c[0]]]).map(x => `<span>${esc(x[1])}</span>`).join('')}</p>`}
    <p class="lore">${esc(b.lore)}</p>${b.regra ? `<div class="regra"><strong>${b.tit || 'A regra desta luta'}</strong><span>${esc(b.regra)}</span></div>` : ''}
    <p class="premio"><svg><use href="#ouro"/></svg><span>${e === 'feita' ? `${ouro} de ouro` : `${ouro} de ouro ${MAPA.premio}`}</span></p>
    <div class="bts">${pode ? `<button class="bt ouro" id="bJoga">${e === 'feita' ? 'Jogar de novo' : 'Começar'}</button>` : `<span class="tranca"><svg><use href="#cad"/></svg><span>Vença a batalha ${b.n - 1} para abrir</span></span>`}${livre ? (pode ? '' : '<button class="bt" id="bJoga">Jogar mesmo assim</button>') : '<button class="bt" id="bEdita">Editar deck</button>'}</div>
    ${livre ? `<p id="deckTeste"><span>Mesa de teste, com o deck</span> <span data-sem-traducao>${esc(meuDeck || '?')}</span><button id="bDeck">trocar</button></p>` : ''}`;
  const j = $('#bJoga'); if (j) j.onclick = joga; if ($('#bEdita')) $('#bEdita').onclick = () => pai({acao:'editar'}); if ($('#bDeck')) $('#bDeck').onclick = () => pai({acao:'trocarDeck'}); }
function joga(){ if (preso) return; som('bz_tinta', .9); const b = BAT[sel - 1]; pai({acao:'jogar', batalha:b.n, nome:b.d, comandante:{nome:b.c[0], set:b.c[1], num:b.c[2]}, oponentes:b.o}); }
let tTx = 0; function vai(n, mudo){ n = Math.max(1, Math.min(ULT, n)); if (n === sel && pronto) return; sel = n; if (!mudo) som(esp(n) ? 'bate' : 'passa', esp(n) ? .45 : .8, n > E.batalha ? .85 : 1); classes(); mira(); const t = $('#tx'); clearTimeout(tTx); if (!pronto || cfg.reduzir){ texto(); return; } t.classList.add('troca'); tTx = setTimeout(() => { texto(); t.classList.remove('troca'); }, 170); }

// ---------- a câmera: segue a batalha escolhida com peso
let S = 1, alvo = [0, 0], meio = [0, 0], cam = [0, 0], rato = [0, 0], ratoS = [0, 0];
function mede(){ const w = innerWidth, h = innerHeight, larga = w > 900; S = Math.max((larga ? w * 1.13 : w * 1.95) / MW, h * 1.25 / 1000); mundo.style.width = MW * S + 'px'; mundo.style.height = MH * S + 'px';
  document.documentElement.style.setProperty('--n', Math.round(Math.max(larga ? 118 : 104, Math.min(210, 158 * S))) + 'px'); const c = $('#ciscos'); c.width = w; c.height = h; mira(); if (!pronto) corta(); }
function mira(){ const b = BAT[sel - 1], w = innerWidth, h = innerHeight, larga = w > 900, ax = larga ? .66 : .5, ay = larga ? .50 : .25; const mx = MW * S - w, my = MH * S - h; let x = b.x * S - w * ax; if (larga) x = x * .55 + (1370 * S - w * ax) * .45; alvo = [Math.max(0, Math.min(mx, x)), Math.max(0, Math.min(my, (larga && b.cy || b.y) * S - h * ay))]; if (cfg.reduzir) corta(); }
function corta(){ cam = [...alvo]; meio = [...alvo]; }
const FLO = Array.from({length:64}, (_, i) => ({x:Math.random(), y:Math.random(), z:.35 + Math.random() * .9, g:Math.random() * 6, v:.3 + Math.random() * .7, k:0, s:1}));
const cisco = (f, i, k) => { const a = ANDARES[k], c = a.ciscos || MAPA.ciscos; f.k = k; f.c = c[i % c.length]; f.s = a.sobe ?? 1; }; FLO.forEach((f, i) => cisco(f, i, 0));   // a poeira muda com o trecho: folha, brasa, cinza
let ant = 0; function quadro(a){ if (pausa){ ant = a; requestAnimationFrame(quadro); return; } const dt = Math.min(.05, (a - ant) / 1000 || .016); ant = a; const k = 1 - Math.exp(-dt * 5.2), cy0 = cam[1];
  for (const i of [0, 1]){ meio[i] += (alvo[i] - meio[i]) * k; cam[i] += (meio[i] - cam[i]) * k; ratoS[i] += (rato[i] - ratoS[i]) * (1 - Math.exp(-dt * 3)); }
  const mx = MW * S - innerWidth, my = MH * S - innerHeight; mundo.style.transform = `translate3d(${-Math.max(0, Math.min(mx, cam[0] + ratoS[0] * 16))}px,${-Math.max(0, Math.min(my, cam[1] + ratoS[1] * 10))}px,0)`;
  const cv = $('#ciscos'), c = cv.getContext('2d'), w = cv.width, h = cv.height; c.clearRect(0, 0, w, h);
  const onde = andar(sel || 1); if (!cfg.reduzir) for (const [fi, f] of FLO.entries()){ if (f.k !== onde && Math.random() < dt * 1.6) cisco(f, fi, onde); f.y -= (dt * .035 * f.v * f.z * f.s) + (cam[1] - cy0) / h * f.z * .8; f.x += Math.sin(a / 2300 + f.g * 4) * .00022; f.g += dt * f.v; f.y = ((f.y % 1.1) + 1.1) % 1.1; const r = 4.2 * f.z * (h / 900), x = f.x * w, y = f.y * h; c.save(); c.translate(x, y); c.rotate(f.g); c.scale(1, .45 + .4 * Math.sin(f.g * 1.7)); c.globalAlpha = .34 + .3 * f.z; c.fillStyle = f.c; c.beginPath(); c.moveTo(-r, 0); c.lineTo(0, -r * .6); c.lineTo(r * 1.1, 0); c.lineTo(0, r * .7); c.fill(); c.restore(); }
  requestAnimationFrame(quadro); }

// ---------- depois de uma vitória: o ouro corre até a próxima batalha
const espera = ms => new Promise(r => setTimeout(r, ms));
async function avanca(n){ preso = true; const s = TR[n - 1], prox = E.batalha; E.batalha = n; sel = 0; pinta(s, 0); vai(n, true); await espera(cfg.reduzir ? 0 : 900);
  const real = prox; som('bz_tinta', 1, .8); sel = n + 1; mira(); if (portal && n + 1 === ULT) portal.classList.add('on'); if (!cfg.reduzir) await new Promise(ok => { const t0 = performance.now(); (function f(){ const k = Math.min(1, (performance.now() - t0) / 1500), e = k * k * (3 - 2 * k); pinta(s, e); k < 1 ? requestAnimationFrame(f) : ok(); })(); });
  E.batalha = real; pinta(s, 1); sel = 0; NOS[n].classList.add('abre'); vai(n + 1, true); som('bate', .6); preso = false; }

// ---------- chegada e fim do mundo
const portal = document.querySelector('#mundo>.portal');
function chegada(){ const e = document.createElement('div'); e.className = 'tela'; e.id = 'chegada'; e.innerHTML = MAPA.chegada; document.body.append(e); alvo[1] = 0; corta(); const sai = () => { if (e.classList.contains('sai')) return; e.classList.add('sai'); mira(); setTimeout(() => e.remove(), 1200); }; e.onclick = sai; addEventListener('keydown', sai, {once:true}); setTimeout(sai, 4200); }
function fimDoMundo(depois){ const e = document.createElement('div'); e.className = 'tela'; e.id = 'fim'; e.innerHTML = MAPA.fim; document.body.append(e); const b = e.querySelector('button'); b.focus(); b.onclick = () => { e.classList.add('sai'); setTimeout(() => e.remove(), 1200); if (depois) depois(); }; }

// dentro do client (cfg.embutido): o mapa fica atrás da barra dele, que já tem o ouro, a loja e a saída
function poeCfg(c){ cfg = c || {}; if (matchMedia('(prefers-reduced-motion:reduce)').matches) cfg.reduzir = true; const k = document.documentElement; k.classList.toggle('limpo', !!cfg.limpo); k.classList.toggle('parado', !!cfg.reduzir); k.classList.toggle('embutido', !!cfg.embutido); k.style.setProperty('--topo', (cfg.topo || 0) + 'px'); }
let pausa = false;
addEventListener('message', e => { const d = e.data; if (!d || e.source !== parent) return; if (d.pausa !== undefined){ pausa = d.pausa; return; } if (d.passa){ if (!preso && !document.querySelector('.tela:not(.sai)')) vai(sel + d.passa); return; } if (d.cfg && !d.estado){ poeCfg(d.cfg); mira(); return; }
  if (d.deck !== undefined && d.estado === undefined){ meuDeck = d.deck; texto(); return; } if (!d.estado) return;
  poeCfg(d.cfg); E = Object.assign({batalha:1, vencidas:[]}, d.estado); livre = !!d.livre; meuDeck = d.deck || '';
  $('#qOuro').textContent = Number(d.ouro || 0).toLocaleString(window.LINGUA === 'en' ? 'en-US' : 'pt-BR'); document.querySelectorAll('#cab [data-se]').forEach(b => { const abre = {fim:venceu(15) || E.batalha > 15 || livre, campanha:!d.soAbismo}[b.dataset.se], porta = cfg.embutido && b.dataset.acao === 'abismo'; b.hidden = !abre && !porta; if (porta) b.innerHTML = abre ? 'O Abismo' : '<svg><use href="#cad"/></svg><span>O Abismo</span>'; b.classList.toggle('fechada', !abre); });
  BAT.forEach((b, i) => { if (!b.passa) NOS[i].querySelector('.im').style.backgroundImage = `url("${arte(b)}")`; }); TR.forEach(s => pinta(s, s.i + 1 < E.batalha ? 1 : 0));
  const passagem = ULT > 15 && d.concluido, n = passagem ? 15 : d.venceu, anda = n && n < ULT && E.batalha === n + 1; sel = 0; if (portal) portal.classList.toggle('on', E.batalha > 15 && !anda);
  if (anda && passagem){ const r = E.batalha; E.batalha = 15; pinta(TR[14], 0); vai(15, true); corta(); pronto = true; fimDoMundo(() => { E.batalha = r; setTimeout(() => avanca(15), 700); }); return; }
  if (anda){ sel = n; classes(); mira(); corta(); texto(); pronto = true; avanca(n); } else { vai(d.batalha || Math.min(ULT, E.batalha), true); corta(); pronto = true; }
  if (d.chegou) chegada(); if (d.concluido) fimDoMundo(); });
document.querySelectorAll('#cab [data-acao]').forEach(b => b.onclick = () => b.classList.contains('fechada') ? vai(ULT) : pai({acao:b.dataset.acao, nome:b.dataset.nome}));   // o Abismo trancado leva até o portal, que diz como abrir
addEventListener('click', e => { if (cfg.embutido && e.target.closest('button')) pai({acao:'clique', x:e.clientX, y:e.clientY}); }, true);
let roda = 0, tRoda = 0; addEventListener('wheel', e => { if (preso || document.querySelector('.tela:not(.sai)')) return; const a = performance.now(); if (a - tRoda < 230) return; roda += e.deltaY; if (Math.abs(roda) < 40) return; tRoda = a; vai(sel + (roda > 0 ? 1 : -1)); roda = 0; }, {passive:true});
let dedo = null; addEventListener('touchstart', e => { dedo = e.touches[0].clientY; }, {passive:true}); addEventListener('touchmove', e => { if (dedo === null || preso) return; const d = dedo - e.touches[0].clientY; if (Math.abs(d) > 70){ dedo = e.touches[0].clientY; vai(sel + (d > 0 ? 1 : -1)); } }, {passive:true});
addEventListener('keydown', e => { if (preso || document.querySelector('.tela:not(.sai)')) return; if (e.key === 'ArrowDown' || e.key === 'ArrowRight'){ vai(sel + 1); e.preventDefault(); } if (e.key === 'ArrowUp' || e.key === 'ArrowLeft'){ vai(sel - 1); e.preventDefault(); } if (e.key === 'Enter' && !(document.activeElement && document.activeElement.closest('#tx,#cab'))){ const j = $('#bJoga'); if (j) j.click(); } if (e.key === 'Escape') pai({acao:'fechar'}); });
addEventListener('mousemove', e => { rato = [e.clientX / innerWidth * 2 - 1, e.clientY / innerHeight * 2 - 1]; });
addEventListener('resize', mede); mede(); classes(); requestAnimationFrame(quadro); pai({acao:'pronta'});
