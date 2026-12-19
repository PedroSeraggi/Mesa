package mesa.testes;

import mage.constants.*;
import org.junit.Test;
import org.mage.test.player.TestPlayer;

import java.util.*;

/** Two-Headed Giant, fase 4: o time ataca e defende junto (805.10). */
public class CabecasCombateTest extends PartidaDeCabecas {

    private void noCampo(TestPlayer p, String... nomes) { for (String n : nomes) addCard(Zone.BATTLEFIELD, p, n); }

    private void ate(int turno, PhaseStep etapa) { setStopAt(turno, etapa); execute(); }

    // ---------- ataque ----------
    @Test
    public void osDoisAtacamEmTodoTurnoDoTime() {
        noCampo(playerA, "Silvercoat Lion");
        noCampo(playerB, "Grizzly Bears");
        noCampo(playerD, "Silvercoat Lion");
        attack(1, playerA, "Silvercoat Lion", playerC);
        attack(1, playerB, "Grizzly Bears", playerD);
        checkLife("turno 1", 1, PhaseStep.POSTCOMBAT_MAIN, playerC, 56);
        attack(2, playerD, "Silvercoat Lion", playerA);
        attack(3, playerB, "Grizzly Bears", playerC);   // só o 2º ataca
        ate(3, PhaseStep.POSTCOMBAT_MAIN);
        vidas(58, 54);
    }

    /** "ataque com duas ou mais" conta só as suas criaturas */
    @Test
    public void sempreQueVoceAtacaContaSoAsSuas() {
        noCampo(playerA, "Memnite", "Silvercoat Lion");
        noCampo(playerB, "Firemane Commando", "Grizzly Bears");   // voce ataca com duas ou mais: compra; outro jogador ataca assim: ele compra
        attack(1, playerA, "Memnite", playerC);
        attack(1, playerA, "Silvercoat Lion", playerC);
        attack(1, playerB, "Grizzly Bears", playerD);
        checkHandCount("A atacou com duas", 1, PhaseStep.POSTCOMBAT_MAIN, playerA, 1);
        checkHandCount("B com uma, apesar das tres do time", 1, PhaseStep.POSTCOMBAT_MAIN, playerB, 0);
        attack(3, playerB, "Firemane Commando", playerC);
        attack(3, playerB, "Grizzly Bears", playerD);
        ate(3, PhaseStep.POSTCOMBAT_MAIN);
        assertHandCount(playerA, 2);   // so a compra do turno
        assertHandCount(playerB, 2);   // a do turno e a do ataque
    }

