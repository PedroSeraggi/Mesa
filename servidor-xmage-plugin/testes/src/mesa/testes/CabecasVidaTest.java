package mesa.testes;

import mage.constants.*;
import org.junit.Assert;
import org.junit.Test;
import org.mage.test.player.TestPlayer;

import java.util.*;

/** Two-Headed Giant, fase 2: vida, veneno e fim de jogo do time. Vários são os exemplos da regra 810. */
public class CabecasVidaTest extends PartidaDeCabecas {

    private void terras(TestPlayer p, String... nomes) { for (String n : nomes) addCard(Zone.BATTLEFIELD, p, n, 7); }

    // ---------- vida (810.9) ----------
    @Test
    public void danoEmCadaJogadorSomaNoTime() {
        terras(playerA, "Mountain");
        addCard(Zone.HAND, playerA, "Flame Rift");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Flame Rift");
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        vidas(52, 52);
    }

    @Test
    public void aVidaMudaNaHoraParaOsDois() {
        List<Integer> lida = new ArrayList<>();
        ve("na hora", 1, PhaseStep.PRECOMBAT_MAIN, g -> {
            playerB.loseLife(3, g, null, false);
            lida.add(playerA.getLife());
            playerA.gainLife(5, g, null);
            lida.add(playerB.getLife());
        });
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals(Arrays.asList(57, 62), lida);
    }

    @Test
    public void dobrarAVidaDobraADoTime() {
        comecaCom(17, 60);
        terras(playerA, "Plains");
        addCard(Zone.HAND, playerA, "Beacon of Immortality");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Beacon of Immortality", playerB);
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        vidas(34, 60);
    }

