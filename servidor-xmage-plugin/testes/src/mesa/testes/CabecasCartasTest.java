package mesa.testes;

import mage.constants.*;
import mage.game.Game;
import mage.game.permanent.Permanent;
import org.junit.Assert;
import org.junit.Test;
import org.mage.test.player.TestPlayer;

import java.util.*;

/** Two-Headed Giant, fase 8: cartas dos decks de casa que podiam se confundir com o turno do time. Quase sempre na mão do 2º, que não é "o" jogador ativo do XMage. */
public class CabecasCartasTest extends PartidaDeCabecas {

    private void noCampo(TestPlayer p, String... nomes) { for (String n : nomes) addCard(Zone.BATTLEFIELD, p, n); }
    private void ate(int turno, PhaseStep etapa) { setStopAt(turno, etapa); execute(); }

    // ---------- "durante o seu turno" ----------
    @Test
    public void duranteOSeuTurnoOsOponentesNaoConjuram() {
        for (String carta : new String[]{"Grand Abolisher", "Dragonlord Dromoka"}) noCampo(carta.startsWith("Grand") ? playerB : playerD, carta);
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) { addCard(Zone.BATTLEFIELD, p, "Mountain"); addCard(Zone.HAND, p, "Shock"); }
        for (int turno = 1; turno <= 2; turno++) for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD))
            checkPlayableAbility("turno " + turno + " " + p.getName(), turno, PhaseStep.PRECOMBAT_MAIN, p, "Cast Shock", (p == playerA || p == playerB) == (turno == 1));
        ate(2, PhaseStep.BEGIN_COMBAT);
    }

    @Test
    public void umaVezEmCadaTurnoSeu() {
        noCampo(playerB, "Rivaz of the Claw");   // uma vez em cada turno seu, um Dragão do cemitério
        addCard(Zone.BATTLEFIELD, playerB, "Mountain", 12);
        addCard(Zone.GRAVEYARD, playerB, "Shivan Dragon");
        addCard(Zone.GRAVEYARD, playerB, "Volcanic Dragon");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Shivan Dragon");
        waitStackResolved(1, PhaseStep.PRECOMBAT_MAIN, playerB);
        checkPlayableAbility("so uma por turno", 1, PhaseStep.POSTCOMBAT_MAIN, playerB, "Cast Volcanic Dragon", false);
        castSpell(3, PhaseStep.PRECOMBAT_MAIN, playerB, "Volcanic Dragon");
        ate(3, PhaseStep.BEGIN_COMBAT);
        assertPermanentCount(playerB, "Shivan Dragon", 1);
        assertPermanentCount(playerB, "Volcanic Dragon", 1);
    }

    @Test
    public void perdeEmDobroSoNoTurnoDoTime() {
        noCampo(playerB, "Bloodletter of Aclazotz");
        for (int turno = 1; turno <= 2; turno++) ve("perde 1", turno, PhaseStep.PRECOMBAT_MAIN, g -> playerD.loseLife(1, g, null, false));
        ate(2, PhaseStep.BEGIN_COMBAT);
        vidas(60, 57);
    }

    @Test
    public void aliancaVeACompraNoTurnoDoOutro() {
        noCampo(playerB, "Wedding Ring");
        noCampo(playerD, "Wedding Ring");
        checkHandCount("D comprou no turno dele", 2, PhaseStep.PRECOMBAT_MAIN, playerB, 1);
        ate(2, PhaseStep.PRECOMBAT_MAIN);
        assertHandCount(playerD, 1);
        assertHandCount(playerA, 0);
    }

    // ---------- desvirar ----------
    @Test
    public void desviraNaEtapaDosOutros() {
        for (TestPlayer p : Arrays.asList(playerA, playerB)) noCampo(p, "Endbringer");
        noCampo(playerB, "Murkfiend Liege", "Grizzly Bears");   // as suas verdes e azuis
        noCampo(playerA, "Runeclaw Bear");
        attack(1, playerA, "Endbringer", playerC);
        attack(1, playerA, "Runeclaw Bear", playerC);
        attack(1, playerB, "Endbringer", playerD);
        attack(1, playerB, "Grizzly Bears", playerD);
        ve("desvirou", 2, PhaseStep.UPKEEP, g -> {
            Assert.assertFalse("A", acha(g, playerA, "Endbringer").isTapped());
            Assert.assertFalse("B", acha(g, playerB, "Endbringer").isTapped());
            Assert.assertFalse("verde do B", acha(g, playerB, "Grizzly Bears").isTapped());
            Assert.assertTrue("a do A nao e do B", acha(g, playerA, "Runeclaw Bear").isTapped());
        });
        ate(2, PhaseStep.PRECOMBAT_MAIN);
    }

    @Test
    public void naoDesviraNaSuaEtapa() {
        for (TestPlayer p : Arrays.asList(playerA, playerB)) addCard(Zone.BATTLEFIELD, p, "Mana Vault", 1, true);
        setChoice(playerA, false, 2);   // pagar 4 para desvirar
        setChoice(playerB, false, 2);
        setStrictChooseMode(false);
        ate(3, PhaseStep.PRECOMBAT_MAIN);
        assertTapped("Mana Vault", true);
        vidas(58, 60);   // turno 1 sem etapa de compra; no 3, um de cada
    }

    @Test
    public void exauridaNaoDesviraNoProximoTurno() {
        noCampo(playerB, "Glorybringer");
        noCampo(playerC, "Hill Giant");
        attack(1, playerB, "Glorybringer", playerD);
        setChoice(playerB, true);
        ve("exaurida", 3, PhaseStep.PRECOMBAT_MAIN, g -> Assert.assertTrue(acha(g, playerB, "Glorybringer").isTapped()));
        ve("voltou", 5, PhaseStep.PRECOMBAT_MAIN, g -> Assert.assertFalse(acha(g, playerB, "Glorybringer").isTapped()));
        ate(5, PhaseStep.BEGIN_COMBAT);
        assertGraveyardCount(playerC, "Hill Giant", 1);
    }

    // ---------- comprar ----------
    @Test
    public void aPrimeiraCompraDaEtapaNaoConta() {
        noCampo(playerB, "Orcish Bowmasters");   // o oponente compra além da primeira da etapa dele: 1 de dano e um Exército
        noCampo(playerD, "Phyrexian Arena");
        addTarget(playerB, playerC);
        ate(2, PhaseStep.PRECOMBAT_MAIN);
        assertPermanentCount(playerB, "Orc Army Token", 1);
        vidas(60, 58);
    }

    @Test
    public void compraEmDobroMenosAPrimeiraDaEtapa() {
        noCampo(playerB, "Alhammarret's Archive", "Phyrexian Arena");
        ate(3, PhaseStep.PRECOMBAT_MAIN);
        assertHandCount(playerB, 5);   // 2 na manutenção do turno 1; 2 e 1 no turno 3
        assertHandCount(playerA, 1);
    }

    @Test
    public void semLimiteDeMaoEDeUmSo() {
        noCampo(playerB, "Thought Vessel");
        for (TestPlayer p : Arrays.asList(playerA, playerB)) addCard(Zone.HAND, p, "Swamp", 10);
        setStrictChooseMode(false);
        ate(2, PhaseStep.UPKEEP);
        assertHandCount(playerA, 7);
        assertHandCount(playerB, 10);
    }

    // ---------- vida ----------
    @Test
    public void vidaInicialEADoTime() {
        noCampo(playerB, "Cosmos Elixir");   // etapa final: acima da vida inicial, compra; senão, ganha 2
        checkLife("60 nao passa de 60", 2, PhaseStep.UPKEEP, playerB, 62);
        checkHandCount("ainda nao comprou", 2, PhaseStep.UPKEEP, playerB, 0);
        ate(4, PhaseStep.UPKEEP);
        assertHandCount(playerB, 2);
        vidas(62, 60);
    }

    @Test
    public void ganhaOQueCadaOponentePerde() {
        noCampo(playerB, "Exquisite Blood", "Zulaport Cutthroat", "Memnite");
        addCard(Zone.BATTLEFIELD, playerA, "Mountain");
        addCard(Zone.HAND, playerA, "Shock");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Shock", "Memnite");   // cada oponente perde 1 e o B ganha 1
        setStrictChooseMode(false);
        ate(1, PhaseStep.BEGIN_COMBAT);
        vidas(63, 58);
    }

    @Test
    public void metadeDaVidaEDoTime() {
        addCard(Zone.BATTLEFIELD, playerB, "Swamp", 9);
        addCard(Zone.HAND, playerB, "Blood Tribute");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Blood Tribute", playerD);
        setStrictChooseMode(false);
        ate(1, PhaseStep.BEGIN_COMBAT);
        vidas(60, 30);
    }

    @Test
    public void protecaoDeTeferiSeguraOTimeAteOProximoTurno() {
        addCard(Zone.BATTLEFIELD, playerB, "Plains", 3);
        noCampo(playerB, "Silvercoat Lion");
        addCard(Zone.HAND, playerB, "Teferi's Protection");
        noCampo(playerC, "Hill Giant");
        castSpell(2, PhaseStep.UPKEEP, playerB, "Teferi's Protection");
        attack(2, playerC, "Hill Giant", playerA);
        checkLife("nao muda", 2, PhaseStep.END_TURN, playerA, 60);
        checkPermanentCount("fora de fase", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Silvercoat Lion", 0);
        checkPermanentCount("voltou", 3, PhaseStep.UPKEEP, playerB, "Silvercoat Lion", 1);
        ve("ja muda", 3, PhaseStep.PRECOMBAT_MAIN, g -> playerA.loseLife(1, g, null, false));
        ate(3, PhaseStep.BEGIN_COMBAT);
        vidas(59, 60);
    }

    // ---------- atacar ----------
    @Test
    public void mangaraContaOAtaqueDeCadaOponente() {
        noCampo(playerC, "Mangara, the Diplomat");   // um oponente ataca você com duas ou mais: compra uma
        addCard(Zone.BATTLEFIELD, playerA, "Memnite");
        noCampo(playerB, "Silvercoat Lion", "Grizzly Bears");
        attack(1, playerA, "Memnite", playerC);
        attack(1, playerB, "Silvercoat Lion", playerC);
        checkHandCount("um de cada", 1, PhaseStep.POSTCOMBAT_MAIN, playerC, 0);
        attack(3, playerB, "Silvercoat Lion", playerC);
        attack(3, playerB, "Grizzly Bears", playerC);
        ate(3, PhaseStep.POSTCOMBAT_MAIN);
        assertHandCount(playerC, 2);   // a do turno 2 e a da Mangara
    }

    @Test
    public void taxaDeAtaqueECobradaDeQuemAtaca() {
        noCampo(playerC, "Archangel of Tithes");
        noCampo(playerA, "Memnite", "Plains");
        noCampo(playerB, "Silvercoat Lion", "Forest");
        setChoice(playerA, true);
        setChoice(playerB, true);
        attack(1, playerA, "Memnite", playerC);
        attack(1, playerB, "Silvercoat Lion", playerC);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        assertTapped("Plains", true);
        assertTapped("Forest", true);
        vidas(60, 57);
    }

    @Test
    public void quemNaoPagaATaxaNaoAtaca() {
        noCampo(playerC, "Archangel of Tithes");
        noCampo(playerA, "Plains");
        noCampo(playerB, "Silvercoat Lion");
        attack(1, playerB, "Silvercoat Lion", playerC);
        setStrictChooseMode(false);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        assertTapped("Plains", false);
        vidas(60, 60);
    }

    @Test
    public void hellkiteNaoRepeteOAlvo() {
        noCampo(playerB, "Territorial Hellkite");   // ataca um oponente ao acaso que não atacou no último combate
        List<UUID> quem = new ArrayList<>();
        for (int turno = 1; turno <= 5; turno += 2) ve("quem", turno, PhaseStep.DECLARE_BLOCKERS, g -> quem.add(g.getCombat().getDefenderId(acha(g, playerB, "Territorial Hellkite").getId())));
        setStrictChooseMode(false);
        ate(5, PhaseStep.POSTCOMBAT_MAIN);
        Assert.assertEquals(3, quem.size());
        for (UUID q : quem) Assert.assertTrue("atacou alguem do outro time", playerC.getId().equals(q) || playerD.getId().equals(q));
        Assert.assertNotEquals(quem.get(0), quem.get(1));
        Assert.assertNotEquals(quem.get(1), quem.get(2));
    }

    @Test
    public void miriadeAtacaOParceiroDoAtacado() {
        noCampo(playerB, "Battle Angels of Tyr");   // 4/4 voar, miríade
        attack(1, playerB, "Battle Angels of Tyr", playerC);
        setChoice(playerB, true);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 52);
        assertPermanentCount(playerB, "Battle Angels of Tyr", 1);
    }

    /** quem controla a ficha é que escolhe a quem ela ataca, e não o 1º do time */
    @Test
    public void fichaQueEntraAtacandoEDeQuemACriou() {
        noCampo(playerB, "Hero of Bladehold");   // 3/4, grito de batalha; ao atacar, dois Soldados 1/1 virados e atacando
        attack(1, playerB, "Hero of Bladehold", playerC);
        addTarget(playerB, playerD);
        addTarget(playerB, playerD);
        setStrictChooseMode(false);
        List<Integer> emD = new ArrayList<>();
        ve("as duas no D", 1, PhaseStep.DECLARE_BLOCKERS, g -> { for (UUID id : g.getCombat().getAttackers()) if (playerD.getId().equals(g.getCombat().getDefenderId(id))) emD.add(1); });
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        Assert.assertEquals(2, emD.size());
        Assert.assertTrue("as fichas causaram dano: " + playerC.getLife(), playerC.getLife() <= 55);
    }

    @Test
    public void cartaDaMaoQueEntraAtacandoEDeQuemAPos() {
        noCampo(playerB, "Ilharg, the Raze-Boar");   // 6/6; ao atacar, uma criatura da mão virada e atacando, que volta no fim
        addCard(Zone.HAND, playerB, "Hill Giant");
        attack(1, playerB, "Ilharg, the Raze-Boar", playerC);
        setChoice(playerB, true);
        setChoice(playerB, "Hill Giant");
        addTarget(playerB, playerD);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 51);
    }

    @Test
    public void bisCriaUmaPorOponente() {
        addCard(Zone.BATTLEFIELD, playerB, "Plains", 8);
        addCard(Zone.GRAVEYARD, playerB, "Angel of Indemnity");
        activateAbility(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Encore");
        setStrictChooseMode(false);
        Set<UUID> atacados = new HashSet<>();
        ve("cada uma num", 1, PhaseStep.DECLARE_BLOCKERS, g -> { for (UUID id : g.getCombat().getAttackers()) atacados.add(g.getCombat().getDefenderId(id)); });
        ate(2, PhaseStep.UPKEEP);
        Assert.assertEquals(new HashSet<>(Arrays.asList(playerC.getId(), playerD.getId())), atacados);
        assertPermanentCount(playerB, "Angel of Indemnity", 0);
    }

    @Test
    public void contaOsAtacantesDoTime() {
        noCampo(playerA, "Goblin Piker");
        noCampo(playerB, "Goblin Piledriver");   // +2/+0 para cada outro Goblin atacante
        attack(1, playerA, "Goblin Piker", playerC);
        attack(1, playerB, "Goblin Piledriver", playerC);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 55);
    }

    @Test
    public void atacouComDuasEDeCadaUm() {
        noCampo(playerA, "Memnite");
        noCampo(playerB, "Minas Tirith", "Silvercoat Lion", "Grizzly Bears");
        addCard(Zone.BATTLEFIELD, playerB, "Plains", 2);
        attack(1, playerA, "Memnite", playerC);
        attack(1, playerB, "Silvercoat Lion", playerC);
        checkPlayableAbility("um de cada", 1, PhaseStep.POSTCOMBAT_MAIN, playerB, "{1}{W}, {T}: Draw", false);
        attack(3, playerB, "Silvercoat Lion", playerC);
        attack(3, playerB, "Grizzly Bears", playerC);
        checkPlayableAbility("duas dele", 3, PhaseStep.POSTCOMBAT_MAIN, playerB, "{1}{W}, {T}: Draw", true);
        ate(3, PhaseStep.END_TURN);
    }

    @Test
    public void vinteCartasNaMaoGanhaComOTime() {
        noCampo(playerB, "Twenty-Toed Toad");
        addCard(Zone.HAND, playerB, "Swamp", 20);
        attack(1, playerB, "Twenty-Toed Toad", playerC);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        venceu(playerA, playerB, playerC, playerD);
    }

    // ---------- turnos e fases ----------
    @Test
    public void emrakulControlaOProximoTurnoEDepoisElesJogamOutro() {
        addCard(Zone.BATTLEFIELD, playerB, "Wastes", 13);
        addCard(Zone.HAND, playerB, "Emrakul, the Promised End");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Emrakul, the Promised End");
        addTarget(playerB, playerD);
        setStrictChooseMode(true);   // senão a bancada trata o B como bot, e bot não controla ninguém
        List<String> visto = new ArrayList<>();
        for (int turno = 1; turno <= 4; turno++) ve("de quem", turno, PhaseStep.PRECOMBAT_MAIN, g -> visto.add((g.isActivePlayer(playerA.getId()) ? "AB" : "CD") + (g.getPlayer(playerC.getTurnControlledBy()) == g.getPlayer(playerC.getId()) ? "" : "c") + (g.getPlayer(playerD.getTurnControlledBy()) == g.getPlayer(playerD.getId()) ? "" : "d")));
        ate(4, PhaseStep.BEGIN_COMBAT);
        Assert.assertEquals(Arrays.asList("AB", "CDcd", "CD", "AB"), visto);
    }

    @Test
    public void manaNaSuaProximaFasePrincipal() {
        addCard(Zone.BATTLEFIELD, playerB, "Island", 2);
        addCard(Zone.HAND, playerB, "Mana Drain");
        addCard(Zone.BATTLEFIELD, playerC, "Forest", 2);
        addCard(Zone.HAND, playerC, "Grizzly Bears");
        castSpell(2, PhaseStep.PRECOMBAT_MAIN, playerC, "Grizzly Bears");
        castSpell(2, PhaseStep.PRECOMBAT_MAIN, playerB, "Mana Drain", "Grizzly Bears", "Grizzly Bears");
        List<Integer> mana = new ArrayList<>();
        waitStackResolved(3, PhaseStep.PRECOMBAT_MAIN, playerB);
        runCode("mana", 3, PhaseStep.PRECOMBAT_MAIN, playerB, (info, player, g) -> mana.add(player.getManaPool().getColorless()));
        ate(3, PhaseStep.BEGIN_COMBAT);
        Assert.assertEquals(Arrays.asList(2), mana);
    }

    @Test
    public void ecoDoSegundo() {
        addCard(Zone.BATTLEFIELD, playerB, "Plains", 5);
        addCard(Zone.HAND, playerB, "Karmic Guide");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Karmic Guide");
        setChoice(playerB, false);   // não paga
        setStrictChooseMode(false);
        checkPermanentCount("no turno deles fica", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Karmic Guide", 1);
        ate(3, PhaseStep.PRECOMBAT_MAIN);
        assertGraveyardCount(playerB, "Karmic Guide", 1);
    }
}
