package mesa.testes;

import mage.constants.*;
import org.junit.Test;
import org.mage.test.serverside.base.CardTestCommander4Players;

/** A própria bancada: uma partida de quatro roteiros joga turnos inteiros e acaba. Lugares aqui: A, D, C, B. */
public class BancadaTest extends CardTestCommander4Players {

    @Test
    public void partidaDeQuatroJogaTurnosInteirosEAcaba() {
        addCard(Zone.HAND, playerA, "Flame Rift");   // 4 de dano em cada jogador
        addCard(Zone.BATTLEFIELD, playerA, "Mountain", 2);
        setLife(playerB, 4);
        setLife(playerC, 4);
        setLife(playerD, 4);
        for (int rodada = 0; rodada < 3; rodada++) checkHandCount("rodada " + (rodada + 1), 1 + 4 * rodada, PhaseStep.UPKEEP, playerA, 1 + rodada);
        castSpell(9, PhaseStep.PRECOMBAT_MAIN, playerA, "Flame Rift");
        setStopAt(20, PhaseStep.END_TURN);
        execute();
        assertTurn(9);
        assertWonTheGame(playerA);
        assertLostTheGame(playerB);
        assertLostTheGame(playerC);
        assertLostTheGame(playerD);
        assertLife(playerA, 16);
    }
}
