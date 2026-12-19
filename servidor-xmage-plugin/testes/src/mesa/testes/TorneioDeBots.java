package mesa.testes;

import mage.cards.decks.Deck;
import mage.cards.decks.DeckCardLists;
import mage.cards.decks.importer.DeckImporter;
import mage.constants.PhaseStep;
import org.mage.test.serverside.base.MageTestPlayerBase;

import java.io.File;
import java.util.*;

/**
 * Partidas inteiras de quatro bots: a dupla nova contra a dupla de sempre, revezando quem começa. Não é um teste; é para medir.
 * Argumentos: partidas, segundos por decisão, semente, limite de turnos, "novos" (os quatro novos) ou "misto", e os decks (.dck).
 */
public class TorneioDeBots {
    public static void main(String[] a) throws Exception {
        MageTestPlayerBase.init();
        int partidas = Integer.parseInt(a[0]), segundos = Integer.parseInt(a[1]), limite = Integer.parseInt(a[3]);
        Random r = new Random(Long.parseLong(a[2]));
        boolean misto = a[4].equals("misto");
        List<String> decks = Arrays.asList(a).subList(5, a.length);
        int novos = 0, antigos = 0, abertas = 0;
        String d1 = null, d2 = null;
        for (int i = 0; i < partidas; i++) {
            boolean novoPrimeiro = i % 2 == 0;
            MesaDeBots m = misto ? new MesaDeBots(4, segundos, novoPrimeiro, novoPrimeiro, !novoPrimeiro, !novoPrimeiro) : new MesaDeBots(4, segundos, true, true, true, true);
            // os mesmos dois decks nos dois times, para a diferença ser de quem joga
            if (i % 2 == 0) { d1 = decks.get(r.nextInt(decks.size())); d2 = decks.get(r.nextInt(decks.size())); }   // e a revanche com os mesmos, trocando quem começa
            long t = System.currentTimeMillis();
            String fim;
            try {
                for (int k = 0; k < 4; k++) m.deck(k, Deck.load(DeckImporter.importDeckFromFile(k % 2 == 0 ? d1 : d2, false), true, false));
                m.ate(limite, PhaseStep.UPKEEP);
                boolean ab = m.p[0].hasWon() || m.p[1].hasWon(), cd = m.p[2].hasWon() || m.p[3].hasWon();
                if (ab == cd) {
                    abertas++;
                    fim = "aberta";
                    for (mage.players.Player x : m.jogo.getPlayers().values()) System.out.println("[torneio]   " + x.getName() + " venceu " + x.hasWon() + " perdeu " + x.hasLost() + " saiu " + x.hasLeft() + " veneno " + x.getCountersCount(mage.counters.CounterType.POISON) + " grimorio " + x.getLibrary().size());
                    System.out.println("[torneio]   acabou " + m.jogo.hasEnded() + " pausada " + m.jogo.isPaused() + " interrompida " + Thread.currentThread().isInterrupted());
                    for (String s : m.mensagens) System.out.println("[torneio]   | " + s);
                }
                else if (ab == novoPrimeiro) { novos++; fim = "NOVOS"; }
                else { antigos++; fim = "antigos"; }
            } catch (Throwable e) { fim = "ERRO " + e; e.printStackTrace(System.out); }
            System.out.println("[torneio] " + fim + " turno " + m.jogo.getTurnNum() + " vidas " + m.vidaDe(0) + "x" + m.vidaDe(2) + (novoPrimeiro ? " (novos primeiro)" : " (antigos primeiro)")
                    + " " + (System.currentTimeMillis() - t) / 1000 + "s " + new File(d1).getName() + " + " + new File(d2).getName());
        }
        System.out.println("[torneio] TOTAL novos " + novos + " antigos " + antigos + " abertas " + abertas);
        System.exit(0);
    }
}
