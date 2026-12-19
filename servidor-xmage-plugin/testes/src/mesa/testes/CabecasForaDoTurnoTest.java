package mesa.testes;

import mage.constants.*;
import mage.counters.CounterType;
import mage.game.Game;
import mage.game.permanent.Permanent;
import org.junit.Assert;
import org.junit.Test;
import org.mage.test.player.TestPlayer;

import java.util.*;

/**
 * Two-Headed Giant: cartas que perguntam de quem é o turno. O turno é do time, então "é o seu turno" vale para os dois, e a
 * resposta não pode mudar conforme quem do time está com a vez (ver MesaCabecasEfeitos).
 */
public class CabecasForaDoTurnoTest extends PartidaDeCabecas {

    private void noCampo(TestPlayer p, String... nomes) { for (String n : nomes) addCard(Zone.BATTLEFIELD, p, n); }
    private void ate(int turno, PhaseStep etapa) { setStopAt(turno, etapa); execute(); }
    private void tamanho(int turno, TestPlayer quem, TestPlayer dono, String nome, int poder, int resistencia) {
        runCode(nome + " com a vez de " + quem.getName(), turno, PhaseStep.PRECOMBAT_MAIN, quem, (info, player, game) -> {
            game.applyEffects();
            Permanent p = acha(game, dono, nome);
            Assert.assertEquals(info, poder + "/" + resistencia, p.getPower().getValue() + "/" + p.getToughness().getValue());
        });
    }

