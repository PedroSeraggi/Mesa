// O client novo por cima da Mesa: um quadro em tela cheia (client.html) que cobre o menu, a sala e o fim da partida. A mesa de jogo continua a de sempre.
// Este arquivo é a ponte entre os dois: entrega ao client o estado da partida e as funções da página, e esconde o que ele substitui. /?antigo=1 abre o menu antigo.
(()=>{
  const html = document.documentElement, solta = ()=>html.classList.remove('cn','cnVe','cnVidro','cnAlto','cnEspera');
  if (/[?&](antigo|luta)=/.test(location.search)){ solta(); return; }
  const css = document.createElement('style');
  css.textContent = `#clientNovo{position:fixed;inset:0;width:100vw;height:100vh;border:0;z-index:48;background:#0a0604;visibility:hidden;pointer-events:none}
    html.cnVe #clientNovo{visibility:visible;pointer-events:auto}
    html.cnVidro #clientNovo{background:transparent}
    html.cnAlto #clientNovo{z-index:9450}
    html.cn #lobby,html.cn #fim,html.cn #esperaSala,html.cn #entSala{display:none!important}
    html.cn #convitesAmigos{z-index:49;bottom:26px}
    html.cn:not(.cnVe) #convitesAmigos{display:none}
    html.cnVe #avisos{right:24px;top:84px}
    html.cn #avisoVersao{position:fixed;right:24px;bottom:24px;z-index:49;width:min(420px,calc(100vw - 48px));margin:0}html.cn:not(.cnVe) #avisoVersao{display:none}
    html.cn #avisoVersao,html.cn #attCard{background:#140d08f5;border:1px solid #8a642c;border-radius:4px;box-shadow:0 0 0 4px #140d08f5,0 14px 40px #000d}html.cn #avisoVersao b,html.cn #attCard b{color:#f0c96a}
    html.cnVe #attCard{right:24px;bottom:24px}
    html.cn #convitesTroca{right:24px;bottom:26px}html.cn .conviteBox,html.cnVe #reconBanner{font:18px/1.35 'EB Garamond',Georgia,serif;background:#140d08f5;border:1px solid #8a642c;border-radius:4px;box-shadow:0 0 0 4px #140d08f5,0 14px 40px #000d;color:#e9dcc0}html.cn .conviteBox b{color:#f0c96a;font-weight:600}
    html.cn .conviteBox button,html.cnVe #reconBanner button{font:600 16px/1 Cinzel,Georgia,serif;border:0;border-radius:0;box-shadow:none;text-shadow:none;padding:13px 32px 15px;white-space:nowrap;color:#f0dfb8;background:url(client/pincel/botao2.webp) center/100% 100% no-repeat}html.cn .conviteBox button.pri,html.cnVe #reconBanner button.pri{color:#1c0f04;background-image:url(client/pincel/botao.webp)}html.cn .conviteBox button:hover{filter:brightness(1.15)}
    @media (max-width:760px){html.cn #convitesTroca,html.cn #convitesAmigos,html.cnVe #reconBanner{left:12px;right:12px;transform:none;max-width:none}html.cn .conviteBox,html.cnVe #reconBanner{flex-wrap:wrap;justify-content:center;max-width:none}html.cn .conviteBox>div:not([class]){flex:1 1 60%}html.cnVe #reconBanner{top:auto;bottom:12px}}
    html.cn #app{transition:filter .5s}html.cnVenceu #app{filter:brightness(.42)}html.cnPerdeu #app{filter:grayscale(1) brightness(.30)}`;
  document.head.append(css); html.classList.add('cn','cnVe');
  // os convites moravam dentro do menu antigo, que agora fica escondido
  document.body.append($('#convitesAmigos'));
  // o aviso de versão que só vem pelo instalador também morava no menu antigo
  const av = $('#avisoVersao'); if (av) document.body.append(av);

  window.clientOcupado = ()=>{ try { return !!(cli && cli.ocupado && cli.ocupado()); } catch(e){ return false; } };
  const fr = document.createElement('iframe'); fr.id = 'clientNovo'; fr.title = 'Mesa'; fr.allow = 'autoplay; fullscreen; clipboard-write'; let cli = null;
  const diz = (f, ...a)=>{ if (cli && cli[f]) try { cli[f](...a); } catch(e){ console.error(e); } };

  const pega = async u=>{ const r = await fetch(u); return r.json(); };
  window.MesaHost = {
    site: SITE, post, pega, imgCarta, aviso: avisoLocal, localGet, localSet, traduzirRecusa, reduzirImagem, erroMesa,
    get E(){ return E; }, get amigos(){ return amigos; }, get perfil(){ return perfilAtual; }, get cfg(){ return cfgApp; }, get cartasPt(){ return cartasPt; }, get minhaMesa(){ return amigos && amigos.minhaMesa; },
    // o client chama isto quando a camada de dados dele está de pé
    liga(c){ cli = c; html.classList.remove('cnEspera'); if (E) diz('estado', E); if (amigos) diz('poeFoto', amigos); },
    // cheio = cobre a tela; vidro = transparente, com a mesa aparecendo atrás; some = só a mesa. alto = por cima de tudo (entrada e fim da partida)
    poe(modo, alto){ html.classList.toggle('cnVe', modo !== 'some'); html.classList.toggle('cnVidro', modo === 'vidro'); html.classList.toggle('cnAlto', !!alto && modo !== 'some'); if (modo === 'some') window.focus(); else if (fr.contentWindow && !document.querySelector('#modal:not(.oculto)')) fr.contentWindow.focus(); },
    // a mesa escurece atrás do título de vitória ou derrota
    mesa(c){ html.classList.toggle('cnVenceu', c === 'venceu'); html.classList.toggle('cnPerdeu', c === 'perdeu'); },
    get visivel(){ return html.classList.contains('cnVe'); },
    salvaCfg(o){ Object.assign(cfgApp, o); salvarCfgApp(); }, anims: ANIM_LISTA.map(x=>x[0]), animLigada, mudarAnim, nivelFx, poeNivelFx, cursores: TEMAS_CURSOR,
    // a lista de decks mudou no client: as partes antigas que ainda a usam recebem a nova
    decks(l){ decks = l; if (typeof pfDecksCache !== 'undefined') pfDecksCache = l; },
    async perfilNovo(){ return carregarPerfil(); },
    async atualizaAmigos(){ await window.atualizarAmigos(); return amigos; }, acaoAmigo, verPerfilAmigo, proporTroca, trocaFechou(){ trocaAberta = null; window.atualizarAmigos(); },
    async sairDaMesa(){ if (SITE){ location.href = '/auth/sair'; return; } try { await post('/api/desligar', {}); } catch(e){} solta(); fr.remove(); $('#fechada').classList.remove('oculto'); setTimeout(()=>window.close(), 400); },
    // o que cada jogador da partida usa: playmat, sleeve, moldura, entrada e efeito de vitória
    visual: n=>playmatsJogo[n] || {},
    abrirTrilha: ()=>abrirTrilha(), get lingua(){ return window.LINGUA; }, trocarLingua: l=>window.trocarLingua(l),
    telaCheia: ()=>!!document.fullscreenElement, poeTelaCheia: ()=>document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen(),
    abrirDraft, assistir: assistirMesa, entrarSala: entrarSalaAmigo, escolherTribo, tribos: EVO_DECKS, passados: carregarChefesPassados, ehEvolucao: n=>typeof ehSalaEvolucao === 'function' && ehSalaEvolucao(n), dadosLugares, ipParaConvite, ipParaCodigo, codigoParaIp,
    rogerAbrir: ()=>rogerAbrir(), decksBots: n=>decksDosBots(n), funcoes: {tem: n=>dvTemFunc(n), gc: ()=>listaGameChangers(), ler: dvLerFuncoes, buscar: dvBuscarFuncoes, dados: dvBuscarDados, de: n=>(dvFunc && dvFunc[dvChave(n)]) || null, carta: c=>dvDados.get(dvId(c)) || null},
    // o Oráculo, com as mesmas instruções da página
    oraculo: {md: mdSimples, tipos: n=>buscarTipos(n),
      async analisa(cartas){ const r = await post('/api/ia/perguntar', {sistema: SIS_ANALISE, pergunta: 'Analise este deck:\n' + listaParaOraculo(cartas), contexto:'', historico:[]}); if (r.erro) throw new Error(r.erro); return r.resposta; },
      async trocas(cartas, ci){ await buscarTipos(cartas.map(c=>c.nome)); const no = new Map(cartas.map(c=>[c.nome.toLowerCase(), c])), l = [], ja = new Set(), nao = [], fr = s=>String(s).toLowerCase().split(' // ')[0];
        for (let v=0; v<2 && l.length<3; v++){ const j = await oraculoJson(SIS_TROCAS, 'Deck:\n' + listaParaOraculo(cartas) + (v ? `\nJá sugeridas (não repita): ${[...ja].join('; ')}. Recusadas (não use): ${nao.join('; ') || '-'}. Use SÓ nomes que aparecem na lista do deck para "sai".` : '')), ped = (j.trocas||[]).filter(t=>t && t.sai && t.entra), {achadas} = await scryColecao([...new Set(ped.map(t=>t.entra))]);
          for (const t of ped){ const sai = no.get(fr(t.sai)), c = achadas.find(x=>fr(x.name) === fr(t.entra)); if (!sai || sai.comandante || !c || ja.has(sai.nome) || ja.has(c.name) || no.has(fr(c.name)) || (c.legalities||{}).commander !== 'legal' || (c.color_identity||[]).some(k=>!ci.includes(k))){ nao.push(t.entra); continue; } ja.add(sai.nome); ja.add(c.name); l.push({sai, c, motivo:t.motivo||''}); } }
        if (!l.length) throw new Error('O Oráculo não achou trocas válidas desta vez. Tenta de novo?'); return l; }}, musica,
    // o comandante de cada jogador da partida que está na mesa, para o client pintar quem é quem no fim
    comandantes(){ const m = {}; if (!E || !E.jogo) return m; for (const p of E.jogo.jogadores || []) for (const c of p.comando || []) if (c.nome && !c.habilidade && !c.plano && !c.emblema && ehComandante(c)) (m[p.nome] = m[p.nome] || []).push({nome:c.nome, set:c.set, num:c.num}); for (const c of E.cartoes || []) if (!m[c.nome] && !m[c.jogador]) m[c.nome || c.jogador] = c.cmds || []; return m; }
  };

  // ---------------- o que a página antiga fazia e agora é do client
  const desenhar0 = window.desenhar; window.desenhar = function(){ try { return desenhar0(); } finally { if (E) diz('estado', E); } };
  ['telaEntradaSala','verificarVitoriaEpica','desenharXpFim','desenharResumo','controlarSala','desenharMissoes'].forEach(n=>{ if (typeof window[n] === 'function') window[n] = ()=>{}; });
  const amigos0 = window.atualizarAmigos; window.atualizarAmigos = async function(){ await amigos0(); if (amigos) diz('poeFoto', amigos); };
  // a troca agora é uma tela do client; a janela antiga só abre se ele não estiver de pé
  const troca0 = window.abrirTroca; window.abrirTroca = id=>{ if (cli && cli.troca && html.classList.contains('cnVe') && cli.troca(id)) trocaAberta = id; else troca0(id); };
  const erro0 = window.erroMesa; window.erroMesa = (m,t)=>{ if (cli && cli.erroMesa && html.classList.contains('cnVe') && !$('#frameDraft')) cli.erroMesa(m,t); else erro0(m,t); };
  const premios0 = window.avisarPremiosNivel; window.avisarPremiosNivel = l=>{ if (!(cli && cli.premios && cli.premios(l))) premios0(l); };
  // a página antiga manda para o menu ou para a tela de jogar em alguns momentos: quem decide a tela agora é o client
  const irPara0 = window.irPara; window.irPara = v=>{ if (v === 'jogar' || v === 'entrar' || v === 'criar' || v === 'online') return diz('pede', 'online'); irPara0('menu'); };

  fr.src = 'client.html'; document.body.append(fr);
  // se o client não subir em 25 segundos, volta o menu antigo em vez de deixar a tela preta
  setTimeout(()=>{ if (!cli){ console.error('o client novo não abriu: voltando ao menu antigo'); solta(); fr.remove(); css.remove(); } }, 25000);
})();
