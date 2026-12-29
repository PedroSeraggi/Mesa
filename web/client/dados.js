// Dados da prévia. Decks, cartas, fases, regras, conquistas e partidas são os de verdade; amigos, salas, missões, ouro, nível e rankings são inventados.
window.DADOS = (()=>{
  const A = 'client/arte/', G = 'client/arte-g/', P = 'client/arte-p/', K = 'client/cartas/', sf = (n,v='art_crop')=>'https://api.scryfall.com/cards/named?exact='+encodeURIComponent(n).replace(/'/g,'%27')+'&format=image&version='+v;
  // x, y = o centro da arte no palco; rosto = o que não pode sair do quadro na entrada da partida
  const DECKS = [
    {id:'edgar', nome:'Vampiros', cmd:'Edgar Markov', cor:'WBR', x:.50, y:.40, zoom:1, rosto:[.50,.24], cartas:['pt_SOC_210_Bloodghast','pt_INR_98_Bloodline_Keeper','pt_LCC_207_Patron_of_the_Vein']},
    {id:'urdragon', nome:'Dragões', cmd:'The Ur-Dragon', cor:'WUBRG', x:.47, y:.38, zoom:1, rosto:[.35,.24], cartas:['pt_INR_479_Balefire_Dragon','pt_AFR_235_Tiamat','pt_RVR_129_Utvara_Hellkite']},
    {id:'meren', nome:'Golgari Aristocratas', cmd:'Meren of Clan Nel Toth', cor:'BG', x:.47, y:.38, zoom:1, rosto:[.42,.28], cartas:['pt_SOC_210_Bloodghast','pt_SOC_209_Blood_Artist','pt_CMM_286_Eternal_Witness']},
    {id:'giada', nome:'Anjos', cmd:'Giada, Font of Hope', cor:'W', x:.47, y:.42, zoom:1.08, rosto:[.46,.36], cartas:['pt_J25_246_Righteous_Valkyrie','pt_TDC_109_Angel_of_Invention','pt_CMM_54_Sephara__Sky_s_Blade']},
    {id:'cloud', nome:'Boros Equipamentos', cmd:'Cloud, Planet’s Champion', cor:'RW', x:.40, y:.40, zoom:1.06, rosto:[.34,.36], cartas:['pt_FIN_554_Beatrix__Loyal_General','pt_FIN_560_Lightning__Security_Sergeant','pt_FIN_129_Barret_Wallace']},
    {id:'clement', nome:'Sapos', cmd:'Clement, the Worrywort', cor:'GU', x:.50, y:.42, zoom:1, rosto:[.50,.36], cartas:['pt_LCI_207_Poison_Dart_Frog','pt_VOW_238_Grolnok__the_Omnivore','pt_AFR_184_Froghemoth']},
    {id:'ulalek', nome:'Eldrazi', cmd:'Ulalek, Fused Atrocity', cor:'WUBRG', x:.44, y:.36, zoom:1, rosto:[.43,.24], cartas:['BFZ_57_Drowner_of_Hope','MH3_2_Devourer_of_Destiny','BFZ_206_Sire_of_Stagnation']},
    {id:'sliver', nome:'Fractius', cmd:'The First Sliver', cor:'WUBRG', x:.53, y:.40, zoom:1, rosto:[.50,.26], cartas:['pt_CMM_849_Galerider_Sliver','pt_CMM_920_Crystalline_Sliver','pt_CMM_932_Necrotic_Sliver']},
    {id:'giada2', nome:'Anjos turbinado', cmd:'Giada, Font of Hope', cor:'W', x:.50, y:.36, zoom:1, rosto:[.47,.24], cartas:['pt_LCI_32_Resplendent_Angel','pt_OTJ_2_Archangel_of_Tithes','pt_OGW_25_Linvala__the_Preserver']},
  ].map(d=>Object.assign(d, {url:G+d.id+'.webp', mini:P+d.id+'.webp', cartas:d.cartas.map(c=>K+c+'.webp')}));
  // as artes de fundo que o jogo já tem (web/fundos)
  const FUNDOS = [['gw-68.jpg',.50,.42],['abyssal-lotus.webp',.40,.46],['gw-26.jpg',.74,.38],['gw-10.jpg',.72,.42],['salinae.webp',.58,.45],['gw-37.jpg',.50,.36],['gw-80.jpg',.36,.42],['gw-05.jpg',.50,.42],['gw-65.jpg',.54,.38],['sereias.webp',.56,.48],['gw-77.jpg',.56,.50],['gw-49.jpg',.40,.40],['krark-clan-ironworks.webp',.36,.46],['gw-52.jpg',.60,.45],['gw-30.jpg',.46,.38],['gw-72.jpg',.52,.48],['gw-17.jpg',.53,.50],['aetherflux-reservoir.jpg',.40,.40]].map(([f,x,y])=>({url:'fundos/'+f, mini:P+'f-'+f.replace(/\.\w+$/,'.webp'), x, y, zoom:1}));
  const CARTAZES = [
    {id:'chefe', tipo:'Chefe do dia', nome:'Krenko, Mob Boss', url:G+'c-krenko.webp', mini:P+'c-krenko.webp', pos:'50% 30%', tempo:`troca em ${(h=>h < 1 ? Math.ceil(h*60)+' min' : Math.floor(h)+'h')(((20-new Date().getHours()-new Date().getMinutes()/60)+24)%24 || 24)}`, oque:'Um contra um, com vida e mão a mais para ele. Vencer dá 250 XP no primeiro dia.', bt:'Enfrentar', premio:'Às 20h, o primeiro lugar ganha mais 100 XP.', rank:[['Rubra','turno 8, 51 de vida'],['Você','turno 9, 40 de vida'],['Tomé','turno 12, 22 de vida']], rival:'krenko'},
    {id:'natal', tipo:'Evento de Natal', nome:'Papai Noel', url:G+'noel.webp', mini:P+'noel.webp', pos:'50% 34%', tempo:'até 6 de janeiro', oque:'Ele sabe quem se comportou este ano. Vença mais rápido para subir no ranking.', bt:'Enfrentar', premio:'No fim do evento, o primeiro lugar leva o título Rei do Polo Norte, o playmat Neve Dourada e 1.500 de ouro.', rank:[['Aurora','turno 9, 203 de vida'],['Tomé','turno 11, 160 de vida'],['Rubra','turno 15, 60 de vida'],['Você','turno 16, 48 de vida']], rival:'noel'},
    {id:'dia', tipo:'Deck do dia', nome:'Talrand, Sky Summoner', url:G+'c-talrand.webp', mini:P+'c-talrand.webp', pos:'50% 14%', tempo:`troca em ${(h=>h < 1 ? Math.ceil(h*60)+' min' : Math.floor(h)+'h')(((20-new Date().getHours()-new Date().getMinutes()/60)+24)%24 || 24)}`, oque:'Cada mágica instantânea ou feitiço vira um Drake 2/2 com voar. Segure as respostas e deixe o céu encher.', bt:'Jogar com ele', premio:'Vença um bot com este deck: 150 XP e ele é seu.', rank:null},
  ];
  const RIVAIS = {krenko:{url:G+'c-krenko.webp', cmd:'Krenko, Mob Boss', rosto:[.53,.42], zoom:1.05}, noel:{url:G+'noel.webp', cmd:'Papai Noel', rosto:[.52,.34], zoom:1}};
  const SALAS = [['Sexta do Commander','Todos contra todos',3,4],['Mesa tranquila','Inimigo do Meu Inimigo',2,4],['Só precon','Todos contra todos',1,3]];
  const AMIGOS = [['Aurora','Na mesa Sexta do Commander','c-jalira','78% 18%',1,'Assistir'],['Tomé','No menu','c-odric','44% 10%',1,'Convidar'],['Rubra','No menu','c-chandra','62% 40%',1,'Convidar'],['Bento','Visto ontem','c-talrand','50% 8%',0]];
  const MODOS = [{k:'todos', nome:'Todos contra todos', txt:'Commander clássico: cada um por si, de 2 a 6 jogadores.', arte:P+'urdragon.webp', p:'2 a 6 jogadores'}, {k:'gigante', nome:'Inimigo do Meu Inimigo', txt:'Cada um tem o seu turno, mas a vida e o ataque são do time.', arte:sf('Sworn Companions'), p:'4 jogadores'}, {k:'cabecas', nome:'Two-Headed Giant (teste)', txt:'O turno é do time: os dois compram, jogam e atacam juntos. Só para testar.', arte:sf('Kenrith, the Returned King'), p:'4 jogadores', teste:true}, {k:'taverna', nome:'Taverna', txt:'Regras da casa: Momir, Pressa geral e mais.', arte:sf('Tavern Brawler'), p:'2 a 6 jogadores'}];
  const TAVERNA = [
  {k:'momir', nome:'Momir', arte:'Momir Vig, Simic Visionary', txt:'Sem deck: todos jogam com 60 terrenos básicos e o avatar do Momir. Descarte uma carta e pague X para criar uma criatura aleatória de valor de mana X. 24 de vida.', rot:'SORTE PURA'},
  {k:'pressa', nome:'Pressa geral', arte:'Hellrider', txt:'Todas as criaturas têm ímpeto. Baixou, atacou: partidas rápidas e sem piedade.', rot:'AGRESSIVO'},
  {k:'mana', nome:'Mana em dobro', arte:'Mana Reflection', txt:'Cada terreno que você vira para gerar mana gera uma a mais do mesmo tipo. Comandantes caros chegam cedo.', rot:'RAMPA PARA TODOS'},
  {k:'volta', nome:'A Volta dos que Não Foram', arte:'Living Death', txt:'A cada 2 turnos seus, no começo da fase principal, você pode devolver uma criatura do seu cemitério para o campo.', rot:'NADA FICA MORTO'},
  {k:'planar', nome:'Caos Planar', arte:'Planar Bridge', txt:'Um plano no meio da mesa muda as regras para todos. Na sua vez, role o dado planar: Planeswalk troca de plano, Caos dispara o efeito do plano. Cada rolagem a mais no turno custa 1 a mais.', rot:'O MULTIVERSO GIRA'},
  {k:'bolsa', nome:'Bolsa de ferramentas', arte:'Bag of Holding', txt:'Use o seu deck. Depois da compra, todo turno seu a bolsa oferece 3 cartas e você fica com uma. O custo sobe com os turnos: 1-2, 3-4, 5-6 e depois 7 ou mais. Você escolhe as cores.', rot:'ESCOLHA DO TURNO'},
  {k:'arqui', nome:'Arquinimigo', arte:'Nicol Bolas, Dragon-God', txt:'Um contra todos. O vilão começa com 20 de vida a mais e, no começo de cada turno dele, vira um esquema maligno: fichas, sacrifícios, fogo, dragões. Os outros jogam juntos, como um time. O vilão cai, os heróis vencem.', rot:'UM CONTRA TODOS'},
  {k:'aberracao', nome:'Laboratório de Aberrações', arte:'Experiment Kraj', txt:'Use o seu deck. Uma vez por turno, no seu turno, pague X e monte uma criatura de custo X: escolha até 3 tipos, entre 3 opções sorteadas por vez (Zumbi + Guerreiro + Espírito...). Sai uma criatura aleatória com todos eles.', rot:'MONTE O SEU MONSTRO'},
  {k:'selecao', nome:'Seleção Natural', arte:'Natural Selection', txt:'Os mesmos decks de tribo da Teoria da Evolução, mas você decide: no começo do seu turno, se quiser, escolha UMA criatura sua para evoluir (custo +1, com ímpeto). As outras ficam como estão.', rot:'VOCÊ ESCOLHE'},
  {k:'evolucao', nome:'Teoria da Evolução', arte:'Evolutionary Leap', txt:'Decks prontos de tribo. No começo do seu turno, suas criaturas evoluem para outra aleatória do mesmo tipo, com um a mais de valor de mana e ímpeto. O comandante é o lorde e não evolui.', rot:'12 TRIBOS'},
];
  const BAT = [
 {n:1, d:[['Soldados de Akros','Kytheon, Hero of Akros']], lore:'Sua jornada começa nos portões de Akros. O jovem Kytheon não deixa nenhum estranho passar sem provar seu valor, e os soldados dele lutam ombro a ombro. Vença e as estradas se abrem para você.'},
 {n:2, d:[['Horda de Zumbis','Liliana, Heretical Healer']], lore:'Na estrada para o leste, os mortos não ficam no chão. Uma curandeira chamada Liliana tentou salvar o irmão e acabou descobrindo outro dom. Agora a horda dela anda pelos campos à noite.'},
 {n:3, d:[['Bando Goblin','Pia and Kiran Nalaar']], lore:'Em Ghirapur, os inventores Pia e Kiran soltaram suas máquinas, e um bando de goblins veio junto atrás de confusão. Eles querem ver do que o seu deck é feito, de preferência pegando fogo.'},
 {n:4, d:[['Elfos da Floresta','Dwynen, Gilt-Leaf Daen']], lore:'A floresta de Lorwyn não gosta de visitantes. Dwynen comanda os elfos Gilt-Leaf e acredita que só os belos merecem passar. Você vai ter que convencê-la com força, não com palavras.'},
 {n:5, d:[['Maré dos Merfolk','Jalira, Master Polymorphist'],['Feras Selvagens','Yisan, the Wanderer Bard'],['Guerreiros Ancestrais','Kurkesh, Onakke Ancient']], lore:'Três líderes ouviram falar de você e não gostaram. Jalira transforma tudo o que toca, Yisan chama as feras com o seu canto e Kurkesh guarda o poder dos antigos. Eles vêm juntos.'},
 {n:6, d:[['Corte dos Vampiros','Kothophed, Soul Hoarder']], lore:'O castelo de Kothophed coleciona almas como quem coleciona moedas. A corte dele é educada, elegante e está com muita sede. Não aceite o convite para jantar.'},
 {n:7, d:[['Círculo dos Magos','Talrand, Sky Summoner']], lore:'Talrand lê o céu e cada feitiço que lança vira um dragão de vento. O círculo de magos dele estuda há séculos. Você estudou o seu deck?'},
 {n:8, d:[['Fúria Elemental','Nissa, Vastwood Seer']], lore:'A terra acordou. Nissa ouve a voz de Zendikar e os elementais respondem ao chamado dela. Cada terreno que ela toca ganha vida para te esmagar.'},
 {n:9, d:[['Oficina dos Golens','Alhammarret, High Arbiter']], lore:'Em Ghirapur, o grande árbitro Alhammarret decide quem pode lutar e o que pode ser usado. As máquinas dele não se cansam e não perdoam erros.'},
 {n:10, d:[['Ordem dos Cavaleiros','Hixus, Prison Warden'],['Véu das Ilusões',"Jace, Vryn's Prodigy"],['Enxame de Insetos',"Yeva, Nature's Herald"]], lore:'O carcereiro Hixus quer te prender, o jovem Jace quer entrar na sua mente e Yeva solta o enxame da floresta. Metade do mundo já ouviu o seu nome. Esta é a prova do meio do caminho.'},
 {n:11, d:[['Colmeia dos Slivers','Sliver Hivelord']], lore:'Nas cavernas, algo se mexe como um só corpo. Cada Sliver que nasce deixa todos os outros mais fortes. O Hivelord é o coração da colmeia, e ela não para de crescer.'},
 {n:12, d:[['Pacto de Sangue','Ob Nixilis, Unshackled']], lore:'Ob Nixilis quebrou as próprias correntes e agora cobra um preço de quem cruza o caminho dele. Toda carta que você busca vai custar caro. Lembre-se: ele também paga.'},
 {n:13, d:[['Ninho dos Dragões','Chandra, Fire of Kaladesh']], lore:'Uma garota em Kaladesh não consegue controlar o próprio fogo. Os dragões sentiram e vieram até ela. Chandra não quer te machucar, mas o fogo não pergunta.'},
 {n:14, d:[['Coro dos Anjos','Avacyn, Guardian Angel']], lore:'Os sinos de Innistrad tocam e Avacyn desce com o seu coro. O anjo guardião protege tudo o que é dela, e agora você está no território dela.'},
 {n:15, chefe:true, d:[['Exército de Krenko','Krenko, Mob Boss']], lore:'No fim das Terras de Origem, uma risada ecoa pelos becos. Krenko não é o mais forte, nem o mais esperto, mas nunca está sozinho: a cada turno, mais goblins saem das sombras. Se você não derrubá-lo rápido, a horda vai cobrir o mundo. Vença e o próximo mundo se abre.'},
];
  // x, y de cada arte da campanha
  const FOCO = {'c-alhammarret':[.70,.40],'c-avacyn':[.52,.36],'c-chandra':[.60,.38,1.12],'c-dwynen':[.62,.34],'c-hixus':[.48,.26],'c-jace':[.42,.32],'c-jalira':[.70,.34],'c-kothophed':[.46,.42],'c-krenko':[.45,.38],'c-kurkesh':[.62,.36],'c-kytheon':[.60,.30],'c-liliana':[.46,.34],'c-nissa':[.52,.32],'c-ob-nixilis':[.38,.32],'c-pia-and-kiran-nalaar':[.58,.32],'c-sliver-hivelord':[.50,.38],'c-talrand':[.52,.32],'c-yeva':[.42,.28],'c-yisan':[.58,.32]};
  const slug = n=>'c-'+n.split(',')[0].toLowerCase().replace(/[^a-z0-9]+/g,'-').replace(/-$/,'');
  const FASES = BAT.map(b=>({n:b.n, chefe:!!b.chefe, lore:b.lore, d:b.d.map(([deck,cmd])=>{ const s = slug(cmd), f = FOCO[s] || [.5,.36,1]; return {deck, cmd, url:G+s+'.webp', mini:P+s+'.webp', x:f[0], y:f[1], zoom:f[2] || 1, rosto:[f[0],f[1]]}; })}));
  const ICONES_CQ = {
  cartas: 'M5 4h10a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zm4-2h10a2 2 0 0 1 2 2v12h-2V4H9z',
  coroa: 'M3 7l4 4 5-7 5 7 4-4-2 12H5zm2 14h14v2H5z',
  espada: 'M20 2l2 2-11 11 2 2-2 2-2-2-3 3-2-2 3-3-2-2 2-2 2 2z',
  escudo: 'M12 2l8 3v6c0 5-3.5 9-8 11-4.5-2-8-6-8-11V5z',
  coracao: 'M12 21l-1.5-1.3C5 15 2 12.2 2 8.5 2 5.5 4.4 3 7.4 3c1.8 0 3.5.9 4.6 2.2C13.1 3.9 14.8 3 16.6 3 19.6 3 22 5.5 22 8.5c0 3.7-3 6.5-8.5 11.2z',
  ampulheta: 'M6 2h12v4l-4 6 4 6v4H6v-4l4-6-4-6zm2 2v1.4L12 11l4-5.6V4z',
  caveira: 'M12 2a8 8 0 0 0-8 8c0 3 1.6 5 3 6v3h2v-2h2v2h2v-2h2v2h2v-3c1.4-1 3-3 3-6a8 8 0 0 0-8-8zm-3 9a2 2 0 1 1 0-4 2 2 0 0 1 0 4zm6 0a2 2 0 1 1 0-4 2 2 0 0 1 0 4z',
  chifres: 'M4 3c0 5 2 8 5 9l-1 9h8l-1-9c3-1 5-4 5-9-2 3-4 4-6 4h-4C8 7 6 6 4 3z',
  livro: 'M4 4c2-1 5-1 8 1 3-2 6-2 8-1v16c-2-1-5-1-8 1-3-2-6-2-8-1zm8 1v15',
  escudos: 'M8 3l6 2v5c0 4-2.6 7-6 8.5C4.6 17 2 14 2 10V5zm8 2l6 2v5c0 4-2.6 7-6 8.5-.8-.4-1.6-.8-2.3-1.4 2.6-2 4.3-5 4.3-8.1V6.2z'
};
  const CONQ = [["p1", "A primeira de muitas", "Jogue a sua primeira partida", "cartas", "bronze", "partidas", 1, "max"], ["p10", "Pegando o jeito", "Jogue 10 partidas", "cartas", "bronze", "partidas", 10, "max"], ["p25", "Jogador experiente", "Jogue 25 partidas", "cartas", "prata", "partidas", 25, "max"], ["p50", "Veterano da mesa", "Jogue 50 partidas", "cartas", "ouro", "partidas", 50, "max"], ["p100", "Magic: The Gathering", "Jogue 100 partidas", "cartas", "lendaria", "partidas", 100, "max"], ["v1", "Primeira vitória", "Vença uma partida", "coroa", "bronze", "vitorias", 1, "max"], ["v10", "Vencedor nato", "Vença 10 partidas", "coroa", "prata", "vitorias", 10, "max"], ["v50", "Lenda da mesa", "Vença 50 partidas", "coroa", "ouro", "vitorias", 50, "max"], ["d50", "Golpe certeiro", "Cause 50 de dano num só turno", "espada", "prata", "maxDanoTurno", 50, "max"], ["d100", "Devastador", "Cause 100 de dano num só turno", "espada", "ouro", "maxDanoTurno", 100, "max"], ["d1000", "Mil de uma vez", "Cause 1000 de dano num só turno", "espada", "lendaria", "maxDanoTurno", 1000, "max"], ["c20", "Exército", "Tenha 20 criaturas em campo ao mesmo tempo", "escudo", "ouro", "maxCriaturas", 20, "max"], ["vida100", "Imortal", "Chegue a 100 de vida numa partida", "coracao", "ouro", "maxVida", 100, "max"], ["rapida", "Blitz", "Vença uma partida antes do turno 10", "ampulheta", "ouro", "vitoriaMaisRapida", 9, "min"], ["elim2", "Dois de uma vez", "Elimine dois jogadores no mesmo turno", "caveira", "ouro", "maxElimTurno", 2, "max"], ["chefe", "Caçador de chefes", "Derrote o Chefe do dia", "chifres", "prata", "chefesDerrotados", 1, "max"], ["deckdia", "Explorador", "Vença com o Deck do dia", "livro", "prata", "decksDoDia", 1, "max"], ["time", "Dupla dinâmica", "Vença uma partida 2 contra 2", "escudos", "prata", "vitoriasTime", 1, "max"], ["mundo1", "Libertador das Terras de Origem", "Derrote o Krenko e conclua o Mundo 1 da campanha", "coroa", "ouro", "mundosConcluidos", 1, "max"]];
  const GRADE = (cor)=>`linear-gradient(${cor} 1px,transparent 1px) 0 0/48px 48px,linear-gradient(90deg,${cor} 1px,transparent 1px) 0 0/48px 48px`;
  const PLAYMATS = {
  'feltro-verde':   {nome:'Feltro verde',   bg:'radial-gradient(ellipse at center,#2f5c3c 0%,#1a3524 70%,#11241a 100%)'},
  'feltro-azul':    {nome:'Feltro azul',    bg:'radial-gradient(ellipse at center,#2b4a6e 0%,#182c45 70%,#0f1d2f 100%)'},
  'feltro-vermelho':{nome:'Feltro vinho',   bg:'radial-gradient(ellipse at center,#6a2a2a 0%,#401818 70%,#2a0f10 100%)'},
  'feltro-roxo':    {nome:'Feltro roxo',    bg:'radial-gradient(ellipse at center,#4e3566 0%,#2e1f40 70%,#1e142b 100%)'},
  'feltro-preto':   {nome:'Preto fosco',    bg:'radial-gradient(ellipse at center,#2a2622 0%,#151210 75%,#0c0a09 100%)'},
  'madeira':        {nome:'Madeira',        bg:'repeating-linear-gradient(92deg,#4a2f1a 0,#5a3a20 18px,#3f2716 34px,#55361e 52px),linear-gradient(#0000,#0004)'},
  'pedra':          {nome:'Pedra',          bg:'radial-gradient(circle at 20% 30%,#5a5550 0,#0000 40%),radial-gradient(circle at 75% 70%,#4a4642 0,#0000 45%),linear-gradient(135deg,#3a3633,#24211f)'},
  'grade-verde':    {nome:'Grade verde',    bg:GRADE('#ffffff14') + ',radial-gradient(ellipse at center,#2f5c3c 0%,#1a3524 75%)'},
  'grade-azul':     {nome:'Grade azul',     bg:GRADE('#9fd0ff1a') + ',radial-gradient(ellipse at center,#22405f 0%,#13243a 75%)'},
  'grade-escura':   {nome:'Grade escura',   bg:GRADE('#e4c87414') + ',linear-gradient(#1c1612,#120e0b)'},
  'brasas':         {nome:'Brasas de Akros', bg:'radial-gradient(ellipse at 50% 45%,#2a1610 0%,#140a07 55%,#070403 100%)', premio:'pm:brasas', anim:'brasas'},
  'brasas-calmas':  {nome:'Brasas de Akros (sem raios)', bg:'radial-gradient(ellipse at 50% 45%,#2a1610 0%,#140a07 55%,#070403 100%)', premio:'pm:brasas', anim:'brasasCalmas'},
  'neve':           {nome:'Noite de Neve', bg:'radial-gradient(ellipse at 50% 35%,#1c2e4a 0%,#0e1a2c 55%,#060b14 100%)', premio:'pm:neve', anim:'neve'},
  'neve-ouro':      {nome:'Neve dourada', bg:'radial-gradient(ellipse at 50% 35%,#2e2414 0%,#1a140a 55%,#0a0805 100%)', premio:'pm:neve-ouro', anim:'neveOuro'},
  'abismo':         {nome:'O Abismo', bg:'radial-gradient(ellipse at 50% 45%,#22103a 0%,#10071d 55%,#05020a 100%)', premio:'pm:abismo', anim:'abismo'},
  'alvorada':       {nome:'Alvorada de Akros', bg:'radial-gradient(ellipse at 50% 0%,#6a4a20 0%,#2a1c10 50%,#0c0806 100%)', premio:'pm:alvorada', anim:'alvorada'},
  'profundezas':    {nome:'Profundezas', bg:'radial-gradient(ellipse at 50% 0%,#0e4560 0%,#06202f 50%,#02080e 100%)', premio:'pm:profundezas', anim:'profundezas'},
  'charco':         {nome:'Charco dos Mortos', bg:'radial-gradient(ellipse at 75% 15%,#4a5a46 0%,#18201c 35%,#060808 100%)', premio:'pm:charco', anim:'charco'},
  'lava':           {nome:'Rio de Lava', bg:'radial-gradient(ellipse at 50% 50%,#1c0c08 0%,#3a1408 60%,#8a2c08 100%)', premio:'pm:lava', anim:'lava'},
  'bosque':         {nome:'Bosque Antigo', bg:'radial-gradient(ellipse at 50% 0%,#2c4a1c 0%,#12240e 50%,#050a05 100%)', premio:'pm:bosque', anim:'bosque'}
};
  const SLEEVES = {
  '':        {nome:'Clássica', bg:"url('https://backs.scryfall.io/large/0/a/0aeebaf5-8c7d-4636-9e82-8c27447861f7.jpg') center/cover", borda:'', semLosango:true},
  couro:     {nome:'Couro da taverna', bg:'radial-gradient(ellipse at 50% 40%,#7a4a22,#3a200c 75%)', borda:'#d8a84a'},
  noite:     {nome:'Céu estrelado', bg:'radial-gradient(#fff 1px,transparent 1.6px) 0 0/15px 15px,radial-gradient(#9fc3ff 1px,transparent 1.6px) 7px 8px/15px 15px,linear-gradient(160deg,#0f2250,#050a1a)', borda:'#9fc3ff'},
  brasas:    {nome:'Brasas', bg:'radial-gradient(circle at 50% 115%,#ffb23a,#e0480e 30%,#7a1606 60%,#220402 85%)', borda:'#ffc070'},
  floresta:  {nome:'Floresta', bg:'repeating-linear-gradient(62deg,#235a2a 0 7px,#1a4420 7px 14px),#1a4420', borda:'#a8e07a'},
  gelo:      {nome:'Gelo eterno', bg:'linear-gradient(135deg,#f2fbff,#9fd4f0 45%,#4a8ab8 75%,#2a5a88)', borda:'#ffffff'},
  arcano:    {nome:'Arcano', bg:'conic-gradient(from 30deg,#2a0f55,#6a2ab8,#24083f,#5a1fa0,#2a0f55)', borda:'#d8b4ff'},
  ouro:      {nome:'Ouro', bg:'linear-gradient(135deg,#fff0b8,#d4a032 40%,#8a5e14 55%,#e8c464 80%,#a87a20)', borda:'#5a3c08'},
  obsidiana: {nome:'Obsidiana', bg:'linear-gradient(160deg,#34343c,#0c0c10 60%,#1c1c24)', borda:'#8a8aa0'},
  sangue:    {nome:'Sangue', bg:'radial-gradient(circle at 35% 30%,#a02020,#4a0808 60%,#1a0202)', borda:'#ff8a7a'},
  mar:       {nome:'Mar profundo', bg:'repeating-radial-gradient(circle at 50% 120%,#1a6a8a 0 10px,#0e4a68 10px 20px),#0e4a68', borda:'#8ae0ff'},
  osso:      {nome:'Osso', bg:'linear-gradient(170deg,#efe6cf,#c9b993 60%,#9a8a66)', borda:'#4a3c24'},
  selo:      {nome:'Selo da Mesa', bg:"url('sleeves/selo.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:selo'},
  fenda:     {nome:'Fenda', bg:"url('sleeves/fenda.webp') center/100% 100%", borda:'', semLosango:true, viva:true},
  abraco:    {nome:'Abraço do Abismo', bg:"url('sleeves/abraco.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:abraco'},
  trono:     {nome:'O Trono de Sheoldred', bg:"url('sleeves/trono.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:trono'},
  vitral:    {nome:'Rosácea', bg:"url('sleeves/vitral.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:vitral'},
  mare:      {nome:'A Grande Onda', bg:"url('sleeves/mare.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:mare'},
  corvo:  {nome:'O Corvo', bg:"url('sleeves/corvo.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:corvo'},
  dragao:    {nome:'Garras de Dragão', bg:"url('sleeves/dragao.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:dragao'},
  arvore:    {nome:'Árvore do Mundo', bg:"url('sleeves/arvore.webp') center/100% 100%", borda:'', semLosango:true, viva:true, premio:'sleeve:arvore'},
};
  const PERFIL = {nome:'', frase:'', partidas:[]};   // vazio: quem preenche é o servidor. Nunca pôr aqui um perfil de exemplo
  return {A, G, P, sf, DECKS, FUNDOS, CARTAZES, RIVAIS, SALAS, AMIGOS, MODOS, TAVERNA, FASES, ICONES_CQ, CONQ, PLAYMATS, SLEEVES, PERFIL};
})();
