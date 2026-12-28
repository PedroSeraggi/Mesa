# Plano do Two-Headed Giant de verdade

Base: [mapa do XMage](mapa-xmage.md) e [guia de regras](regras.md). Nada foi implementado ainda.

Na tela, o "2v2 Gigante" passou a se chamar **Inimigo do Meu Inimigo** em 19/12/2026. Neste documento, no código e no nome interno das salas ele segue como 2v2 Gigante.

## Recomendação

Fazer o turno compartilhado **no plugin, num modo novo**, ao lado do 2v2 Gigante atual. Alterar o XMage só se uma fase provar que precisa, e começando por um jar pequeno de correções, não por um XMage inteiro modificado.

O que pesou: `isActivePlayer` pode ser sobrescrito pelo nosso jogo e já resolve "seu turno", feitiços, terrenos e durações para os dois; turno e estado próprios sobrevivem às cópias que a IA usa; e o atualizador da Mesa já entrega plugins.

## Caminhos comparados

| | A. Plugin (recomendado) | B. Plugin + jar de correções | C. XMage modificado |
|---|---|---|---|
| Como é | subclasses de jogo, estado, turno, `TurnMods` e combate | A, mais algumas classes do motor ou cartas corrigidas, carregadas antes das originais | nosso próprio `mage-1.4.63.jar`, compilado do código deles |
| Alcança | quase todas as regras do modo | também métodos privados e cartas | tudo |
| Chega aos jogadores | atualização automática | local: pela pasta `mesa-xmage/`, mudando como a ponte liga o servidor (não testado). Zera: à mão | instalador novo, ou atualizador ampliado, e Zera |
| Afeta os outros modos | não | sim, as classes trocadas valem para todos | sim |
| Quando o XMage muda de versão | recompilar e refazer os testes de reflexão | idem, e refazer cada correção | juntar as mudanças deles com as nossas |
| Maior risco | reflexão em campo privado; cauda de cartas | duas versões da mesma classe | manutenção para sempre |

A licença do XMage é MIT: modificar e distribuir é permitido, mantendo o aviso de licença.

**Quando passar de A para B:** se a prioridade por time não couber em `playPriority`, ou se as cartas que leem `getActivePlayerId` fizerem falta nos decks de vocês.

## Como o modo novo funcionaria

- **`MesaCabecasJogo`** estende `CommanderFreeForAll`, sem herdar do Gigante. O 1º de cada time é a âncora: `getActivePlayerId` devolve ele e `isActivePlayer` aceita os dois.
- O turno do 2º é pulado ao responder `PLAY_TURN`. Testado em partida roteirizada.
- O motor avisa o começo de cada turno e etapa por evento. Ali o jogo faz a parte do parceiro: comprar, desvirar, Sagas e descarte. A ideia inicial era trocar o turno e as etapas por versões nossas, com reflexão; assim ficou mais simples e já vale para etapas extras.
- Os eventos de etapa saem uma vez por jogador, com um **jogador em foco**, e um filtro segura os que devem sair uma vez só.
- **`TurnModsTime`** trata turno extra e pulado como do time.
- Vida e veneno são igualados no próprio evento de perda ou ganho.
- O fim de jogo é decidido no servidor, por time.
- As regras ficam no jogo, não no jogador, porque a IA troca os jogadores ao simular.

Nome, jar e prefixo próprios: tipo `Commander Two-Headed Mesa`, em `mage-game-mesagigante-1.4.63.jar`. O `mage-game-mesachefe` não muda, então o 2v2 Gigante continua igual até vocês decidirem trocar.

## Fases

Cada fase termina com os testes dela e os das anteriores passando. Nada aparece na tela dos outros sem a opção de teste.

### 0. Bancada de testes (pronta)
- `servidor-xmage-plugin\testes\testar.cmd` compila os plugins e roda tudo com a bancada oficial do XMage. Como usar: [LEIA-ME](../../servidor-xmage-plugin/testes/LEIA-ME.md).
- Teste que confere, na versão instalada, se os campos usados por reflexão existem: `CamposTest`.
- Retrato do 2v2 atual em 14 cenas, com o código e com o `.jar`: `GiganteHojeTest` e `GiganteNoJarTest`.
- Os testes pegam mudança: com o código do PR #37, só falha a cena do "até o fim do turno", como devia.

**Pronto quando:** uma partida de quatro roteiros joga turnos inteiros e acaba, com um só comando.

### 1. Turno do time (pronta)
Feita em `MesaCabecasJogo`, com 15 cenas em `CabecasTurnoTest`, rodadas no carregador de plugins do servidor. Cada peça foi retirada para conferir que alguma cena acusa. Ainda não dá para criar mesa do modo.

