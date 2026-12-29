package mesa.testes;

import mage.constants.*;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.GameException;
import mage.game.MesaChefeJogo;
import mage.game.MesaChefeSheoldred;
import mage.game.mulligan.MulliganType;
import mage.game.permanent.Permanent;
import org.junit.Assert;
import org.junit.Test;

import java.io.FileNotFoundException;

/** Mundo 2, batalha 15 (Sheoldred): PlayerA contra a chefe (playerB, 30 de vida e quatro Vozes de 15). Ela canta nos turnos pares: Dor, Sacrifício, Mortos, Esquecimento. */
public class SheoldredTest extends PartidaDeTimes {
    static final String DOR = "Voz da Dor", SAC = "Voz do Sacrifício", MORTOS = "Voz dos Mortos", ESQ = "Voz do Esquecimento";
    @Override
    protected Game novoJogo() { return new MesaChefeJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 40, 7); }

    @Override
    protected Game createNewGameAndPlayers() throws GameException, FileNotFoundException {
        Game g = novoJogo();
        playerB = createPlayer(g, "Sheoldred");
        playerA = createPlayer(g, "PlayerA");
        return g;
    }
    private void roda(int turno, PhaseStep passo) { setStopAt(turno, passo); setStrictChooseMode(true); execute(); }
    private int lealdade(String voz) { for (Permanent p : currentGame.getBattlefield().getAllActivePermanents(playerB.getId())) if (voz.equals(p.getName())) return p.getCounters(currentGame).getCount(CounterType.LOYALTY); return 0; }

    @Test
    public void comecaComQuatroVozes() {
        roda(1, PhaseStep.PRECOMBAT_MAIN);
        for (String v : MesaChefeSheoldred.VOZES) Assert.assertEquals(v, 15, lealdade(v));
        assertLife(playerB, 30); assertLife(playerA, 40);
    }

    @Test
    public void comUmaVozVivaElaNaoPerdeVida() {
        addCard(Zone.HAND, playerA, "Lightning Bolt"); addCard(Zone.HAND, playerA, "Blood Tithe"); addCard(Zone.BATTLEFIELD, playerA, "Badlands", 5);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Lightning Bolt", playerB);   // dano
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerA, "Blood Tithe");             // perda de vida
        roda(1, PhaseStep.END_TURN);
        assertLife(playerB, 30);
    }

    @Test
    public void destruirNaoCala() {
        addCard(Zone.HAND, playerA, "Hero's Downfall"); addCard(Zone.HAND, playerA, "Vindicate"); addCard(Zone.HAND, playerA, "Swords to Plowshares"); addCard(Zone.BATTLEFIELD, playerA, "Scrubland", 6);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Hero's Downfall", DOR);
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerA, "Vindicate", SAC);
        roda(1, PhaseStep.END_TURN);
        Assert.assertEquals(15, lealdade(DOR)); Assert.assertEquals(15, lealdade(SAC));
    }

    @Test
    public void aDorTiraDoisPorCarta() {
        roda(3, PhaseStep.PRECOMBAT_MAIN);   // canta no turno 2; no 3 o jogador compra uma
        assertLife(playerA, 38);
    }

    @Test
    public void ataqueCalaEVoltaAFavor() {
        addCard(Zone.BATTLEFIELD, playerA, "Worldspine Wurm");
        attack(1, playerA, "Worldspine Wurm", DOR);
        roda(3, PhaseStep.PRECOMBAT_MAIN);   // calada no turno 1: não dói e a compra do turno 3 dá 2
        assertPermanentCount(playerB, DOR, 0); assertPermanentCount(playerB, SAC, 1);
        assertLife(playerA, 42);
    }

    /** um ataque de 6 fere mas não cala; só quando a soma chega a 15 */
    @Test
    public void seisDeDanoNaoCala() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm", 2);
        attack(1, playerA, "Craw Wurm", DOR); attack(1, playerA, "Craw Wurm", DOR);
        roda(1, PhaseStep.POSTCOMBAT_MAIN);
        Assert.assertEquals(3, lealdade(DOR)); assertPermanentCount(playerB, DOR, 1); assertLife(playerB, 30);
    }

    @Test
    public void sacrificioEDepoisOsMortos() {
        addCard(Zone.BATTLEFIELD, playerA, "Craw Wurm");
        setChoice(playerA, "Craw Wurm");
        roda(6, PhaseStep.PRECOMBAT_MAIN);   // turno 4: sacrifica; turno 6: volta do lado dela
        assertPermanentCount(playerA, "Craw Wurm", 0); assertPermanentCount(playerB, "Craw Wurm", 1);
    }

    @Test
    public void calarOsMortosTrazParaMim() {
        addCard(Zone.BATTLEFIELD, playerA, "Worldspine Wurm"); addCard(Zone.GRAVEYARD, playerB, "Colossal Dreadmaw"); addCard(Zone.GRAVEYARD, playerA, "Grizzly Bears");
        attack(1, playerA, "Worldspine Wurm", MORTOS);
        roda(1, PhaseStep.POSTCOMBAT_MAIN);
        assertPermanentCount(playerA, "Colossal Dreadmaw", 1); assertGraveyardCount(playerA, "Grizzly Bears", 1);
    }

    @Test
    public void calarOSacrificioMataUmaDela() {
        addCard(Zone.BATTLEFIELD, playerA, "Worldspine Wurm"); addCard(Zone.BATTLEFIELD, playerB, "Hill Giant"); addCard(Zone.BATTLEFIELD, playerB, "Colossal Dreadmaw");
        attack(1, playerA, "Worldspine Wurm", SAC); setChoice(playerA, "Colossal Dreadmaw");
        roda(1, PhaseStep.POSTCOMBAT_MAIN);
        assertGraveyardCount(playerB, "Colossal Dreadmaw", 1); assertPermanentCount(playerB, "Hill Giant", 1);
    }

    @Test
    public void aUltimaVozAbreASheoldred() {
        addCard(Zone.BATTLEFIELD, playerA, "Worldspine Wurm", 4); addCard(Zone.HAND, playerA, "Lightning Bolt"); addCard(Zone.BATTLEFIELD, playerA, "Mountain", 1);
        attack(1, playerA, "Worldspine Wurm", DOR); attack(1, playerA, "Worldspine Wurm", SAC); attack(1, playerA, "Worldspine Wurm", MORTOS); attack(1, playerA, "Worldspine Wurm", ESQ);
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerA, "Lightning Bolt", playerB);
        setStopAt(1, PhaseStep.END_TURN); execute();
        for (String v : MesaChefeSheoldred.VOZES) assertPermanentCount(playerB, v, 0);
        assertLife(playerB, 27);
    }

    /** cada Voz calada dá o troco dela, a comandante desce de graça e o poder da carta passa a valer (o jogador compra: perde 2) */
    @Test
    public void naFuriaAComandanteDesce() {
        addCard(Zone.COMMAND, playerB, "Sheoldred, the Apocalypse"); addCard(Zone.BATTLEFIELD, playerA, "Worldspine Wurm", 4); addCard(Zone.GRAVEYARD, playerA, "Colossal Dreadmaw"); addCard(Zone.HAND, playerB, "Swamp", 1);
        attack(1, playerA, "Worldspine Wurm", DOR); attack(1, playerA, "Worldspine Wurm", SAC); attack(1, playerA, "Worldspine Wurm", MORTOS); attack(1, playerA, "Worldspine Wurm", ESQ);
        setStopAt(1, PhaseStep.END_TURN); execute();
        assertPermanentCount(playerB, "Sheoldred, the Apocalypse", 1); assertPermanentCount(playerA, "Colossal Dreadmaw", 1);
        Assert.assertEquals("a Sheoldred descartou uma", 1, playerB.getGraveyard().size());
    }

    /** com Voz viva o XMage nem deixa conjurar a comandante, e ninguém ataca a jogadora */
    @Test
    public void comVozVivaElaFicaNaTorre() {
        addCard(Zone.COMMAND, playerB, "Sheoldred, the Apocalypse"); addCard(Zone.BATTLEFIELD, playerB, "Swamp", 6); addCard(Zone.BATTLEFIELD, playerA, "Hill Giant");
        checkPlayableAbility("na torre", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Sheoldred", false);
        roda(2, PhaseStep.END_TURN);
        for (Permanent p : currentGame.getBattlefield().getAllActivePermanents(playerA.getId())) if ("Hill Giant".equals(p.getName())) {
            Assert.assertFalse("não ataca a jogadora", p.canAttack(playerB.getId(), currentGame));
        }
    }
}
