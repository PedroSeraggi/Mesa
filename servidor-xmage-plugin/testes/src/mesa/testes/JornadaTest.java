package mesa.testes;

import mage.cards.decks.*;
import mage.cards.repository.CardInfo;
import mage.cards.repository.CardRepository;
import mage.constants.RangeOfInfluence;
import mage.game.*;
import mage.game.events.TableEvent;
import mage.game.mulligan.MulliganType;
import mage.game.permanent.Permanent;
import mage.player.ai.MesaComputerPlayer;
import mage.players.Player;
import org.junit.Assert;
import org.junit.Test;

import java.util.*;

/** A Jornada: o jogador é um bot que segue um roteiro de joias (nome da joia, nome do alvo) na primeira chance de cada uma. */
public class JornadaTest {
    static class Roteiro extends MesaComputerPlayer {
        final Deque<String[]> joias = new ArrayDeque<>(); final List<String> foto = new ArrayList<>(); boolean atacar = false, bloquear = false;
        Roteiro() { super("Jogador", RangeOfInfluence.ALL, 1); }
        Roteiro(Roteiro r) { super(r); joias.addAll(r.joias); atacar = r.atacar; bloquear = r.bloquear; }
        @Override public Roteiro copy() { return new Roteiro(this); }
        @Override public void selectAttackers(Game g, UUID id) { if (atacar) super.selectAttackers(g, id); }
        @Override public void selectBlockers(mage.abilities.Ability s, Game g, UUID id) { if (bloquear && !g.getCombat().getAttackers().isEmpty()) for (Permanent p : g.getBattlefield().getAllActivePermanents(getId())) if (p.isCreature(g)) declareBlocker(id, p.getId(), g.getCombat().getAttackers().iterator().next(), g); }
        @Override public boolean priority(Game g) {
            if (!g.isSimulation() && !joias.isEmpty()) {
                String[] j = joias.poll();
                for (mage.abilities.ActivatedAbility a : getPlayable(g, true)) {
                    Permanent f = g.getPermanent(a.getSourceId()); if (f == null || !f.getName().equals("Joia: " + j[0])) continue;
                    for (Permanent p : g.getBattlefield().getAllActivePermanents()) if (p.getName().equals(j[1]) && a.getTargets().get(0).canTarget(getId(), p.getId(), a, g)) {
                        mage.abilities.ActivatedAbility c = (mage.abilities.ActivatedAbility) a.copy(); c.getTargets().get(0).add(p.getId(), g);
                        boolean ok = activateAbility(c, g); g.applyEffects(); foto.add(j[0] + "=" + ok + ":" + retrato(g, j[1])); return true;
                    }
                }
                foto.add(j[0] + "=sem alvo"); return true;
            }
            pass(g); return false;
        }
    }
    static String retrato(Game g, String nome) { for (Permanent p : g.getBattlefield().getAllActivePermanents()) if (p.getName().equals(nome)) return p.getPower().getValue() + "/" + p.getToughness().getValue() + " dano " + p.getDamage() + (p.isTapped() ? " virada" : ""); return "fora"; }
    static CardInfo carta(String n) { return CardRepository.instance.findPreferredCoreExpansionCard(n); }
    static String k(String n) { CardInfo c = carta(n); return c.getSetCode() + ":" + c.getCardNumber(); }
    final List<String> log = new ArrayList<>(); MesaJornadaJogo g; Roteiro eu; MesaComputerPlayer ele;

    void joga(String vidas, String[] time, String[] inimigos, String[] fila, String joias, int turno, String[]... roteiro) throws Exception {
        StringJoiner t = new StringJoiner(","), e = new StringJoiner(","), f = new StringJoiner(",");
        for (String s : time) t.add(k(s.split("/")[0]) + s.substring(s.indexOf('/'))); for (String s : inimigos) e.add(k(s)); for (String s : fila) f.add(k(s));
        g = new MesaJornadaJogo("Jornada|" + vidas + "|t=" + t + "|e=" + e + "|f=" + f + "|j=" + joias, MulliganType.GAME_DEFAULT.getMulligan(0));
        eu = eu == null ? new Roteiro() : eu; ele = new MesaComputerPlayer("Bando", RangeOfInfluence.ALL, 1); eu.joias.addAll(Arrays.asList(roteiro)); FakeMatch m = new FakeMatch();
        List<String> dele = new ArrayList<>(Arrays.asList(inimigos)); dele.addAll(Arrays.asList(fila)); List<String> meus = new ArrayList<>(); for (String s : time) meus.add(s.split("/")[0]);
        for (Player p : new Player[]{eu, ele}) { DeckCardLists d = new DeckCardLists(); List<DeckCardInfo> x = new ArrayList<>(); for (String s : p == eu ? meus : dele) { CardInfo c = carta(s); x.add(new DeckCardInfo(c.getName(), c.getCardNumber(), c.getSetCode())); } d.setCards(x); Deck dk = Deck.load(d, true, false); g.loadCards(dk.getCards(), p.getId()); g.addPlayer(p, dk); m.addPlayer(p, dk); }
        GameOptions o = new GameOptions(); o.stopOnTurn = turno; o.stopAtStep = mage.constants.PhaseStep.UPKEEP; g.setGameOptions(o);
        g.addTableEventListener((mage.game.events.Listener<TableEvent>) x -> { if (x.getMessage() != null) log.add(x.getMessage().replaceAll("<[^>]+>", "")); });
        Thread th = new Thread(() -> g.start(eu.getId()), "GAME jornada"); th.start(); th.join(60000);
    }
    boolean disse(String s) { for (String l : log) if (l.contains(s)) return true; return false; }

