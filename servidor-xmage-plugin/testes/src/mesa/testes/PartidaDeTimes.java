package mesa.testes;

import mage.constants.MultiplayerAttackOption;
import mage.constants.RangeOfInfluence;
import mage.game.Game;
import mage.game.GameException;
import mage.game.mulligan.Mulligan;
import mage.game.mulligan.MulliganType;
import mage.server.util.PluginClassLoader;
import org.junit.Assert;
import org.mage.test.player.TestPlayer;
import org.mage.test.serverside.base.impl.CardTestPlayerAPIImpl;

import java.io.FileNotFoundException;
import java.nio.file.Path;

/** Partida de quatro com times: A e B contra C e D, sentados nessa ordem. Começa o A. */
public abstract class PartidaDeTimes extends CardTestPlayerAPIImpl {

    protected abstract Game novoJogo();

    @Override
    protected Game createNewGameAndPlayers() throws GameException, FileNotFoundException {
        Game g = novoJogo();
        // a bancada senta cada um antes do anterior: criando de trás para a frente, a ordem fica A, B, C, D
        playerD = createPlayer(g, "PlayerD");
        playerC = createPlayer(g, "PlayerC");
        playerB = createPlayer(g, "PlayerB");
        playerA = createPlayer(g, "PlayerA");
        return g;
    }

    @Override
    protected TestPlayer createPlayer(String nome, RangeOfInfluence alcance) { return new JogadorDeTeste(nome, alcance); }

    /** um jogo da Mesa carregado como o servidor faz: num carregador separado do motor */
    protected static Game novoPeloCarregador(PluginClassLoader carregador, String classe) {
        try {
            Class<?> k = Class.forName(classe, true, carregador);
            Assert.assertSame(carregador, k.getClassLoader());
            return (Game) k.getConstructor(MultiplayerAttackOption.class, RangeOfInfluence.class, Mulligan.class, int.class, int.class)
                    .newInstance(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 60, 7);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    protected static PluginClassLoader carregador(Path... jars) {
        try {
            PluginClassLoader c = new PluginClassLoader();
            for (Path p : jars) {
                Assert.assertTrue("falta " + p, p.toFile().exists());
                c.addURL(p.toUri().toURL());
            }
            return c;
        } catch (java.net.MalformedURLException e) { throw new IllegalStateException(e); }
    }
}
