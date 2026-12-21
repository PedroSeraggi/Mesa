package mesa.testes;

import mage.constants.*;
import org.junit.Assert;
import org.junit.Test;
import org.mage.test.player.TestPlayer;

import java.util.*;

/** Two-Headed Giant, fase 3: gatilhos de começo de etapa (805.4d) e prioridade do time (805.5). */
public class CabecasGatilhosTest extends PartidaDeCabecas {

    // ---------- gatilhos ----------
    @Test
    public void suaManutencaoDisparaParaCadaUm() {
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC)) addCard(Zone.BATTLEFIELD, p, "Phyrexian Arena");   // sua manutencao: compra 1 e perde 1
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        assertHandCount(playerA, 1);
        assertHandCount(playerB, 1);
        assertHandCount(playerC, 0);
        vidas(58, 60);
    }

    /** "cada manutenção", sem falar do jogador, sai uma vez por turno do time, de quem quer que seja */
    @Test
    public void cadaManutencaoDisparaUmaVez() {
        addCard(Zone.BATTLEFIELD, playerB, "Verdant Force");   // cada manutencao: um Saproling
        addCard(Zone.BATTLEFIELD, playerC, "Verdant Force");
        setStopAt(2, PhaseStep.PRECOMBAT_MAIN);
        execute();
        assertPermanentCount(playerB, "Saproling Token", 2);
        assertPermanentCount(playerC, "Saproling Token", 2);
    }

    /** "cada jogador... aquele jogador" sai para os dois */
    @Test
    public void cadaJogadorComAqueleJogadorDisparaParaOsDois() {
        addCard(Zone.BATTLEFIELD, playerC, "Howling Mine");   // etapa de compra de cada jogador: aquele jogador compra mais uma
        setStopAt(3, PhaseStep.PRECOMBAT_MAIN);
        execute();
        assertHandCount(playerC, 2);
        assertHandCount(playerD, 2);
        assertHandCount(playerA, 2);   // no turno 1 o time pulou a etapa inteira
        assertHandCount(playerB, 2);
    }

    /** 805.4d: "etapa final de cada oponente" sem falar do oponente sai uma vez só */
    @Test
    public void cadaOponenteSemFalarDeleDisparaUmaVez() {
        addCard(Zone.BATTLEFIELD, playerA, "Luminarch Ascension");
        setChoice(playerA, true, 1);
        setStopAt(3, PhaseStep.UPKEEP);
        execute();
        assertCounterCount(playerA, "Luminarch Ascension", mage.counters.CounterType.QUEST, 1);
    }

    @Test
    public void jogadorEncantadoDisparaNaManutencaoDele() {
        addCard(Zone.BATTLEFIELD, playerC, "Island", 3);
        addCard(Zone.HAND, playerC, "Curse of the Bloody Tome");   // manutencao do jogador encantado: ele tritura duas
        castSpell(2, PhaseStep.PRECOMBAT_MAIN, playerC, "Curse of the Bloody Tome", playerB);
        setStopAt(3, PhaseStep.PRECOMBAT_MAIN);
        execute();
        assertGraveyardCount(playerB, 2);
        assertGraveyardCount(playerA, 0);
    }

    @Test
    public void naSuaProximaManutencaoValeParaOSegundo() {
        addCard(Zone.HAND, playerB, "Summoner's Pact");   // na sua proxima manutencao, pague ou perca
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Summoner's Pact");
        setStopAt(5, PhaseStep.UPKEEP);
        setStrictChooseMode(false);
        execute();
        venceu(playerC, playerD, playerA, playerB);
        assertTurn(3);
    }

    @Test
    public void comecoDoCombateDoSegundo() {
        addCard(Zone.BATTLEFIELD, playerB, "Goblin Rabblemaster");   // comeco do combate no seu turno: um Goblin
        setStopAt(2, PhaseStep.POSTCOMBAT_MAIN);
        execute();
        assertPermanentCount(playerB, "Goblin Token", 1);
    }

    /** o vigia que conta as fases principais não pode contar dobrado: a segunda fase é a segunda mesmo */
    @Test
    public void segundaFasePrincipalDoSegundo() {
        for (TestPlayer p : Arrays.asList(playerA, playerB)) addCard(Zone.BATTLEFIELD, p, "Ninja Pizza");   // sua segunda fase principal: uma Comida
        checkPermanentCount("na primeira ainda nao", 1, PhaseStep.BEGIN_COMBAT, playerA, "Food Token", 0);
        checkPermanentCount("na primeira ainda nao", 1, PhaseStep.BEGIN_COMBAT, playerB, "Food Token", 0);
        setStopAt(1, PhaseStep.END_TURN);
        execute();
        assertPermanentCount(playerA, "Food Token", 1);
        assertPermanentCount(playerB, "Food Token", 1);
    }

    /** o "jogador ativo" de um gatilho de etapa é o daquela etapa: a Cidadela cobra os terrenos do B, não os do A */
    @Test
    public void oJogadorAtivoDoGatilhoEODaEtapa() {
        addCard(Zone.BATTLEFIELD, playerC, "Citadel of Pain");   // etapa final de cada jogador: X de dano, X = terrenos desvirados dele
        addCard(Zone.BATTLEFIELD, playerB, "Forest", 3);
        setStopAt(2, PhaseStep.UPKEEP);
        execute();
        vidas(57, 60);
    }

    /** os tipos de texto que decidem entre uma e duas vezes, tirados de cartas de verdade */
    @Test
    public void textosQueSaemUmaOuDuasVezes() throws Exception {
        java.lang.reflect.Method fala = currentGame.getClass().getDeclaredMethod("falaDaqueleJogador", String.class);
        fala.setAccessible(true);
        String[] duas = {
                "At the beginning of each player's draw step, that player draws an additional card.",
                "At the beginning of each player's upkeep, {this} deals 1 damage to them.",                                                   // Roiling Vortex
                "At the beginning of each opponent's upkeep, they lose 1 life and you put a -1/-1 counter on up to one target creature they control.",
                "At the beginning of each end step, if that player didn't cast a spell this turn, {this} deals 2 damage to that player.",     // Impatience
                "At the beginning of each player's first main phase, add {G}{G}."};                                                           // Eladamri's Vineyard
        String[] uma = {
                "At the beginning of each upkeep, create a 1/1 green Saproling creature token.",
                "At the beginning of each opponent's end step, if you didn't lose life this turn, you may put a quest counter on {this}.",
                "At the beginning of each end step, each opponent loses life equal to the life that player lost this turn.",                // Archfiend of Despair
                "At the beginning of each player's end step, if an artifact entered the battlefield under your control this turn, look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.",
                "At the beginning of each player's end step, draw a card for each opponent who drew two or more cards this turn, then create a Treasure token for each opponent who had two or more lands enter the battlefield under their control this turn."};
        for (String s : duas) Assert.assertEquals(s, true, fala.invoke(null, s));
        for (String s : uma) Assert.assertEquals(s, false, fala.invoke(null, s));
    }

    // ---------- prioridade ----------
    /** B responde ao A, e o A volta a ter a vez antes de os oponentes agirem */
    @Test
    public void oTimeSoPassaQuandoOsDoisPassam() {
        addCard(Zone.BATTLEFIELD, playerA, "Forest", 2);
        addCard(Zone.HAND, playerA, "Grizzly Bears");
        addCard(Zone.BATTLEFIELD, playerB, "Forest");
        addCard(Zone.BATTLEFIELD, playerB, "Silvercoat Lion");
        addCard(Zone.HAND, playerB, "Giant Growth");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Grizzly Bears");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Giant Growth", "Silvercoat Lion", "Grizzly Bears");
        JogadorDeTeste.anotarVez(1, PhaseStep.PRECOMBAT_MAIN);
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals("AABBACD" + "ABCD" + "ABCD", JogadorDeTeste.VEZ.toString());
    }

    /** o mesmo do outro lado: D responde, C volta a ter a vez, e só então o time ativo */
    @Test
    public void oTimeDefensorTambemSoPassaJunto() {
        addCard(Zone.BATTLEFIELD, playerA, "Forest", 2);
        addCard(Zone.HAND, playerA, "Grizzly Bears");
        addCard(Zone.BATTLEFIELD, playerD, "Island", 2);
        addCard(Zone.HAND, playerD, "Counterspell");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Grizzly Bears");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerD, "Counterspell", "Grizzly Bears", "Grizzly Bears");
        JogadorDeTeste.anotarVez(1, PhaseStep.PRECOMBAT_MAIN);
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        assertGraveyardCount(playerA, "Grizzly Bears", 1);
        Assert.assertEquals("AABCDDCAB" + "ABCD", JogadorDeTeste.VEZ.toString());
    }

    /** o jogador humano do XMage pula etapas sozinho comparando-se com "o jogador ativo": quem tem a vez no time ativo tem de se ver como ele */
    @Test
    public void quemTemAVezSeVeComoOAtivo() {
        List<String> visto = new ArrayList<>();
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD))
            runCode("visto por " + p.getName(), 1, PhaseStep.PRECOMBAT_MAIN, p, (info, player, game) -> visto.add(player.getName().charAt(6) + "ve" + game.getPlayer(game.getActivePlayerId()).getName().charAt(6)));
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        Assert.assertEquals(Arrays.asList("AveA", "BveB", "CveA", "DveA"), visto);
    }
}
