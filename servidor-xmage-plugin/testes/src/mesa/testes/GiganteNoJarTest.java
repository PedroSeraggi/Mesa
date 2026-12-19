package mesa.testes;

import mage.game.Game;
import mage.server.util.PluginClassLoader;
import org.junit.Assert;
import org.junit.Test;

import java.nio.file.Paths;

/**
 * Os mesmos testes com o .jar do repositório, carregado como o servidor faz. O carregador de plugins é separado do
 * motor, então o que só compila por estar no pacote mage.game falha aqui. Falhou só aqui? O .jar pode estar velho.
 */
public class GiganteNoJarTest extends GiganteHojeTest {

    static PluginClassLoader carregador;

    @Override
    protected Game criar() {
        if (carregador == null) carregador = carregador(Paths.get("plugins/mage-game-commanderfreeforall.jar"), Paths.get(System.getProperty("mesa.plugin"), "mage-game-mesachefe-1.4.63.jar"));
        return novoPeloCarregador(carregador, "mage.game.MesaGiganteJogo");
    }

    @Test
    public void jogoVemDoJar() {
        Assert.assertSame(carregador, currentGame.getClass().getClassLoader());
    }
}
