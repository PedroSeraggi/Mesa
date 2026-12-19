package mesa.testes;

import mage.abilities.Ability;
import mage.abilities.common.PassAbility;
import mage.constants.PhaseStep;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.permanent.Permanent;
import mage.server.util.PluginClassLoader;
import org.junit.Assert;
import org.mage.test.player.TestPlayer;

import java.nio.file.Paths;
import java.util.function.Consumer;

/**
 * Partida do Two-Headed Giant novo: A e B contra C e D. O jogo vem das classes recém-compiladas, mas pelo carregador de
 * plugins do servidor, separado do motor: o que só compila por estar no pacote mage.game falha aqui.
 */
public abstract class PartidaDeCabecas extends PartidaDeTimes {

    private static PluginClassLoader carregador;

    @Override
    protected Game novoJogo() {
        if (carregador == null) carregador = carregador(Paths.get("plugins/mage-game-commanderfreeforall.jar"), Paths.get(System.getProperty("mesa.plugin"), "testes/saida/classes-plugin"));
        return novoPeloCarregador(carregador, "mage.game.MesaCabecasJogo");
    }

    /** roda no meio da partida, quando o A tem a prioridade */
    protected void ve(String oque, int turno, PhaseStep etapa, Consumer<Game> f) {
        runCode(oque, turno, etapa, playerA, (info, player, game) -> f.accept(game));
    }

    protected static Permanent acha(Game g, TestPlayer dono, String nome) {
        for (Permanent p : g.getBattlefield().getAllActivePermanents(dono.getId())) if (p.getName().equals(nome)) return p;
        throw new AssertionError(dono.getName() + " não tem " + nome);
    }

    protected void darVeneno(Game g, TestPlayer p, int n) {
        Ability fonte = new PassAbility();
        fonte.setControllerId(playerC.getId());
        p.addCounters(CounterType.POISON.createInstance(n), playerC.getId(), fonte, g);
    }

    protected void veneno(int time, TestPlayer... time2) {
        for (TestPlayer p : time2) Assert.assertEquals("veneno de " + p.getName(), time, p.getCountersCount(CounterType.POISON));
    }

    protected void vidas(int timeAB, int timeCD) {
        assertLife(playerA, timeAB); assertLife(playerB, timeAB);
        assertLife(playerC, timeCD); assertLife(playerD, timeCD);
    }

    protected void comecaCom(int timeAB, int timeCD) {
        setLife(playerA, timeAB); setLife(playerB, timeAB);
        setLife(playerC, timeCD); setLife(playerD, timeCD);
    }

    protected void venceu(TestPlayer a, TestPlayer b, TestPlayer c, TestPlayer d) {
        Assert.assertTrue("a partida devia ter acabado", currentGame.hasEnded());
        assertWonTheGame(a); assertWonTheGame(b);
        assertLostTheGame(c); assertLostTheGame(d);
    }

    protected void segueAberta() {
        Assert.assertFalse("a partida devia seguir", currentGame.hasEnded());
    }
}