- Um turno por time; número de turno por time; desvirar, comprar, terreno de cada um, Sagas, enjoo, descarte e limpeza.
- Time que começa não compra. Dia e noite por time.

**Testes:** ordem A, B, A, B por dez turnos; os dois baixam terreno e conjuram criatura no mesmo turno; Giant Growth de A1 vale até o fim do turno do time; as duas mãos descartam; voltar um turno (rollback) restaura o turno do time.

### 2. Vida, veneno e fim de jogo (pronta)
Feita em `MesaCabecasJogo`, com 21 cenas em `CabecasVidaTest`. Os 21 de dano de comandante contam por jogador. Faltam cantos raros: efeitos em que os dois perdem "metade da vida" ao mesmo tempo (o segundo calcula sobre o total já reduzido), Reverse the Sands, e um pagamento de vida que o parceiro impede só falha na hora de pagar. Transcendence foi trocada por Phyrexian Unlife, que testa a mesma regra sem outros efeitos, e o veneno foi dado direto, não por dano de infectar.

- Total igualado na hora; "não pode ganhar", "perder" e "pagar" por time; veneno 15; vitória, derrota e empate no servidor.

**Testes:** os exemplos oficiais da 810 (Flame Rift, Beacon of Immortality, Test of Endurance, Lurking Evil, "vira 10", Repay in Kind, Transcendence, grimório vazio, Platinum Angel), infectar em cada parceiro e 21 de um comandante.

### 3. Gatilhos e prioridade (pronta)
Feita em `MesaCabecasJogo`, com 13 cenas em `CabecasGatilhosTest`. A prioridade do time coube no plugin, sem reescrever o laço do motor: ele pergunta `allPassed()` antes de escolher o próximo, e ali o jogo aponta o parceiro. O caminho B não foi preciso.

Cada aviso de etapa sai em nome dos dois. Um gatilho que já saiu na vez do 1º só sai de novo se o texto fala daquele jogador. Essa regra foi passada por todas as cartas da 1.4.63 com gatilho de etapa desse tipo, umas 400, e os casos duvidosos foram lidos e corrigidos.

Limites conhecidos:
- Os dois ordenam cada um os seus gatilhos, primeiro os do 1º. A regra deixa o time misturar.
- Gatilho que escolhe alvo olhando o jogador da etapa (Oath of Druids, Citadel Siege, Topplegeist): resolvido na fase 8.
- O botão do XMage "passar até a etapa final antes do meu turno" não para para o time defensor, porque procura o jogador sentado antes. Ver na fase 6.

- Eventos por jogador com foco e o filtro da 805.4d; gatilhos atrasados e "seu próximo turno" para os dois.
- Prioridade do time, em `allPassed`.

**Testes:** "sua manutenção" de cada parceiro sai uma vez; "cada manutenção" sai uma; Howling Mine dá uma carta a cada um; A2 age e A1 responde antes dos oponentes; ninguém perde a vez por passar uma vez.

### 4. Combate (pronta)
Feita em `MesaCabecasCombate`, com 18 cenas em `CabecasCombateTest`. Os dois declaram um ataque só e os dois defensores um bloqueio só, conferidos como conjunto. "O jogador atacante" é, em cada aviso, quem controla a criatura.

Uma partida de seis turnos com quatro bots do XMage, num teste avulso, acabou sem erro. Quase não houve combate: serve para dizer que a simulação deles aguenta, não que jogam bem.

Limites conhecidos:
- A tela de atacar e bloquear do jogador humano do XMage não foi exercitada; só os jogadores de teste. Ver na fase 6.
- Se o conjunto não vale, os dois escolhem de novo, mesmo que o erro seja de um.
- Cartas raras que mandam no combate inteiro (Master Warcraft, Camouflage, Raging River) não foram testadas.

Achado no 2v2 Gigante de hoje, sem correção: maldições do tipo "quando o jogador encantado for atacado" também disparam quando o atacado é o parceiro. No modo novo isso está certo.

- Aproveitar `CombateGigante` e `GrupoGigante`, com ataque dos dois em todo turno do time; avisos de ataque por controlador; restrições e bloqueio conferidos no conjunto.

**Testes:** os dois atacam alvos diferentes; "sempre que você ataca" de cada um; bloqueio duplo com um bloqueador de cada; provocar e "deve atacar"; iniciativa e atropelar.

