package mage.game;

import mage.abilities.common.SagaAbility;
import mage.constants.MultiplayerAttackOption;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.constants.SubType;
import mage.counters.CounterType;
import mage.filter.FilterPermanent;
import mage.filter.predicate.mageobject.AbilityPredicate;
import mage.game.events.GameEvent;
import mage.game.mulligan.Mulligan;
import mage.game.permanent.Permanent;
import mage.game.turn.TurnMod;
import mage.players.Player;
import mage.watchers.common.CastSpellLastTurnWatcher;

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
 * Pronto: fase 1 (turno). Falta: vida e fim de jogo do time, gatilhos de etapa do parceiro, combate junto, turno extra.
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
        return super.replaceEvent(event);
    }

    @Override
    public void fireEvent(GameEvent event) {
        // antes de as cartas ouvirem o aviso, o parceiro faz a parte dele (só estes avisos: os eventos em lote não têm getPlayerId)
        if (foco == null && AVISOS.contains(event.getType())) {
            UUID ativo = event.getPlayerId();
            if (ativo != null && ativo.equals(super.getActivePlayerId())) parteDoParceiro(event.getType(), parceiro.get(ativo));
        }
        super.fireEvent(event);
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
}
