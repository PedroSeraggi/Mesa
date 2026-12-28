// Mundo 2, batalha 12: Os Refeitos. Antes do próprio combate, cada um pode refazer uma criatura sua: +2/+2 a cada acerto, com a chance caindo
// (90, 75, 60...); se falhar, ela morre e volta do outro lado. A regra mora no plugin do XMage (MesaChefeRefeitos); aqui se leem a partida (E),
// os pedidos e o registro, e se desenham a escolha, a caixa de costelas, a barra da sorte e as cartas refeitas. Nada disto roda fora desta luta.
(function(){
  const en = ()=> window.LINGUA === 'en', T = (pt, ing)=> en() ? ing : pt;
  const jogs = ()=> (typeof E !== 'undefined' && E && E.jogo && E.jogo.jogadores) || [];
  const naLuta = ()=> E && E.fase === 'jogo' && jogs().length === 2 && jogs().some(p=>/Refeitos/.test(p.nome||''));
  const calmo = ()=> typeof cfgApp !== 'undefined' && cfgApp.reduzir;
  const limpo = s=> (typeof semHtml === 'function' ? semHtml(s||'') : String(s||'').replace(/<[^>]+>/g, '')).replace(/\s+/g, ' ').trim();
  const eu = ()=> jogs().find(p=>p.eu) || jogs()[0], chance = n=> Math.max(10, 90 - 15*n);
  const vezes = c=>{ const r = (c.regras||[]).map(x=>/Refeita (\d+) vez/.exec(x)).find(Boolean); return r ? +r[1] : 0; };
  const dorme = ms=> new Promise(r=>setTimeout(r, ms));
  let jogoLido = null, lidas = null, entendi = false, cena = null, fila = [], tocando = false, marcaTxt = '';
  const vistas = new Map();   // nome -> carta (para achar a imagem de fichas e de quem já saiu da mesa)

  // ---------------- desenho ----------------
  const DEFS = `<defs>
    <linearGradient id="rfOsso" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fdf3da"/><stop offset=".45" stop-color="#d9c39a"/><stop offset="1" stop-color="#7d6040"/></linearGradient>
    <linearGradient id="rfCarne" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#d8404a"/><stop offset=".5" stop-color="#8f1522"/><stop offset="1" stop-color="#3b0710"/></linearGradient>
    <radialGradient id="rfLuz"><stop offset="0" stop-color="#ff5a4d" stop-opacity=".55"/><stop offset=".55" stop-color="#9c1222" stop-opacity=".28"/><stop offset="1" stop-color="#3b0710" stop-opacity="0"/></radialGradient></defs>`;
  // uma costela do lado direito: sai da espinha, abre e fecha em ponta por cima da borda da carta (x=0 é o meio)
  const costela = (y, l, cai)=>`M4 ${y - 7}C${l*.55} ${y - 30} ${l} ${y - 16} ${l} ${y + 22}C${l} ${y + 48 + cai} ${l*.78} ${y + 62 + cai} ${l*.5} ${y + 64 + cai}C${l*.72} ${y + 52 + cai} ${l - 17} ${y + 42} ${l - 17} ${y + 22}C${l - 17} ${y + 2} ${l*.55} ${y - 10} 4 ${y + 8}Z`;
  // só a ponta, da dobra em diante: é o que passa na frente da carta
  const garra = (y, l, cai)=>`M${l} ${y + 12}C${l} ${y + 46 + cai} ${l*.78} ${y + 62 + cai} ${l*.5} ${y + 64 + cai}C${l*.72} ${y + 52 + cai} ${l - 17} ${y + 42} ${l - 17} ${y + 12}Z`;
  const PARES = [[46, 128, 0], [100, 146, 4], [154, 146, 8], [208, 126, 10]];
  const costelas = frente=> PARES.map(([y, l, c], i)=>['', ' transform="scale(-1 1)"'].map(t=>`<g${t}><g class="cost">${frente ? `<path d="${garra(y, l, c)}" fill="url(#rfOsso)"/><path d="M${l} ${y + 12}C${l} ${y + 46 + c} ${l*.78} ${y + 62 + c} ${l*.5} ${y + 64 + c}C${l*.72} ${y + 52 + c} ${l - 17} ${y + 42} ${l - 17} ${y + 12}" fill="none" stroke="#2a1510" stroke-width="1.600"/>`
    : `<path d="${costela(y, l, c)}" fill="url(#rfOsso)" stroke="#2a1510" stroke-width="1.600"/><path d="M8 ${y - 2}C${l*.55} ${y - 20} ${l - 9} ${y - 8} ${l - 8} ${y + 20}" fill="none" stroke="#fff8e4" stroke-width="1.500" opacity=".55"/><path d="M2 ${y - 9}C22 ${y - 18} 34 ${y - 17} 44 ${y - 16}C34 ${y - 6} 22 ${y + 2} 2 ${y + 10}Z" fill="url(#rfCarne)"/>`}</g></g>`).join('')).join('');
  const ESPINHA = Array.from({length:9}, (_, i)=>`<path d="M-15 ${10 + i*31}h30l7 9-7 11h-30l-7-11z" fill="url(#rfOsso)" stroke="#2a1510" stroke-width="1.500"/>`).join('');
  const CORACAO = `<g class="rfPulsa"><path d="M0 22C-26 2 -24 -20 -9 -21C-3 -21 0 -16 0 -12C0 -16 4 -23 12 -21C27 -17 24 4 0 22Z" fill="url(#rfCarne)" stroke="#2a0509" stroke-width="1.500"/><path d="M-6 -20C-8 -30 -3 -35 1 -36M8 -21C8 -29 13 -32 18 -32" fill="none" stroke="#a81a28" stroke-width="5" stroke-linecap="round"/><path d="M-14 -8C-13 -14 -9 -16 -6 -15" fill="none" stroke="#ff9a92" stroke-width="2" stroke-linecap="round"/></g>`;

  const css = document.createElement('style');
  css.textContent = `
.lutaRefeitos #mesa.m3d{background:linear-gradient(#1b0408a6,#14030699 45%,#080103e0),url(refeitos/lua.jpg) 50% 35%/cover no-repeat}
.rfPulsa{animation:rfPulsa 1.25s ease-in-out infinite}@keyframes rfPulsa{0%,55%,100%{transform:scale(1)}12%{transform:scale(1.13)}24%{transform:scale(1.02)}34%{transform:scale(1.08)}}
#rfMini{position:fixed;z-index:20;width:190px;text-align:center;pointer-events:none;color:#f0dcc4;font-family:'EB Garamond',Georgia,serif;text-shadow:0 1px 3px #000,0 0 10px #000;transform:translateX(-50%);transition:opacity .3s}
#rfMini::before{content:'';position:absolute;inset:-4% -14%;z-index:-1;background:radial-gradient(closest-side,#0c0204cc,#0c020480 55%,transparent)}
#rfMini svg{display:block;width:62%;margin:0 auto 2px;height:auto;overflow:visible;filter:drop-shadow(0 4px 5px #000b)}
#rfMini .txt{font-size:16px;line-height:1.2;white-space:pre-line}#rfMini .txt b{color:#ffb3a0;font-weight:600}
#rfCena{position:fixed;z-index:8800;display:flex;align-items:center;justify-content:center;color:#f3e3cf;font-family:'EB Garamond',Georgia,serif;opacity:0;transition:opacity .3s;background:radial-gradient(60% 75% at 50% 46%,#170307f2,#170307dc 55%,#1703078c 85%,#1703074d)}
#rfCena.on{opacity:1}#rfCena.on.olhar{opacity:0;pointer-events:none;visibility:hidden;transition:opacity .25s,visibility 0s .25s}
#rfCena .palco{position:relative;width:640px;height:600px;flex:none}#rfCena .altar{position:absolute;inset:0 0 auto;height:390px}
#rfCena .altar svg{position:absolute;left:120px;top:0;width:400px;height:380px;overflow:visible;pointer-events:none}
#rfCena .carta-rf{position:absolute;left:228px;top:36px;width:184px;height:257px;border-radius:9px;background:#170b0a center/cover no-repeat;box-shadow:0 0 34px #c81e2f88,0 14px 30px #000c;transition:filter .3s}
#rfCena .carta-rf .pt{position:absolute;right:-12px;bottom:-14px;min-width:74px;padding:3px 10px 5px;text-align:center;background:#2a070d;box-shadow:0 0 0 2px #d9c39a;font:700 25px 'Cinzel',Georgia,serif;color:#fff0d6}
#rfCena .cost{transition:transform .5s cubic-bezier(.4,0,.2,1.3)}#rfCena[data-n="0"] .cost{transform:scaleX(1.34)}#rfCena[data-n="1"] .cost{transform:scaleX(1.2)}#rfCena[data-n="2"] .cost{transform:scaleX(1.08)}#rfCena[data-n="3"] .cost{transform:none}#rfCena[data-n="4"] .cost{transform:scaleX(.93)}
#rfCena .baixo{position:absolute;left:0;right:0;top:352px;text-align:center;text-shadow:0 2px 6px #000}
#rfCena h2{margin:0;font:700 25px/1.2 'Cinzel',Georgia,serif;color:#f6d9b4}#rfCena .sub{font-size:18px;line-height:1.3;margin:3px 0 10px;min-height:24px}#rfCena .sub b{color:#ffb3a0}
#rfCena .sorte{position:relative;width:440px;height:26px;margin:14px auto 36px;background:#5d0d18;box-shadow:0 0 0 2px #d9c39a}
#rfCena .sorte .bom{position:absolute;left:0;top:0;bottom:0;background:linear-gradient(#fbeecd,#cfb27f);transition:width .5s}#rfCena .sorte span{position:absolute;top:37px;font-size:16px;white-space:nowrap}#rfCena .sorte .vive{left:0}#rfCena .sorte .perde{right:0;color:#ff9d92}
#rfCena .sorte .ponta{position:absolute;top:-11px;left:0;width:0;height:48px;opacity:0}#rfCena .sorte .ponta::before{content:'';position:absolute;left:-4px;width:8px;height:48px;background:#fff;clip-path:polygon(0 0,100% 0,62% 50%,100% 100%,0 100%,38% 50%);filter:drop-shadow(0 0 4px #000)}
#rfCena .bts{display:flex;gap:12px;justify-content:center;min-height:48px}#rfCena button{font:700 19px 'Cinzel',Georgia,serif;border:0;min-height:48px;padding:0 26px;cursor:pointer}
#rfCena .arrisca{background:#b7202f;color:#fff3e0}#rfCena .arrisca:hover{background:#d52d3e}#rfCena .para{background:#e2cda2;color:#22100a}#rfCena .para:hover{background:#f6e6c4}
#rfCena .ver{display:block;margin:6px auto 0;background:none;color:#e6cdb0;font:18px 'EB Garamond',Georgia,serif;min-height:40px;padding:0 16px;text-shadow:0 1px 4px #000}#rfCena .ver:hover{color:#fff;text-decoration:underline}#rfCena button:focus-visible{outline:2px solid #fff2cf;outline-offset:3px}
#rfCena .fio{display:flex;flex-wrap:wrap;gap:20px 18px;justify-content:center;max-height:440px;overflow-y:auto;padding:12px 8px 6px;margin:14px 0 12px}
#rfCena .fio .um{position:relative;width:126px;min-height:0;padding:0;background:none;color:#f3e3cf;font:17px 'EB Garamond',Georgia,serif;transition:transform .15s}#rfCena .fio .um i{display:block;width:126px;height:176px;border-radius:6px;background:#170b0a center/cover no-repeat;box-shadow:0 6px 16px #000c}#rfCena .fio .um:hover{transform:translateY(-6px)}#rfCena .fio .um:hover i{box-shadow:0 0 0 3px #d9c39a,0 0 22px #c81e2f}
#rfCena .fio .um b{position:absolute;right:-6px;top:154px;background:#2a070d;box-shadow:0 0 0 1px #d9c39a;padding:0 8px 2px;font:700 17px 'Cinzel',Georgia,serif}#rfCena .fio .um em{display:block;font-style:normal;margin-top:8px}
.rfGota{position:fixed;z-index:8850;pointer-events:none;border-radius:50% 50% 50% 0}
#rfRegra{position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:9200;width:min(540px,calc(100vw - 32px));background:#170307f0;color:#efdfcc;padding:26px 30px 24px;font-family:'EB Garamond',Georgia,serif;font-size:19px;line-height:1.45;box-shadow:0 24px 80px #000}
#rfRegra h2{margin:0 0 10px;font:700 27px 'Cinzel',Georgia,serif;color:#f3a08c}#rfRegra p{margin:0 0 10px}#rfRegra b{color:#ffd2b8}#rfRegra button{margin-top:8px;font:inherit;background:#e2cda2;color:#22100a;border:0;padding:10px 24px;min-height:44px;cursor:pointer}#rfRegra button:hover{background:#f6e6c4}
@media (prefers-reduced-motion:reduce){.rfPulsa{animation:none}}`;
  document.head.appendChild(css);
  const marca = document.createElement('style'); document.head.appendChild(marca);
  function som(arq, vol, vel, espera){ setTimeout(()=>{ try { if (typeof cfgApp !== 'undefined' && cfgApp.somFx === false) return; const a = new Audio('tinta/sons/' + arq + '.ogg'); a.volume = Math.min(1, ((typeof cfgApp !== 'undefined' && cfgApp.volFx) ?? 50) / 100 * vol); a.playbackRate = vel; a.play().catch(()=>{}); } catch(e){} }, espera||0); }
  const fundo = (el, c)=>{ const v = c.id ? c : c.set ? {nome:c.nome, set:c.set, num:c.num} : vistas.get(c.nome) || {nome:c.nome}; el.style.backgroundImage = `url('${imgCarta(v)}')`; };

  // ---------------- a caixinha em cima do pano ----------------
  const mini = document.createElement('div'); mini.id = 'rfMini'; mini.hidden = true;
  mini.innerHTML = `<svg viewBox="-160 0 320 292" aria-hidden="true">${DEFS}<ellipse cx="0" cy="150" rx="150" ry="140" fill="url(#rfLuz)"/>${ESPINHA}<g transform="translate(0 152) scale(2.5)">${CORACAO}</g>${costelas()}</svg><div class="txt"></div>`;
  function situar(){
    const mesa = document.querySelector('#mesa'), t3 = mesa && mesa.classList.contains('m3d'), emb = t3 && mesa.querySelector('.tampo3 .emb'), pano = t3 && mesa.querySelector('.tampo3 .pano'); let x = '112px', y = '104px', w = 150;
    if (emb && pano){ const m = mesa.getBoundingClientRect(), r = emb.getBoundingClientRect(), pw = pano.getBoundingClientRect().width; w = Math.round(Math.max(150, Math.min(196, pw*.135))); mini.style.width = w + 'px'; const h = mini.offsetHeight || 170;
      x = Math.max(m.left + 105, Math.min(m.right - 105, r.left + r.width/2 + pw*.18)) + 'px'; y = Math.max(m.top + 8, Math.min(m.bottom - h - 8, r.top + r.height/2 - h/2)) + 'px'; }
    if (mini.style.width !== w + 'px') mini.style.width = w + 'px'; if (mini.style.left !== x || mini.style.top !== y){ mini.style.left = x; mini.style.top = y; }
  }

  // ---------------- a cena ----------------
  const lugar = el=>{ const m = (document.querySelector('#mesa') || document.body).getBoundingClientRect(); Object.assign(el.style, {left:m.left+'px', top:m.top+'px', width:m.width+'px', height:(innerHeight - m.top)+'px'});
    const k = Math.min(1, (innerHeight - m.top - 12)/610, (m.width - 12)/650); el.querySelector('.palco').style.transform = k < 1 ? `scale(${k})` : ''; };
  function abre(tipo){
    if (typeof fecharModal === 'function') fecharModal();
    if (cena && cena.tipo === tipo && !cena.fim){ cena.el.classList.remove('olhar'); return cena; }
    if (cena) cena.el.remove();
    const el = document.createElement('div'); el.id = 'rfCena'; el.setAttribute('role', 'dialog'); el.setAttribute('aria-label', T('Refazer uma criatura', 'Remake a creature')); el.setAttribute('data-sem-traducao', ''); el.innerHTML = '<div class="palco"></div>';
    document.body.appendChild(el); const s = cena = {el, tipo, palco:el.firstChild, chave:''};
    if (tipo === 'altar') s.palco.innerHTML = `<div class="altar"><svg viewBox="-200 0 400 380" aria-hidden="true">${DEFS}<ellipse cx="0" cy="165" rx="300" ry="215" fill="url(#rfLuz)"/>${ESPINHA}${costelas()}</svg><div class="carta-rf"><span class="pt"></span></div><svg viewBox="-200 0 400 380" aria-hidden="true">${costelas(true)}</svg></div>
      <div class="baixo"><h2></h2><div class="sub"></div><div class="sorte"><div class="bom"></div><span class="vive"></span><span class="perde"></span><div class="ponta"></div></div><div class="bts"></div></div>`;
    lugar(el); el.offsetWidth; el.classList.add('on'); return s;
  }
  const fecha = s=>{ if (!s || s.fim) return; s.fim = true; s.el.classList.remove('on'); setTimeout(()=>{ s.el.remove(); if (cena === s) cena = null; }, 320); };
  const verMesa = s=>{ const b = document.createElement('button'); b.type = 'button'; b.className = 'ver'; b.textContent = T('Olhar a mesa antes', 'Look at the table first'); b.onclick = ()=>s.el.classList.add('olhar'); return b; };   // o botão do canto traz a cena de volta

  function escolher(p){
    const ids = new Set(p.alvos||[]), cs = (eu().campo||[]).filter(c=>ids.has(c.id)); if (!cs.length) return false;
    const s = abre('escolha'), ch = String(p.seq); if (s.chave === ch) return true; s.chave = ch;
    // fichas iguais viram uma carta só
    const grupos = new Map(); cs.forEach(c=>{ const k = [c.nome, c.poder, c.resist, vezes(c)].join('|'); if (!grupos.has(k)) grupos.set(k, {c, n:0}); grupos.get(k).n++; });
    s.palco.innerHTML = `<div style="position:absolute;inset:0;display:flex;flex-direction:column;justify-content:center;text-align:center"><h2>${T('Quem você quer refazer?', 'Which one do you remake?')}</h2><div class="sub">${T('Ela ganha <b>+2/+2</b>. Se falhar, morre e volta do lado do chefe.', 'It gets <b>+2/+2</b>. If it fails, it dies and returns on the boss\'s side.')}</div><div class="fio"></div><div class="bts"><button type="button" class="para">${T('Hoje não', 'Not today')}</button></div></div>`;
    const f = s.palco.querySelector('.fio');
    [...grupos.values()].forEach(({c, n})=>{ const b = document.createElement('button'); b.type = 'button'; b.className = 'um'; b.innerHTML = '<i></i><b></b><em></em>'; fundo(b.firstChild, c); b.children[1].textContent = c.poder + '/' + c.resist; b.children[2].textContent = (n > 1 ? n + 'x · ' : '') + chance(vezes(c)) + '%';
      b.setAttribute('aria-label', `${c.nome} ${c.poder}/${c.resist}, ${chance(vezes(c))}%`); b.onclick = ()=>{ s.usado = Date.now(); som('na-pilha', .6, .7); responder('uuid', c.id); }; f.append(b); });
    s.palco.querySelector('.para').onclick = ()=>{ responder('bool', false); fecha(s); }; f.parentNode.append(verMesa(s)); return true;
  }
  // põe a carta entre as costelas; c: {nome, p, r, set, num}, ch: chance da próxima tentativa
  function mostra(s, c, ch, dela){
    const q = x=> s.el.querySelector(x), cd = q('.carta-rf'), n = Math.round((90 - ch)/15); if (s.nome !== c.nome + (c.set||'') + (c.num||'')){ s.nome = c.nome + (c.set||'') + (c.num||''); fundo(cd, c); cd.getAnimations().forEach(a=>a.cancel()); }
    s.el.dataset.n = Math.min(4, n); q('.pt').textContent = c.p + '/' + c.r; q('.bom').style.width = ch + '%'; q('.vive').textContent = T('Dá certo ', 'Works ') + ch + '%'; q('.perde').textContent = T('Falha ', 'Fails ') + (100 - ch) + '%'; q('.sorte').style.visibility = ''; q('.ponta').style.opacity = 0;
    q('h2').textContent = c.nome; q('.sub').innerHTML = dela ? T('Os Refeitos estão arriscando a deles.', 'The Remade are risking one of theirs.') : `<b>${c.p}/${c.r}</b> ${T('vira', 'becomes')} <b>${c.p + 2}/${c.r + 2}</b>. ${n ? T('Mais uma?', 'One more?') : ''}`; q('.bts').innerHTML = '';
  }
  const leAsk = t=>{ const m = t.match(/^Os Refeitos: refazer (.+?) \((-?\d+)\/(-?\d+)\)(?: \[(\w+):([^\]]+)\])?\? Chance (\d+)/); return m ? {nome:m[1], p:+m[2], r:+m[3], set:m[4], num:m[5], ch:+m[6]} : null; };
  function perguntar(p){
    const c = leAsk(limpo(p.msg)); if (!c) return false;
    if (tocando || fila.length) return true;   // o resultado de antes ainda está na tela: a pergunta entra quando ele acabar (passo)
    const s = abre('altar'), ch = String(p.seq); if (s.chave === ch) return true; s.chave = ch; mostra(s, c, c.ch);
    const q = x=> s.el.querySelector(x), b1 = document.createElement('button'), b2 = document.createElement('button'); b1.type = b2.type = 'button'; b1.className = 'arrisca'; b2.className = 'para';
    b1.textContent = T('Refazer', 'Remake'); b2.textContent = c.ch < 90 ? T('Parar aqui', 'Stop here') : T('Desistir', 'Never mind');
    b1.onclick = ()=>{ s.usado = Date.now(); q('.bts').innerHTML = ''; v.remove(); responder('bool', true); }; b2.onclick = ()=>{ v.remove(); responder('bool', false); fecha(s); };
    const antes = q('.ver'); if (antes) antes.remove(); const v = verMesa(s); q('.bts').append(b1, b2); q('.baixo').append(v); b1.focus({preventScroll:true}); return true;
  }
  function gotas(s, cor, n){
    const r = s.el.querySelector('.carta-rf').getBoundingClientRect();
    for (let i = 0; i < n; i++){ const g = document.createElement('div'), d = 3 + Math.random()*8, a = Math.random()*Math.PI*2, v = 70 + Math.random()*230; g.className = 'rfGota'; g.style.cssText = `left:${r.left + r.width/2}px;top:${r.top + r.height/2}px;width:${d}px;height:${d}px;background:${cor[i % cor.length]}`; document.body.appendChild(g);
      g.animate([{transform:'none', opacity:1}, {transform:`translate(${Math.cos(a)*v}px,${Math.sin(a)*v*.8}px)`, opacity:1, offset:.45, easing:'cubic-bezier(.4,0,.9,.6)'}, {transform:`translate(${Math.cos(a)*v*1.25}px,${Math.sin(a)*v + 240}px) scale(.4)`, opacity:0}], {duration:700 + Math.random()*600, easing:'cubic-bezier(.1,.7,.4,1)'}).onfinish = ()=>g.remove(); }
  }
  // uma tentativa, da barra ao resultado. l: {meu, nome, set, num, p, r, ch, ok, np, nr, passou}
  async function tentativa(l){
    const s = abre('altar'), q = x=> s.el.querySelector(x), rapido = calmo(), dele = !l.meu; s.el.classList.remove('olhar'); mostra(s, l, l.ch, dele); s.chave = ''; const v = q('.ver'); if (v) v.remove();
    if (dele && !s.visto){ s.visto = true; await dorme(rapido ? 200 : 650); }
    const borda = Math.random() < .45, fim = l.ok ? (borda ? l.ch - 2 - Math.random()*5 : 4 + Math.random()*(l.ch - 8)) : (borda ? l.ch + 2 + Math.random()*Math.min(5, 96 - l.ch) : l.ch + 2 + Math.random()*Math.max(1, 96 - l.ch)), pt = q('.ponta'), x = Math.max(1, Math.min(99, fim)); pt.style.opacity = 1;
    if (!rapido){ [0, 210, 460, 780, 1180].forEach((t, i)=>som('mana-' + (i % 5 + 1), .5, .7, dele ? t*.68 : t)); await pt.animate([{left:'0%'}, {left:'98%', offset:.2}, {left:'5%', offset:.42}, {left:'92%', offset:.66}, {left:x + '%'}], {duration:dele ? 1150 : 1700, easing:'cubic-bezier(.2,.5,.3,1)'}).finished.catch(()=>{}); }
    pt.style.left = x + '%'; await dorme(rapido ? 100 : 260);
    const cd = q('.carta-rf');
    if (l.ok){
      q('.pt').textContent = l.np + '/' + l.nr; s.el.dataset.n = Math.min(4, Math.round((90 - l.ch)/15) + 1); q('h2').textContent = T('Deu certo!', 'It worked!'); q('.sub').innerHTML = `${T('Agora é', 'Now it\'s')} <b>${l.np}/${l.nr}</b>.`;
      som('transforma', .9, .8); som('acerto-B', .5, .7, 90); if (!rapido){ gotas(s, ['#f3e2bd', '#d9c39a', '#c8313f'], 26); cd.animate([{transform:'none'}, {transform:'scale(1.13)', filter:'brightness(1.8) saturate(1.4)', offset:.25}, {transform:'none'}], {duration:560, easing:'ease-out'}); q('.pt').animate([{transform:'scale(1.9)'}, {transform:'none'}], {duration:460, easing:'cubic-bezier(.2,.8,.3,1)'}); }
      await dorme(rapido || dele ? 700 : 1000);
    } else {
      som('destruir-B', 1, .8); som('golpe-mata', .7, .7, 60); q('.sorte').style.visibility = 'hidden';
      q('h2').textContent = l.passou ? l.meu ? T(`${l.nome} agora é deles!`, `${l.nome} is theirs now!`) : T(`${l.nome} agora é seu!`, `${l.nome} is yours now!`) : T(`${l.nome} morreu`, `${l.nome} died`);
      q('.sub').textContent = l.meu ? T('Falhou: o corpo não aguentou.', 'It failed: the body could not take it.') : T('Eles exageraram, e a criatura mudou de lado.', 'They pushed too far, and the creature changed sides.');
      if (!rapido){ gotas(s, ['#c8313f', '#8f1522', '#5d0d18'], 46); await cd.animate([0, -11, 10, -8, 7, -4, 0].map((d, i)=>({transform:`translateX(${d}px) rotate(${d/5}deg)`, filter:i ? 'grayscale(1) sepia(1) saturate(4.5) hue-rotate(-48deg) brightness(.72)' : 'none'})), {duration:560, fill:'forwards'}).finished.catch(()=>{}); await dorme(650);
        cd.animate([{transform:'none', filter:'grayscale(1) sepia(1) saturate(4.5) hue-rotate(-48deg) brightness(.72)'}, {transform:l.passou ? `translateY(${l.meu ? -430 : 360}px) scale(.45) rotate(${l.meu ? -8 : 8}deg)` : 'scale(.7)', opacity:0, filter:'grayscale(1) sepia(1) saturate(4.5) hue-rotate(-48deg) brightness(.72)'}], {duration:620, easing:'cubic-bezier(.5,0,.8,.5)', fill:'forwards'}); som('exilar-B', .7, .9); }
      await dorme(rapido ? 1500 : 1100); s.nome = '';
    }
  }
  async function toca(){
    if (tocando) return; tocando = true;
    try { while (fila.length){ const l = fila.shift(); await tentativa(l); if (!naLuta()) { fila = []; break; } } } finally { tocando = false; }
    const p = E && E.prompt; if (p && !(typeof respondido !== 'undefined' && respondido) && /^Os Refeitos: refazer/.test(limpo(p.msg)) && perguntar(p)) return;
    await dorme(500); if (!fila.length && !tocando && cena && cena.tipo === 'altar' && !cena.chave) fecha(cena);
  }
  (window.LUTAS_CENA = window.LUTAS_CENA || []).push({
    msg: m=> /^Os Refeitos: refazer /.test(m) ? T('Refazer essa criatura?', 'Remake this creature?') : /Os Refeitos: criatura para refazer/.test(m) ? T('Quem você quer refazer?', 'Which one do you remake?') : '',
    cena: p=>{ const t = limpo(p.msg); return p.tipo === 'ask' && /^Os Refeitos: refazer /.test(t) ? perguntar(p) : p.tipo === 'target' && /Os Refeitos: criatura para refazer/.test(t) ? escolher(p) : false; }});

  // ---------------- registro ----------------
  function lerRegistro(){
    const id = E.jogo.id || E.jogoId || (eu()||{}).id; if (jogoLido !== id){ jogoLido = id; lidas = null; fila = []; entendi = localGet('rfRegra') === String(id); }
    const meuNome = (eu()||{}).nome || '', linhas = (E.log||[]).map(l=>({t:limpo(l.msg), l})).filter(x=>/^Os Refeitos: .+ refaz .+ com chance \d+: /.test(x.t)), base = linhas.map(x=> (x.l.turno || '') + '|' + x.t);
    const chaves = base.map((k, i)=> k + '#' + base.slice(0, i).filter(q=>q === k).length);
    if (lidas) linhas.forEach(({t}, i)=>{ if (lidas.has(chaves[i])) return;
      const m = t.match(/^Os Refeitos: (.+?) refaz (.+?) \((-?\d+)\/(-?\d+)\)(?: \[(\w+):([^\]]+)\])? com chance (\d+): (?:deu certo, (-?\d+)\/(-?\d+)|(falhou, passa para )|(falhou, morreu))/); if (!m) return;
      fila.push({meu:m[1] === meuNome, nome:m[2], p:+m[3], r:+m[4], set:m[5], num:m[6], ch:+m[7], ok:m[8] !== undefined, np:+m[8], nr:+m[9], passou:!!m[10]}); });
    lidas = new Set(chaves); if (fila.length && !tocando) toca();
  }

  function passo(){
    if (!naLuta()){ if (!mini.hidden || cena || document.body.classList.contains('lutaRefeitos')){ mini.hidden = true; marca.textContent = marcaTxt = ''; fila = []; document.body.classList.remove('lutaRefeitos'); if (cena){ cena.el.remove(); cena = null; } const c = $('#rfRegra'); if (c) c.remove(); } return; }
    if (!mini.isConnected) document.body.append(mini);
    document.body.classList.add('lutaRefeitos'); jogs().forEach(p=>(p.campo||[]).forEach(c=>vistas.set(c.nome, c))); lerRegistro();
    if (cena){ lugar(cena.el); const t = E.prompt ? limpo(E.prompt.msg) : '', meu = cena.tipo === 'escolha' ? /Os Refeitos: criatura para refazer/.test(t) : /^Os Refeitos: refazer /.test(t);
      if (!tocando && !fila.length && !meu && (!cena.usado || Date.now() - cena.usado > 1500)) fecha(cena); }
    // cartas refeitas: osso em volta, vermelho cada vez mais forte
    const rs = jogs().flatMap(p=>p.campo||[]).map(c=>[c, vezes(c), (c.regras||[]).some(r=>/Levada pelos Refeitos/.test(r))]).filter(x=>x[1] || x[2]), tx = rs.map(([c, n, l])=>{ const s = `#mesa .carta[data-id="${CSS.escape(c.id)}"]`, k = Math.min(4, Math.max(n, l ? 1 : 0)); return `${s} img{filter:sepia(${.12 + k*.1}) saturate(${1.1 + k*.18}) hue-rotate(${-6 - k*6}deg) contrast(1.08)}${s}{box-shadow:0 0 0 2px #e2cda2,0 0 ${8 + k*5}px ${1 + k*1.5}px #c81e2fbb!important}`; }).join('');
    if (tx !== marcaTxt) marca.textContent = marcaTxt = tx;
    const x = mini.querySelector('.txt'), m1 = T('Antes do seu combate', 'Before your combat'), m2 = T('você pode refazer uma criatura', 'you may remake a creature'); if (x.dataset.k !== m1){ x.dataset.k = m1; x.innerHTML = '<b></b>\n<span></span>'; x.firstChild.textContent = m1; x.lastChild.textContent = m2; }
    mini.hidden = false; mini.style.opacity = cena && !cena.el.classList.contains('olhar') ? 0 : ''; situar();
    if (!entendi && !$('#rfRegra') && !cena && !document.querySelector('#vsChefe.on')) regra();
  }
  function regra(){
    const c = document.createElement('div'); c.id = 'rfRegra';
    c.innerHTML = `<h2>${T('Os Refeitos', 'The Remade')}</h2><p>${T('Antes do seu combate, você pode <b>refazer uma criatura</b>: ela ganha +2/+2. Dá para repetir, mas <b>a chance cai a cada vez</b>.', 'Before your combat, you may <b>remake a creature</b>: it gets +2/+2. You can repeat it, but <b>the chance drops each time</b>.')}</p>
      <p>${T('Se falhar, ela morre e <b>volta do lado do chefe</b>.', 'If it fails, it dies and <b>returns on the boss\'s side</b>.')}</p><p>${T('Ele faz o mesmo. Quando ele falha, a criatura vem para você.', 'The boss does the same. When they fail, the creature comes to you.')}</p><button>${T('Entendi', 'Got it')}</button>`;
    document.body.appendChild(c); c.querySelector('button').onclick = ()=>{ entendi = true; localSet('rfRegra', String(jogoLido)); c.remove(); };
  }
  setInterval(()=>{ try { passo(); } catch(e){ console.error(e); } }, 250);
})();
