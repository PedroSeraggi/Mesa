package mage.game;

import mage.abilities.common.SagaAbility;
import mage.constants.CommanderCardType;
import mage.constants.MultiplayerAttackOption;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.constants.SubType;
import mage.counters.CounterType;
import mage.counters.Counters;
import mage.filter.FilterPermanent;
import mage.filter.predicate.mageobject.AbilityPredicate;
import mage.game.events.GameEvent;
import mage.game.mulligan.Mulligan;
import mage.game.permanent.Permanent;
import mage.game.turn.TurnMod;
import mage.players.Player;
import mage.watchers.common.CastSpellLastTurnWatcher;
import mage.watchers.common.CommanderInfoWatcher;

import java.lang.reflect.Field;
import java.util.*;

/**
 * Two-Headed Giant com o turno do time (regras 805 e 810; guia em docs/two-headed-giant). EM CONSTRUÇÃO: ainda não dá para
 * criar mesa deste modo. O "2v2 Gigante" que se joga hoje é o MesaGiganteJogo, e este não depende dele.
 *
 * Como funciona: o XMage só sabe ter UM jogador ativo. Aqui ele é a âncora do time (o 1º, ou o 2º se o 1º saiu), e:
 *  - o turno do parceiro é pulado (PLAY_TURN), então sai um turno por time;
 *  - isActivePlayer vale para os dois: feitiços, terrenos, enjoo, "durante o seu turno" e durações seguem daí;
 *  - o que o motor faz só para o jogador ativo no começo do turno e das etapas (comprar, desvirar...) é repetido para o
 *    parceiro quando o motor avisa a etapa, em fireEvent. Assim vale também para etapas extras, e pular vale para os dois.
 *
 * Pronto: turno (fase 1); vida, veneno e fim de jogo do time (fase 2). Falta: gatilhos de etapa do parceiro, combate junto, turno extra.
 */
public class MesaCabecasJogo extends CommanderFreeForAll {

    private static final String TIME_ATUAL = "cabecas:timeAtual", TIME_ANTERIOR = "cabecas:timeAnterior";
    private static final Set<GameEvent.EventType> AVISOS = EnumSet.of(GameEvent.EventType.BEGIN_TURN, GameEvent.EventType.UNTAP_STEP_PRE, GameEvent.EventType.UNTAP_STEP_POST,
            GameEvent.EventType.DRAW_STEP_PRE, GameEvent.EventType.PRECOMBAT_MAIN_STEP_PRE, GameEvent.EventType.CLEANUP_STEP_PRE);
    private static final FilterPermanent SAGAS = new FilterPermanent("Saga");   // o mesmo filtro do PreCombatMainStep
    static {
        SAGAS.add(SubType.SAGA.getPredicate());
        SAGAS.add(new AbilityPredicate(SagaAbility.class));
    }

    private final Map<UUID, UUID> parceiro = new HashMap<>();
    private final Set<UUID> primeiros = new HashSet<>();
    /** enquanto o motor faz algo em nome de um só do time, "o jogador ativo" é ele */
    private UUID foco = null;

    public MesaCabecasJogo(MultiplayerAttackOption attackOption, RangeOfInfluence range, Mulligan mulligan, int startLife, int startHandSize) {
        super(attackOption, range, mulligan, startLife, startHandSize);
    }

    protected MesaCabecasJogo(final MesaCabecasJogo game) {
        super(game);
        parceiro.putAll(game.parceiro);
        primeiros.addAll(game.primeiros);
        foco = game.foco;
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
    @Override
    public UUID getActivePlayerId() { return foco != null ? foco : super.getActivePlayerId(); }

    @Override
    public boolean isActivePlayer(UUID playerId) {
        if (foco != null) return foco.equals(playerId);
        UUID ativo = super.getActivePlayerId();
        return ativo != null && playerId != null && (ativo.equals(playerId) || ativo.equals(parceiro.get(playerId)));
    }

    @Override
    public boolean replaceEvent(GameEvent event) {
        // o turno de quem não é a âncora já aconteceu: foi o do time
        if (event.getType() == GameEvent.EventType.PLAY_TURN && event.getPlayerId() != null && !event.getPlayerId().equals(ancora(event.getPlayerId()))) return true;
        if (parceiro.isEmpty()) return super.replaceEvent(event);
        // primeiro o que as cartas dizem deste jogador, depois o que vem do parceiro
        if (super.replaceEvent(event) || impedidoPeloTime(event)) return true;
        if (event.getType() == GameEvent.EventType.PROLIFERATE) { proliferando = event.getAmount(); jaProliferou.clear(); }
        else if (proliferando > 0 && event.getType() == GameEvent.EventType.ADD_COUNTERS && CounterType.POISON.getName().equals(event.getData())) jaProliferou.add(event.getTargetId());
        return false;
    }

    @Override
    public void fireEvent(GameEvent event) {
        // antes de as cartas ouvirem o aviso, o parceiro faz a parte dele (só estes avisos: os eventos em lote não têm getPlayerId)
        if (foco == null && AVISOS.contains(event.getType())) {
            UUID ativo = event.getPlayerId();
            if (ativo != null && ativo.equals(super.getActivePlayerId())) parteDoParceiro(event.getType(), parceiro.get(ativo));
        }
        switch (event.getType()) {
            case LOST_LIFE: case GAINED_LIFE: igualarVida(event.getPlayerId()); break;
            case COUNTER_ADDED: case COUNTER_REMOVED: if (CounterType.POISON.getName().equals(event.getData())) igualarVeneno(event.getTargetId()); break;
            case PROLIFERATED: proliferando--; jaProliferou.clear(); break;
            case BEGIN_TURN: proliferando = 0; break;   // se uma volta de turno interrompeu a proliferação
            default:
        }
        super.fireEvent(event);
        if (event.getType() == GameEvent.EventType.LOST) perderJunto(event.getPlayerId());
    }

    private void parteDoParceiro(GameEvent.EventType aviso, UUID par) {
        if (aviso == GameEvent.EventType.BEGIN_TURN) {   // para o dia e a noite (ver setDaytime)
            getState().setValue(TIME_ANTERIOR, getState().getValue(TIME_ATUAL));
            getState().setValue(TIME_ATUAL, String.valueOf(super.getActivePlayerId()));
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

    private void comFoco(UUID id, Runnable r) {
        foco = id;
        try { r.run(); } finally { foco = null; }
    }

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

    /** Perdeu um, perde o time. Quem caiu ou estourou o tempo (hasQuit) não derruba o parceiro, que segue pelo time: regra da casa, a confirmar na fase 5. */
    private void perderJunto(UUID id) {
        Player p = getPlayer(id), par = getPlayer(parceiro.get(id));
        if (p != null && par != null && !p.hasQuit() && par.isInGame()) par.lostForced(this);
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
