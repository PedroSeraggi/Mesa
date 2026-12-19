package mage.game;

import mage.abilities.TriggeredAbilities;
import mage.abilities.TriggeredAbility;
import mage.abilities.common.SagaAbility;
import mage.abilities.effects.ContinuousEffects;
import mage.cards.CardsImpl;
import mage.constants.CommanderCardType;
import mage.constants.MultiplayerAttackOption;
import mage.constants.Outcome;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.constants.SubType;
import mage.constants.Zone;
import mage.counters.CounterType;
import mage.counters.Counters;
import mage.filter.FilterCard;
import mage.filter.FilterPermanent;
import mage.filter.predicate.mageobject.AbilityPredicate;
import mage.game.events.GameEvent;
import mage.game.mulligan.Mulligan;
import mage.game.permanent.Permanent;
import mage.game.stack.StackObject;
import mage.game.turn.TurnMod;
import mage.players.Player;
import mage.players.PlayerList;
import mage.target.TargetCard;
import mage.watchers.common.CastSpellLastTurnWatcher;
import mage.watchers.common.CommanderInfoWatcher;

import java.lang.reflect.Field;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Two-Headed Giant com o turno do time (regras 805 e 810; guia em docs/two-headed-giant). EM TESTE: a Mesa só oferece este modo
 * com a opção de teste ligada. O "2v2 Gigante" que se joga hoje é o MesaGiganteJogo; só a formação dos times é a mesma.
 *
 * Como funciona: o XMage só sabe ter UM jogador ativo. Aqui ele é a âncora do time (o 1º, ou o 2º se o 1º saiu), e:
 *  - o turno do parceiro é pulado (PLAY_TURN), então sai um turno por time;
 *  - isActivePlayer vale para os dois: feitiços, terrenos, enjoo, "durante o seu turno" e durações seguem daí;
 *  - o que o motor faz só para o jogador ativo no começo do turno e das etapas (comprar, desvirar...) é repetido para o
 *    parceiro quando o motor avisa a etapa, em fireEvent. Assim vale também para etapas extras, e pular vale para os dois.
 *
 * Pronto: turno (fase 1); vida, veneno e fim de jogo do time (fase 2); gatilhos de etapa e prioridade do time
 * (fase 3); combate do time (fase 4, em MesaCabecasCombate);
 * turnos, fases e etapas a mais ou a menos, controle e ausência (fase 5). Quem cai e volta é percebido em MesaCabecasConexao.
 */
public class MesaCabecasJogo extends CommanderFreeForAll {

    private static final String TIME_ATUAL = "cabecas:timeAtual", TIME_ANTERIOR = "cabecas:timeAnterior", ULTIMO_NA_ORDEM = "cabecas:ultimoNaOrdem";
    /** o motor pergunta por estes se a etapa ou fase vai ser pulada */
    private static final Set<GameEvent.EventType> ETAPAS = EnumSet.noneOf(GameEvent.EventType.class);
    /** os avisos de começo e fim de turno, fase e etapa, que o motor dá em nome do jogador ativo */
    private static final Set<GameEvent.EventType> AVISOS = EnumSet.of(GameEvent.EventType.BEGIN_TURN);
    static {
        for (GameEvent.EventType t : GameEvent.EventType.values()) {
            if (t.name().matches(".+_(STEP|PHASE)_(PRE|POST)(_EXTRA)?")) AVISOS.add(t);
            else if (t.name().matches(".+_(STEP|PHASE)(_EXTRA)?")) ETAPAS.add(t);
        }
    }
    private static final FilterPermanent SAGAS = new FilterPermanent("Saga");   // o mesmo filtro do PreCombatMainStep
    static {
        SAGAS.add(SubType.SAGA.getPredicate());
        SAGAS.add(new AbilityPredicate(SagaAbility.class));
    }

    private final Map<UUID, UUID> parceiro = new HashMap<>();
    private final Set<UUID> primeiros = new HashSet<>();
    /** enquanto o motor faz algo em nome de um só do time, "o jogador ativo" é ele */
    private UUID foco = null;
    /** o jogador ativo de que fala o efeito que está resolvendo */
    private UUID resolvendo = null;
    private boolean dandoPrioridade = false;
    /** gatilhos que já saíram no aviso da âncora, enquanto o mesmo aviso é dado ao parceiro */
    private Set<UUID> jaDispararam = null;
    private boolean vezDoParceiro = false;
    /** de quem é o turno extra que vai começar agora */
    private UUID turnoExtraDe = null;
    /** quem está sem conexão (ver setAusente) */
    private final Set<UUID> ausentes = Collections.synchronizedSet(new HashSet<>());

