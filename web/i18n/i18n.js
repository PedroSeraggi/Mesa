// Traduções da Mesa. O texto em português é a própria chave:
// se não houver tradução, o texto original continua aparecendo.
// Idioma salvo em localStorage 'mesaLingua' ('en' padrão, 'pt').
(function(){
  // sem escolha salva: português para quem usa o navegador em português, inglês para o resto
  const nav = (navigator.languages && navigator.languages[0]) || navigator.language || '';
  let L = /^pt/i.test(nav) ? 'pt' : 'en';
  try { L = localStorage.getItem('mesaLingua') || L; } catch(e){}
  const D = (window.MESA_TRADUCOES || {})[L] || null;
  window.LINGUA = L; window.LOCAL = L === 'en' ? 'en-US' : 'pt-BR';   // LOCAL: números e datas no jeito de cada idioma
  // t('Texto {n}', {n:3}) -> texto traduzido com variáveis
  window.t = function(s, v){
    let r = (D && D[s]) || s;
    if (v) r = r.replace(/\{(\w+)\}/g, (m, k) => (k in v ? v[k] : m));
    return r;
  };
  window.trocarLingua = function(l){ try { localStorage.setItem('mesaLingua', l); } catch(e){} location.reload(); };
  // nomes que as pessoas digitam (decks, amigos): os moldes não mexem neles
  const NOMES = new Set(); window.naoTraduzir = l => l.forEach(n => n && NOMES.add(String(n).replace(/\s+/g, ' ').trim()));
  if (!D) return;
  document.documentElement.lang = L;
  // chaves com {x}: viram um molde (regex) para textos com número ou nome no meio
  const MOLDES = [];
  for (const k in D) if (k.includes('{x}')){
    const re = new RegExp('^' + k.split('{x}').map(p => p.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('(.+?)') + '$');
    MOLDES.push([re, D[k], k.replace(/\{x\}/g,'').length]);
  }
  MOLDES.sort((a, b) => b[2] - a[2]);   // o molde mais específico primeiro ("turno {x} · {x} de vida" antes de "{x} de vida")
  function traduz(c){
    if (NOMES.has(c)) return null;
    if (D[c]) return D[c];
    if (!/\p{L}/u.test(c)) return null;   // só número
    for (const [re, tr] of MOLDES){ const m = c.match(re); if (m){ let i = 1; return tr.replace(/\{x\}/g, () => { const x = m[i++]; return (x.length < c.length && traduz(x)) || x; }); } }
    return null;
  }
  window.t = function(s, v){
    let r = (typeof s === 'string' && traduz(s)) || s;
    if (v) r = r.replace(/\{(\w+)\}/g, (m, k) => (k in v ? v[k] : m));
    return r;
  };
  const ATTR = ['title', 'placeholder', 'aria-label'];
  const JA = new WeakMap();   // o que já saiu traduzido não passa de novo ("Deck of the day" viraria "of the day deck")
  const PULA = /^(SCRIPT|STYLE|TEXTAREA|INPUT)$/;
  function texto(n){
    const v = n.nodeValue, k = v.trim();
    if (!k || JA.get(n) === v) return;
    const en = n.parentElement && n.parentElement.dataset.en;   // a mesma palavra com outro sentido: o próprio botão diz o inglês dele
    if (en){ if (k !== en) n.nodeValue = en; return; }
    const c = k.replace(/\s+/g, ' ');
    const tr = traduz(c);
    if (tr && tr !== k){ n.nodeValue = v.replace(k, () => tr); JA.set(n, n.nodeValue); }
  }
  function attrs(el){
    const ja = JA.get(el) || {};
    for (const a of ATTR){ const v = el.getAttribute && el.getAttribute(a); if (!v || ja[a] === v) continue; const tr = traduz(v); if (tr && tr !== v){ ja[a] = tr; JA.set(el, ja); el.setAttribute(a, tr); } }
  }
  function percorre(raiz){
    if (raiz.nodeType === 3){ texto(raiz); return; }
    if (raiz.nodeType === 1 && /^(INPUT|TEXTAREA)$/.test(raiz.tagName) && !raiz.closest?.('[data-sem-traducao]')) attrs(raiz);
    if (raiz.nodeType !== 1 || PULA.test(raiz.tagName) || raiz.closest?.('[data-sem-traducao]')) return;
    attrs(raiz);
    const w = document.createTreeWalker(raiz, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT, {
      acceptNode: n => { if (n.nodeType === 1 && /^(INPUT|TEXTAREA)$/.test(n.tagName) && !n.hasAttribute('data-sem-traducao')) attrs(n);   // placeholder dos campos
        return (n.nodeType === 1 && (PULA.test(n.tagName) || n.hasAttribute('data-sem-traducao'))) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT; }
    });
    let n; while ((n = w.nextNode())) { if (n.nodeType === 3) texto(n); else attrs(n); }
  }
  window.traduzirTela = percorre;
  // caixas do navegador (alert/confirm/prompt) não passam pela tela: traduz aqui
  for (const f of ['alert', 'confirm', 'prompt']){ const o = window[f].bind(window); window[f] = (m, ...r) => o(typeof m === 'string' ? window.t(m) : m, ...r); }
  function iniciar(){
    percorre(document.body);
    new MutationObserver(ms => { for (const m of ms){
      if (m.type === 'childList') m.addedNodes.forEach(percorre);
      else if (m.type === 'characterData'){ if (!(m.target.parentElement && m.target.parentElement.closest('[data-sem-traducao]'))) texto(m.target); }
      else if (m.type === 'attributes') attrs(m.target);
    }}).observe(document.body, { childList:true, subtree:true, characterData:true, attributes:true, attributeFilter:ATTR });
  }
  if (document.body) iniciar(); else document.addEventListener('DOMContentLoaded', iniciar);
})();