    @Test
    public void pagarMetadeDaVidaUsaADoTime() {
        comecaCom(11, 60);
        addCard(Zone.BATTLEFIELD, playerB, "Lurking Evil");   // paga metade, arredondada para cima
        activateAbility(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Pay half your life");
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        vidas(5, 60);
    }

    @Test
    public void aVidaViraDez() {
        comecaCom(60, 25);
        terras(playerA, "Plains", "Island", "Swamp");
        addCard(Zone.HAND, playerA, "Magister Sphinx");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Magister Sphinx");
        addTarget(playerA, playerC);
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        vidas(60, 10);
    }

    /** 810.9d: de cada time, só um é afetado */
    @Test
    public void aVidaDeCadaJogadorViraAMenor() {
        comecaCom(7, 13);
        terras(playerA, "Swamp");
        addCard(Zone.HAND, playerA, "Repay in Kind");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Repay in Kind");
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        vidas(7, 7);
    }

    /** 810.9g e h */
    @Test
    public void vidaQueNaoMudaValeParaOParceiro() {
        addCard(Zone.BATTLEFIELD, playerB, "Platinum Emperion");   // a sua vida nao muda
        List<Integer> lida = new ArrayList<>();
        ve("tenta", 1, PhaseStep.PRECOMBAT_MAIN, g -> {
            lida.add(playerA.loseLife(3, g, null, false));
            lida.add(playerA.gainLife(3, g, null));
            lida.add(playerC.loseLife(3, g, null, false));
        });
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals(Arrays.asList(0, 0, 3), lida);
        vidas(60, 57);
    }

    // ---------- veneno (810.10) ----------
    @Test
    public void venenoESomadoEMataCom15() {
        List<Integer> lido = new ArrayList<>();
        ve("8 e 6", 1, PhaseStep.PRECOMBAT_MAIN, g -> { darVeneno(g, playerA, 8); darVeneno(g, playerB, 6); lido.add(playerA.getCountersCount(mage.counters.CounterType.POISON)); });
        ve("com 14 segue", 1, PhaseStep.BEGIN_COMBAT, g -> { veneno(14, playerA, playerB); veneno(0, playerC, playerD); lido.add(playerA.isInGame() && playerB.isInGame() ? 1 : 0); });
        ve("o 15o", 1, PhaseStep.POSTCOMBAT_MAIN, g -> darVeneno(g, playerB, 1));
        setStopAt(2, PhaseStep.UPKEEP);
        execute();
        Assert.assertEquals(Arrays.asList(14, 1), lido);
        venceu(playerC, playerD, playerA, playerB);
    }

    @Test
    public void perderVenenoValeParaOTime() {
        ve("5 em um, sai do outro", 1, PhaseStep.PRECOMBAT_MAIN, g -> { darVeneno(g, playerA, 5); playerB.loseCounters("poison", 2, null, g); });
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        veneno(3, playerA, playerB);
    }

    @Test
    public void naoPodeReceberVenenoValeParaOParceiro() {
        addCard(Zone.BATTLEFIELD, playerB, "Melira, Sylvok Outcast");
        ve("tenta", 1, PhaseStep.PRECOMBAT_MAIN, g -> { darVeneno(g, playerA, 3); darVeneno(g, playerC, 3); });
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        veneno(0, playerA, playerB);
        veneno(3, playerC, playerD);
    }

    /** 701.34b: escolher os dois dá um marcador só. Depois da proliferação, veneno normal volta a somar. */
    @Test
    public void proliferarDaUmVenenoPorTime() {
        terras(playerA, "Island");
        addCard(Zone.HAND, playerA, "Steady Progress");
        ve("2 no outro time", 1, PhaseStep.UPKEEP, g -> darVeneno(g, playerC, 2));
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Steady Progress", true);
        ((JogadorDeTeste) playerA).escolheTodos = true;
        List<Integer> lido = new ArrayList<>();
        ve("depois", 1, PhaseStep.BEGIN_COMBAT, g -> { lido.add(playerC.getCountersCount(mage.counters.CounterType.POISON)); darVeneno(g, playerC, 1); darVeneno(g, playerD, 1); });
        setStopAt(1, PhaseStep.POSTCOMBAT_MAIN);
        execute();
        Assert.assertEquals("2 + 1 da proliferacao", Collections.singletonList(3), lido);
        veneno(5, playerC, playerD);
    }

    /** com "prolifere duas vezes em vez disso", cada vez dá um marcador ao time */
    @Test
    public void proliferarDuasVezesDaDois() {
        terras(playerA, "Island");
        addCard(Zone.HAND, playerA, "Steady Progress");
        addCard(Zone.BATTLEFIELD, playerA, "Tekuthal, Inquiry Dominus");
        ve("2 no outro time", 1, PhaseStep.UPKEEP, g -> darVeneno(g, playerC, 2));
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Steady Progress", true);
        ((JogadorDeTeste) playerA).escolheTodos = true;
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        veneno(4, playerC, playerD);
    }

    // ---------- ganhar e perder (810.8) ----------
    @Test
    public void vidaZeroDerrubaOTimeEAcaba() {
        comecaCom(60, 8);
        terras(playerA, "Mountain");
        addCard(Zone.HAND, playerA, "Flame Rift");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Flame Rift");
        setStopAt(3, PhaseStep.UPKEEP);
        execute();
        venceu(playerA, playerB, playerC, playerD);
        assertTurn(1);
    }

    /** 104.4d: os dois times caem juntos */
    @Test
    public void osDoisTimesJuntosEmpatam() {
        comecaCom(8, 8);
        terras(playerA, "Mountain");
        addCard(Zone.HAND, playerA, "Flame Rift");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Flame Rift");
        setStopAt(3, PhaseStep.UPKEEP);
        execute();
        Assert.assertTrue(currentGame.hasEnded());
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) {
            assertLostTheGame(p);
            Assert.assertFalse("nem por um instante: " + p.getName(), ((JogadorDeTeste) p).declaradoVencedor);
        }
        Assert.assertEquals("Game is a draw", currentGame.getWinner());
    }