    /** "se você atacou neste turno" é de cada um */
    @Test
    public void incursaoEDeQuemAtacou() {
        noCampo(playerA, "Silvercoat Lion");
        for (TestPlayer p : Arrays.asList(playerA, playerB)) {
            addCard(Zone.BATTLEFIELD, p, "Plains", 3);
            addCard(Zone.HAND, p, "Mardu Hordechief");   // se voce atacou: um Guerreiro
        }
        attack(1, playerA, "Silvercoat Lion", playerC);
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerA, "Mardu Hordechief");
        waitStackResolved(1, PhaseStep.POSTCOMBAT_MAIN, playerB);
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerB, "Mardu Hordechief");
        ate(1, PhaseStep.END_TURN);
        assertPermanentCount(playerA, "Warrior Token", 1);
        assertPermanentCount(playerB, "Mardu Hordechief", 1);
        assertPermanentCount(playerB, "Warrior Token", 0);
    }

    /** 506.5: sozinha é a única do combate inteiro, e o combate é do time */
    @Test
    public void atacarSozinhoOlhaOTime() {
        noCampo(playerA, "Akrasan Squire", "Silvercoat Lion");   // exaltar
        noCampo(playerB, "Grizzly Bears");
        attack(1, playerA, "Silvercoat Lion", playerC);
        checkLife("exaltado", 1, PhaseStep.POSTCOMBAT_MAIN, playerC, 57);
        attack(3, playerA, "Silvercoat Lion", playerC);
        attack(3, playerB, "Grizzly Bears", playerC);
        ate(3, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 53);
    }

    /** 805.10b: o conjunto é que precisa ser legal */
    @Test
    public void quemNaoAtacaSozinhoAtacaComOParceiro() {
        noCampo(playerA, "Mogg Flunkies");   // 3/3, nao ataca nem bloqueia sozinho
        noCampo(playerB, "Silvercoat Lion");
        attack(1, playerA, "Mogg Flunkies", playerC);
        attack(1, playerB, "Silvercoat Lion", playerC);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 55);
    }

    /** ...e sem ele, não ataca */
    @Test
    public void quemNaoAtacaSozinhoFicaSeOParceiroNaoAtaca() {
        noCampo(playerB, "Mogg Flunkies");
        attack(1, playerB, "Mogg Flunkies", playerC);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 60);
    }

    /** "quem atacar o jogador encantado": é o que atacou, não o 1º do time */
    @Test
    public void oJogadorAtacanteEQuemAtacou() {
        addCard(Zone.BATTLEFIELD, playerA, "Swamp", 3);
        addCard(Zone.HAND, playerA, "Curse of Shallow Graves");   // quem atacar o encantado pode criar um Zumbi
        noCampo(playerA, "Silvercoat Lion");
        noCampo(playerB, "Grizzly Bears");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Curse of Shallow Graves", playerC);
        attack(1, playerA, "Silvercoat Lion", playerD);   // atacar o parceiro do encantado não conta
        attack(1, playerB, "Grizzly Bears", playerC);
        setChoice(playerB, true);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        assertPermanentCount(playerA, "Zombie Token", 0);
        assertPermanentCount(playerB, "Zombie Token", 1);
    }

    @Test
    public void ataqueObrigatorioDoSegundo() {
        noCampo(playerB, "Juggernaut");
        addTarget(playerB, playerD);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 55);
    }

    @Test
    public void criaturaDoSegundoViraComAviso() {
        noCampo(playerA, "Silvercoat Lion");
        noCampo(playerB, "Fallowsage");   // sempre que virar, pode comprar
        setChoice(playerB, true);
        attack(1, playerA, "Silvercoat Lion", playerC);
        attack(1, playerB, "Fallowsage", playerC);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        assertHandCount(playerB, 1);
        assertTapped("Silvercoat Lion", true);
        assertTapped("Fallowsage", true);
    }

    // ---------- defesa (805.10d) ----------
    @Test
    public void oParceiroBloqueia() {
        noCampo(playerB, "Silvercoat Lion");
        noCampo(playerD, "Grizzly Bears");
        attack(1, playerB, "Silvercoat Lion", playerC);
        block(1, playerD, "Grizzly Bears", "Silvercoat Lion");
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 60);
        assertGraveyardCount(playerB, "Silvercoat Lion", 1);
        assertGraveyardCount(playerD, "Grizzly Bears", 1);
    }

    @Test
    public void oParceiroDefendeOPlaneswalker() {
        noCampo(playerA, "Silvercoat Lion");
        noCampo(playerC, "Jace, Architect of Thought");
        noCampo(playerD, "Grizzly Bears");
        attack(1, playerA, "Silvercoat Lion", "Jace, Architect of Thought");
        block(1, playerD, "Grizzly Bears", "Silvercoat Lion");
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        assertGraveyardCount(playerA, "Silvercoat Lion", 1);
        assertCounterCount(playerC, "Jace, Architect of Thought", mage.counters.CounterType.LOYALTY, 4);
    }

    /** ameaçar: um bloqueador de cada um vale */
    @Test
    public void umBloqueadorDeCadaVenceAmeacar() {
        noCampo(playerA, "Boggart Brute");   // 3/2, ameacar
        noCampo(playerC, "Grizzly Bears");
        noCampo(playerD, "Silvercoat Lion");
        attack(1, playerA, "Boggart Brute", playerC);
        block(1, playerC, "Grizzly Bears", "Boggart Brute");
        block(1, playerD, "Silvercoat Lion", "Boggart Brute");
        setStrictChooseMode(false);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 60);
        assertGraveyardCount(playerA, "Boggart Brute", 1);
    }

    @Test
    public void quemNaoBloqueiaSozinhoBloqueiaComOParceiro() {
        noCampo(playerA, "Silvercoat Lion");
        noCampo(playerB, "Grizzly Bears");
        noCampo(playerC, "Mogg Flunkies");
        noCampo(playerD, "Memnite");
        attack(1, playerA, "Silvercoat Lion", playerC);
        attack(1, playerB, "Grizzly Bears", playerC);
        block(1, playerC, "Mogg Flunkies", "Silvercoat Lion");
        block(1, playerD, "Memnite", "Grizzly Bears");
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 60);
        assertGraveyardCount(playerA, "Silvercoat Lion", 1);
    }

    /** bloqueios que nem com o parceiro ficam legais são desfeitos */
    @Test
    public void bloqueioIlegalEDesfeito() {
        noCampo(playerA, "Boggart Brute");
        noCampo(playerB, "Grizzly Bears");
        noCampo(playerD, "Silvercoat Lion");
        attack(1, playerA, "Boggart Brute", playerC);
        block(1, playerD, "Silvercoat Lion", "Boggart Brute");   // um só contra ameaçar
        checkLife("ameacar passa", 1, PhaseStep.POSTCOMBAT_MAIN, playerC, 57);
        addCard(Zone.BATTLEFIELD, playerC, "Mogg Flunkies");
        attack(3, playerB, "Grizzly Bears", playerD);
        block(3, playerC, "Mogg Flunkies", "Grizzly Bears");     // não bloqueia sozinho
        ate(3, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 55);
    }

    /** "toda criatura que puder bloqueia" pega também as do parceiro */
    @Test
    public void todosBloqueiamPegaOParceiro() {
        noCampo(playerA, "Taunting Elf", "Silvercoat Lion");
        noCampo(playerC, "Memnite");
        noCampo(playerD, "Grizzly Bears");
        attack(1, playerA, "Taunting Elf", playerC);
        attack(1, playerA, "Silvercoat Lion", playerC);
        ate(1, PhaseStep.DECLARE_BLOCKERS);
        for (TestPlayer p : Arrays.asList(playerC, playerD)) for (mage.game.permanent.Permanent b : currentGame.getBattlefield().getAllActivePermanents(p.getId()))
            org.junit.Assert.assertEquals(b.getName() + " bloqueia", 1, b.getBlocking());
    }

    /** "precisa ser bloqueada": o parceiro bloqueia se o atacado não pode */
    @Test
    public void precisaSerBloqueadaPegaOParceiro() {
        noCampo(playerB, "Gaea's Protector");   // 4/2
        noCampo(playerD, "Grizzly Bears");
        attack(1, playerB, "Gaea's Protector", playerC);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 60);
        assertGraveyardCount(playerB, "Gaea's Protector", 1);
    }

    /** ...e basta um */
    @Test
    public void precisaSerBloqueadaPorUmSo() {
        noCampo(playerB, "Gaea's Protector");
        noCampo(playerC, "Silvercoat Lion");
        noCampo(playerD, "Grizzly Bears");
        attack(1, playerB, "Gaea's Protector", playerC);
        block(1, playerC, "Silvercoat Lion", "Gaea's Protector");
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        assertPermanentCount(playerD, "Grizzly Bears", 1);
        assertGraveyardCount(playerC, "Silvercoat Lion", 1);
    }

    @Test
    public void atropelarPassaPeloBloqueioDoParceiro() {
        noCampo(playerB, "Colossal Dreadmaw");   // 6/6 atropelar
        noCampo(playerD, "Grizzly Bears");
        attack(1, playerB, "Colossal Dreadmaw", playerC);
        block(1, playerD, "Grizzly Bears", "Colossal Dreadmaw");
        setChoiceAmount(playerB, 2);
        setStrictChooseMode(false);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        vidas(60, 56);
    }
}