    public MesaCabecasJogo(MultiplayerAttackOption attackOption, RangeOfInfluence range, Mulligan mulligan, int startLife, int startHandSize) {
        super(attackOption, range, mulligan, startLife, startHandSize);
        state = new Estado(state);   // já com os vigias que o motor pôs
        try {
            Field f = GameState.class.getDeclaredField("combat");
            f.setAccessible(true);
            f.set(state, new MesaCabecasCombate());
            f = GameState.class.getDeclaredField("turnMods");
            f.setAccessible(true);
            f.set(state, new MesaCabecasTurnos(parceiro));
            f = GameState.class.getDeclaredField("effects");
            f.setAccessible(true);
            f.set(state, new MesaCabecasEfeitos((ContinuousEffects) f.get(state)));
            f = GameState.class.getDeclaredField("triggers");
            f.setAccessible(true);
            f.set(state, new MesaCabecasEfeitos.Gatilhos((TriggeredAbilities) f.get(state)));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("O XMage mudou onde guarda o combate, os turnos extras ou os efeitos", e);
        }
    }

    private static final Set<GameEvent.EventType> DE_ATAQUE = EnumSet.of(GameEvent.EventType.ATTACKER_DECLARED, GameEvent.EventType.DECLARED_ATTACKERS, GameEvent.EventType.DEFENDER_ATTACKED);

    /** Os avisos de ataque saem depois, em fila, e muitas cartas perguntam ao combate quem é "o jogador atacante": é o do aviso. */
    private static class Estado extends GameState {
        /** o jogador da etapa que disparou o gatilho que está indo para a pilha: "criatura que aquele jogador controla" é escolhida agora */
        private UUID disparando = null;

        Estado(final GameState s) { super(s); }

        /** o motor tira o gatilho da espera logo antes de escolher os alvos dele */
        @Override
        public void removeTriggeredAbility(TriggeredAbility ability) {
            super.removeTriggeredAbility(ability);
            GameEvent origem = ability == null ? null : ability.getTriggerEvent();
            disparando = origem != null && AVISOS.contains(origem.getType()) ? origem.getPlayerId() : null;
        }

        @Override
        public Estado copy() { return new Estado(this); }

        @Override
        public void handleEvent(GameEvent event, Game game) {
            if (!DE_ATAQUE.contains(event.getType()) || !(getCombat() instanceof MesaCabecasCombate)) { super.handleEvent(event, game); return; }
            MesaCabecasCombate c = (MesaCabecasCombate) getCombat();
            c.focar(event.getPlayerId(), game);
            try { super.handleEvent(event, game); } finally { c.focar(null, game); }
        }
    }

    private void fimDoDisparo() { if (state instanceof Estado) ((Estado) state).disparando = null; }

    /** não havia alvo, e o gatilho não foi para a pilha */
    @Override
    public GameState restoreState(int bookmark, String context) {
        try { return super.restoreState(bookmark, context); } finally { fimDoDisparo(); }
    }

    protected MesaCabecasJogo(final MesaCabecasJogo game) {
        super(game);
        parceiro.putAll(game.parceiro);
        primeiros.addAll(game.primeiros);
        foco = game.foco;
        resolvendo = game.resolvendo;
        dandoPrioridade = game.dandoPrioridade;
        jaDispararam = game.jaDispararam == null ? null : new HashSet<>(game.jaDispararam);
        vezDoParceiro = game.vezDoParceiro;
        turnoExtraDe = game.turnoExtraDe;
        ausentes.addAll(game.ausentes);
        desistiram.addAll(game.desistiram);
        proliferando = game.proliferando;
        jaProliferou.addAll(game.jaProliferou);
        checandoEstado = game.checandoEstado;
    }

    @Override
    public MesaCabecasJogo copy() { return new MesaCabecasJogo(this); }

    @Override
    protected void init(UUID choosingPlayerId) {
        // times pela ordem dos lugares: 1º e 2º são um time, 3º e 4º o outro
        List<UUID> ordem = new ArrayList<>(getState().getPlayerList());
        if (ordem.size() != 4) throw new IllegalStateException("O Two-Headed Giant é para 4 jogadores, e vieram " + ordem.size());
        for (int i = 0; i < 4; i++) parceiro.put(ordem.get(i), ordem.get(i ^ 1));
        primeiros.add(ordem.get(0));
        primeiros.add(ordem.get(2));
        startingPlayerId = ancora(startingPlayerId == null ? ordem.get(0) : startingPlayerId);
        super.init(choosingPlayerId);
        // 103.8b: o time que começa pula a compra do primeiro turno
        getState().getTurnMods().add(new TurnMod(startingPlayerId).withSkipStep(PhaseStep.DRAW));
        if (!isSimulation()) MesaCabecasConexao.vigiar(this, playerQueryEventSource);
    }