    @Test
    public void ganharPorCartaGanhaOTime() {
        addCard(Zone.BATTLEFIELD, playerA, "Test of Endurance");   // 50 ou mais de vida na sua manutencao: voce ganha
        setStopAt(1, PhaseStep.PRECOMBAT_MAIN);
        execute();
        venceu(playerA, playerB, playerC, playerD);
    }

    @Test
    public void grimorioVazioDoSegundoDerrubaOTime() {
        removeAllCardsFromLibrary(playerB);
        setStopAt(5, PhaseStep.UPKEEP);
        execute();
        venceu(playerC, playerD, playerA, playerB);
        assertTurn(3);   // no 1 o time não compra
    }

    @Test
    public void naoPerderComVidaZeroValeParaOParceiro() {
        addCard(Zone.BATTLEFIELD, playerB, "Phyrexian Unlife");   // voce nao perde por ter 0 ou menos de vida
        ve("zera", 1, PhaseStep.PRECOMBAT_MAIN, g -> playerA.loseLife(60, g, null, false));
        setStopAt(1, PhaseStep.END_TURN);
        execute();
        segueAberta();
        vidas(0, 60);
        for (TestPlayer p : Arrays.asList(playerA, playerB)) assertHasNotLostTheGame(p);
    }

    @Test
    public void naoPodePerderNemDeixaGanhar() {
        addCard(Zone.BATTLEFIELD, playerB, "Platinum Angel");   // voce nao perde e os oponentes nao ganham
        addCard(Zone.BATTLEFIELD, playerC, "Test of Endurance");
        ve("zera e passa de 15", 1, PhaseStep.PRECOMBAT_MAIN, g -> { playerA.loseLife(70, g, null, false); darVeneno(g, playerA, 20); });
        setStopAt(2, PhaseStep.PRECOMBAT_MAIN);   // passou a manutencao do C, que ganharia
        execute();
        segueAberta();
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) { assertHasNotLostTheGame(p); assertHasNotWonTheGame(p); }
    }

    /** 903.10a: os 21 contam por jogador (decisão de 18/12/2026), e o time cai junto */
    @Test
    public void danoDeComandanteEPorJogador() {
        terras(playerA, "Forest", "Forest");
        addCard(Zone.COMMAND, playerA, "Ghalta, Primal Hunger");   // 12/12
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Ghalta, Primal Hunger");
        attack(3, playerA, "Ghalta, Primal Hunger", playerD);
        attack(5, playerA, "Ghalta, Primal Hunger", playerC);
        checkPlayerInGame("24 no time, 12 em cada", 5, PhaseStep.POSTCOMBAT_MAIN, playerA, playerC, true);
        checkLife("vida", 5, PhaseStep.POSTCOMBAT_MAIN, playerC, 36);
        attack(7, playerA, "Ghalta, Primal Hunger", playerC);
        setStopAt(9, PhaseStep.UPKEEP);
        execute();
        venceu(playerA, playerB, playerC, playerD);
        assertTurn(7);
    }

    /** 810.8b */
    @Test
    public void quemDesisteDerrubaOTime() {
        concede(1, PhaseStep.PRECOMBAT_MAIN, playerC);
        setStopAt(3, PhaseStep.UPKEEP);
        execute();
        venceu(playerA, playerB, playerC, playerD);
    }

    /** regra da casa, por enquanto: quem caiu ou estourou o tempo não derruba o parceiro, que joga os turnos do time */
    @Test
    public void quemCaiDeixaOParceiroJogando() {
        ve("cai", 1, PhaseStep.PRECOMBAT_MAIN, g -> playerC.quit(g));
        List<String> ativo = new ArrayList<>();
        for (int t = 2; t <= 4; t++) ve("turno " + t, t, PhaseStep.PRECOMBAT_MAIN, g -> ativo.add(g.getPlayer(g.getActivePlayerId()).getName()));
        setStopAt(4, PhaseStep.END_TURN);
        execute();
        segueAberta();
        Assert.assertEquals(Arrays.asList("PlayerD", "PlayerA", "PlayerD"), ativo);
        assertHandCount(playerD, 2);
    }
}