### 5. O que mexe no turno (pronta)
Feita em `MesaCabecasJogo` e `MesaCabecasTurnos`, com 13 cenas em `CabecasTurnosTest`. Turno, combate e etapa a mais ou a menos de um valem para o time; um efeito só que dá o mesmo aos dois conta uma vez; controlar um é controlar o time.

Sair, cair e voltar (decidido em 18/12/2026):
- **Desistir** derruba o time, como na regra.
- **Cair** não derruba. Enquanto a pessoa está fora, o parceiro joga sozinho: as cartas dela ficam, ela compra e desvira, mas ninguém espera resposta dela. Ao voltar, joga normalmente. No jogo é `setAusente`; quem percebe a queda fica para a fase 6.
- **Não voltou a tempo:** o XMage guarda o lugar por cerca de 3 minutos sem conexão (valor fixo no servidor, `UserManagerImpl`). Depois a pessoa sai de vez, as cartas dela vão junto e o parceiro segue até o fim. Aumentar esse prazo pede o caminho B.

Os gatilhos de quem está fora esperam e vão para a pilha quando ele volta.

- Turno, fase, combate e etapa extras; pular; `endTurn`; controlar jogador; saída de um jogador conforme a decisão da casa; monarca.

**Testes:** Time Warp, Relentless Assault, Necropotence, Time Stop, Mindslaver, desistir no meio do combate.

### 6. Ponte e tela, escondido (pronta)
O modo está na Mesa e aparece sozinho em Criar sala quando o servidor das salas o tem instalado (até a 1.9.4, só com `-Dmesa.cabecas=true`). Para jogar neste PC, sem mexer no que está instalado: `servidor-xmage-plugin\testes\jogar-teste.cmd` ([LEIA-ME](../../servidor-xmage-plugin/testes/LEIA-ME.md)).

Conferido com servidor e pontes de verdade, em Java 8, jogando por um roteiro que usa as mesmas rotas da tela:
- dois humanos e dois bots, até o turno 16; quatro humanos, do começo ao fim da partida;
- uma Mesa derrubada no meio: em uns 25 segundos o parceiro passou a jogar sozinho, por quatro turnos do time; ao voltar, em 4 segundos estava na mesa e jogou no turno seguinte;
- uma queda que passou dos 3 minutos: a pessoa saiu de vez e o parceiro seguiu sozinho, numa partida de 61 turnos sem erro no servidor;
- desistir dá derrota ao time e vitória ao outro, na tela dos quatro, em menos de meio segundo (o XMage só trataria isso na próxima jogada de quem está com a vez);
- o 2v2 Gigante de hoje, na mesma ponte, continua com um jogador ativo por vez.

Como ficou: a ponte usa as salas e a mesa do 2v2 Gigante, marca os dois do time como ativos e deixa o servidor encerrar. Quem percebe a queda é `MesaCabecasConexao`, que chega do jogo ao servidor pelo `GameController`. O `config.xml` deste PC ganha a linha do modo sozinho; no Zera é à mão (ver `compilar-cabecas.cmd`).

Limites conhecidos:
- Joguei clicando e arrastando pelo 2º do time (terreno, criatura, mágica com alvo, soltar fora da hora e no campo do parceiro) e conferi na tela: pilhas, buscar no grimório, X, vários alvos, distribuir dano entre bloqueadores de dois jogadores, ordem no fundo do grimório. Também tipo de criatura, nome de carta, escolha de habilidade, câmera livre e a troca para a mesa 3D (a vida sumia; corrigido). Não vi o pedido de modos. Na 3D com quatro jogadores a mão fica fora da tela até afastar a câmera, em qualquer modo.
- Na limpeza, quem descarta por quem caiu é o parceiro (a mão é aberta dentro do time, 810.5). Se os dois caíram, espera voltarem.
- O botão do XMage "passar até a etapa final antes do meu turno" continua como está dito na fase 3, mas a Mesa não oferece esse botão.

Ajustes de tela, depois de jogar clicando:
- histórico, faixa e placa falam do time; "Encerrar a minha parte" no lugar de "Encerrar meu turno", porque o parceiro segue jogando;
- sem criatura que possa atacar, o 1º do time não recebe mais o pedido de atacantes (`MesaCabecasCombate`);
- três defeitos que também existem no 2v2 Gigante publicado, corrigidos aqui e ainda não levados à `main`: os comandantes caíam na mesa do outro time no visual limpo; o botão "Resolver" ia para baixo da caixa de mensagem quando a mágica tinha alvo; a seta de uma mágica com jogador como alvo apontava para o canto da tela.

Achado na versão publicada, corrigido aqui com uma linha (`mesaJson`): na sala online de 2v2 e 2v2 Gigante, a quarta pessoa recebia "A mesa está cheia". Falta levar à `main`.

