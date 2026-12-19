package mage.game;

import mage.game.events.EventDispatcher;
import mage.game.events.PlayerQueryEventSource;
import mage.server.User;
import mage.server.game.GameController;
import mage.server.managers.ManagerFactory;
import org.apache.log4j.Logger;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.*;

/**
 * Percebe quem caiu e quem voltou, e avisa o jogo (MesaCabecasJogo.setAusente). O jogo não sabe da conexão; quem sabe é o
 * servidor, e o caminho até ele é o GameController, que escuta os pedidos de resposta da partida. Sem esse caminho (testes, ou
 * se o XMage mudar), a partida funciona igual, só que volta a esperar por quem caiu.
 */
class MesaCabecasConexao extends Thread {

    private static final Logger logger = Logger.getLogger(MesaCabecasConexao.class);
    private static final int OLHA_A_CADA_MS = 2000, TOLERANCIA_MS = 10_000;   // uma piscada na internet não conta

    private final WeakReference<MesaCabecasJogo> partida;
    private final ManagerFactory servidor;
    private final Map<UUID, UUID> jogadorDoUsuario;

    private MesaCabecasConexao(MesaCabecasJogo jogo, ManagerFactory servidor, Map<UUID, UUID> jogadorDoUsuario) {
        super("Mesa: conexoes da partida " + jogo.getId());
        setDaemon(true);
        this.partida = new WeakReference<>(jogo);
        this.servidor = servidor;
        this.jogadorDoUsuario = jogadorDoUsuario;
    }

    @SuppressWarnings("unchecked")
    static void vigiar(MesaCabecasJogo jogo, PlayerQueryEventSource pedidos) {
        try {
            GameController c = controlador(pedidos);
            if (c == null) return;   // sem servidor
            Field f = GameController.class.getDeclaredField("managerFactory"), u = GameController.class.getDeclaredField("userPlayerMap");
            f.setAccessible(true);
            u.setAccessible(true);
            new MesaCabecasConexao(jogo, (ManagerFactory) f.get(c), (Map<UUID, UUID>) u.get(c)).start();
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warn("Mesa: nao da para acompanhar as conexoes desta partida", e);
        }
    }

    /** quem escuta os pedidos é uma classe interna do GameController, e guarda a referência dele */
    private static GameController controlador(PlayerQueryEventSource pedidos) throws ReflectiveOperationException {
        Field d = PlayerQueryEventSource.class.getDeclaredField("dispatcher"), l = EventDispatcher.class.getDeclaredField("listeners");
        d.setAccessible(true);
        l.setAccessible(true);
        for (Object ouvinte : (List<?>) l.get(d.get(pedidos))) {
            for (Field f : ouvinte.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object o = f.get(ouvinte);
                if (o instanceof GameController) return (GameController) o;
            }
        }
        return null;
    }

    @Override
    public void run() {
        Map<UUID, Long> caiuEm = new HashMap<>();
        while (true) {
            try { Thread.sleep(OLHA_A_CADA_MS); } catch (InterruptedException e) { return; }
            MesaCabecasJogo jogo = partida.get();
            if (jogo == null || jogo.hasEnded()) return;
            try {
                for (Map.Entry<UUID, UUID> e : jogadorDoUsuario.entrySet()) {
                    UUID jogador = e.getValue();
                    if (servidor.userManager().getUser(e.getKey()).map(User::isConnected).orElse(false)) {
                        caiuEm.remove(jogador);
                        jogo.setAusente(jogador, false);
                    } else if (System.currentTimeMillis() - caiuEm.computeIfAbsent(jogador, x -> System.currentTimeMillis()) >= TOLERANCIA_MS) jogo.setAusente(jogador, true);
                }
            } catch (RuntimeException e) {
                logger.warn("Mesa: falha ao olhar as conexoes", e);
            }
        }
    }
}
