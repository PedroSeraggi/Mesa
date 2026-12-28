package mesa.testes;

import mage.cards.Card;
import mage.cards.decks.Deck;
import mage.cards.repository.CardRepository;
import mage.constants.MultiplayerAttackOption;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.game.*;
import mage.game.events.TableEvent;
import mage.game.mulligan.MulliganType;
import mage.player.ai.MesaComputerPlayer;
import mage.players.Player;

import java.util.*;

/**
 * O bot com "sempre que você conjurar uma mágica" em jogo tem que continuar jogando a mão. Antes, olhando só 3 jogadas à frente, ele dava a nota
 * com a mágica ainda na pilha e parava de jogar. Rode com pouca memória (-Xmx1400m), que é quando o bot olha menos jogadas. Uso: PilhaDoBot
 */
public class PilhaDoBot {
    public static void main(String[] a) throws Exception {
        boolean[] ok = {false};
        Thread t = new Thread(() -> { try { ok[0] = joga("Arixmethes, Slumbering Isle", "Shoal Kraken", "Tolarian Kraken", "Kiora's Dambreaker"); } catch (Throwable e) { e.printStackTrace(System.out); } }, "GAME pilha");
        t.start(); t.join();
        System.out.println(ok[0] ? "OK: o bot jogou a mão toda" : "FALHOU: sobrou carta na mão");
        System.exit(ok[0] ? 0 : 1);
    }

    static Card carta(String n) { return CardRepository.instance.findCard(n).createCard(); }
    static List<Card> cartas(int n, String nome) { List<Card> l = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(carta(nome)); return l; }

    static boolean joga(String... mao) throws Exception {
        MesaChefeJogo g = new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 40, 7);
        FakeMatch m = new FakeMatch();
        MesaComputerPlayer bot = new MesaComputerPlayer("Bot", RangeOfInfluence.ALL, 6), outro = new MesaComputerPlayer("Outro", RangeOfInfluence.ALL, 6);
        bot.setMaxThinkTimeSecs(4); outro.setMaxThinkTimeSecs(2);
        for (Player p : new Player[]{outro, bot}) {
            p.setTestMode(true);
            Deck d = new Deck(); d.getMaindeckCards().addAll(cartas(40, "Forest"));
            g.loadCards(d.getCards(), p.getId()); g.addPlayer(p, d); m.addPlayer(p, d);
        }
        GameOptions o = new GameOptions(); o.testMode = true; o.stopOnTurn = 10; o.stopAtStep = PhaseStep.END_TURN; g.setGameOptions(o);
        g.addTableEventListener((mage.game.events.Listener<TableEvent>) e -> { if (e.getMessage() != null && e.getMessage().contains(" casts ")) System.out.println("T" + g.getTurnNum() + " " + e.getMessage().replaceAll("<[^>]+>", "")); });
        List<Card> h = new ArrayList<>(); for (String n : mao) h.add(carta(n));
        List<PutToBattlefieldInfo> campo = new ArrayList<>(); for (String n : new String[]{"Island", "Island", "Forest"}) campo.add(new PutToBattlefieldInfo(carta(n), false));
        for (Player p : g.getPlayers().values()) p.updateRange(g);
        g.cheat(bot.getId(), cartas(40, "Forest"), h, campo, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        g.cheat(outro.getId(), cartas(40, "Forest"), new ArrayList<>(), new ArrayList<>(Collections.singletonList(new PutToBattlefieldInfo(carta("Grizzly Bears"), false))), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        g.start(bot.getId());
        return bot.getHand().getCards(g).stream().allMatch(c -> c.isLand(g));
    }
}
