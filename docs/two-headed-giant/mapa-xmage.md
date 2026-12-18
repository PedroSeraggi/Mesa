# Mapa do XMage 1.4.63 para o Two-Headed Giant

Onde o motor supõe um jogador ativo, um turno por jogador e uma vida por jogador, e o que fazer em cada ponto.

**Como foi feito.** Leitura do bytecode dos jars instalados e contagem de quem chama o quê em todas as classes, cartas incluídas. Depois o código-fonte oficial (tag `xmage_1.4.63V2`) foi baixado em `C:\Users\Lumi\Documents\Projetos\xmage-1.4.63-fonte`, fora do repositório, e usado para conferir os pontos centrais.

**Legenda da coluna "Base":**
- **Lido**: está assim no bytecode da 1.4.63.
- **Testado**: rodou num experimento descartável com o motor real e jogadores de teste. Onde diz "em partida", foi numa partida roteirizada na bancada oficial do XMage.
- **Suposto**: dedução minha, a confirmar na fase indicada no [plano](plano.md).

**Coluna "Onde":** `plugin` = subclasse ou reflexão no nosso jar; `ponte` = `src/Ponte.java` ou a tela; `carta` = precisa de correção carta a carta ou no bytecode.

## Resumo

1. O XMage **não tem** 2HG nem times. Existe uma classe `mage.game.Team` com nome e lista de jogadores, que nada usa. Os pedidos [#349](https://github.com/magefree/mage/issues/349) (2013) e [#4163](https://github.com/magefree/mage/issues/4163) (2017) seguem abertos; em 2020 um mantenedor respondeu que jogos em time estavam "very far away".
2. O motor guarda **um** `activePlayerId`, mas quase tudo pergunta por `Game.isActivePlayer(id)`, que é um método `default` da interface e **pode ser sobrescrito pelo nosso jogo**. É isso que torna o caminho do plugin viável.
3. O turno, as etapas, o combate e o estado também podem ser trocados por subclasses, que sobrevivem às cópias (testado).
4. Sobra uma cauda de cartas que leem "o" jogador ativo direto: **161 classes** em `mage-sets`, mais 40 no núcleo.
5. Os pontos mais arriscados são os gatilhos de "cada manutenção/etapa final", a prioridade do time e a IA.

## Tamanho do problema nas cartas

Classes externas distintas que usam cada coisa. São tetos: usar não quer dizer quebrar.

| O que usam | `mage-sets` | núcleo | Com a subclasse do jogo |
|---|---:|---:|---|
| `isActivePlayer` | 114 | 43 | resolvido de uma vez |
| `getActivePlayerId` | 161 | 40 | **a cauda**, ver abaixo |
| `MyTurnCondition` ("durante o seu turno") | 203 | 5 | resolvido (usa `isActivePlayer`) |
| `BeginningOfUpkeepTriggeredAbility` | 1011 | 17 | certo para "sua manutenção" se o evento sair por jogador |
| `BeginningOfEndStepTriggeredAbility` | 625 | 14 | idem |
| Gatilhos de etapa que citam `ANY` | 193 | (soma os dois) | **dispara em dobro** sem tratamento |
| Gatilhos de etapa que citam `EACH_PLAYER` | 120 | (soma os dois) | dobro certo ou errado conforme o texto |
| `getOpponents` | 610 | 93 | já certo: o parceiro não é oponente |
| `getPlayersInRange` | 448 | 76 | inclui o parceiro; certo para "cada jogador", errado em cartas que o usam querendo dizer "oponentes" |
| `Duration.UntilYourNextTurn` | 128 | 14 | resolvido na maior parte (usa `isActivePlayer`) |
| `Duration.EndOfTurn` | 5730 | 126 | resolvido: um turno, uma limpeza |
| `Player.getLife` | 129 | 20 | certo se a vida estiver igualada na hora |
| `setLife` / `exchangeLife` | 27 / 2 | 5 / 2 | "cada jogador" e trocas pedem tratamento |
| Turno extra (`withExtraTurn`) | 13 | 3 | resolvido se `TurnMods` entender o time |
| `Combat.getAttackingPlayerId` | 19 | 4 | ver Combate |

**A cauda de `getActivePlayerId` em `mage-sets`** (uma classe pode estar em mais de uma linha):

| Uso | Classes | Exemplo | Saída |
|---|---:|---|---|
| Compara com `equals` | 23 | Muldrotha, Fires of Invention | trocar por `isActivePlayer` |
| Pega o jogador ativo e age nele | 74 | Oath of Druids, Doom Foretold | escolher um dos dois (regra 805.9) |
| Guarda numa variável ou passa adiante | 71 | Fblthp, Azor, Kratos | olhar uma a uma |
| Pergunta se é oponente | 6 | Mangara, Tomik | quase sempre já certo |

A classificação é automática, pelas instruções logo depois da chamada. Serve para dimensionar, não como lista de defeitos.

## Motor: turno, fases e etapas

| Classe/método | O que supõe hoje | O que o 2HG exige | Onde | Base |
|---|---|---|---|---|
| `GameImpl.play` | percorre `playerList`, um turno por jogador | um turno por time | plugin: responder "substituído" ao evento `PLAY_TURN` do 2º do time, o que pula o turno dele sem efeitos. Só uma carta (Time Vault) escuta esse evento | **Testado** em partida: cinco turnos alternaram os times |
| `GameImpl.playTurn` (privado) | `setActivePlayerId(jogador)` e `Turn.play` | time ativo | plugin: manter o 1º do time como âncora e sobrescrever `isActivePlayer` | Lido |
| `Game.isActivePlayer` | compara com `getActivePlayerId` | vale para os dois | plugin: sobrescrever | **Testado** |
| `GameImpl.canPlaySorcery` | fase principal, pilha vazia e `isActivePlayer` | os dois podem | vem de graça | **Testado** em partida: os dois baixaram terreno e conjuraram criatura no mesmo turno |
| `GameState.turn`, `.combat`, `.turnMods` | campos privados, não finais | versões do time | plugin: reflexão, como já se faz com `combat` | **Testado** para `turn`; `combat` já é feito hoje |
| `Turn.play` | `becomesActivePlayer`, `beginTurn` e controle do turno só para um | para os dois | plugin: `Turn` próprio | Lido |
| `Turn.playExtraPhases` (privado) | cria `new CombatPhase()` etc. originais | etapas do time também nas fases extras | plugin: o evento `PhaseChangedEvent` sai antes de cada fase, comum ou extra; trocar as etapas ali | Lido; a troca é Suposta (fase 5) |
| `UntapStep.beginStep` | `phasing` e `untap` de um jogador; dia/noite | os dois; dia/noite pelo time | plugin: etapa própria | Lido |
| `CastSpellLastTurnWatcher` | soma mágicas de quem passa em `isActivePlayer` | noite vira dia se **um** jogador fez duas | plugin: a soma do time erra quando cada um fez uma; contar por jogador | Lido |
| `DrawStep.beginStep` | um jogador compra | os dois compram | plugin | Lido |
| `PreCombatMainStep.beginStep` | marcador nas Sagas de um jogador | dos dois | plugin | Lido |
| `BeginCombatStep.beginStep` | `setAttacker(um)` | time atacante | plugin, ver Combate | Lido |
| `CleanupStep.beginStep` | `discardToMax` de um; depois limpa dano e efeitos de todos | os dois descartam, depois uma limpeza só | plugin | Lido |
| `PermanentImpl.beginningOfTurn` | tira o enjoo se `isActivePlayer(controlador)` | dos dois | vem de graça | Lido |
| `PlayerImpl.beginTurn` | zera terrenos do turno e alcance, e chama `removeTurnStartEffect`. `GameImpl.init` já chama para todos no começo | chamar também para o 2º | plugin: `Turn` próprio | Lido |
| `GameCommanderImpl.init` | se `startingPlayerSkipsDraw`, pula a compra do primeiro; `CommanderFreeForAll` põe `false` | o time que começa não compra no 1º turno | plugin | Lido |

As etapas ficam em `Phase.steps` (protected) e `Turn.phases` (private). Os plugins rodam em outro carregador de classes (`PluginClassLoader`), então **pôr a nossa classe no pacote `mage.game.turn` não dá acesso a membros `protected` ou de pacote**: é por herança ou reflexão.

## Eventos de etapa e gatilhos

`Step.beginStep` dispara um evento, por exemplo `UPKEEP_STEP_PRE`, com um único `playerId`. `AtStepTriggeredAbility` decide assim:

| `TargetController` | Como decide | Se o evento sair uma vez por jogador do time |
|---|---|---|
| `YOU` | `playerId` é o controlador | certo: cada um dispara na sua vez (**Testado**) |
| `OPPONENT`, `NOT_YOU` | `playerId` é oponente, ou não é o controlador | dispara duas vezes (**Testado**). Certo se o texto fala "aquele jogador"; senão é uma vez só (805.4d) |
| `ANY`, `EACH_PLAYER`, `NEXT` | sempre | dispara duas vezes (**Testado**); mesma ressalva |
| `ENCHANTED`, `CONTROLLER_ATTACHED_TO` | `isActivePlayer` do encantado | dobraria, porque vale para os dois. Pede um "jogador em foco" enquanto o evento é entregue | 

Proposta: repetir o evento com um **jogador em foco** e, na segunda entrega, deixar passar só o que fala "daquele jogador". Esse filtro é uma heurística e precisa de lista de exceções.

| Classe/método | O que supõe hoje | O que o 2HG exige | Onde | Base |
|---|---|---|---|---|
| `GameImpl.checkTriggered` | ordem a partir do ativo, jogador a jogador; cada um ordena os seus | o time ativo ordena todos juntos (805.7) | sem mexer: A1, A2, B1, B2. Aproximação aceitável; é método de pacote, não dá para sobrescrever do plugin | Lido |
| `DelayedTriggeredAbilities.removeStartOfNewTurn` | `getActivePlayerId().equals(controlador)` | os dois | plugin: chamar com o foco em cada um | Lido |
| `EndStepCountWatcher` | soma a etapa final do ativo | dos dois | evento repetido com foco | Lido |
| `AttackedLastTurnWatcher` | guarda por jogador atacante | separar os atacantes de cada um | plugin | Lido |
| `GameImpl.endOfTurn` e `resetWatchers` | uma vez por turno | uma vez por turno do time | vem de graça | Lido |
| `ContinuousEffectImpl.isInactive`, `isYourNextTurn` | `isActivePlayer` e número do turno maior | idem | vem de graça | Lido |
| `TurnMods.useNext...(playerId)` | procura pelo jogador exato | o do parceiro vale para o time (805.8) | plugin: subclasse que procura os dois e devolve turno extra em nome do 1º. **Testado** que hoje o turno do 1º não enxerga o "pular" do 2º | Lido |
| `TurnMod` de dois jogadores por um só efeito | um para cada | o time ganha ou pula uma vez | plugin: juntar os do mesmo efeito | Suposto (fase 5) |
| `Turn.checkTurnIsControlledByOtherPlayer` | controla um | controla o time (805.8) | plugin | Lido |

## Prioridade e pilha

| Classe/método | O que supõe hoje | O que o 2HG exige | Onde | Base |
|---|---|---|---|---|
| `GameImpl.playPriority` | pergunta a um por vez, na ordem; o turno da etapa começa pelo ativo | a prioridade é do time; qualquer um dos dois age | funciona sem mexer como A1, A2, B1, B2, com todos passando para seguir | Lido |
| O que se perde nisso | se A2 age e A1 quer responder antes dos oponentes, só volta a A1 depois de B1 e B2 | o time só passa quando os dois passam | plugin: sobrescrever `playPriority` (público) com um laço por time | Lido; o laço é Suposto (fase 3) |
| `PlayerImpl.activateAbility` | agiu, zera os passes de todos | igual | vem de graça | Lido |
| Servidor e partida | um só fio de execução; `GameController.sendMessage` aceita resposta de quem tem a prioridade, ou de quem o controla | os dois agindo ao mesmo tempo | **não dá no plugin**. Os dois jogam no mesmo turno, alternando quem tem a vez | Lido |
| `HumanPlayer.checkPassStep` (privado) e `priority` | usa `getActivePlayerId` para saber se é "seu turno" | vale para os dois | **armadilha**: o 2º do time seria tratado como em turno de oponente e poderia ser pulado na própria fase principal. Saídas: foco em quem tem a prioridade, ou a ponte ajustar as paradas | Lido |

## Vida, dano, veneno e derrota

| Classe/método | O que supõe hoje | O que o 2HG exige | Onde | Base |
|---|---|---|---|---|
| `PlayerImpl.life` | vida por jogador; só `PlayerImpl` escreve | total do time | plugin: ao sair `LOST_LIFE`/`GAINED_LIFE`, copiar o total para o parceiro antes de os gatilhos olharem | **Testado**: 4 de dano em cada um tira 8; dobrar a vida e "vira 10" dão os totais da regra |
| Hoje no 2v2 | iguala só em `checkStateBasedActions` | na hora | entre o dano e a checagem, um efeito que lê a vida vê número velho | Lido |
| `PlayerImpl.gainLife`/`loseLife` | `canGainLife`/`canLoseLife` de cada um | "não pode" de um vale para o time (810.9g, h) | plugin: negar `GAIN_LIFE`/`LOSE_LIFE` se o parceiro não pode | Lido |
| `PlayerImpl.canPayLifeCost` | restrição de cada um | do time | `PayLifeCost.canPay` lê só o jogador; sobra caso raro | Lido |
| `exchangeLife`, `SetPlayerLifeAllEffect`, Repay in Kind, Reverse the Sands | um por um | 810.9d, e, f | carta (cerca de 30 classes mexem em `setLife`) | Lido |
| `GameImpl.checkStateBasedActions` | perde com vida 0, compra sem cartas ou veneno 10 (fixo) | time: vida 0 ou veneno 15 | plugin: o truque atual do veneno funciona | Lido |
| `canLose`, `canLoseByZeroOrLessLife` | de cada um | vale para o time (810.8a) | plugin. Hoje o 2v2 chama `q.lost()` no parceiro, que respeita só o "não pode perder" dele | Lido |
| `GameCommanderImpl.checkStateBasedActions` | 21 de dano de um comandante num jogador | por jogador, ver [regras](regras.md#commander) | vem de graça | Lido |
| `GameImpl.checkIfGameIsOver` | acaba com 1 ou 0 jogadores | acaba com 1 ou 0 **times** | plugin: sobrescrever (público). Hoje sobram dois e quem encerra é a ponte | Lido |
| `GameImpl.findWinnersAndLosers` | marca um vencedor e faz os outros perderem, inclusive o parceiro | o time vence | plugin: sobrescrever (protected) | Lido |
| `PlayerImpl.won` | derrota os oponentes | o time vence | plugin, junto com o de cima | Lido |
| `concede`, `leave` | um sai, e as coisas dele também | o time sai (810.8b) | plugin, mas é decisão de casa: hoje o parceiro fica | Lido |

## Combate

| Classe/método | O que supõe hoje | O que o 2HG exige | Onde | Base |
|---|---|---|---|---|
| `Combat.selectAttackers` | um atacante declara | um ataque só, dos dois | plugin: aproveitar `CombateGigante` sem a regra "só no turno do 2º" | Lido |
| `Combat.resumeSelectAttackers` | avisos de ataque com um `attackingPlayerId` | cada criatura com o seu controlador | plugin: avisar por jogador. Hoje "sempre que você ataca" do parceiro sai no nome do ativo | Lido; o efeito é Suposto (fase 4) |
| `checkAttackRestrictions` | conta todos os grupos do combate, mas chama e avisa só o `attackingPlayerId` | o conjunto do time é um só | a conta já é do conjunto; o aviso ao parceiro falta | Lido |
| `CombatGroup.canBlock` | só o `defendingPlayerId` | qualquer um do time defensor | já feito em `GrupoGigante` | Lido |
| `Combat.selectBlockers(Player, ...)` | cada defensor bloqueia e é checado separado | um bloqueio conjunto | já feito em parte (`comParceiros`); checagem conjunta falta | Lido |
| `CombatDamageStep` | por grupo, pelo controlador do atacante | atacantes do time, depois defensores | já funciona por grupo | Lido |
| Defensor de cada atacante | `getDefendingPlayerId(atacante)` | igual a 805.10e | vem de graça | Lido |

## Início da partida

| Classe/método | Hoje | 2HG | Onde | Base |
|---|---|---|---|---|
| `Mulligan.executeMulliganPhase` | declara na ordem, depois todos fazem juntos | igual, time a time | vem de graça com a ordem A1, A2, B1, B2 | Lido |
| Ações da mão inicial em `GameImpl.init` | um por um, na ordem | igual | vem de graça | Lido |
| Quem começa | `startingPlayerId` | time inicial | `MesaGiganteMatch` já sorteia o time e a ordem | Lido |

## Cópias, rollback e IA

| Classe/método | Hoje | 2HG | Onde | Base |
|---|---|---|---|---|
| `GameState.copy`, `restore`, `restoreForRollBack` | copiam `turn`, `combat`, `turnMods` | manter as subclasses | cada uma precisa do seu `copy()` | **Testado** para estado e turno |
| `TurnMods(TurnMods)` | construtor privado | subclasse copiável | `copy()` cria vazia e copia os itens | Lido |
| `GameImpl.saveRollBackGameState` | por número de turno | um por turno do time | vem de graça; voltar um turno volta o do time | Lido |
| `createSimulationForAI` | `copy()` do jogo | mesmas regras na simulação | vem de graça; **todo campo novo precisa entrar na cópia** | **Testado** |
| `ComputerPlayer6.createSimulation` | troca os jogadores por `SimulatedPlayer2` | igual | por isso as regras devem ficar no **jogo**, não numa subclasse de jogador | Lido |
| `ComputerPlayer6.minimaxAB`, `simulatePriority` | quem não sou eu quer o pior para mim | parceiro quer o melhor | no nosso bot | Lido |
| `GameStateEvaluator2.evaluate` | eu contra o **primeiro** oponente; ignora os outros | time contra time | no nosso bot; é método estático, então sobrescrever quem o chama | Lido |
| `ComputerPlayer6.declareAttackers` e bloqueios | só com as criaturas dele | ataque combinado | os dois bots decidem em sequência. Serve para começar | Lido |
| `PlayerImpl.controlPlayersTurn` | IA não controla outro jogador | igual | limitação do XMage | Lido |

## O que chega ao cliente

| Campo | Hoje | 2HG | Base |
|---|---|---|---|
| `GameView.activePlayerId` / `activePlayerName` | um só | a ponte completa com o parceiro | Lido |
| `PlayerView.isActive` | `getActivePlayerId` do **estado** | só o 1º sai ativo; sobrescrever `isActivePlayer` não muda isto | Lido |
| `PlayerView.life`, marcadores | por jogador | iguais se sincronizados | Lido |
| `CombatGroupView` | nome e id do defensor | basta | Lido |
| `GameView.turn` | por jogador | por time | Lido |

As classes de visão são serializadas entre servidor e cliente: mudar os campos delas obrigaria a trocar o jar nos dois lados. Melhor não mudar.

## Lado do Mesa

| Lugar | Do que depende | O que fazer |
|---|---|---|
| `MesaGiganteJogo` | times, vida, veneno, oponente, combate | fonte das peças do novo jogo; não alterar enquanto o novo não estiver pronto |
| `MesaGiganteMatch` | ordem A, A, B, B; times em `times/<mesa>.json`; vida 60 | reaproveitar a formação dos times |
| `MesaTavernaJogo` | `MesaGiganteJogo.mudarVida` (linha 99) | manter o método |
| `MesaComputerPlayer` | oponente = primeiro da lista | time na avaliação |
| `Ponte.java`: `mapearJogo` (~4350) | `ativoId`, `isActive` por jogador | marcar os dois e mandar "turno do time" |
| `Ponte.java`: `verificarVitoriaTime` (~4301) | encerra a partida pela ponte quando alguém cai | desnecessário no modo novo: o servidor encerra |
| `Ponte.java`: `montarUserData` (~1667) | paradas `eu_` e `op_` | o turno do parceiro é "meu" |
| `Ponte.java`: criação da mesa (~3284), prefixo `2v2 · Gigante` | nome do tipo de jogo | novo tipo e novo prefixo |
| `config.xml` do servidor | a linha do tipo de jogo. O atualizador **não** envia esse arquivo, e a ponte só ajusta a linha do bot | a ponte precisa incluir a linha do modo novo, no local; no Zera é à mão |
| `web/index.html` ~7200 | turno par = "ataque do time" | só vale no modo atual, e já erra se houver turno extra |
| `web/index.html` 9042, 9081, 9123, 9158, 9344 | "é o meu turno?" por `ativoId` ou `ativo` | usar o turno do time |
| `web/index.html` 4593, 6899, 7282, 7480 | "vez de fulano" | "vez do time" |
| Mão do parceiro (`/api/maoParceiro`) | já existe | 810.5 permite; manter |

## Atualização e distribuição

- `publicar-atualizacao.py` e a ponte só trocam `mesa-xmage/` e plugins cujo nome case com `mage-[a-z-]*mesa[a-z-]*-[0-9.]+.jar`. **Um `mage-1.4.63.jar` alterado não chega a ninguém por esse caminho**: precisaria de instalador ou mudança no atualizador, e de troca no Zera.
- O nome do jar novo não pode ter número antes da versão: `mage-game-mesa2hg-...` não casaria. `mage-game-mesagigante-1.4.63.jar` casa.
- O servidor local é ligado pela ponte com `-jar ./lib/mage-server-1.4.63.jar`. Trocar por `-cp <jar de correções>;./lib/mage-server...` deixaria corrigir classes do motor e cartas sem tocar no XMage instalado. É **Suposto**, e só alcança o servidor local.

## O que falta conferir

- O turno do time rodou em partida roteirizada até o 5º turno, só com o pulo do 2º e `isActivePlayer`. Como previsto, o 2º do time ainda não compra. Vida, estado próprio e gatilhos foram testados fora de partida. Nada rodou com gente nem com bots.
- A regra de qual gatilho deve sair uma ou duas vezes precisa de leitura carta a carta.
- O comportamento da IA com dois jogadores ativos não foi exercitado.
- Reinício da partida (Karn Liberated), Planechase e subpartidas não foram mapeados.