    // ---------- times ----------
    public UUID parceiroDe(UUID id) { return parceiro.get(id); }

    private boolean jogando(UUID id) {
        Player p = id == null ? null : getPlayer(id);
        return p != null && p.isInGame();
    }

    /** quem representa o time como jogador ativo do XMage: o 1º, ou o 2º se o 1º não está mais na partida */
    private UUID ancora(UUID id) {
        UUID par = parceiro.get(id);
        if (par == null) return id;
        UUID primeiro = primeiros.contains(id) ? id : par, segundo = primeiro.equals(id) ? par : id;
        return jogando(primeiro) || !jogando(segundo) ? primeiro : segundo;
    }

    @Override
    public Set<UUID> getOpponents(UUID playerId, boolean excludeDeadPlayers) {
        Set<UUID> s = new LinkedHashSet<>(super.getOpponents(playerId, excludeDeadPlayers));
        s.remove(parceiro.get(playerId));
        return s;
    }

    @Override
    public boolean isOpponent(Player player, UUID playerToCheckId) {
        if (player != null && playerToCheckId != null && playerToCheckId.equals(parceiro.get(player.getId()))) return false;
        return super.isOpponent(player, playerToCheckId);
    }

    // ---------- o turno do time ----------
    /** "O jogador ativo", quando o XMage quer um só (805.9: é um deles). Na ordem: quem está em foco; quem controla a carta
     *  que pergunta (ver MesaCabecasEfeitos); o da etapa do gatilho que vai para a pilha; o do efeito que está resolvendo; quem do time está com a prioridade (o jogador humano do XMage se compara com isto para saber se o turno é
     *  dele, e sem isto o 2º pularia as próprias fases); e a âncora. */
    @Override
    public UUID getActivePlayerId() {
        if (foco != null) return foco;
        UUID ativo = super.getActivePlayerId(), par = ativo == null ? null : parceiro.get(ativo);
        UUID pergunta = par == null ? null : MesaCabecasEfeitos.quemPergunta(this, ativo, par);
        if (pergunta != null) return pergunta;
        UUID daEtapa = par == null || !(state instanceof Estado) ? null : ((Estado) state).disparando;
        if (daEtapa != null && (daEtapa.equals(ativo) || daEtapa.equals(par))) return daEtapa;
        if (resolvendo != null) return resolvendo;
        if (dandoPrioridade && ativo != null) {
            UUID vez = getState().getPriorityPlayerId();
            if (vez != null && vez.equals(par)) return vez;
        }
        return ativo;
    }

    @Override
    public boolean isActivePlayer(UUID playerId) {
        if (foco != null) return foco.equals(playerId);
        UUID ativo = super.getActivePlayerId();
        return ativo != null && playerId != null && (ativo.equals(playerId) || ativo.equals(parceiro.get(playerId)));
    }

    @Override
    public boolean replaceEvent(GameEvent event) {
        if (event.getType() == GameEvent.EventType.PLAY_TURN && event.getPlayerId() != null) {
            boolean extra = event.getPlayerId().equals(turnoExtraDe);   // é jogado em nome de quem ganhou, mesmo o 2º
            turnoExtraDe = null;
            if (!extra) {
                // o turno dele já aconteceu: foi o do time. (Olhar quem jogou, e não quem é o 1º: ele pode ter saído no meio do turno.)
                if (String.valueOf(parceiro.get(event.getPlayerId())).equals(getState().getValue(ULTIMO_NA_ORDEM))) return true;
                getState().setValue(ULTIMO_NA_ORDEM, event.getPlayerId().toString());
            }
        }
        if (parceiro.isEmpty()) return super.replaceEvent(event);
        if (foco == null && ETAPAS.contains(event.getType()) && event.getPlayerId() != null && event.getPlayerId().equals(super.getActivePlayerId())) return pularParaOTime(event);
        // primeiro o que as cartas dizem deste jogador, depois o que vem do parceiro
        if (super.replaceEvent(event) || impedidoPeloTime(event)) return true;
        if (event.getType() == GameEvent.EventType.EXTRA_TURN) turnoExtraDe = event.getPlayerId();
        if (event.getType() == GameEvent.EventType.PROLIFERATE) { proliferando = event.getAmount(); jaProliferou.clear(); }
        else if (proliferando > 0 && event.getType() == GameEvent.EventType.ADD_COUNTERS && CounterType.POISON.getName().equals(event.getData())) jaProliferou.add(event.getTargetId());
        return false;
    }