    // ---------- efeitos permanentes ----------
    @Test
    public void enquantoNaoForOSeuTurno() {
        noCampo(playerB, "Glory of Warfare", "Grizzly Bears");   // +2/+0 no seu turno, +0/+2 fora dele
        noCampo(playerA, "Warden of the Wall");                  // voa fora do seu turno
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) {
            tamanho(1, p, playerB, "Grizzly Bears", 4, 2);
            tamanho(2, p, playerB, "Grizzly Bears", 2, 4);
        }
        for (int t = 1; t <= 2; t++) for (TestPlayer p : Arrays.asList(playerA, playerB, playerC)) {
            boolean voa = t == 2;
            runCode("turno " + t + " com a vez de " + p.getName(), t, PhaseStep.POSTCOMBAT_MAIN, p, (info, player, game) -> {
                game.applyEffects();
                Assert.assertEquals(info, voa, acha(game, playerA, "Warden of the Wall").hasAbility(mage.abilities.keyword.FlyingAbility.getInstance(), game));
            });
        }
        ate(2, PhaseStep.END_TURN);
    }

    @Test
    public void duranteOSeuTurnoViraCriatura() {
        noCampo(playerB, "Bello, Bard of the Brambles", "Glory of Warfare");   // custo 4: é 4/4 no seu turno
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC)) for (int t = 1; t <= 2; t++) {
            boolean criatura = t == 1;
            runCode("turno " + t + " com a vez de " + p.getName(), t, PhaseStep.PRECOMBAT_MAIN, p, (info, player, game) -> {
                game.applyEffects();
                Assert.assertEquals(info, criatura, acha(game, playerB, "Glory of Warfare").isCreature(game));
            });
        }
        ate(2, PhaseStep.BEGIN_COMBAT);
    }

    @Test
    public void cadaJogadorBaixaUmTerrenoAMais() {
        noCampo(playerA, "Rites of Flourishing");
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) { addCard(Zone.HAND, p, "Forest"); addCard(Zone.HAND, p, "Island"); }
        for (TestPlayer p : Arrays.asList(playerA, playerB)) { playLand(1, PhaseStep.PRECOMBAT_MAIN, p, "Forest"); playLand(1, PhaseStep.POSTCOMBAT_MAIN, p, "Island"); }
        for (TestPlayer p : Arrays.asList(playerC, playerD)) { playLand(2, PhaseStep.PRECOMBAT_MAIN, p, "Forest"); playLand(2, PhaseStep.POSTCOMBAT_MAIN, p, "Island"); }
        ve("limite de cada um", 1, PhaseStep.BEGIN_COMBAT, g -> {
            g.applyEffects();
            Assert.assertEquals("A", 2, playerA.getLandsPerTurn());
            Assert.assertEquals("B", 2, playerB.getLandsPerTurn());
            Assert.assertEquals("C", 1, playerC.getLandsPerTurn());
        });
        ate(2, PhaseStep.END_TURN);
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) assertPermanentCount(p, "Island", 1);
    }

    /** aqui quem importa é quem conjura, e não o dono da carta */
    @Test
    public void menosNoTurnoDeQuemConjura() {
        noCampo(playerA, "Defense Grid");   // cada mágica custa 3 a mais, menos no turno de quem a conjura
        for (TestPlayer p : Arrays.asList(playerB, playerD)) { addCard(Zone.BATTLEFIELD, p, "Mountain"); addCard(Zone.HAND, p, "Shock"); }
        checkPlayableAbility("B no turno dele", 1, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Shock", true);
        checkPlayableAbility("D fora do turno", 1, PhaseStep.PRECOMBAT_MAIN, playerD, "Cast Shock", false);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Shock", playerC);
        ate(1, PhaseStep.BEGIN_COMBAT);
        vidas(60, 58);
    }

    // ---------- "cada jogador, no turno dele" ----------
    @Test
    public void aPrimeiraMagicaDeCadaUmNoSeuTurnoEDeGraca() {
        noCampo(playerA, "Weftwalking");
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) addCard(Zone.HAND, p, "Shock");
        for (int t = 1; t <= 2; t++) for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD))
            checkPlayableAbility("turno " + t + " " + p.getName(), t, PhaseStep.PRECOMBAT_MAIN, p, "Cast Shock", (p == playerA || p == playerB) == (t == 1));
        ate(2, PhaseStep.BEGIN_COMBAT);
    }

    @Test
    public void cadaJogadorJogaDoExilioNoSeuTurno() {
        noCampo(playerA, "Mountain", "Mountain");
        addCard(Zone.HAND, playerA, "Share the Spoils");
        skipInitShuffling();
        for (TestPlayer p : Arrays.asList(playerA, playerB, playerC, playerD)) addCard(Zone.LIBRARY, p, "Island", 5);
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Share the Spoils");
        for (TestPlayer p : Arrays.asList(playerB, playerD)) checkPlayableAbility(p.getName(), 1, PhaseStep.POSTCOMBAT_MAIN, p, "Play Island", p == playerB);
        ate(1, PhaseStep.END_TURN);
    }

    @Test
    public void doCemiterioSoNoSeuTurno() {
        noCampo(playerB, "Festival of Embers", "Mountain");
        addCard(Zone.GRAVEYARD, playerB, "Shock");
        for (int t = 1; t <= 2; t++) checkPlayableAbility("turno " + t, t, PhaseStep.PRECOMBAT_MAIN, playerB, "Cast Shock", t == 1);
        ate(2, PhaseStep.BEGIN_COMBAT);
    }

    // ---------- "aquele jogador", na escolha do alvo ----------
    @Test
    public void juramentoEscolhePeloSegundo() {
        noCampo(playerA, "Oath of Druids", "Grizzly Bears", "Grizzly Bears", "Grizzly Bears");   // só o B tem menos criaturas que um oponente
        noCampo(playerD, "Hill Giant");
        removeAllCardsFromLibrary(playerB);
        addCard(Zone.LIBRARY, playerB, "Runeclaw Bear", 5);
        setStrictChooseMode(false);
        ate(1, PhaseStep.PRECOMBAT_MAIN);
        assertPermanentCount(playerB, "Runeclaw Bear", 1);
        assertPermanentCount(playerA, 4);
    }

    @Test
    public void criaturaQueAqueleJogadorControla() {
        noCampo(playerB, "Citadel Siege");   // Dragões: no combate de cada oponente, vire uma criatura daquele jogador
        noCampo(playerC, "Hill Giant");
        noCampo(playerD, "Grizzly Bears");
        setChoice(playerB, "Dragons");
        setStrictChooseMode(false);
        ve("uma de cada", 2, PhaseStep.DECLARE_ATTACKERS, g -> {
            Assert.assertTrue("do C", acha(g, playerC, "Hill Giant").isTapped());
            Assert.assertTrue("do D", acha(g, playerD, "Grizzly Bears").isTapped());
        });
        ate(2, PhaseStep.POSTCOMBAT_MAIN);
        assertTapped("Hill Giant", true);
        assertTapped("Grizzly Bears", true);
    }

    // ---------- gatilhos ----------
    @Test
    public void gatilhosDuranteOSeuTurnoPeloQueOParceiroFaz() {
        noCampo(playerB, "Ketramose, the New Dawn", "Attuned Hunter");   // exílio: compra 1 e perde 1; cartas saem do seu cemitério: marcador +1/+1
        addCard(Zone.GRAVEYARD, playerB, "Grizzly Bears");
        noCampo(playerA, "Swamp");
        addCard(Zone.HAND, playerA, "Cremate");
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerA, "Cremate", "Grizzly Bears");
        setStrictChooseMode(false);
        ate(1, PhaseStep.BEGIN_COMBAT);
        assertHandCount(playerB, 1);
        assertCounterCount(playerB, "Attuned Hunter", CounterType.P1P1, 1);
        vidas(59, 60);
    }

    @Test
    public void vidaGanhaNoCombatePeloSegundo() {
        noCampo(playerB, "Wax-Wane Witness", "Child of Night");   // ganhou ou perdeu vida no seu turno: +1/+0
        attack(1, playerB, "Child of Night", playerC);
        tamanhoNoFim(playerB, "Wax-Wane Witness", 3);
        ate(1, PhaseStep.END_TURN);
        vidas(62, 58);
    }
    private void tamanhoNoFim(TestPlayer dono, String nome, int poder) {
        ve("poder", 1, PhaseStep.POSTCOMBAT_MAIN, g -> Assert.assertEquals(poder, acha(g, dono, nome).getPower().getValue()));
    }

    @Test
    public void seNaoForOSeuTurnoNaoDisparaNoDoTime() {
        noCampo(playerA, "Lighthouse Chronologist");   // no 7º nível: no fim de cada turno que não é seu, joga outro
        addCounters(1, PhaseStep.UPKEEP, playerA, "Lighthouse Chronologist", CounterType.LEVEL, 7);
        List<String> quem = new ArrayList<>();
        for (int t = 1; t <= 5; t++) runCode("de quem", t, PhaseStep.POSTCOMBAT_MAIN, t == 2 || t == 5 ? playerC : playerA, (info, player, game) -> quem.add(game.isActivePlayer(playerA.getId()) ? "AB" : "CD"));
        setStrictChooseMode(false);
        ate(5, PhaseStep.END_TURN);
        Assert.assertEquals(Arrays.asList("AB", "CD", "AB", "AB", "CD"), quem);
    }

    @Test
    public void seNaoForOTurnoDeQuemConjurou() {
        noCampo(playerA, "Scytheclaw Raptor");   // quem conjura fora do próprio turno leva 4
        for (TestPlayer p : Arrays.asList(playerB, playerD)) { addCard(Zone.BATTLEFIELD, p, "Mountain"); addCard(Zone.HAND, p, "Shock"); }
        castSpell(1, PhaseStep.PRECOMBAT_MAIN, playerB, "Shock", playerC);
        castSpell(1, PhaseStep.POSTCOMBAT_MAIN, playerD, "Shock", playerA);
        ate(1, PhaseStep.END_TURN);
        vidas(58, 54);
    }

    @Test
    public void oJogadorAtacanteEODonoDaCriatura() {
        noCampo(playerC, "Contested Game Ball");   // ao levar dano de combate, o atacante ganha o controle dela
        noCampo(playerB, "Grizzly Bears");
        attack(1, playerB, "Grizzly Bears", playerC);
        setStrictChooseMode(false);
        ate(1, PhaseStep.POSTCOMBAT_MAIN);
        assertPermanentCount(playerB, "Contested Game Ball", 1);
    }

    // ---------- quem caiu ----------
    private void cai(TestPlayer p) {
        ve(p.getName() + " caiu", 1, PhaseStep.PRECOMBAT_MAIN, g -> {
            try { g.getClass().getMethod("setAusente", UUID.class, boolean.class).invoke(g, p.getId(), true); }
            catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        });
    }
    private void descartaPorQuemCaiu(TestPlayer ausente, TestPlayer presente) {
        addCard(Zone.HAND, ausente, "Swamp", 8);
        addCard(Zone.HAND, ausente, "Grizzly Bears", 1);
        addCard(Zone.HAND, presente, "Island", 7);
        cai(ausente);
        presente.addChoice("Grizzly Bears^Swamp");   // é o parceiro quem escolhe
        ate(2, PhaseStep.UPKEEP);
        assertHandCount(ausente, 7);
        assertGraveyardCount(ausente, "Grizzly Bears", 1);
        assertGraveyardCount(ausente, "Swamp", 1);
        assertHandCount(presente, 7);
    }
    @Test
    public void oParceiroDescartaPeloSegundoQueCaiu() { descartaPorQuemCaiu(playerB, playerA); }
    @Test
    public void oParceiroDescartaPeloPrimeiroQueCaiu() { descartaPorQuemCaiu(playerA, playerB); }
}