- Ponte: criar a mesa, incluir o tipo de jogo no `config.xml`, marcar os dois como ativos, paradas do turno do parceiro como "minhas", fim de jogo vindo do servidor.
- Tela: "vez do time", quem está com a prioridade agora, botões de encerrar turno. Aproveitar a mesa do 2v2 Gigante.
- Atrás de uma opção de teste.

**Pronto quando:** dois humanos e dois bots jogam uma partida inteira no servidor local.

### 7. Bots (pronta)
Bot próprio, `MesaCabecasBot`, que estende o bot da Mesa sem mudá-lo. Só as salas deste modo o chamam: a ponte usa a vaga "Computer - monte carlo" do `config.xml`, que a Mesa não usava, e cai no bot de sempre se o servidor não o tiver. O jar sai de `compilar-bot-cabecas.cmd`. Conferido num servidor de verdade: sala do modo, bot novo; 2v2 e 2v2 Gigante, o de sempre.

A IA do XMage é de duelo. O que ela fazia em dupla: matava a criatura do parceiro com gatilho de alvo obrigatório, varria a mesa dele, não via o 2º adversário e atacava contra bloqueadores que ignorava. O novo:
- soma os quatro na nota da partida, com a vida uma vez só por time;
- não supõe que o parceiro joga contra ele ao pensar à frente;
- trata o que é do parceiro como seu nas escolhas;
- avalia o ataque inteiro contra os bloqueadores dos dois, guarda defesa para não morrer na volta, conta o ataque do parceiro para ganhar, e bloqueia junto com ele.

São 12 cenas em `CabecasBotTest` (com `-Dmesa.botAntigo=true` no `Testar.java` rodam com o bot de sempre, para comparar). `TorneioDeBots` joga partidas inteiras: em 30 partidas, a dupla nova ganhou 20, a de sempre 9 e houve 1 empate por combo infinito, com os mesmos decks nos dois times e revezando quem começa, a 1 segundo por decisão, sem erro.

Limites conhecidos:
- O bot não sabe sair de um combo infinito (Krenko com Intruder Alarm): o XMage declara empate. O de sempre faz o mesmo.
- Não combina jogadas com uma pessoa: só vê o que o parceiro já fez.
- As escolhas feitas enquanto simula ainda são as do XMage, que conta o parceiro como oponente; na partida de verdade, não.

### 8. Cartas (pronta para os decks deste PC)
Feita antes dos bots. Cruzei os 11 decks da Mesa deste PC e o deck inicial do Krenko (706 cartas diferentes) com tudo o que no XMage supõe um jogador por turno. Li o texto das que falam de turno, etapa, oponente, vida ou ataque, e montei 28 cenas em `CabecasCartasTest`, quase sempre com a carta na mão do 2º do time.

**Defeito achado e corrigido:** o que já *entra atacando* só valia se fosse do 1º do time. A ficha de miríade do 2º (Battle Angels of Tyr, Legion Loyalty) entrava e não atacava. Corrigido em `MesaCabecasCombate` para qualquer carta desse tipo; quem controla a criatura escolhe a quem ela ataca.

**Já estavam certas, com cena:** Grand Abolisher, Dragonlord Dromoka, Rivaz of the Claw, Bloodletter of Aclazotz, Wedding Ring, Endbringer, Murkfiend Liege, Mana Vault, Glorybringer, Orcish Bowmasters, Alhammarret's Archive, Thought Vessel, Cosmos Elixir, Exquisite Blood, Blood Tribute, Teferi's Protection, Mangara, Archangel of Tithes, Territorial Hellkite, Angel of Indemnity, Goblin Piledriver, Minas Tirith, Twenty-Toed Toad, Emrakul the Promised End, Mana Drain, Karmic Guide. As demais foram só lidas.

**"É o seu turno?" (`MesaCabecasEfeitos`):** a carta compara quem a controla com "o" jogador ativo, e a resposta mudava conforme quem do time estava com a vez. Agora o jogo sabe de quem é a habilidade que o motor está conferindo. Cenas em `CabecasForaDoTurnoTest`:
- efeito permanente: Glory of Warfare, Warden of the Wall, Bello, Festival of Embers;
- gatilho no seu turno pelo que o parceiro faz: Ketramose, Attuned Hunter, Wax-Wane Witness;
- "se não for o seu turno" não dispara no turno do time (Lighthouse Chronologist jogava para sempre);
- cada um no seu turno: Rites of Flourishing, Weftwalking, Share the Spoils; e quem conjura, não o dono: Defense Grid, Scytheclaw Raptor;
- "o atacante" é o dono da criatura: Contested Game Ball.