    @Override
    public void fireEvent(GameEvent event) {
        // olha o tipo antes: os eventos em lote não têm getPlayerId
        UUID ativo = foco == null && AVISOS.contains(event.getType()) ? event.getPlayerId() : null;
        if (ativo != null && ativo.equals(super.getActivePlayerId())) {
            UUID par = parceiro.get(ativo);
            parteDoParceiro(event.getType(), par);   // antes de as cartas ouvirem o aviso
            if (event.getType() == GameEvent.EventType.BEGIN_TURN) proliferando = 0;   // se uma volta de turno interrompeu a proliferação
            avisarOsDois(event, ativo, par);
            return;
        }
        switch (event.getType()) {
            case LOST_LIFE: case GAINED_LIFE: igualarVida(event.getPlayerId()); break;
            case COUNTER_ADDED: case COUNTER_REMOVED: if (CounterType.POISON.getName().equals(event.getData())) igualarVeneno(event.getTargetId()); break;
            case TRIGGERED_ABILITY: fimDoDisparo(); break;   // já está na pilha, com os alvos
            case PROLIFERATED: proliferando--; jaProliferou.clear(); break;
            default:
        }
        super.fireEvent(event);
        if (event.getType() == GameEvent.EventType.LOST) perderJunto(event.getPlayerId());
    }

    private void parteDoParceiro(GameEvent.EventType aviso, UUID par) {
        if (aviso == GameEvent.EventType.BEGIN_TURN) {
            for (UUID id : new ArrayList<>(ausentes)) { Player p = getPlayer(id); if (p != null) p.abort(); }   // voltar um turno tira a marca
            controlarOTime(super.getActivePlayerId(), par);
            // para o dia e a noite (ver setDaytime)
            getState().setValue(TIME_ANTERIOR, getState().getValue(TIME_ATUAL));
            getState().setValue(TIME_ATUAL, String.valueOf(super.getActivePlayerId()));
        }
        if (aviso == GameEvent.EventType.CLEANUP_STEP_PRE) {
            UUID ativo = super.getActivePlayerId();
            descartarPor(par, ativo);
            descartarPor(ativo, par);
        }
        if (!jogando(par)) return;
        Player p = getPlayer(par);
        switch (aviso) {
            case BEGIN_TURN:           // terrenos do turno, alcance e o que dura "até o seu próximo turno"
                comFoco(par, () -> { p.becomesActivePlayer(); p.beginTurn(this); });
                break;
            case UNTAP_STEP_PRE:       // 502: primeiro as fases, depois o dia e a noite (o motor faz agora)...
                comFoco(par, () -> p.phasing(this));
                break;
            case UNTAP_STEP_POST:      // ...e só então desvira
                comFoco(par, () -> p.untap(this));
                applyEffects();
                break;
            case DRAW_STEP_PRE:        // o motor acabou de comprar para a âncora; os gatilhos da etapa vêm depois
                comFoco(par, () -> p.drawCards(1, null, this));
                applyEffects();
                break;
            case PRECOMBAT_MAIN_STEP_PRE:
                comFoco(par, () -> {
                    for (Permanent saga : getBattlefield().getAllActivePermanents(SAGAS, par, this)) saga.addCounters(CounterType.LORE.createInstance(), par, null, this);
                });
                break;
            case CLEANUP_STEP_PRE:     // os dois descartam antes de o dano e o "até o fim do turno" saírem, uma vez só
                getState().setPriorityPlayerId(par);   // é ele quem responde; o motor volta para a âncora em seguida
                comFoco(par, () -> p.discardToMax(this));
                break;
            default:
        }
    }

