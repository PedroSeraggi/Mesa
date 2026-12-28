// Primeira entrada na campanha: a escolha da cor do primeiro deck. Cinco faixas de tinta; a que está sob o rato acorda com cor, e a escolhida toma a tela inteira.
window.MODULOS = window.MODULOS || [];
MODULOS.push(C=>{
  const {$, $$, est, guarda, Som, anima, DB} = C, D = DADOS, X = VIVO, dorme = ms=>new Promise(k=>setTimeout(k, anima() ? ms : 0));
  // x, y = onde está o rosto na arte; cartas = o que aparece na confirmação (a primeira é o comandante)
  const CORES = {
    W:{nome:'Branco', cmd:'Danitha Capashen, Paragon', x:.31, y:.22, rosto:[.36,.22], cartas:['J22_168','M14_15','M15_40','M11_6','ORI_6'], txt:'Cavaleiros e soldados que lutam juntos. Proteção, voo e vida para aguentar a batalha.', frase:'A luz guia seus primeiros passos.'},
    U:{nome:'Azul', cmd:'Tetsuko Umezawa, Fugitive', x:.33, y:.30, rosto:[.34,.28], cartas:['FRA_221','M11_56','M13_41','M11_62','M11_46'], txt:'Criaturas ágeis e esquivas, mágicas para comprar cartas e atrapalhar o adversário.', frase:'O conhecimento será sua arma.'},
    B:{nome:'Preto', cmd:'Yargle, Glutton of Urborg', x:.52, y:.30, rosto:[.52,.30], cartas:['J22_491','M10_97','M11_120','M10_117','M10_93'], txt:'Zumbis, sacrifício e remoção. Poder a qualquer preço, mesmo que custe vida.', frase:'Das sombras, você vai se erguer.'},
    R:{nome:'Vermelho', cmd:'Valduk, Keeper of the Flame', x:.33, y:.28, rosto:[.32,.24], cartas:['DMR_147','M10_146','M15_165','M10_135','M13_147'], txt:'Ataque rápido, dano direto e muita fúria. Acabe com a partida antes que eles reajam.', frase:'O fogo não espera ninguém.'},
    G:{nome:'Verde', cmd:'Grunn, the Lonely King', x:.52, y:.28, rosto:[.52,.24], cartas:['DOM_165','M15_171','M15_200','M14_169','M12_200'], txt:'Criaturas grandes e mana extra. A natureza cresce até esmagar quem está no caminho.', frase:'A floresta desperta com você.'}};
  const chave = c=>c.replace('_', ':'), arq = c=>`client/cartas/${c === 'FRA_221' ? 'DOM_69' : c}.webp`;
  for (const k in CORES) CORES[k].cartas.forEach(c=>{ const d = DB[chave(c)]; if (d) d.local = arq(c); });
  // o comandante do deck da campanha, do jeito que o duelo, o fundo e o fim da partida pedem
  const inicial = cor=>{ const c = CORES[cor]; return c && {id:'ini'+cor, nome:'Deck '+c.nome, cmd:c.cmd, cor, url:`${D.G}i-${cor}.webp`, mini:`${D.G}i-${cor}.webp`, x:c.x, y:c.y, zoom:1, rosto:c.rosto, cartas:c.cartas.slice(1).map(x=>arq(x)), carta:arq(c.cartas[0])}; };
  let fase = '', cor = '', vez = 0;
  const v = ()=>$('#v-campanha');

  // ================================================================ as cinco faixas
  function montaInicio(){ fase = 'escolhe'; cor = ''; const eu = ++vez; v().innerHTML = `<div class="iniD"></div><div class="ini ${anima() ? 'chega' : ''}"><div class="iniT"><h1>Comece sua jornada</h1><p class="sub">Escolha a cor do seu primeiro deck. Você vai melhorá-lo a cada batalha.</p></div>
      <div class="iniF" role="group" aria-label="Cor do primeiro deck">${Object.entries(CORES).map(([k,c],i)=>`<button class="iniC" data-x="iniCor" data-xv='"${k}"' data-cor="${k}" style="--i:${i};--fx:${c.x}" aria-label="Deck ${c.nome}, ${c.cmd}. ${c.txt}"><span class="ar"><img src="${D.G}i-${k}.webp" alt=""></span><span class="tx">${C.T.mana(k)}<b>${c.nome}</b><span class="mais"><em>${c.cmd}</em><small>${c.txt}</small><u>Escolher</u></span></span></button>`).join('')}</div></div>`;
    if (anima()) Object.keys(CORES).forEach((_,i)=>setTimeout(()=>{ if (eu === vez && fase === 'escolhe' && est.aba === 'campanha' && !est.sub) Som.toca('bate', .32, [0,2,-2,3,-4][i]); }, 560+i*95));
    return Promise.all($$('.iniC img').map(i=>i.decode().catch(()=>{}))); }
  const faixa = k=>$(`.iniC[data-cor="${k}"]`);
  C.acoes.iniCor = async k=>{ if (fase !== 'escolhe') return; fase = 'pinta'; cor = k; const eu = ++vez, c = CORES[k], f = faixa(k), ini = $('.ini'); f.classList.add('vai'); ini.classList.add('foi'); Som.toca('jogar'); if (C.pinta) C.pinta(inicial(k), 0).catch(()=>{});
    C.fundoDe({foco:[.66,.45], abafa:0, lateral:.3, texto:.92, baixo:.62}); detalhe(k); await dorme(430); if (eu !== vez) return; C.estoura(innerWidth*.62, innerHeight*.46, innerWidth*.24); Som.toca('bate', .9, -3); ini.classList.add('sai'); await dorme(330); if (eu !== vez) return; $('.iniD').classList.add('on'); fase = 'confirma'; await dorme(120); if (eu !== vez) return; distribui(eu); const b = $('.iniD .bt.ouro'); if (b) b.focus({preventScroll:true}); await dorme(700); if (eu === vez && fase === 'confirma') ini.classList.add('longe'); };

  // ================================================================ a confirmação: o comandante toma a tela e as cartas dele saem do deck
  function detalhe(k){ const c = CORES[k]; $('.iniD').innerHTML = `<div class="esq"><p class="deckNome e" style="--i:0">Deck ${c.nome} ${C.T.mana(k)}</p><h1 class="e ${c.cmd.length > 15 ? 'longo' : ''}" style="--i:1">${c.cmd}</h1><p class="iniFr e" style="--i:2">${c.frase}</p><p class="sub e" style="--i:3">${c.txt}</p>
      <div class="iniL">${c.cartas.map((x,i)=>`<img src="${arq(x)}" alt="${DB[chave(x)].n.replace(/"/g,'')}" data-zoom="${chave(x)}" style="--k:${i-2}">`).join('')}</div>
      <p class="sub e" style="--i:4">São 100 cartas para começar. As próximas saem dos boosters que você ganhar.</p>
      <div class="linha bts e" style="--i:5"><button class="bt ouro grande" data-x="iniVai">Começar</button><button class="bt" data-x="iniVolta">Escolher outra cor</button></div></div>`; }
  function distribui(eu){ if (!anima()) return; $$('.iniL img').forEach((im,i)=>{ im.animate([{translate:'-46vw 12vh', rotate:'-40deg', opacity:0},{opacity:1, offset:.3},{translate:'0 0', rotate:'0deg', opacity:1}],{duration:460, delay:120+i*85, easing:'cubic-bezier(.16,.9,.25,1)', fill:'backwards'}); setTimeout(()=>{ if (eu === vez) Som.toca('passa', 1.1, i-2); }, 150+i*85); }); }
  C.acoes.iniVolta = async ()=>{ if (fase !== 'confirma') return; const eu = ++vez, ini = $('.ini'); C.zoom(null); ini.classList.remove('longe','chega'); void ini.offsetWidth; ini.classList.remove('sai','foi'); $$('.iniC').forEach(x=>x.classList.remove('vai')); Som.toca('aba'); $('.iniD').classList.remove('on'); fase = 'escolhe'; await dorme(300); if (eu === vez && faixa(cor)) faixa(cor).focus({preventScroll:true}); };
  C.acoes.iniVai = ()=>{ if (fase !== 'confirma' || C.passando) return; fase = 'foi'; vez++; C.zoom(null); const r = $('.iniD .bt.ouro').getBoundingClientRect(); Som.toca('jogar'); C.estoura(r.left+r.width/2, r.top+r.height/2, r.width*.8); C.comecaCampanha(cor).then(foi=>{ if (!foi) fase = 'confirma'; }); };
  C.escs.push(()=>{ if (fase !== 'confirma' || est.aba !== 'campanha' || est.sub || !$('.iniD.on')) return false; C.acoes.iniVolta(); return true; });
  const naEscolha = ()=>est.aba === 'campanha' && !est.sub && !!$('.ini') && (fase === 'escolhe' || fase === 'confirma' || fase === 'pinta');
  // setas: andam de faixa em faixa
  const passaFaixa = d=>{ if (fase !== 'escolhe') return; const l = $$('.iniC'), i = l.indexOf(document.activeElement); l[i < 0 ? (d > 0 ? 0 : 4) : (i+d+5)%5].focus({preventScroll:true}); };
  return {montaInicio, inicial, passaFaixa, naEscolha};
});
