package mesa.testes;

import mage.abilities.Ability;
import mage.abilities.common.PassAbility;
import mage.constants.*;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.GameException;
import mage.game.MesaGiganteJogo;
import mage.game.mulligan.MulliganType;
import mage.players.Player;
import org.junit.Assert;
import org.junit.Test;
import org.mage.test.player.TestPlayer;
import org.mage.test.serverside.base.impl.CardTestPlayerAPIImpl;

import java.io.FileNotFoundException;
import java.util.*;

/**
 * Retrato do 2v2 Gigante como ele é HOJE, inclusive onde difere da regra oficial (docs/two-headed-giant/regras.md).
 * Serve para o modo novo não mudar este sem querer. Os testes "difereDaRegra..." não são o comportamento desejado.
 * Times: A e B contra C e D. Ordem dos turnos: A, B, C, D.
 */
public class GiganteHojeTest extends CardTestPlayerAPIImpl {

    @Override
    protected Game createNewGameAndPlayers() throws GameException, FileNotFoundException {
        Game g = novoJogo();
        JogadorDeTeste.ligar(g.getClass());
        // a bancada senta cada um antes do anterior: criando de trás para a frente, a ordem fica A, B, C, D
        playerD = createPlayer(g, "PlayerD");
        playerC = createPlayer(g, "PlayerC");
        playerB = createPlayer(g, "PlayerB");
        playerA = createPlayer(g, "PlayerA");
        return g;
    }

    @Override
    protected TestPlayer createPlayer(String nome, RangeOfInfluence alcance) { return new JogadorDeTeste(nome, alcance); }

    protected Game novoJogo() {
        return new MesaGiganteJogo(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, MulliganType.GAME_DEFAULT.getMulligan(0), 60, 7);
    }

    private void vidas(int timeAB, int timeCD) {
        assertLife(playerA, timeAB); assertLife(playerB, timeAB);
        assertLife(playerC, timeCD); assertLife(playerD, timeCD);
    }

    private void veneno(TestPlayer p, int n) {
        runCode("veneno", 1, PhaseStep.PRECOMBAT_MAIN, playerA, (info, player, game) -> {
            Ability fonte = new PassAbility();
            fonte.setControllerId(playerC.getId());
            p.addCounters(CounterType.POISON.createInstance(n), playerC.getId(), fonte, game);
        });
    }

    // ---------- igual à regra ----------
    @Test
    public void parceiroNaoEOponente() {
        setStopAt(1, PhaseStep.UPKEEP);
        execute();
        Assert.assertEquals("oponentes de A", new HashSet<>(Arrays.asList(playerC.getId(), playerD.getId())), currentGame.getOpponents(playerA.getId()));
        Assert.assertEquals("oponentes de D", new HashSet<>(Arrays.asList(playerA.getId(), playerB.getId())), currentGame.getOpponents(playerD.getId()));
    }

    @Test
    public void danoEmCadaJogadorSomaNoTime() {
        addCard(Zone.HAND, playerA, "Flame Rift");   // 4 em cada jogador
        addCard(Zone.BATTLEFIELD, playerA, "Mountain", 2);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Flame Rift");
        setStopAt(1, PhaseStep.BEGIN_COMBAT);
        execute();
        vidas(52, 52);
    }

    @Test
    public void parceiroDoAtacadoPodeBloquear() {
        addCard(Zone.BATTLEFIELD, playerB, "Silvercoat Lion");
        addCard(Zone.BATTLEFIELD, playerD, "Grizzly Bears");
        attack(2, playerB, "Silvercoat Lion", playerC);
        block(2, playerD, "Grizzly Bears", "Silvercoat Lion");
        setStopAt(2, PhaseStep.POSTCOMBAT_MAIN);
        execute();
        assertGraveyardCount(playerB, "Silvercoat Lion", 1);
        assertGraveyardCount(playerD, "Grizzly Bears", 1);
        vidas(60, 60);
    }

    @Test
    public void venenoDoTimeNaoMataCom14() {
        veneno(playerA, 8);
        veneno(playerB, 6);
        setStopAt(1, PhaseStep.END_TURN);
        execute();
        assertHasNotLostTheGame(playerA);
        assertHasNotLostTheGame(playerB);
        Assert.assertEquals("veneno do time", 14, playerA.getCountersCount(CounterType.POISON));
        Assert.assertEquals("veneno do time", 14, playerB.getCountersCount(CounterType.POISON));
    }

    @Test
    public void venenoDoTimeMataCom15() {
        veneno(playerA, 8);
        veneno(playerB, 7);
        setStopAt(1, PhaseStep.END_TURN);
        execute();
        assertLostTheGame(playerA);
        assertLostTheGame(playerB);
        assertHasNotLostTheGame(playerC);
    }

    // ---------- diferente da regra ----------
    @Test
    public void difereDaRegra_cadaJogadorTemOSeuTurno() {
        List<String> ordem = new ArrayList<>();
        for (int t = 1; t <= 8; t++) runCode("turno " + t, t, PhaseStep.PRECOMBAT_MAIN, playerA, (info, player, game) -> ordem.add(game.getPlayer(game.getActivePlayerId()).getName()));
        setStopAt(8, PhaseStep.END_TURN);
        execute();
        Assert.assertEquals("ordem dos turnos", Arrays.asList("PlayerA", "PlayerB", "PlayerC", "PlayerD", "PlayerA", "PlayerB", "PlayerC", "PlayerD"), ordem);
    }

