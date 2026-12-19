package mesa.testes;

import mage.abilities.Ability;
import mage.constants.Outcome;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.counters.Counters;
import mage.game.Game;
import mage.game.permanent.Permanent;
import mage.players.Player;
import mage.players.PlayerImpl;
import mage.target.Target;
import mage.target.common.TargetPermanentOrPlayer;
import org.mage.test.player.PlayerAction;
import org.mage.test.player.TestComputerPlayer;
import org.mage.test.player.TestPlayer;

import java.io.Serializable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

/**
 * O jogador roteirizado do XMage com dois ajustes para partidas em time:
 *  - a criatura do parceiro pode atacar (o original recusa ataque de quem não é o jogador ativo);
 *  - MesaGiganteJogo escreve a vida e os marcadores por reflexão em PlayerImpl. O TestPlayer não é um PlayerImpl, é uma
 *    casca em volta de um, e a escrita falharia calada. Aqui ela cai nos campos abaixo, que repassam ao jogador de dentro.
 *    O modo novo deve escrever em player.getRealPlayer(), que serve nos dois casos, e então isto sai.
 */
public class JogadorDeTeste extends TestPlayer {

    private static final int NADA = Integer.MIN_VALUE;
    private int vidaEscrita = NADA;
    private Counters marcadores;
    /** de quem era a vez de responder quando este jogador descartou até o limite da mão */
    String prioridadeNoDescarte;
    /** quem recebeu a prioridade, em ordem, um por letra (A, B, C, D), no turno e etapa pedidos */
    static final StringBuilder VEZ = new StringBuilder();
    static int vezTurno = -1;
    static PhaseStep vezEtapa;
    static void anotarVez(int turno, PhaseStep etapa) { VEZ.setLength(0); vezTurno = turno; vezEtapa = etapa; }
    /** ao escolher permanentes ou jogadores (proliferar), pega todos: o roteiro do XMage só consegue um jogador */
    boolean escolheTodos = false;
    /** o motor chegou a declarar este jogador vencedor, mesmo que depois volte atrás */
    boolean declaradoVencedor = false;

    public JogadorDeTeste(String nome, RangeOfInfluence alcance) {
        super(new TestComputerPlayer(nome, alcance));
        religarMarcadores();
    }

    private JogadorDeTeste(final JogadorDeTeste j) {
        super(j);
        vidaEscrita = j.vidaEscrita;
        escolheTodos = j.escolheTodos;
        religarMarcadores();
    }

    @Override
    public JogadorDeTeste copy() { return new JogadorDeTeste(this); }

    @Override
    public void restore(Player player) {
        super.restore(player);
        vidaEscrita = ((JogadorDeTeste) player).vidaEscrita;
        religarMarcadores();   // o jogador de dentro troca o objeto ao restaurar
    }

    @Override
    public void beginTurn(Game game) { getRealPlayer().beginTurn(game); }   // sem a checagem "não é o turno dele"

    @Override
    public void discardToMax(Game game) {
        prioridadeNoDescarte = game.getPlayer(game.getPriorityPlayerId()).getName();
        super.discardToMax(game);
    }

    @Override
    public boolean choose(Outcome outcome, Target target, Ability source, Game game, Map<String, Serializable> options) {
        if (!escolheTodos || !(target.getOriginalTarget() instanceof TargetPermanentOrPlayer)) return super.choose(outcome, target, source, game, options);
        for (UUID id : target.possibleTargets(getId(), source, game)) target.addTarget(id, source, game);
        return true;
    }

    @Override
    public void won(Game game) {
        super.won(game);
        declaradoVencedor |= hasWon();
    }

    /** o original só acha o atacante entre as criaturas de um jogador atacante; aqui podem ser dois */
    @Override
    public void selectBlockers(Ability source, Game game, UUID defendingPlayerId) {
        for (PlayerAction a : new ArrayList<>(getActions())) {
            if (a.getTurnNum() != game.getTurnNum() || !a.getAction().startsWith("block:")) continue;
            String[] p = a.getAction().substring(6).split("\\$");
            for (UUID atacante : new ArrayList<>(game.getCombat().getAttackers())) {
                if (!game.getPermanent(atacante).getName().equals(p[1])) continue;
                for (Permanent b : game.getBattlefield().getAllActivePermanents(getId())) {
                    if (b.getName().equals(p[0]) && b.getBlocking() == 0) { getRealPlayer().declareBlocker(defendingPlayerId, b.getId(), atacante, game); break; }
                }
                getActions().remove(a);
                break;
            }
        }
    }

    @Override
    public boolean priority(Game game) {
        if (!game.isSimulation() && game.getTurnNum() == vezTurno && game.getTurnStepType() == vezEtapa) VEZ.append(getName().charAt(6));
        return super.priority(game);
    }

    /** A checagem de estado do motor lê a vida logo depois de o jogo escrever: é aí que o valor passa para dentro. */
    @Override
    public int getLife() {
        if (vidaEscrita != NADA) { getRealPlayer().initLife(vidaEscrita); vidaEscrita = NADA; }
        return super.getLife();
    }

    private void religarMarcadores() {
        try {
            Field f = PlayerImpl.class.getDeclaredField("counters");
            f.setAccessible(true);
            marcadores = (Counters) f.get(getRealPlayer());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** faz a classe do jogo (do código ou do .jar) escrever nos campos desta casca */
    static void ligar(Class<?> jogo) {
        try {
            for (String[] c : new String[][]{{"campoVida", "vidaEscrita"}, {"campoMarc", "marcadores"}}) {
                Field alvo = JogadorDeTeste.class.getDeclaredField(c[1]), guarda = jogo.getDeclaredField(c[0]);
                alvo.setAccessible(true);
                guarda.setAccessible(true);
                guarda.set(null, alvo);
            }
        } catch (Exception e) { throw new IllegalStateException("MesaGiganteJogo mudou o jeito de escrever a vida ou o veneno", e); }
    }
}
