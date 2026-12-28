// Entrar, criar conta e as telas que chegam por link (senha esquecida, senha nova, e-mail que falta, senha provisória).
(()=>{
  const $ = s=>document.querySelector(s), html = document.documentElement, t = window.t || (s=>s);
  const EMAIL = /^[^@\s]+@[^@\s]+\.[a-zA-Z]{2,}$/, NOME = /^[A-Za-z0-9_]{3,14}$/, sairConta = ['Sair da conta','/auth/sair'], voltar = ['Voltar','/entrar'];
  const TELAS = {
    entrar:   {url:'/auth/entrar', tit:'Sua cadeira está guardada.', campos:['Nome','Senha'], bt:'Entrar', outro:['Esqueci minha senha','/esqueci']},
    cadastro: {url:'/auth/cadastro', tit:'Puxe uma cadeira.', campos:['Nome','Email','Senha'], nova:1, bt:'Criar conta'},
    esqueci:  {url:'/auth/esqueci', tit:'Vamos achar a sua conta.', conta:'Mandamos um link para o e-mail dela.', campos:['Quem'], bt:'Mandar', outro:voltar},
    redefinir:{url:'/auth/redefinir', tit:'Escolha a senha nova.', campos:['Senha'], nova:1, bt:'Salvar', outro:voltar},
    email:    {url:'/auth/email', tit:'Falta só o seu e-mail.', conta:'Agora toda conta tem um, para você conseguir voltar se esquecer a senha.', campos:['Email'], bt:'Jogar', outro:sairConta},
    trocar:   {url:'/auth/trocar', tit:'Seu progresso já está aqui.', conta:'Antes de jogar, troque a senha provisória por uma sua.', campos:['Senha'], nova:1, bt:'Jogar', outro:sairConta}};
  let id = location.pathname.slice(1), T = null, precisaEmail = false; if (!TELAS[id]) id = 'entrar';
  function abre(k, primeira){ id = k; T = TELAS[k]; const h = $('#tit'); h.textContent = t(T.tit); if (!primeira){ h.classList.remove('novo'); void h.offsetWidth; h.classList.add('novo'); }
    $('#conta').textContent = T.conta ? t(T.conta) : ''; $('#conta').classList.toggle('oculto', !T.conta); $('#abas').classList.toggle('oculto', k !== 'entrar' && k !== 'cadastro');
    $('#aEntrar').classList.toggle('on', k === 'entrar'); $('#aCriar').classList.toggle('on', k === 'cadastro');
    ['Quem','Nome','Email','Senha'].forEach(c=>$('#b'+c).classList.toggle('oculto', !T.campos.includes(c)));
    $('#dNome').classList.toggle('oculto', k !== 'cadastro'); $('#dSenha').classList.toggle('oculto', !T.nova); $('#rSenha').textContent = t(k === 'redefinir' || k === 'trocar' ? 'Senha nova' : 'Senha'); $('#senha').autocomplete = T.nova ? 'new-password' : 'current-password';
    $('#ir').textContent = t(T.bt); $('#ir').disabled = false; const o = $('#lOutro'); o.classList.toggle('oculto', !T.outro); if (T.outro){ o.textContent = t(T.outro[0]); o.href = T.outro[1]; } limpa(); }
  const limpa = ()=>{ $('#erro').textContent = ''; $('#erro').classList.remove('bom'); document.querySelectorAll('.ruim').forEach(e=>e.classList.remove('ruim')); };
  function ruim(campo, msg){ const i = $('#'+campo), d = i.getAttribute('aria-describedby'), dica = d && $('#'+d); i.closest('.campo').classList.add('ruim'); if (dica && !dica.classList.contains('oculto')) dica.classList.add('ruim'); if (msg) $('#erro').textContent = t(msg); i.focus(); return false; }
  function confere(){ const v = c=>$('#'+c).value.trim(), tem = c=>T.campos.includes(c) || c === 'Email' && precisaEmail;
    if (tem('Quem') && !v('quem')) return ruim('quem', 'Digite o nome ou o e-mail da conta.');
    if (tem('Nome') && !v('nome')) return ruim('nome', 'Digite o seu nome na Mesa.'); if (id === 'cadastro' && !NOME.test(v('nome'))) return ruim('nome', 'O nome só pode ter letras sem acento, números e _, de 3 a 14.');
    if (tem('Email') && !EMAIL.test(v('email'))) return ruim('email', 'Esse e-mail não parece certo.');
    if (tem('Senha') && !$('#senha').value) return ruim('senha', 'Digite a senha.'); if (T.nova && $('#senha').value.length < 8) return ruim('senha', 'A senha precisa ter pelo menos 8 caracteres.');
    return true; }
  const corpo = ()=>{ const nome = $('#nome').value.trim(), senha = $('#senha').value, email = $('#email').value.trim();
    return id === 'entrar' ? {nome, senha} : id === 'cadastro' ? {nome, senha, email} : id === 'esqueci' ? {quem:$('#quem').value.trim(), lingua:window.LINGUA} : id === 'redefinir' ? {c:new URLSearchParams(location.search).get('c') || '', senha} : id === 'email' ? {email} : {senha, email}; };
  $('#f').onsubmit = async ev=>{ ev.preventDefault(); limpa(); if (!confere()) return; const b = $('#ir'); b.disabled = true; $('#f').setAttribute('aria-busy','true'); let vai = false;
    try { const r = await fetch(T.url, {method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify(corpo())}), j = await r.json().catch(()=>({}));
      if (r.ok && id === 'esqueci'){ $('#erro').classList.add('bom'); $('#erro').textContent = typeof j.ok === 'string' ? t(j.ok) : t('Se a conta existir, o link já está a caminho.'); return; }
      if (r.ok && j.ok){ vai = true; Site.sai('/'); return; }
      $('#erro').textContent = t(j.erro || 'Não deu certo. Tente de novo.');
    } catch(e){ $('#erro').textContent = t('Sem conexão com o servidor. Confira a internet e tente de novo.'); }
    finally { $('#f').removeAttribute('aria-busy'); if (!vai) b.disabled = false; } };
  document.querySelectorAll('input').forEach(i=>i.addEventListener('input', ()=>{ if (document.querySelector('.ruim') || $('#erro').textContent) limpa(); }));
  const muda = k=>{ if (k === id) return; abre(k); history.replaceState(null, '', '/'+k); document.title = t(k === 'entrar' ? 'Mesa · Entrar' : 'Mesa · Criar conta'); Site.pinta(CENAS[k === 'cadastro' ? 1 : 0], 1.3); proxima = performance.now()+14000; };
  $('#aEntrar').onclick = ()=>muda('entrar'); $('#aCriar').onclick = ()=>muda('cadastro');
  $('#olho').onclick = ()=>{ const i = $('#senha'), ve = i.type === 'password'; i.type = ve ? 'text' : 'password'; $('#olho').textContent = t(ve ? 'Esconder' : 'Mostrar'); $('#olho').setAttribute('aria-pressed', ve); i.focus(); };
  $('#lLingua').textContent = window.LINGUA === 'en' ? 'Português' : 'English'; $('#lLingua').onclick = e=>{ e.preventDefault(); window.trocarLingua(window.LINGUA === 'en' ? 'pt' : 'en'); };
  if (window.LINGUA === 'en'){ $('#lInicio').href = '/en'; $('.marca').href = '/en'; }
  // quem está do outro lado da mesa muda de tempos em tempos
  const CENAS = [{arte:'edgar', x:.50, y:.40}, {arte:'sliver', x:.53, y:.40}, {arte:'urdragon', x:.45, y:.38}, {arte:'c-avacyn', x:.52, y:.36}, {arte:'meren', x:.47, y:.38}, {arte:'c-ob-nixilis', x:.42, y:.32}];
  let quem = id === 'entrar' ? 0 : id === 'cadastro' ? 1 : 2, proxima = performance.now()+16000;
  abre(id, true); if (id === 'trocar') fetch('/auth/situacao').then(r=>r.json()).then(j=>{ if (!j.temEmail){ precisaEmail = true; $('#bEmail').classList.remove('oculto'); } }).catch(()=>{});
  $('#semGL').style.backgroundImage = `url(/portaria/arte/${CENAS[quem].arte}.webp)`;
  requestAnimationFrame(()=>setTimeout(()=>Site.liga(CENAS[quem]), 30));
  setInterval(()=>{ if (document.hidden || !Site.anima() || !Site.fundo || performance.now() < proxima-4000) return; const p = CENAS[(quem+1)%CENAS.length]; if (performance.now() < proxima){ Site.prepara(p.arte); return; } quem = (quem+1)%CENAS.length; proxima = performance.now()+16000; Site.pinta(p, 1.6); }, 2000);
  if (matchMedia('(hover:hover)').matches){ const p = document.querySelector('#f>div:not(.oculto) input'); if (p) p.focus({preventScroll:true}); }
})();