Limites conhecidos:
- Separei por tipo as 161 classes que leem o jogador ativo direto e li o que cada efeito, gatilho, condição e vigia compara. Cena só para uma de cada caso; as outras foram só lidas.
- Habilidade ativada ou efeito que fala das criaturas "do jogador ativo" (Norritt, Maddening Imp) olha um só do time. Nos gatilhos de etapa vale o jogador certo.
- Efeito em que os dois perdem metade da vida ao mesmo tempo (Fraying Omnipotence) tira menos do que a regra manda: o segundo calcula sobre o total já reduzido.
- Deck novo com carta diferente pede nova conferência.

O código das cartas não precisou ser baixado, e o caminho B continua desnecessário.

### 9. Online e troca
- Plugin e `config.xml` no Zera, partida de quatro pessoas, aviso de beta.
- Só depois decidir se o modo novo substitui o 2v2 Gigante.

## Riscos

| Risco | Efeito | Como reduzir |
|---|---|---|
| Os dois não agem ao mesmo tempo | o XMage roda a partida num fio só e pergunta a um por vez. Jogam no mesmo turno, alternando | mostrar bem de quem é a vez; deixar passar a vez ao parceiro sem encerrar a fase |
| Filtro de gatilhos erra o número de disparos | carta dispara a mais ou a menos | lista de exceções e cenas por tipo de texto |
| Cartas que leem o jogador ativo direto | uma carta age só no 1º, ou ignora o 2º | fase 8, decks de vocês primeiro |
| Cartas que tratam todos como oponentes | atingem o parceiro | já acontece hoje no 2v2; corrigir as que aparecerem |
| 2º do time pulado sozinho na própria fase | perde a vez sem querer | teste próprio nas fases 3 e 6 |
| Bot joga mal ou demora | partida contra bots chata ou lenta | bot próprio do modo (fase 7), com os mesmos limites de tempo do bot da Mesa |
| Nova versão do XMage | reflexão quebra, ou o comportamento muda | teste de compatibilidade da fase 0 antes de atualizar |
| `config.xml` sem o tipo novo | a mesa não é criada | ponte ajusta no local; passo manual anotado para o Zera |
| Jogo novo, campo novo fora da cópia | IA e rollback com estado errado | teste que copia o jogo e compara |
| `main` anda enquanto isso | conflitos em `Ponte.java` e `index.html` | esses arquivos só na fase 6; trazer a `main` para cá com frequência |

## O PR #37

O [PR #37](https://github.com/PedroSeraggi/Mesa/pull/37) segura efeitos de "até o fim do turno" do 1º até o turno do 2º. Ele serve ao **2v2 Gigante atual** e independe deste projeto.

| Parte | No modo novo |
|---|---|
| `EstadoGigante`: trocar `state` por subclasse com `copy()` | aproveita o padrão |
| Conhecimento sobre `handleEvent`, atrasados e `removeEotEffects` | aproveita |
| Cenas do teste (pump, ímpeto, fichas exiladas no fim do turno) | viram testes da fase 1 e 3 |
| Segurar a limpeza e os gatilhos de etapa final | desnecessário: só existe uma limpeza |
| `turnoDoTimeContinua` | desnecessário |

Juntar o #37 à `main` melhora o modo que se joga hoje e não atrapalha aqui. Na bancada, em partida roteirizada, o efeito durou até o ataque do 2º e as outras cenas continuaram iguais. Falta jogar uma partida inteira com gente.

## Decisões de vocês

1. **Caminho:** decidido, o plugin (A).
2. **Código-fonte do XMage:** baixado em 18/12/2026, de `github.com/magefree/mage`, tag `xmage_1.4.63V2` (commit `c5a5215`), sem as cartas. Fica na pasta `xmage-1.4.63-fonte`, ao lado do repositório. As cartas (`Mage.Sets`, mais 33 mil arquivos e 82 MB) só na fase 8, se vocês quiserem.
3. **Quem desiste ou cai:** decidido em 18/12/2026. Quem desiste derruba o time; quem cai deixa o parceiro jogando sozinho até voltar.
4. **Dano de comandante:** decidido em 18/12/2026, 21 por jogador, e o time cai junto.
5. **Bots:** decidido em 18/12/2026, ficam para o final. O modo estreia só entre pessoas. Feitos em 19/12/2026, só para este modo.
6. **PR #37:** juntar agora para melhorar o 2v2 atual?

A fase 7 (bots) foi feita antes da 9, a pedido.
