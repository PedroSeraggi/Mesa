package mesa.testes;

import mage.constants.RangeOfInfluence;
import mage.counters.Counters;
import mage.game.Game;
import mage.players.Player;
import mage.players.PlayerImpl;
import org.mage.test.player.TestComputerPlayer;
import org.mage.test.player.TestPlayer;

import java.lang.reflect.Field;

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

    public JogadorDeTeste(String nome, RangeOfInfluence alcance) {
        super(new TestComputerPlayer(nome, alcance));
        religarMarcadores();
    }

    private JogadorDeTeste(final JogadorDeTeste j) {
        super(j);
        vidaEscrita = j.vidaEscrita;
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
