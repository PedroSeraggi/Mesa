package mesa.testes;

import mage.constants.PhaseStep;
import org.junit.Assert;
import org.junit.Test;

/** O bot do Two-Headed Giant em cenas em que a IA de duelo erra. Com -Dmesa.botAntigo=true rodam com o bot de sempre, para ver os erros. */
public class CabecasBotTest {
    private static final boolean NOVO = !Boolean.getBoolean("mesa.botAntigo");
    private static final int A = 0, B = 1, C = 2, D = 3;
    private static MesaDeBots mesa() { return new MesaDeBots(4, 5, NOVO, NOVO, NOVO, NOVO); }
    private static String[] x(int n, String nome) { String[] r = new String[n]; java.util.Arrays.fill(r, nome); return r; }

    // ---------- alvos ----------
    @Test
    public void mataAMaiorAmeacaDosDoisAdversarios() {
        MesaDeBots m = mesa().campo(A, x(3, "Swamp")).mao(A, "Murder").campo(C, "Memnite").campo(D, "Shivan Dragon").ate(1, PhaseStep.END_TURN);
        Assert.assertEquals("o dragão do 2º adversário", 0, m.quantos(D, "Shivan Dragon"));
        Assert.assertEquals(1, m.quantos(C, "Memnite"));
    }

    @Test
    public void gatilhoRuimNaoVaiNoParceiro() {
        MesaDeBots m = mesa().campo(B, x(4, "Mountain")).mao(B, "Flametongue Kavu").campo(A, "Serra Angel").campo(D, "Grizzly Bears").ate(1, PhaseStep.END_TURN);
        Assert.assertEquals("do parceiro", 1, m.quantos(A, "Serra Angel"));
        Assert.assertEquals("entrou", 1, m.quantos(B, "Flametongue Kavu"));
        Assert.assertEquals("do adversário", 0, m.quantos(D, "Grizzly Bears"));
    }

    @Test
    public void naoVarreAMesaDoParceiro() {
        MesaDeBots m = mesa().campo(B, x(4, "Plains")).mao(B, "Wrath of God").campo(A, "Serra Angel", "Shivan Dragon", "Air Elemental").campo(C, "Grizzly Bears").ate(1, PhaseStep.END_TURN);
        Assert.assertEquals(1, m.quantos(A, "Shivan Dragon"));
    }

    // ---------- jogar no turno do time ----------
    @Test
    public void osDoisJogamTudoNoMesmoTurno() {
        MesaDeBots m = mesa();
        for (int i : new int[]{A, B}) m.campo(i, x(3, "Forest")).mao(i, "Forest", "Grizzly Bears", "Runeclaw Bear");
        m.ate(1, PhaseStep.END_TURN);
        for (int i : new int[]{A, B}) {
            Assert.assertEquals("terreno de " + i, 4, m.quantos(i, "Forest"));
            Assert.assertEquals("criaturas de " + i, 2, m.quantos(i, "Grizzly Bears") + m.quantos(i, "Runeclaw Bear"));
        }
    }

    // ---------- ataque ----------
    @Test
    public void naoAtacaContraOBloqueadorDoOutroAdversario() {
        MesaDeBots m = mesa().campo(A, "Hill Giant").campo(D, "Craw Wurm").ate(1, PhaseStep.END_TURN);
        Assert.assertEquals(1, m.quantos(A, "Hill Giant"));
        Assert.assertEquals(60, m.vidaDe(C));
    }

    @Test
    public void atacamJuntosParaGanhar() {
        // um bloqueador para quatro atacantes: passam 9, e nenhum dos dois ganharia sozinho
        MesaDeBots m = mesa().campo(A, "Hill Giant", "Hill Giant").campo(B, "Hill Giant", "Hill Giant").campo(D, "Craw Wurm").vidas(60, 9).ate(1, PhaseStep.END_TURN);
        Assert.assertTrue("ganharam", m.p[A].hasWon() && m.p[B].hasWon());
    }

    @Test
    public void atacaQuandoEstaLivre() {
        MesaDeBots m = mesa().campo(B, "Hill Giant").ate(1, PhaseStep.END_TURN);
        Assert.assertEquals(57, m.vidaDe(C));
    }

    @Test
    public void naoAbreAGuardaParaPerderNaVolta() {
        MesaDeBots m = mesa().campo(A, "Hill Giant").campo(C, "Air Elemental", "Grizzly Bears").vidas(6, 60).ate(3, PhaseStep.UPKEEP);
        Assert.assertTrue("vida " + m.vidaDe(A), m.vidaDe(A) > 0);
    }

    @Test
    public void muitasPequenasAtacamContraPoucosBloqueadores() {
        MesaDeBots m = mesa().campo(B, x(8, "Grizzly Bears")).campo(C, "Craw Wurm").vidas(60, 20).ate(1, PhaseStep.END_TURN);
        Assert.assertTrue("vida " + m.vidaDe(C), m.vidaDe(C) <= 8);
    }

    // ---------- bloqueio ----------
    @Test
    public void oSegundoNaoJogaCriaturaFora() {
        MesaDeBots m = mesa().campo(A, "Craw Wurm").campo(D, "Memnite", "Memnite").ate(1, PhaseStep.END_TURN);
        Assert.assertEquals(2, m.quantos(D, "Memnite"));
        Assert.assertEquals(54, m.vidaDe(D));
    }

    @Test
    public void seguraParaOTimeNaoMorrer() {
        MesaDeBots m = mesa().campo(A, "Craw Wurm").campo(D, "Memnite").vidas(60, 5).ate(1, PhaseStep.END_TURN);
        Assert.assertEquals(5, m.vidaDe(D));
        Assert.assertEquals(0, m.quantos(D, "Memnite"));
    }

    @Test
    public void bloqueiamJuntosUmGrande() {
        // 3 + 3 matam o 6/4, que sozinho nenhum dos dois pararia
        MesaDeBots m = mesa().campo(A, "Craw Wurm").campo(C, "Hill Giant").campo(D, "Hill Giant").vidas(60, 5);
        m.ate(1, PhaseStep.END_TURN);
        Assert.assertTrue("ou não atacou, ou morreu", m.quantos(A, "Craw Wurm") == 0 || m.vidaDe(C) == 5);
    }
}
