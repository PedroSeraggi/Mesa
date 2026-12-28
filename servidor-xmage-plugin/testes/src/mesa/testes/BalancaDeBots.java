package mesa.testes;

import mage.cards.decks.Deck;
import mage.cards.decks.DeckCardLists;
import mage.cards.decks.importer.DeckImporter;
import mage.constants.MultiplayerAttackOption;
import mage.constants.RangeOfInfluence;
import mage.game.FakeMatch;
import mage.game.GameOptions;
import mage.game.MesaChefeJogo;
import mage.game.events.TableEvent;
import mage.game.mulligan.MulliganType;
import mage.player.ai.MesaComputerPlayer;
import mage.players.Player;
import mage.util.RandomUtil;
import mage.util.ThreadUtils;

import java.util.*;

/**
 * Mundo 2, batalha 3 (A Balança) jogada por dois bots, partidas inteiras: conta cartas de prêmio, viradas de mesa e o turno da primeira.
 * Uso: BalancaDeBots deckDoChefe deckDoJogador partidas segundosPorDecisao semente [log]
 */
public class BalancaDeBots {
    public static void main(String[] a) throws Exception {
        int n = Integer.parseInt(a[2]), seg = Integer.parseInt(a[3]); long semente = Long.parseLong(a[4]); boolean ver = a.length > 5;
        Thread t = new Thread(() -> { try { for (int i = 0; i < n; i++) uma(a[0], a[1], seg, semente + i, ver); } catch (Throwable e) { e.printStackTrace(System.out); } }, "GAME bancada");
        t.start(); t.join(); System.exit(0);
    }

    static Deck deck(String arq) throws Exception {
        StringBuilder er = new StringBuilder();
        DeckCardLists l = DeckImporter.importDeckFromFile(arq, er, false);
        if (er.length() > 0) System.out.println("deck " + arq + ": " + er);
        return Deck.load(l, true, false);
    }

    static void uma(String chefe, String jogador, int seg, long semente, boolean ver) throws Exception {
        RandomUtil.setSeed(semente);
        MesaChefeJogo g = new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 40, 7);
        FakeMatch match = new FakeMatch();
        MesaComputerPlayer eu = new MesaComputerPlayer("Jogador", RangeOfInfluence.ALL, 6), b = new MesaComputerPlayer("A Balanca", RangeOfInfluence.ALL, 6);
        eu.setMaxThinkTimeSecs(seg); b.setMaxThinkTimeSecs(seg);
        String[] decks = {jogador, chefe}; Player[] ps = {eu, b};
        for (int i = 0; i < 2; i++) {
            Deck d = deck(decks[i]);
            g.loadCards(d.getCards(), ps[i].getId()); g.loadCards(d.getSideboard(), ps[i].getId());
            g.addPlayer(ps[i], d); match.addPlayer(ps[i], d);
        }
        GameOptions o = new GameOptions(); o.stopOnTurn = 44; g.setGameOptions(o);
        g.addTableEventListener((mage.game.events.Listener<TableEvent>) e -> {
            if (e.getMessage() == null) return;
            String m = e.getMessage().replaceAll("<[^>]+>", "");
            if (ver && !m.contains("passes priority")) System.out.println("   " + m);
        });
        long t0 = System.currentTimeMillis();
        g.start(eu.getId());
        System.out.printf(Locale.ROOT, "JOGO %d | %s | turno %d | vida %d x %d | premios eu %d chefe %d | viradas eu %d chefe %d | primeiro premio %d, primeira virada %d | %.0fs%n", semente,
                eu.hasLost() ? "chefe venceu" : b.hasLost() ? "jogador venceu" : "sem fim", g.getTurnNum(), eu.getLife(), b.getLife(), v(g, "premios", eu), v(g, "premios", b),
                v(g, "viradas", eu), v(g, "viradas", b), prim(g, "premios", eu, b), prim(g, "viradas", eu, b), (System.currentTimeMillis() - t0) / 1000.0);
    }
    static int v(MesaChefeJogo g, String k, Player p) { Integer n = (Integer) g.getState().getValue("balanca:" + k + ":" + p.getId()); return n == null ? 0 : n; }
    static int prim(MesaChefeJogo g, String k, Player a, Player b) {
        Integer x = (Integer) g.getState().getValue("balanca:" + k + ":" + a.getId() + ":1"), y = (Integer) g.getState().getValue("balanca:" + k + ":" + b.getId() + ":1");
        return x == null ? y == null ? 0 : y : y == null ? x : Math.min(x, y);
    }
}
