// A escolha de deck. Na fila do menu ficam só os favoritos e os usados por último (os de chefe não entram sozinhos);
// "Trocar deck" abre todos de uma vez, com busca, separados entre os seus e os de chefe.
window.MODULOS = window.MODULOS || [];
MODULOS.push(C=>{
  const {$, est, guarda, Som, folha, fechaTudo} = C, D = DADOS, X = VIVO, T = C.T;
  let aba = '', busca = '', volta = null;
  const favs = ()=>guarda.le('favDecks', []), lista = ()=>{ const u = guarda.le('usadosDecks', []), f = favs(), p = d=>{ const i = u.indexOf(d.arquivo); return i < 0 ? 999 : i; }; return D.DECKS.map((d,i)=>[d,i]).filter(([d])=>!d.vazio).sort(([a],[b])=>f.includes(b.arquivo)-f.includes(a.arquivo) || p(a)-p(b) || b.quando-a.quando); };
  const estrela = on=>`<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3.4l2.600 5.600 6.100.7-4.500 4.200 1.200 6-5.400-3-5.400 3 1.200-6L3.300 9.700l6.100-.7z" fill="${on ? 'currentColor' : 'none'}" stroke="currentColor" stroke-width="1.600" stroke-linejoin="round"/></svg>`;
  const um = ([d,i])=>{ const f = favs().includes(d.arquivo), ok = X.pronto(d); return `<div class="tk ${i === est.deck ? 'on' : ''} ${ok ? '' : 'naoVale'}"><button class="tkB" data-x="usaDeck" data-xv="${i}"><i style="background-image:url(${d.mini});background-position:${d.x*100}% ${d.y*60}%"></i><b>${d.nome}</b><small>${ok ? d.cmd : X.comoEsta(d)}</small>${T.mana(d.cor)}</button><button class="tkF q ${f ? 'on' : ''}" data-x="favDeck" data-xv="${i}" title="${f ? 'Tirar dos favoritos' : 'Favoritar: fica sempre na fila do menu'}" aria-pressed="${f}">${estrela(f)}</button></div>`; };
  const limpa = s=>String(s).normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();
  function corpo(){ const t = limpa(busca.trim()), l = lista(), so = t ? l.filter(([d])=>limpa(d.nomeTodo+' '+d.nome+' '+d.cmd).includes(t)) : l.filter(([d])=>d.chefe === (aba === 'chefe')); return so.map(um).join('') || `<p class="sub vazio">${t ? 'Nenhum deck com esse nome.' : aba === 'chefe' ? 'Vença o Chefe do dia para ganhar o deck dele.' : 'Você ainda não tem decks. Comece um novo, ou cole uma lista.'}</p>`; }
  const abas = ()=>{ const l = lista(), c = l.filter(([d])=>d.chefe).length; return [['','Meus',l.length-c],['chefe','De chefe',c]].map(([k,n,q])=>`<button class="modo q ${k === aba && !busca.trim() ? 'on' : ''}" data-x="abaDeck" data-xv='"${k}"'><span>${n}</span> <em>${q}</em></button>`).join(''); };
  const pinta = ()=>{ const g = $('#folha .tkG'); if (!g) return; g.innerHTML = corpo(); $('#folha .tkA').innerHTML = abas(); };
  C.acoes.trocaDeck = ()=>{ volta = null; abre(); };
  function abre(){ busca = ''; const a = D.DECKS[est.deck]; aba = a && a.chefe ? 'chefe' : ''; folha('Escolher deck', `<div class="tkd"><h2>Escolher deck</h2><div class="tkT"><div class="tkA">${abas()}</div><label class="busca"><svg aria-hidden="true"><use href="#i-lupa"/></svg><input id="edQ" type="search" placeholder="Buscar deck ou comandante" aria-label="Buscar deck ou comandante" autocomplete="off"></label></div><div class="tkG">${corpo()}</div></div>`, 'larga'); const q = $('#edQ'); q.addEventListener('input', ()=>{ busca = q.value; pinta(); });
    q.addEventListener('keydown', e=>{ if (e.key === 'Enter'){ const b = $('#folha .tkB'); if (b && busca.trim()) b.click(); } }); if (matchMedia('(hover:hover)').matches) q.focus({preventScroll:true}); }
  // aberta de dentro de "Criar sala", volta para lá
  C.acoes.trocaDeckSala = ()=>{ abre(); volta = ()=>T.criarSala(); };
  C.acoes.abaDeck = k=>{ aba = k; busca = ''; $('#edQ').value = ''; Som.toca('aba',.6,2); pinta(); };
  C.acoes.favDeck = i=>{ const a = D.DECKS[i].arquivo, l = favs(); guarda.poe('favDecks', l.includes(a) ? l.filter(x=>x !== a) : [...l, a]); Som.toca('deck',.6); pinta(); C.refazFita(); };
  C.acoes.usaDeck = i=>{ const v = volta; volta = null; usou(i); if (v){ C.escolhe(i); return v(); } fechaTudo(); C.escolhe(i); };
  // os oito últimos que foram para a mesa ou saíram desta lista
  function usou(i){ const a = (D.DECKS[i] || {}).arquivo; if (a) guarda.poe('usadosDecks', [a, ...guarda.le('usadosDecks', []).filter(x=>x !== a)].slice(0,40)); }
  // a fila do menu: favoritos, depois os usados por último, depois os mais novos. Deck de chefe só entra se for favorito ou o que está em uso
  const MAX = 8; C.fitaDecks = ()=>{ const l = lista(), f = favs(), meus = l.filter(([d])=>f.includes(d.arquivo) || !d.chefe).map(x=>x[1]), r = (meus.length ? meus : l.map(x=>x[1])).slice(0, Math.max(MAX, f.length)); if (!r.includes(est.deck)) r.unshift(est.deck); return r; };
  C.usouDeck = usou;
  return {};
});
