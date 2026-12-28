package mesa.testes;

import mage.constants.*;
import mage.game.Game;
import mage.game.GameException;
import mage.game.MesaChefeJogo;
import mage.game.mulligan.MulliganType;
import org.junit.Test;

import java.io.FileNotFoundException;

/** Mundo 2, batalha 3 (A Balança): PlayerA contra o chefe (playerB). Os números vêm do plugin; aqui valem 5 e 10 (ver propriedades). */
public class BalancaTest extends PartidaDeTimes {
    static { System.setProperty("mesa.balanca.premio", "5"); System.setProperty("mesa.balanca.limite", "10"); }

    @Override
    protected Game novoJogo() { return new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 40, 7); }

    @Override
    protected Game createNewGameAndPlayers() throws GameException, FileNotFoundException {
        Game g = novoJogo();
        playerB = createPlayer(g, "A Balanca");
        playerA = createPlayer(g, "PlayerA");
        return g;
    }

    private static final int DO_TURNO = 1;   // nesta mesa quem começa também compra no turno 1
    private void ate(int turno) { setStopAt(turno, PhaseStep.UPKEEP); setStrictChooseMode(true); execute(); }

    @Test
    public void faixaDoPremioDaCarta() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm");   // 6 a mais
        ate(2);
        assertHandCount(playerA, DO_TURNO + 1);
        assertPermanentCount(playerA, "Craw Wurm", 1);
    }

    @Test
    public void abaixoDaFaixaNaoGanhaNada() {
        addCard(Zone.BATTLEFIELD, playerA, "Hill Giant");   // 3
        addCard(Zone.BATTLEFIELD, playerA, "Merfolk Looter");   // 4
        ate(2);
        assertHandCount(playerA, DO_TURNO + 0);
    }

    @Test
    public void noveAindaEPremio() {
        addCard(Zone.BATTLEFIELD, playerA, "Hill Giant", 3);
        ate(2);
        assertHandCount(playerA, DO_TURNO + 1);
        assertPermanentCount(playerA, "Hill Giant", 3);
    }

    @Test
    public void dezViraAMesa() {
        addCard(Zone.BATTLEFIELD, playerA, "Hill Giant", 3);
        addCard(Zone.BATTLEFIELD, playerA, "Merfolk Looter");
        addCard(Zone.BATTLEFIELD, playerA, "Forest");
        addCard(Zone.BATTLEFIELD, playerB, "Wall of Wood");   // 0/3: não pesa e não cai
        ate(2);
        assertPermanentCount(playerA, "Hill Giant", 0);
        assertPermanentCount(playerA, "Forest", 1);
        assertPermanentCount(playerB, "Wall of Wood", 1);
        assertHandCount(playerA, "Hill Giant", 3);
        assertHandCount(playerA, DO_TURNO + 4);   // as quatro criaturas, sem carta de prêmio
    }

    @Test
    public void oPesoDoOutroLadoDesconta() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm", 2);   // 12 contra 3
        addCard(Zone.BATTLEFIELD, playerB, "Hill Giant");
        ate(2);
        assertPermanentCount(playerA, "Craw Wurm", 2);
        assertHandCount(playerA, DO_TURNO + 1);
    }

    @Test
    public void quemVirouNaoDescarta() {
        addCard(Zone.BATTLEFIELD, playerA, "Hill Giant", 4);
        addCard(Zone.HAND, playerA, "Forest", 6);
        ate(2);
        assertHandCount(playerA, DO_TURNO + 10);
        assertGraveyardCount(playerA, 0);
    }

    @Test
    public void daParaResponderENaoVirar() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm", 2);
        addCard(Zone.HAND, playerA, "Fling");   // sacrifica uma: 6 a mais, e a virada não acontece
        addCard(Zone.BATTLEFIELD, playerA, "Mountain", 2);
        castSpell(1, PhaseStep.END_TURN, playerA, "Fling", playerB);
        setChoice(playerA, "Craw Wurm");
        ate(2);
        assertLife(playerB, 34);
        assertPermanentCount(playerA, "Craw Wurm", 1);
    }

    @Test
    public void soPesaNoProprioTurno() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm", 2);
        setStopAt(2, PhaseStep.UPKEEP); execute();
        assertPermanentCount(playerB, "Craw Wurm", 2);   // o turno 1 era do A
    }

    @Test
    public void aMesaDoChefeTambemVira() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm", 2);
        ate(3);
        assertPermanentCount(playerB, "Craw Wurm", 0);
        assertHandCount(playerB, "Craw Wurm", 2);
    }

    @Test
    public void fichaQueCaiSome() {
        addCard(Zone.HAND, playerA, "Roar of the Wurm");   // ficha 6/6
        addCard(Zone.BATTLEFIELD, playerA, "Forest", 7);
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Roar of the Wurm");
        ate(2);
        assertPermanentCount(playerA, "Wurm Token", 0);
        assertHandCount(playerA, DO_TURNO + 1);
    }

    @Test
    public void botNaoViraAPropriaMesa() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm");         // 6
        addCard(Zone.BATTLEFIELD, playerA, "Hill Giant");        // 3: diferença 3
        addCard(Zone.HAND, playerB, "Vastwood Gorger");          // 5/6: 8, pode
        addCard(Zone.HAND, playerB, "Vizzerdrix");               // 6/6: 9, pode
        addCard(Zone.HAND, playerB, "Krosan Cloudscraper");      // 13/13: passa
        addCard(Zone.HAND, playerB, "Doom Blade");               // tira o Hill Giant: 6, pode
        addCard(Zone.BATTLEFIELD, playerB, "Forest", 6);
        addCard(Zone.BATTLEFIELD, playerB, "Swamp", 4);
        addCard(Zone.BATTLEFIELD, playerB, "Island", 4);
        checkPlayableAbility("8", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Vastwood Gorger", true);
        checkPlayableAbility("9", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Vizzerdrix", true);
        checkPlayableAbility("16", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Krosan Cloudscraper", false);
        checkPlayableAbility("remocao", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Doom Blade", true);
        ate(3);
    }

    @Test
    public void botNaoTiraOContrapeso() {
        addCard(Zone.BATTLEFIELD, playerB, "Craw Wurm", 2);      // 12
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm");         // 6: diferença 6; matar o dele daria 12
        addCard(Zone.HAND, playerB, "Doom Blade");
        addCard(Zone.HAND, playerB, "Nekrataal");
        addCard(Zone.BATTLEFIELD, playerB, "Swamp", 4);
        checkPlayableAbility("magica", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Doom Blade", false);
        checkPlayableAbility("criatura que mata", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Nekrataal", false);
        ate(3);
    }

    /** roubar pesa em dobro: a criatura sai de lá e entra aqui */
    @Test
    public void botRoubaSeAMesaAguentar() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm");         // -6; com a ladra (2) e o Wurm do lado de cá: 8
        addCard(Zone.HAND, playerB, "Sower of Temptation");
        addCard(Zone.BATTLEFIELD, playerB, "Island", 4);
        checkPlayableAbility("rouba", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Sower of Temptation", true);
        ate(3);
    }

    @Test
    public void botNaoRoubaOQueViraAMesa() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm");
        addCard(Zone.BATTLEFIELD, playerB, "Hill Giant");        // -3; roubando: 11
        addCard(Zone.HAND, playerB, "Sower of Temptation");
        addCard(Zone.BATTLEFIELD, playerB, "Island", 4);
        checkPlayableAbility("rouba", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Sower of Temptation", false);
        ate(3);
    }

    @Test
    public void aCautelaNaoPrendeOJogador() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm");
        addCard(Zone.HAND, playerA, "Craw Wurm");
        addCard(Zone.BATTLEFIELD, playerA, "Forest", 6);
        checkPlayableAbility("livre", 1, PhaseStep.PRECOMBAT_MAIN, playerA, "Cast Craw Wurm", true);
        ate(2);
    }
}