    @Test public void comecaSemMaoEComVidaCerta() throws Exception {
        joga("v=17|i=10", new String[]{"Grizzly Bears/0/0", "Hill Giant/0/1"}, new String[]{"Goblin Piker"}, new String[]{}, "rubi,perola", 2);
        Assert.assertEquals(17, eu.getLife()); Assert.assertEquals(10, ele.getLife()); Assert.assertEquals(0, eu.getHand().size()); Assert.assertFalse(eu.hasLost());
        Assert.assertEquals("3/3 dano 1", retrato(g, "Hill Giant")); Assert.assertEquals("2/2 dano 0", retrato(g, "Grizzly Bears"));
    }
    @Test public void oRubiMataEAsOutrasFicamNoSaquinho() throws Exception {
        joga("v=20|i=10", new String[]{"Grizzly Bears/0/0"}, new String[]{"Hill Giant"}, new String[]{}, "rubi,perola", 2, new String[]{"Rubi", "Hill Giant"});
        Assert.assertEquals("[Rubi=true:3/3 dano 3]", eu.foto.toString()); Assert.assertEquals("fora", retrato(g, "Hill Giant")); Assert.assertEquals("fora", retrato(g, "Joia: Rubi")); Assert.assertNotEquals("fora", retrato(g, "Joia: Pérola"));
    }
    @Test public void aEsmeraldaFicaAteOFimDaLuta() throws Exception {
        joga("v=20|i=10", new String[]{"Grizzly Bears/0/0"}, new String[]{"Wall of Wood"}, new String[]{}, "esmeralda", 4, new String[]{"Esmeralda", "Grizzly Bears"});
        Assert.assertEquals("4/4 dano 0", retrato(g, "Grizzly Bears"));
    }
    @Test public void aPerolaCuraMetade() throws Exception {
        joga("v=20|i=10", new String[]{"Hill Giant/0/1", "Craw Wurm/0/1"}, new String[]{"Wall of Wood"}, new String[]{}, "perola,perola", 2, new String[]{"Pérola", "Craw Wurm"});
        Assert.assertEquals("6/4 dano 0", retrato(g, "Craw Wurm")); Assert.assertEquals("3/3 dano 1", retrato(g, "Hill Giant"));
    }
    @Test public void aSafiraPrendeUmaInimiga() throws Exception {
        joga("v=20|i=10", new String[]{"Wall of Wood/0/0"}, new String[]{"Hill Giant"}, new String[]{}, "safira", 3, new String[]{"Safira", "Hill Giant"});
        Assert.assertEquals("[Safira=true:3/3 dano 0 virada]", eu.foto.toString()); Assert.assertEquals("não atacou", 20, eu.getLife()); Assert.assertEquals("3/3 dano 0 virada", retrato(g, "Hill Giant"));
    }
    @Test public void oFerimentoNaoSomeNoFimDoTurno() throws Exception {
        joga("v=20|i=10", new String[]{"Wall of Wood/0/0"}, new String[]{"Craw Wurm"}, new String[]{}, "rubi", 4, new String[]{"Rubi", "Craw Wurm"});
        Assert.assertEquals("6/4 dano 3", retrato(g, "Craw Wurm"));
    }
    @Test public void oReforcoChegaENaoAtacaNoMesmoTurno() throws Exception {
        joga("v=20|i=10", new String[]{"Wall of Wood/0/0"}, new String[]{"Wall of Wood"}, new String[]{"Craw Wurm"}, "", 5);
        Assert.assertTrue(disse("Jornada: reforço Craw Wurm")); Assert.assertTrue(disse("Jornada: fila vazia")); Assert.assertEquals(20, eu.getLife());
    }
    @Test public void aArenaFechaEAlguemPerde() throws Exception {
        joga("v=20|i=10", new String[]{"Wall of Wood/0/0"}, new String[]{"Wall of Wood"}, new String[]{}, "", 40);
        Assert.assertTrue(disse("a arena fecha")); Assert.assertTrue(ele.hasLost()); Assert.assertTrue(log.toString(), disse("Jornada: fim venceu=1 vida="));
    }
    @Test public void quemDerrotaGanhaExperiencia() throws Exception {
        eu = new Roteiro(); eu.atacar = true;
        joga("v=20|i=2", new String[]{"Craw Wurm/3/0"}, new String[]{"Raging Goblin"}, new String[]{}, "", 9);
        Assert.assertTrue(log.toString(), disse("Craw Wurm (1) +")); Assert.assertTrue(log.toString(), log.stream().anyMatch(l -> l.matches("Jornada: fim venceu=1 vida=\\d+ time=[4-9]/1")));
    }
    @Test public void timeInteiroNoChaoAcabaALuta() throws Exception {
        eu = new Roteiro(); eu.bloquear = true;
        joga("v=20|i=30", new String[]{"Goblin Piker/0/0"}, new String[]{"Craw Wurm"}, new String[]{}, "", 20);
        Assert.assertTrue(log.toString(), disse("Jogador ficou sem ninguém de pé") && disse("fim venceu=0")); Assert.assertTrue(eu.getLife() > 0);
    }
    @Test public void oInimigoSoCaiQuandoOsReforcosAcabam() throws Exception {
        joga("v=20|i=30", new String[]{"Craw Wurm/0/0"}, new String[]{"Goblin Piker"}, new String[]{"Goblin Piker"}, "rubi", 3, new String[]{"Rubi", "Goblin Piker"});
        Assert.assertFalse(log.toString(), disse("sem ninguém de pé")); Assert.assertFalse(ele.hasLost());
    }
}
