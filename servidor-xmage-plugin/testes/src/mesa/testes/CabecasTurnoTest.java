package mesa.testes;

import mage.constants.*;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.MesaCabecasJogo;
import mage.game.mulligan.MulliganType;
import mage.game.permanent.Permanent;
import org.junit.Assert;
import org.junit.Test;
import org.mage.test.player.TestPlayer;

import java.util.*;

/** Two-Headed Giant, fase 1: o turno é do time. Regras citadas: docs/two-headed-giant/regras.md. */
public class CabecasTurnoTest extends PartidaDeTimes {

    @Override
    protected Game novoJogo() {
        return new MesaCabecasJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 60, 7);
    }

    private void ve(String oque, int turno, PhaseStep etapa, java.util.function.Consumer<Game> f) {
        runCode(oque, turno, etapa, playerA, (info, player, game) -> f.accept(game));
    }

    private static Permanent acha(Game g, TestPlayer dono, String nome) {
        for (Permanent p : g.getBattlefield().getAllActivePermanents(dono.getId())) if (p.getName().equals(nome)) return p;
        throw new AssertionError(dono.getName() + " não tem " + nome);
    }

    /** 805.4 */
    @Test
    public void umTurnoPorTime() {
        List<String> ordem = new ArrayList<>();
        for (int t = 1; t <= 10; t++) ve("turno " + t, t, PhaseStep.PRECOMBAT_MAIN, g -> {
            String s = "";
            for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) if (g.isActivePlayer(p.getId())) s += p.getName().substring(6);
            ordem.add(s);
        });
        setStopAt(10, PhaseStep.END_TURN);
        execute();
        Assert.assertEquals("times ativos", Arrays.asList("AB", "CD", "AB", "CD", "AB", "CD", "AB", "CD", "AB", "CD"), ordem);
    }

    @Test
    public void parceiroNaoEOponente() {
        setStopAt(1, PhaseStep.UPKEEP);
        execute();
        Assert.assertEquals("oponentes de A", new HashSet<>(Arrays.asList(playerC.getId(), playerD.getId())), currentGame.getOpponents(playerA.getId()));
        Assert.assertEquals("oponentes de D", new HashSet<>(Arrays.asList(playerA.getId(), playerB.getId())), currentGame.getOpponents(playerD.getId()));
    }

    /** 805.4c: um terreno para cada um, em todo turno do time */
    @Test
    public void osDoisBaixamTerrenoEConjuramNoMesmoTurno() {
        for (TestPlayer p : Arrays.asList(playerA, playerB)) {
            addCard(Zone.BATTLEFIELD, p, "Forest", 2);
            addCard(Zone.HAND, p, "Grizzly Bears");
            addCard(Zone.HAND, p, "Mountain", 2);
        }
        playLand(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Mountain");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Grizzly Bears");
        waitStackResolved(1, PhaseStep.PRECOMBAT_MAIN, playerB);
        playLand(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Mountain");
        checkPlayableAbility("so um terreno", 1, PhaseStep.PRECOMBAT_MAIN, playerB, "Play Mountain", false);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Grizzly Bears");
        checkPlayableAbility("turno do outro time", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Play Mountain", false);
        playLand(3, PhaseStep.PRECOMBAT_MAIN, playerA, "Mountain");
        playLand(3, PhaseStep.PRECOMBAT_MAIN, playerB, "Mountain");
        setStopAt(3, PhaseStep.BEGIN_COMBAT);
        execute();
        for (TestPlayer p : Arrays.asList(playerA, playerB)) {
            assertPermanentCount(p, "Grizzly Bears", 1);
            assertPermanentCount(p, "Mountain", 2);
        }
    }

    /** 805.4b e 103.8b: cada um compra, mas o time que começa pula a primeira */
    @Test
    public void osDoisCompramEQuemComecaPulaAPrimeira() {
        int[][] mao = new int[4][];
        for (int t = 1; t <= 4; t++) { int i = t - 1; ve("mao " + t, t, PhaseStep.PRECOMBAT_MAIN, g -> mao[i] = new int[]{playerA.getHand().size(), playerB.getHand().size(), playerC.getHand().size(), playerD.getHand().size()}); }
        setStopAt(4, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals("cartas na mao de A, B, C, D por turno", "[[0, 0, 0, 0], [0, 0, 1, 1], [1, 1, 1, 1], [1, 1, 2, 2]]", Arrays.deepToString(mao));
    }

    @Test
    public void osDoisDesviram() {
        addCard(Zone.BATTLEFIELD, playerB, "Forest", 2);
        addCard(Zone.HAND, playerB, "Grizzly Bears");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Grizzly Bears");
        checkPermanentTapped("no turno do outro time", 2, PhaseStep.UPKEEP, playerB, "Forest", true, 2);
        checkPermanentTapped("no turno do time", 3, PhaseStep.UPKEEP, playerB, "Forest", false, 2);
        setStopAt(3, PhaseStep.DRAW);
        execute();
    }

    /** "não desvira na próxima etapa de desvirar do controlador" conta uma vez para a criatura do 2º */
    @Test
    public void naoDesviraNaProximaEtapaValeUmaVez() {
        addCard(Zone.BATTLEFIELD, playerC, "Island", 3);
        addCard(Zone.HAND, playerC, "Crippling Chill");
        addCard(Zone.BATTLEFIELD, playerB, "Silvercoat Lion");
        addCard(Zone.BATTLEFIELD, playerB, "Grizzly Bears", 1, true);
        castSpell(2, PhaseStep.PRECOMBAT_MAIN, playerC, "Crippling Chill", "Silvercoat Lion");
        checkPermanentTapped("preso", 3, PhaseStep.UPKEEP, playerB, "Silvercoat Lion", true, 1);
        checkPermanentTapped("os outros desviram", 3, PhaseStep.UPKEEP, playerB, "Grizzly Bears", false, 1);
        checkPermanentTapped("solto", 5, PhaseStep.UPKEEP, playerB, "Silvercoat Lion", false, 1);
        setStopAt(5, PhaseStep.DRAW);
        execute();
    }

    @Test
    public void enjooAcabaNoProximoTurnoDoTime() {
        addCard(Zone.BATTLEFIELD, playerB, "Forest", 2);
        addCard(Zone.HAND, playerB, "Grizzly Bears");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Grizzly Bears");
        Map<Integer, Boolean> enjoada = new TreeMap<>();
        for (int t = 1; t <= 3; t++) { int n = t; ve("enjoo " + t, t, PhaseStep.POSTCOMBAT_MAIN, g -> enjoada.put(n, acha(g, playerB, "Grizzly Bears").hasSummoningSickness())); }
        setStopAt(3, PhaseStep.END_TURN);
        execute();
        Assert.assertEquals("enjoada por turno", "{1=true, 2=true, 3=false}", enjoada.toString());
    }

    @Test
    public void ateOFimDoTurnoValeOTurnoDoTime() {
        addCard(Zone.BATTLEFIELD, playerA, "Forest");
        addCard(Zone.HAND, playerA, "Giant Growth");
        addCard(Zone.BATTLEFIELD, playerB, "Silvercoat Lion");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Giant Growth", "Silvercoat Lion");
        checkPT("ate o fim do turno do time", 1, PhaseStep.END_TURN, playerB, "Silvercoat Lion", 5, 5);
        checkPT("acabou", 2, PhaseStep.UPKEEP, playerB, "Silvercoat Lion", 2, 2);
        setStopAt(2, PhaseStep.DRAW);
        execute();
    }

    @Test
    public void asDuasMaosDescartamAteSete() {
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC)) addCard(Zone.HAND, p, "Mountain", 9);
        setStopAt(2, PhaseStep.UPKEEP);
        execute();
        assertHandCount(playerA, 7);
        assertHandCount(playerB, 7);
        assertHandCount(playerC, 9);   // ainda não é o fim do turno dele
        assertGraveyardCount(playerB, "Mountain", 2);
    }

    @Test
    public void sagaDosDoisAvanca() {
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC)) addCard(Zone.BATTLEFIELD, p, "History of Benalia");
        int[][] lore = new int[2][];
        for (int t = 1; t <= 2; t++) { int i = t - 1; ve("lore " + t, t, PhaseStep.BEGIN_COMBAT, g -> {
            lore[i] = new int[3]; int k = 0;
            for (TestPlayer p : Arrays.asList(playerA, playerB, playerC)) lore[i][k++] = acha(g, p, "History of Benalia").getCounters(g).getCount(CounterType.LORE);
        }); }
        setStopAt(2, PhaseStep.POSTCOMBAT_MAIN);
        execute();
        Assert.assertEquals("A e B iguais", lore[0][0], lore[0][1]);
        Assert.assertEquals("C ainda nao", lore[0][0] - 1, lore[0][2]);
        Assert.assertEquals("no turno 2 so C avanca", Arrays.toString(new int[]{lore[0][0], lore[0][1], lore[0][2] + 1}), Arrays.toString(lore[1]));
    }

    /** 502.2a: noite vira dia só se UM jogador do time anterior conjurou duas; uma de cada não basta */
    @Test
    public void diaENoiteContamPorTime() {
        addCard(Zone.BATTLEFIELD, playerA, "Brutal Cathar");   // faz ser dia
        addCard(Zone.HAND, playerC, "Memnite");
        addCard(Zone.HAND, playerD, "Memnite");
        addCard(Zone.HAND, playerB, "Memnite", 2);
        addCard(Zone.HAND, playerD, "Ornithopter");
        List<String> tempo = new ArrayList<>();
        for (int t = 1; t <= 6; t++) ve("tempo " + t, t, PhaseStep.UPKEEP, g -> tempo.add(g.checkDayNight(true) ? "dia" : g.checkDayNight(false) ? "noite" : "nada"));
        castSpell(2, PhaseStep.PRECOMBAT_MAIN, playerC, "Memnite", true);
        waitStackResolved(2, PhaseStep.PRECOMBAT_MAIN, playerD);
        castSpell(2, PhaseStep.PRECOMBAT_MAIN, playerD, "Memnite", true);
        castSpell(3, PhaseStep.PRECOMBAT_MAIN, playerB, "Memnite", true);
        castSpell(3, PhaseStep.PRECOMBAT_MAIN, playerB, "Memnite", true);
        castSpell(4, PhaseStep.PRECOMBAT_MAIN, playerD, "Ornithopter", true);   // só o 2º do time conjurou: continua dia
        setStopAt(6, PhaseStep.DRAW);
        execute();
        Assert.assertEquals("tempo por turno", Arrays.asList("dia", "noite", "noite", "dia", "dia", "noite"), tempo);
    }

    /** voltar ao começo do turno devolve o estado dos dois, e o 2º joga de novo */
    @Test
    public void voltarOTurnoDevolveOTurnoDoTime() {
        addCard(Zone.BATTLEFIELD, playerB, "Forest", 2);
        addCard(Zone.HAND, playerB, "Grizzly Bears");
        addCard(Zone.HAND, playerB, "Mountain");
        playLand(3, PhaseStep.PRECOMBAT_MAIN, playerB, "Mountain");
        castSpell(3, PhaseStep.PRECOMBAT_MAIN, playerB, "Grizzly Bears");
        checkPermanentCount("conjurou", 3, PhaseStep.POSTCOMBAT_MAIN, playerB, "Grizzly Bears", 1);
        rollbackTurns(3, PhaseStep.END_TURN, playerA, 0);
        rollbackAfterActionsStart();
        checkPermanentCount("voltou para a mao", 3, PhaseStep.UPKEEP, playerB, "Grizzly Bears", 0);
        playLand(3, PhaseStep.PRECOMBAT_MAIN, playerB, "Mountain");
        castSpell(3, PhaseStep.POSTCOMBAT_MAIN, playerB, "Grizzly Bears");
        rollbackAfterActionsEnd();
        List<String> ativo = new ArrayList<>();
        ve("segue a ordem", 4, PhaseStep.UPKEEP, g -> ativo.add(g.getPlayer(g.getActivePlayerId()).getName()));
        setStopAt(4, PhaseStep.PRECOMBAT_MAIN);
        execute();
        Assert.assertEquals(Collections.singletonList("PlayerC"), ativo);
        assertPermanentCount(playerB, "Grizzly Bears", 1);
        assertPermanentCount(playerB, "Mountain", 1);
        assertHandCount(playerB, 1);   // a compra do turno 3, uma vez só
    }

    @Test
    public void criaturaDoSegundoEntraESaiDeFase() {
        addCard(Zone.BATTLEFIELD, playerB, "Breezekeeper");   // fase (phasing)
        Map<Integer, Integer> emJogo = new TreeMap<>();
        for (int t = 1; t <= 5; t++) { int n = t; ve("fase " + t, t, PhaseStep.UPKEEP, g -> emJogo.put(n, g.getBattlefield().getAllActivePermanents(playerB.getId()).size())); }
        setStopAt(5, PhaseStep.DRAW);
        execute();
        Assert.assertEquals("em jogo por turno", "{1=0, 2=0, 3=1, 4=1, 5=0}", emJogo.toString());
    }

    /** o efeito é do 2º do time: acaba no próximo turno do time, e não no seguinte nem nunca */
    @Test
    public void ateOSeuProximoTurnoValeParaOSegundo() {
        addCard(Zone.BATTLEFIELD, playerB, "Jace, Architect of Thought");   // +1: ate o seu proximo turno, quem atacar leva -1/-0
        addCard(Zone.BATTLEFIELD, playerC, "Silvercoat Lion");
        activateAbility(1, PhaseStep.PRECOMBAT_MAIN, playerB, "+1:");
        attack(2, playerC, "Silvercoat Lion", playerA);
        checkLife("com o efeito", 2, PhaseStep.POSTCOMBAT_MAIN, playerA, 59);
        attack(4, playerC, "Silvercoat Lion", playerA);
        checkLife("sem o efeito", 4, PhaseStep.POSTCOMBAT_MAIN, playerA, 57);
        setStopAt(4, PhaseStep.END_TURN);
        execute();
    }

    /** o servidor só aceita a resposta de quem tem a prioridade: no descarte, tem de ser quem descarta */
    @Test
    public void quemDescartaEQuemResponde() {
        addCard(Zone.HAND, playerA, "Mountain", 8);
        addCard(Zone.HAND, playerB, "Mountain", 8);
        setStopAt(2, PhaseStep.UPKEEP);
        execute();
        Assert.assertEquals("PlayerA", ((JogadorDeTeste) playerA).prioridadeNoDescarte);
        Assert.assertEquals("PlayerB", ((JogadorDeTeste) playerB).prioridadeNoDescarte);
    }
}
