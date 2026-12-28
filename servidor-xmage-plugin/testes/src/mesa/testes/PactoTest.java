package mesa.testes;

import mage.constants.*;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.GameException;
import mage.game.MesaChefeJogo;
import mage.game.mulligan.MulliganType;
import org.junit.Test;

import java.io.FileNotFoundException;

/** Mundo 2, batalha 9 (O Pacto): PlayerA escolhe no começo de cada turno dele (1, 3, 5...); sim = o primeiro presente, não = o segundo; o chefe leva o outro. */
public class PactoTest extends PartidaDeTimes {
    @Override
    protected Game novoJogo() { return new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 40, 7); }

    @Override
    protected Game createNewGameAndPlayers() throws GameException, FileNotFoundException {
        Game g = novoJogo();
        playerB = createPlayer(g, "O Pacto");
        playerA = createPlayer(g, "PlayerA");
        return g;
    }
    private void roda(String oferta, int turno, boolean... escolhas) {
        System.setProperty("mesa.pacto.oferta", oferta);
        try { for (boolean b : escolhas) setChoice(playerA, b); setStopAt(turno, PhaseStep.PRECOMBAT_MAIN); setStrictChooseMode(true); execute(); }
        finally { System.clearProperty("mesa.pacto.oferta"); }
    }

    @Test
    public void escolhoOPrimeiroEOChefeLevaOSegundo() {
        roda("vida,demonio", 1, true);
        assertLife(playerA, 46); assertLife(playerB, 40); assertPermanentCount(playerB, "Demon Token", 1); assertPermanentCount(playerA, "Demon Token", 0); assertPowerToughness(playerB, "Demon Token", 3, 3);
    }
    @Test
    public void escolhoOSegundo() {
        roda("vida,demonio", 1, false);
        assertLife(playerA, 40); assertLife(playerB, 46); assertPermanentCount(playerA, "Demon Token", 1);
    }
    /** pactos nos turnos 1, 3, 5 (nível 0) e 7 (nível 1): 6+6+6+10 de vida, 3 tesouros a mais no quarto */
    @Test
    public void soNoMeuTurnoECresceNoQuartoPacto() {
        skipInitShuffling();
        roda("vida,tesouros", 7, true, true, true, true);
        assertLife(playerA, 68); assertPermanentCount(playerB, "Treasure Token", 9);
    }
    @Test
    public void cacaDestroiAMaisForteDoOutro() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm"); addCard(Zone.BATTLEFIELD, playerA, "Grizzly Bears"); addCard(Zone.BATTLEFIELD, playerB, "Hill Giant");
        roda("caca,dreno", 1, false);   // deixo a caça para o chefe
        assertGraveyardCount(playerA, "Craw Wurm", 1); assertPermanentCount(playerA, "Grizzly Bears", 1); assertPermanentCount(playerB, "Hill Giant", 1); assertLife(playerB, 36);
    }
    /** fico com o demônio e o chefe com a caça: morre o que eu já tinha, não o demônio que acabou de nascer */
    @Test
    public void cacaVemAntesDoDemonio() {
        addCard(Zone.BATTLEFIELD, playerA, "Grizzly Bears");
        roda("demonio,caca", 1, true);
        assertGraveyardCount(playerA, "Grizzly Bears", 1); assertPermanentCount(playerA, "Demon Token", 1);
    }
    @Test
    public void voltaTrazDoProprioCemiterio() {
        addCard(Zone.GRAVEYARD, playerA, "Craw Wurm"); addCard(Zone.GRAVEYARD, playerA, "Grizzly Bears"); addCard(Zone.GRAVEYARD, playerB, "Colossal Dreadmaw"); addCard(Zone.BATTLEFIELD, playerB, "Hill Giant");
        roda("volta,marcas", 1, true);
        assertPermanentCount(playerA, "Craw Wurm", 1); assertPermanentCount(playerA, "Colossal Dreadmaw", 0); assertCounterCount(playerB, "Hill Giant", CounterType.P1P1, 1);
    }
    @Test
    public void hordaECartas() {
        roda("horda,cartas", 1, true);
        assertPermanentCount(playerA, "Zombie Token", 2); assertHandCount(playerB, 2);
    }
    @Test
    public void descarteTiraDoOutro() {
        addCard(Zone.HAND, playerB, "Swamp", 3); addCard(Zone.HAND, playerA, "Forest", 2);
        System.setProperty("mesa.pacto.oferta", "descarte,vida");
        try { setChoice(playerA, true); setStopAt(1, PhaseStep.PRECOMBAT_MAIN); execute(); } finally { System.clearProperty("mesa.pacto.oferta"); }
        assertHandCount(playerB, 2); assertLife(playerB, 46);
    }
    /** sem oferta fixa: dez pactos seguidos sem travar */
    @Test
    public void sorteioDeVerdade() {
        setStopAt(15, PhaseStep.PRECOMBAT_MAIN); execute();
        assertTurn(15);
    }
}
