package mesa.testes;

import mage.constants.MultiplayerAttackOption;
import mage.constants.RangeOfInfluence;
import mage.game.Game;
import mage.game.mulligan.Mulligan;
import mage.game.mulligan.MulliganType;
import mage.server.util.PluginClassLoader;
import org.junit.Assert;
import org.junit.Test;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Os mesmos testes com o .jar do repositório, carregado como o servidor faz. O carregador de plugins é separado do
 * motor, então o que só compila por estar no pacote mage.game falha aqui. Falhou só aqui? O .jar pode estar velho.
 */
public class GiganteNoJarTest extends GiganteHojeTest {

    static PluginClassLoader carregador;

    @Override
    protected Game novoJogo() {
        try {
            if (carregador == null) {
                carregador = new PluginClassLoader();
                for (Path p : new Path[]{Paths.get("plugins/mage-game-commanderfreeforall.jar"), Paths.get(System.getProperty("mesa.plugin"), "mage-game-mesachefe-1.4.63.jar")}) {
                    Assert.assertTrue("falta " + p, p.toFile().exists());
                    carregador.addURL(p.toUri().toURL());
                }
            }
            Class<?> k = Class.forName("mage.game.MesaGiganteJogo", true, carregador);
            Assert.assertSame(carregador, k.getClassLoader());
            return (Game) k.getConstructor(MultiplayerAttackOption.class, RangeOfInfluence.class, Mulligan.class, int.class, int.class)
                    .newInstance(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 60, 7);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void jogoVemDoJar() {
        Assert.assertEquals("mage.server.util.PluginClassLoader", currentGame.getClass().getClassLoader().getClass().getName());
    }
}
