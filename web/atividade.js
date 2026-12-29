// O que a pessoa está fazendo na Mesa: a tela aberta e há quanto tempo não mexe. Vai para a ponte, que conta ao servidor
// (é o que o painel do administrador mostra). Só o nome da tela: nunca o que ela escreve, nem o deck que está olhando.
window.Atividade = (()=>{
  const EV = ['mousemove','mousedown','keydown','wheel','touchstart'], ouvintes = []; let ultimo = Date.now(), dita = '', quando = 0, parou = false;
  const marca = ()=>{ ultimo = Date.now(); for (const f of ouvintes) f(); }, liga = w=>EV.forEach(e=>w.addEventListener(e, marca, {passive:true})); liga(window);
  // o menu novo é uma janela interna: o que se mexe lá dentro não chega aqui sozinho
  const menu = ()=>{ try { const f = document.getElementById('clientNovo'), w = f && f.contentWindow; if (!w || !w.document.body) return null; if (!w.ouvidoAtividade){ w.ouvidoAtividade = true; liga(w); } return w; } catch(e){ return null; } };
  function tela(w){ const h = document.documentElement; try { if (w && w.CLIENT && h.classList.contains('cnVe')){ const e = w.CLIENT.est; if (w.document.getElementById('fimP')) return 'fim'; return e.sub || (e.aba === 'jogar' ? 'jogar-'+(e.modo || '') : e.aba) || ''; } } catch(e){} return ''; }
  async function conta(){ if (parou) return; const w = menu(), s = Math.round((Date.now()-ultimo)/1000), t = tela(w), v = !document.hidden, k = t+'|'+v+'|'+(s < 60);
    if (k === dita && Date.now()-quando < 20000) return; dita = k; quando = Date.now();
    try { const r = await fetch('/api/atividade', {method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({tela:t, parado:s, visivel:v})}); if (r.status === 404) parou = true; } catch(e){} }
  setInterval(conta, 3000); return {ouve:f=>ouvintes.push(f)};
})();