    /** 805.4d: o aviso sai em nome da âncora e depois do parceiro. O que é de um só ("sua manutenção", "jogador encantado") sai na vez
     *  dele; o que já saiu na primeira só sai de novo se o texto fala daquele jogador ("cada jogador... aquele jogador"). */
    private void avisarOsDois(GameEvent aviso, UUID ativo, UUID par) {
        jaDispararam = new HashSet<>();
        try {
            comFoco(ativo, () -> super.fireEvent(aviso));
            if (!jogando(par)) return;
            GameEvent outro = new GameEvent(aviso.getType(), aviso.getTargetId(), null, par);
            vezDoParceiro = true;
            if (aviso.getType() == GameEvent.EventType.PRECOMBAT_MAIN_PHASE_PRE || aviso.getType() == GameEvent.EventType.POSTCOMBAT_MAIN_PHASE_PRE) {
                // sem os vigias: um deles conta as fases principais do turno, e contaria dobrado
                comFoco(par, () -> { getState().getDelayed().checkTriggers(outro, this); getState().getTriggers().checkTriggers(outro, this); });
            } else comFoco(par, () -> super.fireEvent(outro));
        } finally { jaDispararam = null; vezDoParceiro = false; }
    }

    @Override
    public void addTriggeredAbility(TriggeredAbility ability, GameEvent triggeringEvent) {
        if (jaDispararam != null) {
            // "se não for o seu turno": o aviso em nome de um não pode valer para a carta do outro
            UUID dono = ability.getControllerId(), ativo = super.getActivePlayerId();
            if (dono != null && (dono.equals(ativo) || dono.equals(parceiro.get(ativo))) && MesaCabecasEfeitos.soForaDoSeuTurno(ability)) return;
            if (!vezDoParceiro) jaDispararam.add(ability.getId());
            else if (jaDispararam.contains(ability.getId()) && !falaDaqueleJogador(ability.getRule())) return;
        }
        super.addTriggeredAbility(ability, triggeringEvent);
    }