    @Test
    public void difereDaRegra_quemComecaCompra() {
        setStopAt(2, PhaseStep.PRECOMBAT_MAIN);
        execute();
        assertHandCount(playerA, 1);
        assertHandCount(playerB, 1);
    }

    @Test
    public void difereDaRegra_naoConjuraCriaturaNoTurnoDoParceiro() {
        addCard(Zone.HAND, playerB, "Grizzly Bears");
        addCard(Zone.BATTLEFIELD, playerB, "Forest", 2);
        checkPlayableAbility("turno do parceiro", 1, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Grizzly Bears", false);
        checkPlayableAbility("no proprio turno", 2, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Grizzly Bears", true);
        setStopAt(2, PhaseStep.END_TURN);
        execute();
    }

    @Test
    public void difereDaRegra_timeSoAtacaNoTurnoDoSegundo() {
        addCard(Zone.BATTLEFIELD, playerA, "Juggernaut");   // 5/3 que ataca todo combate se puder
        addCard(Zone.BATTLEFIELD, playerB, "Silvercoat Lion");
        checkLife("no turno do 1o ninguem ataca", 1, PhaseStep.END_TURN, playerC, 60);
        addTarget(playerA, playerC);   // obrigado a atacar, o motor só pergunta quem
        attack(2, playerB, "Silvercoat Lion", playerD);
        setStopAt(2, PhaseStep.POSTCOMBAT_MAIN);
        execute();
        vidas(60, 53);
    }

    /** O PR #37 muda este: com ele, o Leão bate com 5. */
    @Test
    public void difereDaRegra_ateOFimDoTurnoAcabaAntesDoAtaque() {
        addCard(Zone.BATTLEFIELD, playerA, "Silvercoat Lion");
        addCard(Zone.BATTLEFIELD, playerA, "Forest");
        addCard(Zone.HAND, playerA, "Giant Growth");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Giant Growth", "Silvercoat Lion");
        checkPT("no turno do 1o", 1, PhaseStep.END_TURN, playerA, "Silvercoat Lion", 5, 5);
        attack(2, playerA, "Silvercoat Lion", playerC);
        setStopAt(2, PhaseStep.POSTCOMBAT_MAIN);
        execute();
        vidas(60, 58);
    }

    @Test
    public void difereDaRegra_vidaSoIgualaNaChecagemSeguinte() {
        int[] lida = new int[2];
        runCode("perde 3 e le na hora", 1, PhaseStep.PRECOMBAT_MAIN, playerA, (info, player, game) -> {
            playerA.loseLife(3, game, null, false);
            lida[0] = playerA.getLife();
            lida[1] = playerB.getLife();
        });
        setStopAt(1, PhaseStep.END_TURN);
        execute();
        Assert.assertEquals("A na hora", 57, lida[0]);
        Assert.assertEquals("B na hora, ainda com o total velho", 60, lida[1]);
        vidas(57, 60);
    }

    @Test
    public void difereDaRegra_turnoExtraESoDeQuemGanhou() {
        addCard(Zone.HAND, playerA, "Time Walk");
        addCard(Zone.BATTLEFIELD, playerA, "Island", 2);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Time Walk");
        List<String> ordem = new ArrayList<>();
        for (int t = 1; t <= 4; t++) runCode("turno " + t, t, PhaseStep.END_TURN, playerA, (info, player, game) -> ordem.add(game.getPlayer(game.getActivePlayerId()).getName()));
        setStopAt(5, PhaseStep.UPKEEP);
        execute();
        Assert.assertEquals("ordem dos turnos", Arrays.asList("PlayerA", "PlayerA", "PlayerB", "PlayerC"), ordem);
    }

    /** O time perde junto, mas o servidor não encerra: sobram dois jogadores, e quem declara a vitória é a ponte. */
    @Test
    public void difereDaRegra_timePerdeMasOServidorNaoEncerra() {
        addCard(Zone.HAND, playerA, "Flame Rift");
        addCard(Zone.BATTLEFIELD, playerA, "Mountain", 2);
        setLife(playerC, 8);
        setLife(playerD, 8);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Flame Rift");
        setStopAt(1, PhaseStep.END_TURN);
        execute();
        assertLostTheGame(playerC);
        assertLostTheGame(playerD);
        for (Player p : Arrays.asList(playerA, playerB)) { assertHasNotLostTheGame(p); assertHasNotWonTheGame(p); }
        Assert.assertFalse("a partida segue aberta no servidor", currentGame.hasEnded());
    }

    @Test
    public void difereDaRegra_quemDesisteNaoDerrubaOParceiro() {
        concede(1, PhaseStep.PRECOMBAT_MAIN, playerC);
        setStopAt(1, PhaseStep.END_TURN);
        execute();
        assertLostTheGame(playerC);
        assertHasNotLostTheGame(playerD);
    }
}
