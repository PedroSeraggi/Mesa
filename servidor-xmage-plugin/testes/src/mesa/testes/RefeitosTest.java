package mesa.testes;

import mage.constants.*;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.GameException;
import mage.game.MesaChefeJogo;
import mage.game.mulligan.MulliganType;
import org.junit.Test;

import java.io.FileNotFoundException;

/** Mundo 2, batalha 12 (Os Refeitos): PlayerA contra o chefe (playerB). O dado é fixado por propriedade: dá certo se for menor que a chance (90, 75, 60...). */
public class RefeitosTest extends PartidaDeTimes {
    @Override
    protected Game novoJogo() { return new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 40, 7); }

    @Override
    protected Game createNewGameAndPlayers() throws GameException, FileNotFoundException {
        Game g = novoJogo();
        playerB = createPlayer(g, "Os Refeitos");
        playerA = createPlayer(g, "PlayerA");
        return g;
    }
    private void roda(int dado, int turno) {
        System.setProperty("mesa.refeitos.dado", "" + dado);
        setStopAt(turno, PhaseStep.END_COMBAT); setStrictChooseMode(true); execute();
        System.clearProperty("mesa.refeitos.dado");
    }

    @Test
    public void duasVezesEPara() {
        addCard(Zone.BATTLEFIELD, playerA, "Grizzly Bears");
        setChoice(playerA, "Grizzly Bears"); setChoice(playerA, true, 2); setChoice(playerA, false);
        roda(0, 1);
        assertPowerToughness(playerA, "Grizzly Bears", 6, 6); assertCounterCount(playerA, "Grizzly Bears", CounterType.P1P1, 4);
    }

    @Test
    public void falhaNaTerceiraEVoltaDoLadoDele() {
        addCard(Zone.BATTLEFIELD, playerA, "Grizzly Bears");
        setChoice(playerA, "Grizzly Bears"); setChoice(playerA, true, 3);
        roda(70, 1);   // 90 e 75 passam, 60 não
        assertPermanentCount(playerA, "Grizzly Bears", 0); assertPermanentCount(playerB, "Grizzly Bears", 1);
        assertPowerToughness(playerB, "Grizzly Bears", 2, 2); assertGraveyardCount(playerA, "Grizzly Bears", 0);
    }

    @Test
    public void aChanceNaoVoltaNoOutroTurno() {
        addCard(Zone.BATTLEFIELD, playerA, "Grizzly Bears");
        setChoice(playerA, "Grizzly Bears"); setChoice(playerA, true); setChoice(playerA, false);
        setChoice(playerA, "Grizzly Bears"); setChoice(playerA, true);
        roda(80, 3);   // turno 1: 90 passa; turno 3: 75 não
        assertPermanentCount(playerB, "Grizzly Bears", 1);
    }

    @Test
    public void fichaQueFalhaViraCopiaDele() {
        addCard(Zone.HAND, playerA, "Raise the Alarm"); addCard(Zone.BATTLEFIELD, playerA, "Plains", 2);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Raise the Alarm");
        setChoice(playerA, "Soldier Token"); setChoice(playerA, true);
        roda(95, 1);
        assertPermanentCount(playerA, "Soldier Token", 1); assertPermanentCount(playerB, "Soldier Token", 1);
    }

    @Test
    public void oChefeRefazADele() {
        addCard(Zone.BATTLEFIELD, playerB, "Hill Giant");
        roda(0, 2);
        assertPowerToughness(playerB, "Hill Giant", 5, 5);
    }

    @Test
    public void aFalhaDoChefeEhMinha() {
        addCard(Zone.BATTLEFIELD, playerB, "Hill Giant");
        roda(95, 2);
        assertPermanentCount(playerB, "Hill Giant", 0); assertPermanentCount(playerA, "Hill Giant", 1);
    }

    @Test
    public void possoNaoQuerer() {
        addCard(Zone.BATTLEFIELD, playerA, "Grizzly Bears");
        setChoice(playerA, "Grizzly Bears"); setChoice(playerA, false);
        roda(0, 1);
        assertPowerToughness(playerA, "Grizzly Bears", 2, 2);
    }
}