    private static final Pattern ETAPA = Pattern.compile("at the beginning of [^,]*,", Pattern.CASE_INSENSITIVE);
    private static final Pattern CADA_JOGADOR = Pattern.compile("each (other )?(player|opponent)'s", Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCIA = Pattern.compile("that (player|opponent)\\b|\\b(they|their|them)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern OUTRO_JOGADOR = Pattern.compile("\\b(player|opponent)s?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern OUTRAS_COISAS = Pattern.compile("\\b(cards|creatures|permanents|lands|tokens|artifacts)\\b", Pattern.CASE_INSENSITIVE);
    /** Eladamri's Vineyard e Magus of the Vineyard: a carta diz "that player adds", mas o texto do XMage omite */
    private static final Pattern OMITIDO = Pattern.compile("each player's first main phase, add ", Pattern.CASE_INSENSITIVE);

    /**
     * O texto de um gatilho de começo de etapa fala do jogador da etapa? Vale a primeira referência depois da vírgula, se nenhum outro
     * jogador foi citado antes: em "each opponent loses life equal to the life that player lost", é o oponente. "They" só conta
     * com "each player's", e se não puder ser das cartas ou criaturas citadas. Conferido com os gatilhos de todas as cartas da 1.4.63.
     */
    static boolean falaDaqueleJogador(String regra) {
        if (OMITIDO.matcher(regra).find()) return true;
        Matcher e = ETAPA.matcher(regra);
        String depois = e.find() ? regra.substring(e.end()) : regra;
        Matcher r = REFERENCIA.matcher(depois);
        if (!r.find()) return false;
        String antes = depois.substring(0, r.start());
        if (OUTRO_JOGADOR.matcher(antes).find()) return false;
        boolean pronome = !r.group().toLowerCase().startsWith("that");
        return !pronome || CADA_JOGADOR.matcher(regra).find() && !OUTRAS_COISAS.matcher(antes).find();
    }

    /** "O jogador ativo" de um gatilho de etapa é o daquela etapa; nos outros efeitos, quem os controla, se for do time ativo. */
    @Override
    protected void resolve() {
        if (getState().getTurnMods() instanceof MesaCabecasTurnos) ((MesaCabecasTurnos) getState().getTurnMods()).novoEfeito();
        StackObject topo = getState().getStack().peek();
        UUID ativo = super.getActivePlayerId(), par = ativo == null ? null : parceiro.get(ativo), antes = resolvendo;
        if (topo != null && par != null) {
            GameEvent origem = topo.getStackAbility() instanceof TriggeredAbility ? ((TriggeredAbility) topo.getStackAbility()).getTriggerEvent() : null;
            UUID doEfeito = origem != null && AVISOS.contains(origem.getType()) ? origem.getPlayerId() : topo.getControllerId();
            resolvendo = par.equals(doEfeito) ? par : ativo;
        }
        try { super.resolve(); } finally { resolvendo = antes; }
    }

    // ---------- prioridade do time (805.5) ----------
    @Override
    public void playPriority(UUID activePlayerId, boolean resuming) {
        dandoPrioridade = true;
        fimDoDisparo();
        try { super.playPriority(activePlayerId, resuming); } finally { dandoPrioridade = false; }
    }

    /** O motor pergunta isto quando um jogador passa, logo antes de seguir para o próximo da lista. É a hora de arrumar quem é o próximo:
     *  o parceiro, se ainda não passou (o time só passa quando os dois passam), e depois o outro time. */
    @Override
    protected boolean allPassed() {
        if (super.allPassed()) return true;
        PlayerList lista = getState().getPlayerList();
        UUID passou = lista.get(), proximo = parceiro.get(passou);
        if (!podeAgir(proximo)) {
            proximo = null;
            for (UUID id : getState().getPlayerList(passou)) if (proximo == null && !id.equals(passou) && podeAgir(id)) proximo = id;
        }
        if (proximo != null) {
            lista.setCurrent(proximo);
            lista.getPrevious();   // o motor anda um para a frente em seguida
        }
        return false;
    }

    private boolean podeAgir(UUID id) {
        Player p = id == null ? null : getPlayer(id);
        return p != null && p.canRespond() && !p.isPassed();
    }

    /** 805.8: "pule a sua etapa de compra" de um pula a do time. Um de cada vez em foco: há efeito que conta quantas vezes foi perguntado. */
    private boolean pularParaOTime(GameEvent etapa) {
        UUID ativo = etapa.getPlayerId(), par = parceiro.get(ativo);
        boolean[] pula = {false};
        comFoco(ativo, () -> pula[0] = super.replaceEvent(etapa));
        if (!pula[0] && jogando(par)) comFoco(par, () -> pula[0] = super.replaceEvent(new GameEvent(etapa.getType(), etapa.getTargetId(), null, par)));
        return pula[0];
    }

    private void comFoco(UUID id, Runnable r) {
        UUID antes = foco;
        foco = id;
        try { r.run(); } finally { foco = antes; }
    }

    /** repete para o outro do time o que o motor acabou de dar só ao jogador ativo */
    void comOParceiroDoAtivo(Runnable r) {
        UUID par = parceiro.get(getActivePlayerId());
        if (jogando(par)) comFoco(par, r);
    }

    /** 805.8: quem controla um jogador neste turno controla o time. O motor acabou de passar o controle da âncora. */
    private void controlarOTime(UUID ativo, UUID par) {
        Player a = getPlayer(ativo);
        if (a == null || !jogando(par) || a.getTurnControlledBy() == null || a.getTurnControlledBy().equals(ativo)) return;
        Player dono = getPlayer(a.getTurnControlledBy());
        if (dono != null && !dono.getId().equals(par)) dono.controlPlayersTurn(this, par, "");
    }

    // ---------- quem caiu e pode voltar ----------
    /**
     * Enquanto está ausente, ninguém espera resposta do jogador: ele passa sempre, não ataca, não bloqueia e não escolhe nada, e o
     * parceiro joga os turnos do time. As cartas dele ficam, e ele compra e desvira. É a marca que o próprio XMage usa para soltar
     * um pedido de resposta (abort). Os gatilhos dele esperam e vão para a pilha quando ele volta.
     */
    public void setAusente(UUID id, boolean ausente) {
        Player p = getPlayer(id);
        if (p == null || !p.isInGame() || ausente == ausentes.contains(id)) return;
        if (ausente) { ausentes.add(id); p.abort(); } else { ausentes.remove(id); p.abortReset(); }
        informPlayers(p.getLogName() + (ausente ? " caiu. A partida segue, e a vez passa direto por ele até voltar." : " voltou para a partida."));
    }

    /** Na limpeza, o parceiro escolhe o que descarta quem caiu: a mão é aberta dentro do time (810.5). Se os dois caíram, espera voltarem. */
    private void descartarPor(UUID caiu, UUID escolhe) {
        if (!jogando(caiu) || !jogando(escolhe) || !isAusente(caiu) || isAusente(escolhe)) return;
        Player p = getPlayer(caiu);
        int sobram = p.getHand().size() - p.getMaxHandSize();
        if (sobram <= 0) return;
        TargetCard alvo = new TargetCard(sobram, sobram, Zone.HAND, new FilterCard((sobram == 1 ? "card" : "cards") + " to discard for " + p.getName()));
        getState().setPriorityPlayerId(escolhe);   // é ele quem responde; o motor volta para a âncora em seguida
        comFoco(escolhe, () -> getPlayer(escolhe).choose(Outcome.Discard, new CardsImpl(p.getHand()), alvo, null, this));
        comFoco(caiu, () -> p.discard(new CardsImpl(alvo.getTargets()), false, null, this));
    }

    public boolean isAusente(UUID id) { return ausentes.contains(id); }

    /** 502.2a: a noite só vira dia se UM jogador do time anterior conjurou duas mágicas. O XMage soma as do time. */
    @Override
    public void setDaytime(boolean daytime) {
        if (daytime && getTurnStepType() == PhaseStep.UNTAP && checkDayNight(false) && !alguemConjurouDuasNoTurnoAnterior()) return;
        super.setDaytime(daytime);
    }

    private boolean alguemConjurouDuasNoTurnoAnterior() {
        Object anterior = getState().getValue(TIME_ANTERIOR);
        CastSpellLastTurnWatcher w = getState().getWatcher(CastSpellLastTurnWatcher.class);
        if (anterior == null || w == null) return false;
        UUID a = UUID.fromString(anterior.toString());
        for (UUID id : new UUID[]{a, parceiro.get(a)}) if (w.getAmountOfSpellsCastOnPrevTurn().getOrDefault(id, 0) >= 2) return true;
        return false;
    }

    // ---------- vida e veneno do time (810.9 e 810.10) ----------
    /** A vida e o veneno mudam num jogador só; antes de qualquer carta ouvir o aviso, o parceiro fica com o mesmo total. */
    private void igualarVida(UUID id) {
        Player p = getPlayer(id), par = getPlayer(parceiro.get(id));
        if (p != null && par != null) par.initLife(p.getLife());   // só troca o número: não conta como ganhar nem perder vida
    }

    private void igualarVeneno(UUID id) {
        Player p = getPlayer(id), par = getPlayer(parceiro.get(id));
        if (p == null || par == null) return;
        int n = p.getCountersCount(CounterType.POISON), v = par.getCountersCount(CounterType.POISON);
        Counters m = marcadores(par);
        if (n > v) m.addCounter(CounterType.POISON.createInstance(n - v));
        else if (n < v) m.removeCounter(CounterType.POISON, v - n);
    }

    private static Field campoMarcadores;
    private static Counters marcadores(Player p) {   // direto: pelo caminho normal o parceiro "receberia" o marcador de novo
        try {
            if (campoMarcadores == null) {
                campoMarcadores = mage.players.PlayerImpl.class.getDeclaredField("counters");
                campoMarcadores.setAccessible(true);
            }
            return (Counters) campoMarcadores.get(p.getRealPlayer());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("O XMage mudou onde guarda os marcadores do jogador", e);
        }
    }

    /** 701.34b: ao proliferar, só um do time ganha o marcador de veneno. Quantas vezes ainda falta proliferar, e quem já ganhou nesta. */
    private int proliferando = 0;
    private final Set<UUID> jaProliferou = new HashSet<>();

    /** o que é impedido num jogador do time por causa do parceiro */
    private boolean impedidoPeloTime(GameEvent event) {
        switch (event.getType()) {
            case GAIN_LIFE: {          // 810.9g
                Player par = getPlayer(parceiro.get(event.getTargetId()));
                return par != null && par.isInGame() && !par.isCanGainLife();
            }
            case LOSE_LIFE: {          // 810.9h
                Player par = getPlayer(parceiro.get(event.getTargetId()));
                return par != null && par.isInGame() && !par.isCanLoseLife();
            }
            case ADD_COUNTERS: {
                UUID id = event.getTargetId(), par = parceiro.get(id);
                if (par == null || !CounterType.POISON.getName().equals(event.getData())) return false;
                if (proliferando > 0 && jaProliferou.contains(par)) return true;
                // 810.10c: "não pode receber veneno" do parceiro vale para este
                return jogando(par) && super.replaceEvent(GameEvent.getEvent(event.getType(), par, null, event.getPlayerId(), event.getData(), event.getAmount()));
            }
            case LOSES:                // 810.8a: não perde se o time não tem motivo, ou se o parceiro não pode perder
            case WINS: {
                UUID id = event.getPlayerId(), par = parceiro.get(id);
                if (event.getType() == GameEvent.EventType.LOSES && checandoEstado && !timeTemMotivoParaPerder(id)) return true;
                return jogando(par) && super.replaceEvent(new GameEvent(event.getType(), null, null, par));
            }
            default:
                return false;
        }
    }

    // ---------- ganhar e perder (810.8) ----------
    private static final int VENENO_DO_TIME = 15;
    /** na checagem de estado: o motor aponta quem perderia pelas regras de um jogador, e aqui valem as do time */
    private boolean checandoEstado = false;

    @Override
    protected boolean checkStateBasedActions() {
        checandoEstado = true;
        try {
            return super.checkStateBasedActions();   // ele aponta com 10 de veneno; quem decide é timeTemMotivoParaPerder
        } finally { checandoEstado = false; }
    }

    private boolean timeTemMotivoParaPerder(UUID id) {
        Player p = getPlayer(id), par = getPlayer(parceiro.get(id));
        if (p == null) return false;
        if (p.getLibrary().isEmptyDraw() || p.getCountersCount(CounterType.POISON) >= VENENO_DO_TIME || levou21DeUmComandante(id)) return true;
        return p.getLife() <= 0 && p.canLoseByZeroOrLessLife() && (par == null || !par.isInGame() || par.canLoseByZeroOrLessLife());
    }

    /** 903.10a: conta por jogador, como no GameCommanderImpl */
    private boolean levou21DeUmComandante(UUID id) {
        for (Player dono : getPlayers().values()) {
            if (!dono.isInGame()) continue;
            for (UUID comandante : getCommandersIds(dono, CommanderCardType.COMMANDER_OR_OATHBREAKER, false)) {
                CommanderInfoWatcher w = getState().getWatcher(CommanderInfoWatcher.class, comandante);
                if (w != null && w.getDamageToPlayer().getOrDefault(id, 0) >= 21) return true;
            }
        }
        return false;
    }

    /** Perdeu ou desistiu um, perde o time. Quem só caiu ou estourou o tempo (hasQuit) não derruba o parceiro, que segue pelo time: regra da casa (decidida em 18/12/2026). */
    private void perderJunto(UUID id) {
        Player p = getPlayer(id), par = getPlayer(parceiro.get(id));
        if (p != null && par != null && (!p.hasQuit() || desistiram.contains(id)) && par.isInGame()) par.lostForced(this);
    }

    /** O botão de desistir só pede ao servidor para tirar o jogador, e o aviso de que ele saiu chega logo depois. É na hora do pedido que dá para saber. */
    private final Set<UUID> desistiram = Collections.synchronizedSet(new HashSet<>());

    @Override
    public synchronized void setConcedingPlayer(UUID playerId) {
        Player p = getPlayer(playerId);
        if (p != null && !p.hasQuit()) desistiram.add(playerId);
        super.setConcedingPlayer(playerId);
        // o XMage só trataria isto na próxima jogada de quem está com a vez. Assim ele acorda, trata a saída e volta a esperar a jogada (ver HumanPlayer.waitForResponse)
        for (Player outro : getPlayers().values()) if (!outro.hasLeft()) outro.signalPlayerConcede(true);
    }

    /** o XMage tira da partida quem desistiu sem dizer às cartas que ele perdeu */
    @Override
    protected void leave(UUID playerId) {
        super.leave(playerId);
        if (desistiram.contains(playerId)) perderJunto(playerId);
    }

    /** Acaba quando sobra um time. Durante a checagem de estado espera ela terminar: os dois times podem cair juntos (104.4d), e aí é empate. */
    @Override
    public boolean checkIfGameIsOver() {
        if (parceiro.isEmpty() || getState().isGameOver() || Thread.currentThread().isInterrupted()) return super.checkIfGameIsOver();
        if (checandoEstado) return false;
        Set<UUID> times = new HashSet<>();
        for (Player p : getPlayers().values()) if (!p.hasLeft() && !p.hasLost()) times.add(primeiros.contains(p.getId()) ? p.getId() : parceiro.get(p.getId()));
        if (times.size() > 1) return false;
        end();
        for (Player p : getPlayers().values()) if (!p.hasLeft() && !p.hasLost()) p.won(this);
        return true;
    }

    /** o motor deixa um vencedor só e tiraria o parceiro dele da partida, como derrotado */
    @Override
    protected UUID findWinnersAndLosers() {
        UUID vencedor = null;
        for (Player p : getPlayers().values()) if (vencedor == null && p.hasWon()) vencedor = p.getId();
        if (vencedor == null) return super.findWinnersAndLosers();
        for (Player p : getPlayers().values()) if (!p.hasWon() && !p.hasLost()) p.lost(this);
        return vencedor;
    }
}
