package mage.game;

import mage.constants.PhaseStep;
import mage.constants.TurnPhase;
import mage.game.turn.TurnMod;
import mage.game.turn.TurnMods;

import java.util.*;
import java.util.function.Function;

/**
 * Turnos, fases e etapas a mais ou a menos, do time (805.8; ver MesaCabecasJogo). O XMage guarda cada um em nome de um jogador
 * e procura pelo jogador ativo; aqui o do parceiro também serve. Se um só efeito dá o mesmo aos dois, o time recebe um.
 */
public class MesaCabecasTurnos extends TurnMods {

    private final Map<UUID, UUID> parceiro;   // a tabela do jogo, que não muda depois de a partida começar
    /** que efeito está resolvendo, e de que efeito veio cada item */
    private int efeito = 0;
    private final Map<UUID, Integer> origem = new HashMap<>();

    public MesaCabecasTurnos(Map<UUID, UUID> parceiro) {
        super();
        this.parceiro = parceiro;
    }

    private MesaCabecasTurnos(final MesaCabecasTurnos m) {
        this(m.parceiro);
        for (TurnMod t : m) super.add(t.copy());
        efeito = m.efeito;
        origem.putAll(m.origem);
    }

    @Override
    public MesaCabecasTurnos copy() { return new MesaCabecasTurnos(this); }

    void novoEfeito() { efeito++; }

    @Override
    public boolean add(TurnMod novo) {
        for (TurnMod t : this) if (Objects.equals(origem.get(t.getId()), efeito) && Objects.equals(t.getPlayerId(), parceiro.get(novo.getPlayerId())) && mesmaCoisa(t, novo)) return false;
        origem.put(novo.getId(), efeito);
        return super.add(novo);
    }

    private static boolean mesmaCoisa(TurnMod a, TurnMod b) {
        return a.isExtraTurn() == b.isExtraTurn() && a.isSkipTurn() == b.isSkipTurn()
                && a.getExtraPhase() == b.getExtraPhase() && a.getSkipPhase() == b.getSkipPhase()
                && a.getSkipStep() == b.getSkipStep() && a.getSkipAllButExtraStep() == b.getSkipAllButExtraStep()
                && (a.getExtraStep() == null ? null : a.getExtraStep().getType()) == (b.getExtraStep() == null ? null : b.getExtraStep().getType())
                && a.getAfterPhase() == b.getAfterPhase() && a.getAfterStep() == b.getAfterStep()
                && Objects.equals(a.getNewControllerId(), b.getNewControllerId());
    }

    private TurnMod doTime(UUID id, Function<UUID, TurnMod> procura) {
        TurnMod t = procura.apply(id);
        UUID par = parceiro.get(id);
        return t != null || par == null ? t : procura.apply(par);
    }

    // o turno extra não precisa disto: é jogado em nome de quem o ganhou, que nele é a âncora do time
    @Override
    public TurnMod useNextSkipTurn(UUID id) { return doTime(id, super::useNextSkipTurn); }
    @Override
    public TurnMod useNextNewController(UUID id) { return doTime(id, super::useNextNewController); }
    @Override
    public TurnMod useNextExtraStep(UUID id, PhaseStep depois) { return doTime(id, x -> super.useNextExtraStep(x, depois)); }
    @Override
    public TurnMod useNextSkipStep(UUID id, PhaseStep etapa) { return doTime(id, x -> super.useNextSkipStep(x, etapa)); }
    @Override
    public TurnMod useNextExtraPhase(UUID id, TurnPhase depois) { return doTime(id, x -> super.useNextExtraPhase(x, depois)); }
    @Override
    public TurnMod useNextSkipPhase(UUID id, TurnPhase fase) { return doTime(id, x -> super.useNextSkipPhase(x, fase)); }
}
