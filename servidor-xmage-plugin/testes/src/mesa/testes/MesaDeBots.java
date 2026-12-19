package mesa.testes;

import mage.cards.Card;
import mage.cards.decks.Deck;
import mage.cards.repository.CardInfo;
import mage.cards.repository.CardRepository;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.game.FakeMatch;
import mage.game.Game;
import mage.game.GameOptions;
import mage.game.PutToBattlefieldInfo;
import mage.game.permanent.Permanent;
import mage.player.ai.ComputerPlayer6;
import mage.player.ai.MesaCabecasBot;
import mage.player.ai.MesaComputerPlayer;
import mage.players.Player;
import mage.server.util.PluginClassLoader;
import mage.util.ThreadUtils;

import java.nio.file.Paths;
import java.util.*;

/**
 * Uma partida do Two-Headed Giant jogada por quatro bots de verdade, sem roteiro: A e B contra C e D, começando pelo A. Cada lugar pode
 * ter o bot novo (MesaCabecasBot) ou o de sempre (MesaComputerPlayer), para comparar os dois na mesma cena.
 */
class MesaDeBots {
    private static PluginClassLoader carregador;
    final Game jogo;
    final Player[] p = new Player[4];
    private final List<List<Card>> mao = new ArrayList<>();
    private final List<List<PutToBattlefieldInfo>> campo = new ArrayList<>();
    private final Integer[] vida = new Integer[2];
    /** o fim do histórico da partida */
    final List<String> mensagens = new ArrayList<>();

    /** novos: um por lugar (ABCD), true = bot novo */
    MesaDeBots(int nivel, int segundos, boolean... novos) {
        if (carregador == null) carregador = PartidaDeTimes.carregador(Paths.get("plugins/mage-game-commanderfreeforall.jar"), Paths.get(System.getProperty("mesa.plugin"), "testes/saida/classes-plugin"));
        jogo = PartidaDeTimes.novoPeloCarregador(carregador, "mage.game.MesaCabecasJogo");
        FakeMatch match = new FakeMatch();
        for (int i = 3; i >= 0; i--) {   // senta cada um antes do anterior, como na bancada
            String nome = "Bot" + (char) ('A' + i);
            ComputerPlayer6 b = novos[i] ? new MesaCabecasBot(nome, RangeOfInfluence.ALL, nivel) : new MesaComputerPlayer(nome, RangeOfInfluence.ALL, nivel);
            b.setMaxThinkTimeSecs(segundos);
            p[i] = b;
        }
        this.match = match;
        for (int i = 0; i < 4; i++) { mao.add(new ArrayList<>()); campo.add(new ArrayList<>()); }
    }
    private final FakeMatch match;

    static Card carta(String nome) {
        CardInfo i = CardRepository.instance.findCard(nome);
        if (i == null) throw new IllegalArgumentException("não há " + nome);
        return i.createCard();
    }
    MesaDeBots campo(int quem, String... nomes) { for (String n : nomes) campo.get(quem).add(new PutToBattlefieldInfo(carta(n), false)); return this; }
    MesaDeBots mao(int quem, String... nomes) { for (String n : nomes) mao.get(quem).add(carta(n)); return this; }
    MesaDeBots vidas(int ab, int cd) { vida[0] = ab; vida[1] = cd; return this; }
    /** o baralho de uma partida inteira (sem cena montada) */
    MesaDeBots deck(int quem, Deck d) { decks[quem] = d; return this; }
    private final Deck[] decks = new Deck[4];

    /** joga até a etapa. Com cena montada, cada um começa só com ela e terrenos no grimório. */
    MesaDeBots ate(int turno, PhaseStep etapa) {
        ThreadUtils.ensureRunInGameThread();
        boolean cena = decks[0] == null;
        for (int i = 3; i >= 0; i--) {
            Deck d = cena ? new Deck() : decks[i];
            if (cena) for (int k = 0; k < 60; k++) d.getMaindeckCards().add(carta("Wastes"));
            p[i].setTestMode(cena);   // sem mulligan na cena
            jogo.loadCards(d.getCards(), p[i].getId());
            jogo.loadCards(d.getSideboard(), p[i].getId());
            jogo.addPlayer(p[i], d);
            match.addPlayer(p[i], d);
        }
        GameOptions o = new GameOptions();
        o.testMode = cena;
        o.stopOnTurn = turno;
        o.stopAtStep = etapa;
        jogo.setGameOptions(o);
        jogo.addTableEventListener((mage.game.events.Listener<mage.game.events.TableEvent>) e -> {
            if (e.getMessage() == null) return;
            mensagens.add(e.getMessage().replaceAll("<[^>]+>", ""));
            if (mensagens.size() > 60) mensagens.remove(0);
        });
        if (cena) {
            for (Player x : jogo.getPlayers().values()) x.updateRange(jogo);
            for (int i = 0; i < 4; i++) jogo.cheat(p[i].getId(), new ArrayList<>(), mao.get(i), campo.get(i), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            for (int i = 0; i < 4; i++) if (vida[i / 2] != null) p[i].initLife(vida[i / 2]);
        }
        jogo.start(p[0].getId());
        return this;
    }

    int vidaDe(int quem) { return jogo.getPlayer(p[quem].getId()).getLife(); }
    int quantos(int quem, String nome) {
        int n = 0;
        for (Permanent x : jogo.getBattlefield().getAllActivePermanents(p[quem].getId())) if (x.getName().equals(nome)) n++;
        return n;
    }
    boolean atacando(int quem, String nome) {
        for (Permanent x : jogo.getBattlefield().getAllActivePermanents(p[quem].getId())) if (x.getName().equals(nome) && x.isAttacking()) return true;
        return false;
    }
    int bloqueando(int quem) {
        int n = 0;
        for (Permanent x : jogo.getBattlefield().getAllActivePermanents(p[quem].getId())) if (x.getBlocking() > 0) n++;
        return n;
    }
}
