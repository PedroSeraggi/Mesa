// Evento de Natal na partida contra o Papai Noel: música natalina (natal/musica-natal.mp3) que troca para a do
// Krampus (natal/musica-krampus.mp3) quando ele desperta; se os arquivos faltarem, uma caixinha de música sintetizada
// (Jingle Bells, domínio público) faz o papel, e neve caindo sobre a mesa que vira brasas na fase 2.
// Observa a partida (variáveis globais E, cfgApp e musica do index.html) a cada meio segundo.
(function(){
  // ---------------- música ----------------
  let ctx = null, mestre = null, faseTocando = 0, loopT = null, pausouMusica = false;
  const N = {C5: 523.25, D5: 587.33, E5: 659.25, F5: 698.46, G5: 783.99, A5: 880, B4: 493.88, A4: 440, G4: 392, E4: 329.63, C4: 261.63, Eb5: 622.25, Ab4: 415.3, Bb4: 466.16};
  // refrão de Jingle Bells (James Lord Pierpont, 1857): [nota, tempos]
  const JINGLE = [['E5',1],['E5',1],['E5',2],['E5',1],['E5',1],['E5',2],['E5',1],['G5',1],['C5',1.5],['D5',.5],['E5',4],
                  ['F5',1],['F5',1],['F5',1.5],['F5',.5],['F5',1],['E5',1],['E5',1],['E5',.5],['E5',.5],['E5',1],['D5',1],['D5',1],['E5',1],['D5',2],['G5',2]];
  // a mesma melodia, lenta e torta, em menor: o Krampus cantarolando
  const TORTA = JINGLE.map(([n, t]) => [({E5:'Eb5', G5:'G5', C5:'C5', D5:'D5', F5:'F5'})[n] || n, t]);
  const vol = () => (typeof cfgApp !== 'undefined' ? (cfgApp.volume ?? 35) : 35) / 100;
  function abrir(){
    if (ctx) return true;
    try { ctx = new (window.AudioContext || window.webkitAudioContext)(); } catch(e){ return false; }
    mestre = ctx.createGain(); mestre.gain.value = 0; mestre.connect(ctx.destination);
    return true;
  }
  function caixinha(f, t, dur, g, detune){   // timbre de caixinha de música: seno + harmônico, ataque curto
    [[1, 1], [2, .35], [3.01, .12]].forEach(([h, a]) => {
      const o = ctx.createOscillator(), ga = ctx.createGain();
      o.type = 'sine'; o.frequency.value = f * h; if (detune) o.detune.value = detune;
      ga.gain.setValueAtTime(0, t); ga.gain.linearRampToValueAtTime(g * a, t + .008); ga.gain.exponentialRampToValueAtTime(.0005, t + dur * 2.2 + .3);
      o.connect(ga).connect(mestre); o.start(t); o.stop(t + dur * 2.2 + .4);
    });
  }
  function guizo(t, g){   // sininho do trenó: ruído agudo curto
    const b = ctx.createBuffer(1, ctx.sampleRate * .12, ctx.sampleRate), d = b.getChannelData(0);
    for (let i = 0; i < d.length; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / d.length, 3);
    const s = ctx.createBufferSource(); s.buffer = b;
    const f = ctx.createBiquadFilter(); f.type = 'highpass'; f.frequency.value = 6500;
    const ga = ctx.createGain(); ga.gain.value = g; s.connect(f).connect(ga).connect(mestre); s.start(t);
  }
  function batida(t, g){   // coração/tambor grave
    const o = ctx.createOscillator(), ga = ctx.createGain();
    o.type = 'sine'; o.frequency.setValueAtTime(70, t); o.frequency.exponentialRampToValueAtTime(38, t + .25);
    ga.gain.setValueAtTime(g, t); ga.gain.exponentialRampToValueAtTime(.001, t + .35);
    o.connect(ga).connect(mestre); o.start(t); o.stop(t + .4);
  }
  let drone = null;
  function ligarDrone(){
    if (drone) return;
    const o1 = ctx.createOscillator(), o2 = ctx.createOscillator(), f = ctx.createBiquadFilter(), ga = ctx.createGain(), lfo = ctx.createOscillator(), lg = ctx.createGain();
    o1.type = 'sawtooth'; o1.frequency.value = 55; o2.type = 'sawtooth'; o2.frequency.value = 55 * 1.06;   // um semitom torto
    f.type = 'lowpass'; f.frequency.value = 240; lfo.frequency.value = .08; lg.gain.value = 120; lfo.connect(lg).connect(f.frequency);
    ga.gain.value = .0; ga.gain.linearRampToValueAtTime(.09, ctx.currentTime + 4);
    o1.connect(f); o2.connect(f); f.connect(ga).connect(mestre); [o1, o2, lfo].forEach(o => o.start());
    drone = {para(){ ga.gain.linearRampToValueAtTime(0, ctx.currentTime + 1.5); setTimeout(() => [o1, o2, lfo].forEach(o => { try { o.stop(); } catch(e){} }), 1700); }};
  }
  function tocarVolta(fase){   // agenda uma volta da melodia e marca a próxima
    if (!ctx || faseTocando !== fase) return;
    const bpm = fase === 1 ? 150 : 62, b = 60 / bpm; let t = ctx.currentTime + .1;
    const mel = fase === 1 ? JINGLE : TORTA;
    mel.forEach(([n, d]) => {
      if (fase === 1) caixinha(N[n], t, d * b, .11);
      else caixinha(N[n] / 2, t, d * b, .07, (Math.random() - .5) * 40);   // uma oitava abaixo e desafinada
      t += d * b;
    });
    const total = mel.reduce((a, [, d]) => a + d, 0);
    for (let i = 0; i < total; i++){
      const ti = ctx.currentTime + .1 + i * b;
      if (fase === 1){ guizo(ti, .05); if (i % 2 === 1) guizo(ti + b / 2, .03); if (i % 4 === 0) caixinha(N.C4, ti, b, .05); }
      else if (i % 2 === 0){ batida(ti, .35); batida(ti + .22, .2); }   // tum-tum
    }
    const pausa = fase === 1 ? 6 : 3;   // um respiro entre as voltas
    loopT = setTimeout(() => tocarVolta(fase), (total * b + pausa) * 1000);
  }
  // ---- as faixas gravadas (preferidas) ----
  const FAIXAS = {1: 'natal/musica-natal.mp3', 2: 'natal/musica-krampus.mp3'}, faixa = {}, falhou = {};
  let faixaAtual = 0, faseFaixa = 0;
  function fade(el, alvo, ms, fim){
    const ini = el.volume, t0 = performance.now();
    const p = () => { const k = Math.min(1, (performance.now() - t0) / ms); el.volume = Math.max(0, Math.min(1, ini + (alvo - ini) * k)); if (k < 1) requestAnimationFrame(p); else if (fim) fim(); };
    requestAnimationFrame(p);
  }
  function tocarFaixa(fase){   // true se assumiu a música desta fase
    if (faseFaixa === fase) return true;
    const antiga = faixaAtual ? faixa[faixaAtual] : null;
    if (antiga){ const a = antiga; fade(a, 0, 1500, () => a.pause()); }
    faixaAtual = 0; faseFaixa = 0;
    if (!fase || falhou[fase]) return false;
    let el = faixa[fase];
    if (!el){
      el = faixa[fase] = new Audio(FAIXAS[fase]); el.loop = true; el.preload = 'auto';
      el.addEventListener('error', () => { falhou[fase] = true; if (faseFaixa === fase){ faseFaixa = 0; faixaAtual = 0; faseTocando = -1; } });
    }
    if (fase === 2) el.currentTime = 0;   // a do Krampus sempre começa do início, junto com a transformação
    el.volume = 0; faixaAtual = faseFaixa = fase;
    el.play().then(() => fade(el, Math.min(1, vol() * .9), 2500)).catch(() => {});   // antes do primeiro clique o navegador segura; o pointerdown tenta de novo
    return true;
  }
  window.natalVolume = () => { const el = faixaAtual && faixa[faixaAtual]; if (el && !el.paused) el.volume = Math.min(1, vol() * .9); };
  document.addEventListener('pointerdown', () => { const el = faixaAtual && faixa[faixaAtual]; if (el && el.paused) el.play().then(() => fade(el, Math.min(1, vol() * .9), 1500)).catch(() => {}); }, {passive: true});

  function tocarFase(fase){
    if (faseTocando === fase) return;
    if (fase && typeof musica !== 'undefined' && typeof cfgApp !== 'undefined' && cfgApp.musica && !pausouMusica){ musica.desligar(); pausouMusica = true; }
    if (tocarFaixa(fase)){ faseTocando = fase; clearTimeout(loopT); if (drone){ drone.para(); drone = null; } if (mestre && ctx) mestre.gain.linearRampToValueAtTime(0, ctx.currentTime + 1); return; }
    clearTimeout(loopT);
    if (fase === 0){
      faseTocando = 0; if (drone){ drone.para(); drone = null; }
      if (mestre) mestre.gain.linearRampToValueAtTime(0, ctx.currentTime + 1);
      if (pausouMusica && typeof cfgApp !== 'undefined' && cfgApp.musica && typeof musica !== 'undefined') musica.ligar();
      pausouMusica = false; return;
    }
    if (!abrir()) return;
    if (ctx.state === 'suspended') ctx.resume();
    if (typeof musica !== 'undefined' && typeof cfgApp !== 'undefined' && cfgApp.musica){ musica.desligar(); pausouMusica = true; }
    faseTocando = fase;
    mestre.gain.cancelScheduledValues(ctx.currentTime); mestre.gain.setValueAtTime(mestre.gain.value, ctx.currentTime);
    mestre.gain.linearRampToValueAtTime(vol() * .9, ctx.currentTime + 2);
    if (fase === 2) ligarDrone(); else if (drone){ drone.para(); drone = null; }
    tocarVolta(fase);
  }
  document.addEventListener('pointerdown', () => { if (ctx && ctx.state === 'suspended') ctx.resume(); }, {passive: true});

  // ---------------- neve / brasas sobre a mesa ----------------
  const cv = document.createElement('canvas'); cv.id = 'natalClima';
  cv.style.cssText = 'position:fixed;inset:0;width:100vw;height:100vh;pointer-events:none;z-index:40;opacity:0;transition:opacity 1.5s';
  const pôr = () => { if (!cv.isConnected && document.body) document.body.appendChild(cv); };
  document.addEventListener('DOMContentLoaded', pôr); pôr();
  const g = cv.getContext('2d'); let parts = [], climaFase = 0, rodando = false, W = 0, H = 0;
  function nova(fase, topo){
    return fase === 1
      ? {x: Math.random() * W, y: topo ? -10 : Math.random() * H, r: .8 + Math.random() * 2.4, vy: .35 + Math.random() * .9, f: Math.random() * 6, a: .35 + Math.random() * .5}
      : {x: Math.random() * W, y: topo ? H + 10 : Math.random() * H, r: .7 + Math.random() * 2, vy: -(.5 + Math.random() * 1.3), f: Math.random() * 6, a: .5 + Math.random() * .5};
  }
  function passo(){
    if (!climaFase){ rodando = false; g.clearRect(0, 0, W, H); return; }
    if (W !== innerWidth || H !== innerHeight){ W = cv.width = innerWidth; H = cv.height = innerHeight; }
    g.clearRect(0, 0, W, H);
    const alvo = climaFase === 1 ? 110 : 80;
    while (parts.length < alvo) parts.push(nova(climaFase, parts.length > alvo * .5));
    for (const p of parts){
      p.f += .02; p.y += p.vy; p.x += Math.sin(p.f) * (climaFase === 1 ? .5 : .8);
      if (climaFase === 1){ g.fillStyle = `rgba(255,255,255,${p.a})`; g.beginPath(); g.arc(p.x, p.y, p.r, 0, 7); g.fill(); }
      else { const pisca = .6 + Math.sin(p.f * 6) * .4; g.fillStyle = `rgba(255,${120 + Math.floor(pisca * 80)},40,${p.a * pisca})`; g.shadowColor = '#ff5a1a'; g.shadowBlur = 8;
        g.beginPath(); g.arc(p.x, p.y, p.r, 0, 7); g.fill(); g.shadowBlur = 0; }
    }
    parts = parts.filter(p => climaFase === 1 ? p.y < H + 10 : p.y > -10);
    requestAnimationFrame(passo);
  }
  function clima(fase){
    if (typeof cfgApp !== 'undefined' && cfgApp.reduzir) fase = 0;   // "reduzir movimento" desliga
    if (climaFase === fase) return;
    if (fase !== climaFase) parts = [];
    climaFase = fase; cv.style.opacity = fase ? (fase === 1 ? '.85' : '.95') : '0';
    cv.style.background = fase === 2 ? 'radial-gradient(ellipse at 50% 50%,transparent 55%,#5a0a0a44 100%)' : 'none';
    if (fase && !rodando){ rodando = true; requestAnimationFrame(passo); }
  }

  // ---------------- a Lista à vista: medidor de bonzinho a malcriado ----------------
  const est = document.createElement('style');
  est.textContent = `
#listaNoel{position:fixed;top:58px;left:50%;transform:translateX(-50%);z-index:60;width:min(420px,70vw);padding:8px 14px 10px;border-radius:12px;pointer-events:none;
  background:linear-gradient(180deg,#1a0e0aee,#0c0605ee);box-shadow:0 0 0 1px #c9a24a66,0 8px 24px #000c;font-family:'EB Garamond',serif;color:#f3e6c8;display:none}
#listaNoel.on{display:block}
#listaNoel .tit{text-align:center;font-family:Cinzel,serif;font-size:11px;letter-spacing:.18em;color:#e8c870;margin-bottom:24px}
#listaNoel .nv{position:absolute;bottom:calc(100% + 8px);transform:translateX(-50%);white-space:nowrap;font:600 15px/1 'EB Garamond',serif;color:#fff;text-shadow:0 1px 3px #000;transition:left .9s cubic-bezier(.3,1.4,.4,1),color .4s}
#listaNoel .trilho{position:relative;height:12px;border-radius:999px;background:linear-gradient(90deg,#3fae5a,#8fd06a 30%,#e8d870 50%,#e88a3a 70%,#c8202a 88%,#5a0a14);box-shadow:inset 0 1px 3px #000a}
#listaNoel .marca{position:absolute;top:50%;width:20px;height:20px;border-radius:50%;transform:translate(-50%,-50%);background:#fff;box-shadow:0 0 0 3px #2a1408,0 0 12px #fff;transition:left .9s cubic-bezier(.3,1.4,.4,1)}
#listaNoel .pontas{display:flex;justify-content:space-between;font-size:11px;color:#c9b48a;margin-top:4px}
#listaNoel .ult{font-size:13px;color:#dccfb4;margin-top:3px;min-height:17px;text-align:center}
#listaNoel .min{position:absolute;top:5px;right:7px;width:22px;height:22px;border:0;border-radius:6px;background:transparent;color:#c9b48a;font:700 16px/1 Cinzel,serif;cursor:pointer;pointer-events:auto;padding:0}
#listaNoel .min:hover{background:#ffffff18;color:#fff}
#listaNoel .mini{display:none}
#listaNoel.minimizada{width:auto;padding:6px 38px 6px 14px;pointer-events:auto;cursor:pointer}
#listaNoel.minimizada>:not(.min):not(.mini){display:none}
#listaNoel.minimizada .mini{display:flex;align-items:center;gap:8px;font:600 14px/1 'EB Garamond',serif;white-space:nowrap}
#listaNoel .mini i{width:10px;height:10px;border-radius:50%;box-shadow:0 0 6px currentColor;background:currentColor}
#listaNoel .mini small{font-family:Cinzel,serif;font-size:10px;letter-spacing:.14em;color:#e8c870}
#listaNoel .relogio{display:flex;align-items:center;gap:8px;margin-top:7px;padding-top:6px;border-top:1px solid #ffffff14;font-size:12.5px;color:#c9d8f0}
#listaNoel .relogio .bar{flex:1;height:5px;border-radius:999px;background:#00000088;overflow:hidden}
#listaNoel .relogio .bar i{display:block;height:100%;width:0;background:linear-gradient(90deg,#6ab8ff,#c8a0ff,#ff5a5a);transition:width .8s}
#listaNoel .relogio.meia{color:#ff9a8a;font-weight:600}
#listaNoel.minimizada .relogio{display:none}
#listaNoel .saco{display:none}
#listaNoel.kr{background:linear-gradient(180deg,#2a0608ee,#0c0203ee);box-shadow:0 0 0 1px #ff3a2a88,0 0 24px #ff2a0a44,0 8px 24px #000c}
#listaNoel.kr>.tit,#listaNoel.kr>.trilho,#listaNoel.kr>.pontas,#listaNoel.kr>.ult{display:none}
#listaNoel.kr .saco{display:block}
#listaNoel.kr.minimizada .saco{display:none}
#listaNoel .saco .tit{color:#ff9a8a;margin-bottom:8px}
#listaNoel .vagas{display:flex;gap:6px;justify-content:center}
#listaNoel .vaga{width:52px;height:40px;border-radius:7px;border:1px dashed #ff6a5a55;background:#00000066 center/cover;position:relative;transition:transform .3s}
#listaNoel .vaga.cheia{border:1px solid #ff6a5a;box-shadow:0 0 10px #ff2a0a66;filter:saturate(.6) sepia(.3)}
#listaNoel .vaga.nova{animation:skEntra .7s cubic-bezier(.3,1.5,.4,1)}
@keyframes skEntra{from{transform:translateY(-30px) scale(.4);opacity:0}}
#listaNoel .resg{margin-top:8px;font-size:12.5px;text-align:center;color:#f0c8b8}
#listaNoel .resg .bar{height:6px;border-radius:999px;background:#00000088;margin-top:4px;overflow:hidden}
#listaNoel .resg .bar i{display:block;height:100%;width:0;background:linear-gradient(90deg,#8fe08a,#e8f070);transition:width .6s}
#listaNoel .pop{position:absolute;top:-6px;font:700 18px/1 Cinzel,serif;transform:translateX(-50%);animation:lnPop 1.6s ease-out forwards;text-shadow:0 2px 4px #000}
@keyframes lnPop{0%{opacity:0;transform:translate(-50%,6px) scale(.6)}15%{opacity:1;transform:translate(-50%,-6px) scale(1.2)}100%{opacity:0;transform:translate(-50%,-34px)}}
#listaNoel.treme{animation:lnTreme .45s}
@keyframes lnTreme{20%,60%{transform:translateX(calc(-50% - 6px))}40%,80%{transform:translateX(calc(-50% + 6px))}}`;
  document.head.appendChild(est);
  const ln = document.createElement('div'); ln.id = 'listaNoel';
  ln.innerHTML = `<div class="tit">LISTA DO PAPAI NOEL</div><div class="trilho"><b class="nv" style="left:50%">Na corda bamba</b><div class="marca" style="left:50%"></div></div>
    <div class="pontas"><span>Bonzinho</span><span>Malcriado</span></div><div class="ult"></div>
    <div class="saco"><div class="tit">SACO DO KRAMPUS</div><div class="vagas">${'<div class="vaga"></div>'.repeat(5)}</div>
      <div class="resg"><span>Cause 5 de dano no Krampus para resgatar uma carta</span><div class="bar"><i></i></div></div></div>
    <div class="relogio"><span>Meia-noite em 12 turnos dele</span><div class="bar"><i></i></div></div>
    <div class="mini"><small>LISTA</small><i></i><span>Na corda bamba</span></div><button class="min" title="Minimizar a Lista">–</button>`;
  const minimizar = (on) => { ln.classList.toggle('minimizada', on); ln.querySelector('.min').textContent = on ? '+' : '–'; ln.querySelector('.min').title = on ? 'Abrir a Lista' : 'Minimizar a Lista';
    try { localStorage.setItem('listaNoelMin', on ? '1' : ''); } catch(e){} };
  ln.addEventListener('click', e => { if (e.target.closest('.min') || ln.classList.contains('minimizada')) minimizar(!ln.classList.contains('minimizada')); });
  try { if (localStorage.getItem('listaNoelMin')) minimizar(true); } catch(e){}
  const pôrLn = () => { if (!ln.isConnected && document.body) document.body.appendChild(ln); };
  document.addEventListener('DOMContentLoaded', pôrLn); pôrLn();
  const nivelCor = v => v >= 6 ? '#ff5a5a' : v >= 3 ? '#ff9a5a' : v >= -1 ? '#f3e0a0' : '#8fe08a';
  let listaVal = null, listaVistas = 0;
  let sacoVisto = '';
  function atualizarSaco(E_, eu){
    const msgs = (E_.log || []).map(l => String(l.msg || '').replace(/<[^>]*>/g, '')).filter(m => m.startsWith('Saco do Krampus: '));
    const chave = msgs.length + '|' + (msgs[msgs.length - 1] || '');
    if (chave === sacoVisto) return; const antes = sacoVisto; sacoVisto = chave;
    const cartas = []; let resg = 0, nova = null;
    const sfx = ' no saco de ' + eu.nome + '.', fug = ' fugiu do saco de ' + eu.nome + '!';
    for (const m0 of msgs){
      const m = m0.slice(17);
      let k = m.indexOf(sfx); if (m.startsWith('o Krampus enfiou ') && k > 0){ nova = m.slice(17, k); cartas.push(nova); continue; }
      k = m.indexOf(fug); if (k > 0){ const c = m.slice(0, k), i = cartas.indexOf(c); if (i >= 0) cartas.splice(i, 1); continue; }
      const pre = 'resgate de ' + eu.nome + ' ';
      if (m.startsWith(pre)) resg = parseInt(m.slice(pre.length), 10) || 0;
    }
    ln.querySelectorAll('.vaga').forEach((v, i) => {
      const c = cartas[i]; v.classList.toggle('cheia', !!c); v.style.backgroundImage = c ? `url('${typeof imgCarta === 'function' ? imgCarta({nome: c}, 'art') : ''}')` : ''; v.title = c || '';
      v.classList.toggle('nova', !!antes && !!c && c === nova && i === cartas.length - 1);
    });
    ln.querySelector('.resg span').textContent = cartas.length ? `Resgate: ${resg}/5 de dano no Krampus` : 'O saco está vazio';
    ln.querySelector('.resg i').style.width = (cartas.length ? resg / 5 * 100 : 0) + '%';
    const mi = ln.querySelector('.mini'); mi.querySelector('small').textContent = 'SACO'; mi.querySelector('span').textContent = cartas.length + '/5'; mi.querySelector('i').style.color = cartas.length >= 4 ? '#ff5a5a' : cartas.length ? '#ff9a5a' : '#8fe08a';
    if (antes){ ln.classList.remove('treme'); void ln.offsetWidth; ln.classList.add('treme'); }
  }
  function atualizarRelogio(E_){
    const ls = (E_.log || []).map(l => String(l.msg || '').replace(/<[^>]*>/g, '')).filter(m => m.startsWith('Relógio do Papai Noel: '));
    const m = ls.length && ls[ls.length - 1].match(/^Relógio do Papai Noel: (\d+)\/(\d+)/);
    const rl = ln.querySelector('.relogio'); if (!m){ rl.querySelector('span').textContent = 'Meia-noite em 12 turnos dele'; return; }
    const n = +m[1], max = +m[2], meia = n >= max;
    rl.classList.toggle('meia', meia);
    rl.querySelector('span').textContent = meia ? 'Passou da meia-noite: 5 de vida por turno dele' : `Meia-noite em ${max - n} ${max - n === 1 ? 'turno' : 'turnos'} dele`;
    rl.querySelector('i').style.width = Math.min(100, n / max * 100) + '%';
  }
  function atualizarLista(E_, ativo, kr){
    ln.classList.toggle('on', ativo);
    ln.classList.toggle('kr', !!kr);
    if (!ativo){ listaVal = null; listaVistas = 0; sacoVisto = ''; return; }
    const eu = (E_.jogo.jogadores || []).find(j => j.eu) || {};
    atualizarRelogio(E_);
    if (kr) return atualizarSaco(E_, eu);
    const linhas = (E_.log || []).map(l => String(l.msg || '').replace(/<[^>]*>/g, '')).filter(m => m.startsWith('Lista do Papai Noel: ' + (eu.nome || '') + ' '));
    if (!linhas.length){ if (listaVal === null){ listaVal = 0; } return; }
    const m = linhas[linhas.length - 1].slice(('Lista do Papai Noel: ' + (eu.nome || '') + ' ').length).match(/^()(.+) \(([+-]\d+)\)\. Total: (-?\d+), (.+)\.$/);
    if (m) m.splice(1, 1);   // tira o grupo vazio: m[1] motivo, m[2] delta, m[3] total, m[4] nível
    if (!m) return;
    const v = +m[3];
    if (linhas.length === listaVistas && v === listaVal) return;
    const novo = listaVistas && linhas.length > listaVistas;   // mudou com a página aberta: anima
    listaVistas = linhas.length; listaVal = v;
    const pos = (v + 10) / 20 * 100;
    ln.querySelector('.marca').style.left = pos + '%';
    const mi = ln.querySelector('.mini'); mi.querySelector('span').textContent = (window.t ? t(m[4]) : m[4]) + ' (' + (v > 0 ? '+' : '') + v + ')'; mi.querySelector('i').style.color = nivelCor(v);
    const nv = ln.querySelector('.nv'); nv.textContent = (window.t ? t(m[4]) : m[4]); nv.style.color = nivelCor(v); nv.style.left = Math.max(12, Math.min(88, pos)) + '%';
    { const u = m[1].charAt(0).toUpperCase() + m[1].slice(1) + ' (' + m[2] + ')'; ln.querySelector('.ult').textContent = (window.t ? t(u) : u); }
    if (novo){
      const pop = document.createElement('div'); pop.className = 'pop'; pop.textContent = m[2]; pop.style.left = pos + '%'; pop.style.color = +m[2] > 0 ? '#ff6a5a' : '#8fe08a';
      ln.querySelector('.trilho').appendChild(pop); setTimeout(() => pop.remove(), 1700);
      if (+m[2] > 0){ ln.classList.remove('treme'); void ln.offsetWidth; ln.classList.add('treme'); }
    }
  }

  setInterval(() => {
    const E_ = (typeof E !== 'undefined') ? E : null;
    const js = (E_ && E_.jogo && E_.jogo.jogadores) || [];
    const temNoel = js.some(j => /Papai Noel/.test(j.nome || '')) && E_.fase !== 'lobby';
    const fim = !!(E_ && (E_.fase === 'fim' || E_.resultado));
    const kr = typeof window.krampusDesperto === 'function' ? window.krampusDesperto() : (E_.log || []).some(l => /Krampus desperta/.test(l.msg || ''));
    const fase = !temNoel || fim ? 0 : (kr ? 2 : 1);
    clima(fase);
    atualizarLista(E_, fase > 0, fase === 2);
    tocarFase(typeof cfgApp !== 'undefined' && cfgApp.musica === false ? 0 : fase);
  }, 500);
})();
