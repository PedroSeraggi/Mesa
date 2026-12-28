package mesa.testes;

import mage.cards.decks.Deck;
import mage.constants.MultiplayerAttackOption;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.game.FakeMatch;
import mage.game.Game;
import mage.game.GameOptions;
import mage.game.MesaChefeJogo;
import mage.game.MesaTavernaJogo;
import mage.game.PutToBattlefieldInfo;
import mage.game.events.Listener;
import mage.game.events.PlayerQueryEvent;
import mage.game.mulligan.Mulligan;
import mage.game.mulligan.MulliganType;
import mage.game.permanent.Permanent;
import mage.player.ai.MesaComputerPlayer;
import mage.player.human.HumanPlayer;
import mage.players.Player;
import mage.players.net.UserData;
import org.junit.Assert;
import org.junit.Test;

import java.util.*;

/**
 * Bloqueio ilegal com todas as criaturas já bloqueando: o jogo tem que perguntar de novo, e não repetir o aviso para sempre (ver MesaCombate).
 * O defensor é o jogador humano de verdade do XMage: as respostas chegam como chegariam da tela.
 */
public class BloqueioTest {
    private static final int TRAVOU = 25;
    private static final Mulligan SEM_TROCA = MulliganType.GAME_DEFAULT.getMulligan(0);

    /** ataca com tudo no turno 1 */
    static class Atacante extends MesaComputerPlayer {
        Atacante() { super("Chefe", RangeOfInfluence.ALL, 1); }
        Atacante(Atacante a) { super(a); }
        @Override public Atacante copy() { return new Atacante(this); }
        @Override public boolean priority(Game g) { pass(g); return false; }
        @Override public void selectAttackers(Game g, UUID id) {
            for (Permanent p : getAvailableAttackers(g)) for (Player d : g.getPlayers().values()) if (d != this && !d.getId().equals(getId())) declareAttacker(p.getId(), d.getId(), g, false);
        }
    }

    private Game jogo;
    private HumanPlayer eu;
    private final List<String> avisos = new ArrayList<>();
    private final List<String> historico = new ArrayList<>();
    private boolean travou = false;

    private UUID acha(String nome) {
        for (Permanent p : jogo.getBattlefield().getAllActivePermanents()) if (p.getName().equals(nome)) return p.getId();
        throw new IllegalArgumentException("não há " + nome + " na mesa");
    }
    private String quemBloqueia(String atacante) {
        List<String> l = new ArrayList<>();
        for (UUID id : jogo.getCombat().findGroup(acha(atacante)).getBlockers()) l.add(jogo.getPermanent(id).getName());
        Collections.sort(l);
        return l.toString();
    }

    /** roteiro: "Bears>Wurm" bloqueia, "Bears" clica nela (desfaz o bloqueio), "ok" confirma. Para antes do dano. */
    private void joga(Game g, String[] dele, String[] meus, String... roteiro) throws Exception {
        jogo = g;
        eu = new HumanPlayer("Lumi", RangeOfInfluence.ALL, 1);
        eu.setUserData(UserData.getDefaultUserDataView());
        Player ele = new Atacante();
        Deque<String> passos = new ArrayDeque<>(Arrays.asList(roteiro));
        String[] atacante = {null};
        FakeMatch m = new FakeMatch();
        for (Player p : new Player[]{eu, ele}) {
            Deck d = new Deck();
            for (int i = 0; i < 40; i++) d.getCards().add(MesaDeBots.carta("Wastes"));
            p.setTestMode(true);
            g.loadCards(d.getCards(), p.getId());
            g.addPlayer(p, d);
            m.addPlayer(p, d);
        }
        GameOptions o = new GameOptions();
        o.testMode = true; o.stopOnTurn = 1; o.stopAtStep = PhaseStep.FIRST_COMBAT_DAMAGE;
        g.setGameOptions(o);
        g.addPlayerQueryEventListener((Listener<PlayerQueryEvent>) e -> {
            if (!eu.getId().equals(e.getPlayerId())) return;
            String msg = String.valueOf(e.getMessage()).replaceAll("<[^>]+>", "");
            if (e.getQueryType() == PlayerQueryEvent.QueryType.PERSONAL_MESSAGE) {
                avisos.add(msg.replaceAll(" \\[\\w+\\]", ""));   // sem o código que o XMage põe depois do nome
                if (avisos.size() >= TRAVOU) { travou = true; eu.lostForced(g); }   // sem isto o teste não acabaria nunca
                return;
            }
            Runnable r;
            if (msg.startsWith("Select blockers")) {
                String x = passos.isEmpty() ? "ok" : passos.poll();
                if (x.equals("ok")) r = () -> eu.setResponseBoolean(true);
                else { String[] p = x.split(">"); atacante[0] = p.length > 1 ? p[1] : null; UUID id = acha(p[0]); r = () -> eu.setResponseUUID(id); }
            } else if (msg.startsWith("Select attacker to block")) { UUID id = acha(atacante[0]); r = () -> eu.setResponseUUID(id); }
            else r = () -> eu.setResponseBoolean(false);
            new Thread(r, "resposta").start();
        });
        g.addTableEventListener((Listener<mage.game.events.TableEvent>) e -> { if (e.getMessage() != null) historico.add(e.getMessage().replaceAll("<[^>]+>", "")); if (e.getException() != null) historico.add(e.getException().toString()); });
        for (Player p : g.getPlayers().values()) p.updateRange(g);
        for (Player p : new Player[]{eu, ele}) {
            List<PutToBattlefieldInfo> campo = new ArrayList<>();
            for (String n : p == eu ? meus : dele) campo.add(new PutToBattlefieldInfo(MesaDeBots.carta(n), false));
            g.cheat(p.getId(), new ArrayList<>(), new ArrayList<>(), campo, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        }
        Thread t = new Thread(() -> g.start(ele.getId()), "GAME bloqueio");
        t.start();
        t.join(60000);
        Assert.assertFalse("a partida não parou em 60 s; avisos: " + avisos, t.isAlive());
        Assert.assertFalse("travou repetindo: " + (avisos.isEmpty() ? "" : avisos.get(0)), travou);
        Assert.assertTrue("sobrou roteiro: " + passos + "; partida: " + historico, passos.isEmpty());
    }

    private static Game campanha() { return new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, SEM_TROCA, 40, 7); }
    private static final String[] TROMOKRATIS = {"Tromokratis", "Craw Wurm"}, DUAS = {"Grizzly Bears", "Hill Giant"};

