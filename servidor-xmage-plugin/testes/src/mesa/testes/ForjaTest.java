package mesa.testes;

import mage.constants.*;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.GameException;
import mage.game.MesaChefeJogo;
import mage.game.mulligan.MulliganType;
import org.junit.Test;

import java.io.FileNotFoundException;

/** Mundo 2, batalha 6 (A Forja): PlayerA contra o chefe (playerB). O lance do chefe é fixado por propriedade; o do jogador é "X=n". O 1º leilão é no turno 3. */
public class ForjaTest extends PartidaDeTimes {
    @Override
    protected Game novoJogo() { return new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 40, 7); }

    @Override
    protected Game createNewGameAndPlayers() throws GameException, FileNotFoundException {
        Game g = novoJogo();
        playerB = createPlayer(g, "A Forja");
        playerA = createPlayer(g, "PlayerA");
        return g;
    }

    private void leilao(int chefe, int eu) {
        System.setProperty("mesa.forja.lance", "" + chefe); setChoice(playerA, "X=" + eu);
        setStopAt(3, PhaseStep.DRAW); setStrictChooseMode(true); execute();
    }
    private void morre(String nome) {   // Murder no turno 1
        addCard(Zone.HAND, playerA, "Murder"); addCard(Zone.BATTLEFIELD, playerA, "Swamp", 3);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Murder", nome);
    }

    @Test
    public void semMortesVemUmGolem() {
        leilao(1, 3);
        assertPermanentCount(playerA, "Golem Token", 1);
        assertPowerToughness(playerA, "Golem Token", 4, 4);
        assertLife(playerA, 37); assertLife(playerB, 40);
    }

    @Test
    public void euLevoACriaturaDele() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm"); morre("Craw Wurm");
        leilao(4, 5);
        assertPermanentCount(playerA, "Craw Wurm", 1);
        assertPowerToughness(playerA, "Craw Wurm", 8, 6);
        assertCounterCount(playerA, "Craw Wurm", CounterType.P1P1, 2);
        assertType("Craw Wurm", CardType.ARTIFACT, true); assertType("Craw Wurm", CardType.CREATURE, true);
        assertLife(playerA, 35); assertLife(playerB, 40);
        assertGraveyardCount(playerB, "Craw Wurm", 0);
    }

    @Test
    public void oChefeLevaEPagaSozinho() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm"); morre("Craw Wurm");
        leilao(6, 5);
        assertPermanentCount(playerB, "Craw Wurm", 1);
        assertPowerToughness(playerB, "Craw Wurm", 8, 6);
        assertLife(playerA, 40); assertLife(playerB, 34);
    }

    @Test
    public void empateEhDoJogador() {
        addCard(Zone.BATTLEFIELD, playerB, "Hill Giant"); morre("Hill Giant");
        leilao(3, 3);
        assertPermanentCount(playerA, "Hill Giant", 1);
        assertLife(playerA, 37); assertLife(playerB, 40);
    }

    @Test
    public void vaiAMaisForteDasQueMorreram() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm"); addCard(Zone.BATTLEFIELD, playerB, "Hill Giant"); addCard(Zone.BATTLEFIELD, playerA, "Grizzly Bears");
        addCard(Zone.HAND, playerA, "Damnation"); addCard(Zone.BATTLEFIELD, playerA, "Swamp", 4);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Damnation");
        leilao(0, 0);
        assertPermanentCount(playerA, "Craw Wurm", 1);
        assertGraveyardCount(playerB, "Hill Giant", 1); assertGraveyardCount(playerA, "Grizzly Bears", 1);
        assertLife(playerA, 40); assertLife(playerB, 40);
    }

    @Test
    public void saiuDoCemiterioNaoVai() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm"); morre("Craw Wurm");
        addCard(Zone.HAND, playerA, "Cremate"); addCard(Zone.BATTLEFIELD, playerA, "Swamp", 1);
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerA, "Cremate", "Craw Wurm");
        leilao(0, 1);
        assertPermanentCount(playerA, "Golem Token", 1); assertExileCount("Craw Wurm", 1);
    }

    /** sem lance fixo: depois de três derrotas seguidas o chefe aposta pelo menos 3 até num golem, então 2 já não leva */
    @Test
    public void oChefeSobeOLanceDepoisDePerder() {
        System.clearProperty("mesa.forja.lance");
        setChoice(playerA, "X=10", 3); setChoice(playerA, "X=2");
        setStopAt(9, PhaseStep.DRAW); setStrictChooseMode(true); execute();
        assertPermanentCount(playerA, "Golem Token", 3); assertPermanentCount(playerB, "Golem Token", 1);
        assertLife(playerA, 10);
    }

    @Test
    public void quemMorreuAntesDoLeilaoPassadoNaoVolta() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm"); addCard(Zone.BATTLEFIELD, playerB, "Hill Giant");
        addCard(Zone.HAND, playerA, "Damnation"); addCard(Zone.BATTLEFIELD, playerA, "Swamp", 4);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Damnation");
        System.setProperty("mesa.forja.lance", "0"); setChoice(playerA, "X=1", 2);
        setStopAt(5, PhaseStep.DRAW); setStrictChooseMode(true); execute();
        assertPermanentCount(playerA, "Craw Wurm", 1); assertPermanentCount(playerA, "Golem Token", 1);
        assertGraveyardCount(playerB, "Hill Giant", 1); assertLife(playerA, 38);
    }
}
