package mesa.testes;

import mage.game.Game;
import mage.server.util.PluginClassLoader;

import java.nio.file.Paths;

/** As mesmas cenas com o jogo no carregador de plugins do servidor (ver GiganteNoJarTest). Ainda sem .jar: usa as classes recém-compiladas. */
public class CabecasNoPluginTest extends CabecasTurnoTest {

    static PluginClassLoader carregador;

    @Override
    protected Game novoJogo() {
        if (carregador == null) carregador = carregador(Paths.get("plugins/mage-game-commanderfreeforall.jar"), Paths.get(System.getProperty("mesa.plugin"), "testes/saida/classes-plugin"));
        return novoPeloCarregador(carregador, "mage.game.MesaCabecasJogo");
    }
}