    /** a partida em que o jogo travou: uma criatura em cada atacante. Só o bloqueio ilegal é desfeito */
    @Test
    public void tromokratisSoltaSoOBloqueioIlegal() throws Exception {
        joga(campanha(), TROMOKRATIS, DUAS, "Grizzly Bears>Craw Wurm", "Hill Giant>Tromokratis", "ok", "ok");
        Assert.assertEquals("[Tromokratis can't be blocked this way.]", avisos.toString());
        Assert.assertEquals("[Grizzly Bears]", quemBloqueia("Craw Wurm"));
        Assert.assertEquals("[]", quemBloqueia("Tromokratis"));
    }
    @Test
    public void depoisDoAvisoDaParaBloquearComTodas() throws Exception {
        joga(campanha(), TROMOKRATIS, DUAS, "Grizzly Bears>Craw Wurm", "Hill Giant>Tromokratis", "ok", "Grizzly Bears", "Grizzly Bears>Tromokratis", "Hill Giant>Tromokratis", "ok");
        Assert.assertEquals(1, avisos.size());
        Assert.assertEquals("[Grizzly Bears, Hill Giant]", quemBloqueia("Tromokratis"));
    }
    /** sobrando criatura livre o XMage já perguntava de novo: nada é desfeito, basta completar */
    @Test
    public void comCriaturaLivreOBloqueioFica() throws Exception {
        joga(campanha(), TROMOKRATIS, DUAS, "Hill Giant>Tromokratis", "ok", "Grizzly Bears>Tromokratis", "ok");
        Assert.assertEquals(1, avisos.size());
        Assert.assertEquals("[Grizzly Bears, Hill Giant]", quemBloqueia("Tromokratis"));
    }
    @Test
    public void naoPodeBloquearSozinha() throws Exception {
        joga(campanha(), new String[]{"Craw Wurm"}, new String[]{"Mogg Flunkies"}, "Mogg Flunkies>Craw Wurm", "ok", "ok");
        Assert.assertEquals("[Mogg Flunkies can't block this way.]", avisos.toString());
        Assert.assertEquals("[]", quemBloqueia("Craw Wurm"));
    }
    /** a Bears é obrigada a bloquear o Taunting Elf, e foi posta em outro */
    @Test
    public void obrigadaABloquearOutra() throws Exception {
        joga(campanha(), new String[]{"Taunting Elf", "Craw Wurm", "Wind Drake"}, new String[]{"Grizzly Bears", "Cloud Sprite"},
                "Grizzly Bears", "Grizzly Bears>Craw Wurm", "Cloud Sprite>Wind Drake", "ok", "Grizzly Bears>Taunting Elf", "ok");
        Assert.assertEquals(avisos.toString(), 1, avisos.size());
        Assert.assertEquals("[Grizzly Bears]", quemBloqueia("Taunting Elf"));
        Assert.assertEquals("[Cloud Sprite]", quemBloqueia("Wind Drake"));
    }
    @Test
    public void bloqueioLegalNaoMuda() throws Exception {
        joga(campanha(), new String[]{"Craw Wurm"}, DUAS, "Grizzly Bears>Craw Wurm", "Hill Giant>Craw Wurm", "ok");
        Assert.assertEquals("[]", avisos.toString());
        Assert.assertEquals("[Grizzly Bears, Hill Giant]", quemBloqueia("Craw Wurm"));
    }
    @Test
    public void tavernaTambem() throws Exception {
        joga(new MesaTavernaJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, SEM_TROCA, 40, 7, ""), TROMOKRATIS, DUAS, "Grizzly Bears>Craw Wurm", "Hill Giant>Tromokratis", "ok", "ok");
        Assert.assertEquals("[]", quemBloqueia("Tromokratis"));
    }
}
