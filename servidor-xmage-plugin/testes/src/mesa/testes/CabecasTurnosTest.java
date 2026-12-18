package mesa.testes;

import mage.constants.*;
import org.junit.Assert;
import org.junit.Test;
import org.mage.test.player.TestPlayer;

import java.util.*;

/** Two-Headed Giant, fase 5: o que mexe no turno (805.8) e quem sai, cai ou volta. */
public class CabecasTurnosTest extends PartidaDeCabecas {

    private final List<String> times = new ArrayList<>();

    /** anota o time ativo em cada turno, na etapa pedida */
    private void anota(int ate, PhaseStep etapa) {
        for (int t = 1; t <= ate; t++) ve("turno " + t, t, etapa, g -> {
            String s = "";
            for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) if (g.isActivePlayer(p.getId())) s += p.getName().charAt(6);
            times.add(s);
        });
    }

    private void terras(TestPlayer p, String nome, int n) { addCard(Zone.BATTLEFIELD, p, nome, n); }

    private void conjura(int turno, TestPlayer p, String nome) {
        addCard(Zone.HAND, p, nome);
        castSpell(turno, PhaseStep.PRECOMBAT_MAIN, p, nome);
    }

    // ---------- turno, fase e etapa a mais ou a menos ----------
    @Test
    public void turnoExtraDoSegundoEDoTime() {
        terras(playerB, "Island", 2);
        conjura(1, playerB, "Time Walk");
        addCard(Zone.HAND, playerA, "Mountain");
        playLand(2, PhaseStep.PRECOMBAT_MAIN, playerA, "Mountain");
        anota(4, PhaseStep.END_TURN);
        setStopAt(5, PhaseStep.UPKEEP);
        execute();
        Assert.assertEquals(Arrays.asList("AB", "AB", "CD", "AB"), times);
        assertHandCount(playerA, 2);   // compras dos turnos 2 e 4
        assertHandCount(playerB, 2);
    }

    @Test
    public void pularOTurnoDoSegundoPulaODoTime() {
        terras(playerB, "Island", 3);
        conjura(1, playerB, "Meditate");   // compra quatro e pula o proximo turno
        anota(1, PhaseStep.END_TURN);
        ve("turno 2", 2, PhaseStep.END_TURN, g -> times.add(g.isActivePlayer(playerC.getId()) ? "CD" : "AB"));
        ve("o seguinte", 3, PhaseStep.UPKEEP, g -> times.add(g.isActivePlayer(playerC.getId()) ? "CD" : "AB"));
        setStopAt(3, PhaseStep.DRAW);
        execute();
        Assert.assertEquals(Arrays.asList("AB", "CD", "CD"), times);
    }

    /** "cada oponente pula a próxima etapa de desvirar": um efeito só, o time pula uma */
    @Test
    public void umEfeitoNosDoisPulaUmaVez() {
        terras(playerA, "Island", 7);
        addCard(Zone.HAND, playerA, "Brine Elemental");   // ao virar para cima, cada oponente pula a proxima etapa de desvirar
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Brine Elemental using Morph");
        addCard(Zone.BATTLEFIELD, playerC, "Silvercoat Lion");
        addCard(Zone.BATTLEFIELD, playerD, "Grizzly Bears");
        attack(2, playerC, "Silvercoat Lion", playerA);
        attack(2, playerD, "Grizzly Bears", playerA);
        activateAbility(3, PhaseStep.PRECOMBAT_MAIN, playerA, "{5}{U}{U}: Turn this face-down permanent face up.");
        for (TestPlayer p : Arrays.asList(playerC, playerD)) {
            String n = p == playerC ? "Silvercoat Lion" : "Grizzly Bears";
            checkPermanentTapped("pulou", 4, PhaseStep.UPKEEP, p, n, true, 1);
            checkPermanentTapped("so uma vez", 6, PhaseStep.UPKEEP, p, n, false, 1);
        }
        setStopAt(6, PhaseStep.DRAW);
        execute();
    }

    /** 805.8: "pule sua etapa de compra" vale para o time inteiro */
    @Test
    public void pularAEtapaDeUmPulaADoTime() {
        addCard(Zone.BATTLEFIELD, playerB, "Necropotence");
        setStopAt(3, PhaseStep.PRECOMBAT_MAIN);
        execute();
        assertHandCount(playerA, 0);
        assertHandCount(playerB, 0);
        assertHandCount(playerC, 1);
    }

    @Test
    public void combateExtraDoSegundoEDosDois() {
        terras(playerB, "Mountain", 4);
        addCard(Zone.BATTLEFIELD, playerA, "Silvercoat Lion");
        addCard(Zone.BATTLEFIELD, playerB, "Grizzly Bears");
        attack(1, playerA, "Silvercoat Lion", playerC);
        attack(1, playerB, "Grizzly Bears", playerC);
        addCard(Zone.HAND, playerB, "Relentless Assault");   // desvira quem atacou, e outro combate depois desta fase
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerB, "Relentless Assault");
        attack(1, playerA, "Silvercoat Lion", playerC);
        attack(1, playerB, "Grizzly Bears", playerC);
        setStopAt(2, PhaseStep.UPKEEP);
        execute();
        vidas(60, 52);
    }

    @Test
    public void acabarOTurnoAcabaODoTime() {
        terras(playerC, "Island", 6);
        addCard(Zone.HAND, playerC, "Time Stop");
        for (TestPlayer p : Arrays.asList(playerA, playerB)) addCard(Zone.HAND, p, "Mountain", 8);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerC, "Time Stop");
        anota(1, PhaseStep.UPKEEP);
        ve("depois", 2, PhaseStep.UPKEEP, g -> times.add(g.isActivePlayer(playerD.getId()) ? "CD" : "AB"));
        setStopAt(2, PhaseStep.DRAW);
        execute();
        Assert.assertEquals(Arrays.asList("AB", "CD"), times);
        assertHandCount(playerA, 7);
        assertHandCount(playerB, 7);
    }

    /** 805.8: controlar um jogador é controlar o time */
    @Test
    public void controlarUmControlaOTime() {
        addCard(Zone.BATTLEFIELD, playerA, "Mindslaver");
        terras(playerA, "Island", 4);
        activateAbility(1, PhaseStep.PRECOMBAT_MAIN, playerA, "{4}, {T}, Sacrifice", playerD);
        List<String> quem = new ArrayList<>();
        setStrictChooseMode(true);   // senão a bancada trata o A como bot, e bot não controla ninguém
        for (int t = 2; t <= 4; t += 2) runCode("controle " + t, t, PhaseStep.UPKEEP, playerA, (info, player, g) -> quem.add(
                g.getPlayer(playerC.getTurnControlledBy()).getName().charAt(6) + "" + g.getPlayer(playerD.getTurnControlledBy()).getName().charAt(6)));
        setStopAt(4, PhaseStep.DRAW);
        execute();
        Assert.assertEquals("quem controla C e D nos turnos 2 e 4", Arrays.asList("AA", "CD"), quem);
    }

    @Test
    public void monarcaDoSegundoCompraNaEtapaFinal() {
        addCard(Zone.BATTLEFIELD, playerB, "Plains", 4);
        ve("coroa", 1, PhaseStep.PRECOMBAT_MAIN, g -> {
            mage.abilities.Ability fonte = new mage.abilities.common.PassAbility();
            fonte.setControllerId(playerB.getId());
            g.setMonarchId(fonte, playerB.getId());
        });
        setStopAt(2, PhaseStep.UPKEEP);
        execute();
        assertHandCount(playerA, 0);
        assertHandCount(playerB, 1);
    }

    // ---------- sair, cair e voltar ----------
    /** o 1º cai de vez no próprio turno: o 2º termina o turno e joga os seguintes */
    @Test
    public void quemSaiNoMeioDoTurnoDeixaOTurnoAoParceiro() {
        ve("cai", 1, PhaseStep.UPKEEP, g -> playerA.quit(g));
        terras(playerB, "Forest", 2);
        addCard(Zone.HAND, playerB, "Grizzly Bears");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Grizzly Bears");
        attack(3, playerB, "Grizzly Bears", playerC);
        setStopAt(3, PhaseStep.POSTCOMBAT_MAIN);
        execute();
        segueAberta();
        assertLife(playerB, 60);
        assertLife(playerC, 58);
        assertHandCount(playerB, 1);
    }

    /** como o botão de desistir da Mesa faz no servidor: pede para sair, e em seguida sai da partida */
    @Test
    public void botaoDeDesistirDerrubaOTime() {
        ve("desiste", 1, PhaseStep.PRECOMBAT_MAIN, g -> { g.setConcedingPlayer(playerC.getId()); playerC.quit(g); });
        setStopAt(3, PhaseStep.UPKEEP);
        execute();
        venceu(playerA, playerB, playerC, playerD);
    }

    /** quem cai no próprio turno não dá ao parceiro um turno a mais */
    @Test
    public void sairNoProprioTurnoNaoDaTurnoAMais() {
        ve("cai", 1, PhaseStep.PRECOMBAT_MAIN, g -> playerA.quit(g));
        List<String> ativo = new ArrayList<>();
        for (int t = 2; t <= 5; t++) runCode("turno " + t, t, PhaseStep.PRECOMBAT_MAIN, playerB, (info, player, g) -> ativo.add(g.isActivePlayer(playerB.getId()) ? "B" : g.isActivePlayer(playerC.getId()) ? "CD" : "?"));
        setStopAt(5, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals(Arrays.asList("CD", "B", "CD", "B"), ativo);
    }

    private void ausente(int turno, PhaseStep etapa, TestPlayer p, boolean fora) {
        ve(fora ? "cai" : "volta", turno, etapa, g -> {
            try { g.getClass().getMethod("setAusente", UUID.class, boolean.class).invoke(g, p.getId(), fora); }
            catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        });
    }

    /** quem caiu não segura a partida: as cartas ficam, ele compra e desvira, mas ninguém espera resposta dele; e volta a jogar */
    @Test
    public void ausenteNaoSeguraAPartidaEPodeVoltar() {
        terras(playerB, "Forest", 3);
        addCard(Zone.HAND, playerB, "Grizzly Bears");
        addCard(Zone.BATTLEFIELD, playerA, "Silvercoat Lion");
        ausente(1, PhaseStep.UPKEEP, playerB, true);
        JogadorDeTeste.anotarVez(3, PhaseStep.PRECOMBAT_MAIN);
        attack(3, playerA, "Silvercoat Lion", playerC);
        ve("o que e dele fica", 3, PhaseStep.POSTCOMBAT_MAIN, g -> { Assert.assertEquals(3, g.getBattlefield().getAllActivePermanents(playerB.getId()).size()); Assert.assertEquals("comprou", 2, playerB.getHand().size()); });
        ausente(4, PhaseStep.UPKEEP, playerB, false);
        castSpell(5, PhaseStep.PRECOMBAT_MAIN, playerB, "Grizzly Bears");
        setStopAt(5, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals("sem o B", "ACD", JogadorDeTeste.VEZ.toString());
        assertPermanentCount(playerB, "Grizzly Bears", 1);
        vidas(60, 58);
    }

    /** voltar um turno apaga a marca de ausente no XMage: precisa continuar valendo */
    @Test
    public void ausenteContinuaAusenteDepoisDeVoltarOTurno() {
        ausente(1, PhaseStep.PRECOMBAT_MAIN, playerB, true);
        rollbackTurns(2, PhaseStep.PRECOMBAT_MAIN, playerA, 0);
        JogadorDeTeste.anotarVez(3, PhaseStep.PRECOMBAT_MAIN);
        setStopAt(3, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals("ACD", JogadorDeTeste.VEZ.toString());
    }

    @Test
    public void ausenteAindaPerdeComOTime() {
        ausente(1, PhaseStep.UPKEEP, playerD, true);
        concede(1, PhaseStep.PRECOMBAT_MAIN, playerC);
        setStopAt(3, PhaseStep.UPKEEP);
        execute();
        venceu(playerA, playerB, playerC, playerD);
    }
}
