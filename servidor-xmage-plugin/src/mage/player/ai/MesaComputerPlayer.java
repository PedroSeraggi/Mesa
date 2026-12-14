package mage.player.ai;

import mage.abilities.ActivatedAbility;
import mage.abilities.mana.ManaAbility;
import mage.constants.RangeOfInfluence;
import mage.game.Game;
import mage.game.permanent.Permanent;
import mage.players.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Bot da Mesa: a mesma IA "mad" do XMage (ComputerPlayerControllableProxy / ComputerPlayer7), com três mudanças:
 *
 * 1. Passa na hora quando não tem nenhuma jogada possível além de gerar mana (com ou sem algo na pilha, em
 *    qualquer etapa): antes ele simulava tudo a cada prioridade e travava o turno do jogador a cada passo.
 *    A IA original simula todas as jogadas a cada prioridade, mesmo quando só pode passar. Com a mesa cheia,
 *    isso gastava o tempo máximo inteiro antes de cada efeito resolver.
 *
 * 2. Tempo máximo por decisão: no máximo LIMITE_SEGUNDOS (o XMage usa nível x 3: 30 s no nível 10);
 *    os chefes podem pensar um pouco mais (LIMITE_CHEFE).
 *
 * 3. Chefes agressivos (Papai Noel, Chefe do dia, Krenko): a IA original só ataca com uma criatura se nenhum
 *    bloqueador puder matá-la ("ataque 100% seguro"), então um oponente com um bloqueador grande segurava o chefe
 *    para sempre. Depois da decisão normal, o chefe também ataca com as criaturas que, no pior bloqueio, ao menos
 *    levam o bloqueador junto numa troca justa (o atacante não vale muito mais que o bloqueador: um 8/2 não troca
 *    com um 2/1). Quando está ganhando (mais vida e mais criaturas), a margem da troca fica um pouco maior.
 *
 * 4. Mesa cheia, IA mais leve: a IA simula as jogadas possíveis, e com muitas permanentes a árvore de simulação explodia
 *    (memória acabando e a partida travando). A partir de MESA_CHEIA permanentes, ela olha menos jogadas à frente,
 *    simula menos nós e pensa por menos tempo; com a mesa voltando ao normal, volta ao normal.
 *
 * Entra no lugar do "Computer - mad" no config.xml do servidor (a ponte da Mesa ajusta isso sozinha).
 */
public class MesaComputerPlayer extends ComputerPlayerControllableProxy {

    static final int LIMITE_SEGUNDOS = 10, LIMITE_CHEFE = 12;
    static final int MARGEM_TROCA = 1, MARGEM_GANHANDO = 3;   // quanto o atacante pode valer a mais que o bloqueador

    static final int MESA_CHEIA = 20, MESA_LOTADA = 35;
    private final boolean chefe;
    private int depthBase = -1, nodesBase = -1, tempoBase = -1;
    private int estouros = 0;   // quantas vezes a memória acabou ao pensar nesta partida

    public MesaComputerPlayer(String name, RangeOfInfluence range, int skill) {
        super(name, range, skill);
        chefe = ehChefe(name);
        setMaxThinkTimeSecs(Math.max(3, Math.min(skill * 3, chefe ? LIMITE_CHEFE : LIMITE_SEGUNDOS)));
        depthBase = maxDepth; nodesBase = maxNodes; tempoBase = maxThinkTimeSecs;
    }

    public MesaComputerPlayer(final MesaComputerPlayer player) {
        super(player);
        this.chefe = player.chefe;
        this.depthBase = player.depthBase; this.nodesBase = player.nodesBase; this.tempoBase = player.tempoBase; this.estouros = player.estouros;
    }

    /** Ajusta o tamanho da simulação ao tamanho da mesa (só na partida de verdade). */
    private void ajustarAoTamanhoDaMesa(Game game) {
        if (depthBase < 0) return;
        int n = game.getBattlefield().getAllActivePermanents().size();
        // PC com pouca memória (o XMage local recebe 1,5 GB em PCs de ~6 GB): conta como mesa maior
        long maxMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        if (maxMb < 2500) n += 10;
        if (estouros >= 2) {   // estourou de novo mesmo pensando menos: só a jogada mais simples, quase sem simular
            maxDepth = 1; maxNodes = 100; maxThinkTimeSecs = 2;
            return;
        }
        if (estouros == 1) n += 15;   // estourou uma vez: pensa como se a mesa estivesse lotada
        if (n >= MESA_LOTADA) {
            maxDepth = Math.max(2, depthBase / 3); maxNodes = Math.max(300, nodesBase / 8); maxThinkTimeSecs = Math.min(4, Math.max(2, tempoBase / 2));
        } else if (n >= MESA_CHEIA) {
            maxDepth = Math.max(3, depthBase / 2); maxNodes = Math.max(800, nodesBase / 3); maxThinkTimeSecs = Math.min(8, Math.max(3, tempoBase / 2));
        } else {
            maxDepth = depthBase; maxNodes = nodesBase; maxThinkTimeSecs = tempoBase;
        }
    }

    static boolean ehChefe(String nome) {
        return nome != null && (nome.startsWith("Chefe · ") || nome.contains("Krenko") || nome.contains("Papai Noel"));
    }

    @Override
    public MesaComputerPlayer copy() {
        return new MesaComputerPlayer(this);
    }

    @Override
    public boolean priority(Game game) {
        if (!game.isSimulation() && isGameUnderControl()) ajustarAoTamanhoDaMesa(game);
        // só na partida de verdade, com o bot jogando por ele mesmo (não em simulação nem controlado por outro jogador)
        if (!game.isSimulation() && isGameUnderControl() && semResposta(game)) {
            game.getState().setPriorityPlayerId(playerId);
            game.firePriorityEvent(playerId);
            pass(game);
            return false;
        }
        if (game.isSimulation()) return super.priority(game);
        try {
            return super.priority(game);
        } catch (OutOfMemoryError e) {
            // 6. Mesa cheia em PC com pouca memória: a árvore de simulação estourava a memória e o XMage
            //    encerrava a partida ("GC overhead limit exceeded"). A árvore é descartada aqui; o bot passa a vez
            //    e na próxima decisão pensa bem menos (e, se estourar de novo, quase nada), então volta a jogar normalmente.
            estouros++;
            System.err.println("MesaComputerPlayer: memória acabou ao pensar, passando a vez");
            System.gc();
            try { pass(game); } catch (Throwable ignorado) { }
            return false;
        } catch (RuntimeException e) {
            // 5. Erro interno da IA do XMage ao simular (ex.: NullPointerException em ComputerPlayer6.addActionsTimed
            //    com a pilha cheia): antes derrubava a partida inteira ("Game error"). Agora o bot só passa a vez.
            System.err.println("MesaComputerPlayer: erro da IA, passando a vez - " + e);
            try { pass(game); } catch (RuntimeException ignorado) { }
            return false;
        }
    }

    /** Nada para fazer agora além de gerar mana: não há o que simular. */
    private boolean semResposta(Game game) {
        try {
            List<ActivatedAbility> jogaveis = getPlayable(game, true);
            for (ActivatedAbility a : jogaveis) {
                if (!(a instanceof ManaAbility)) return false;
            }
            return true;
        } catch (Exception e) {
            return false;   // na dúvida, deixa a IA original decidir
        }
    }

    @Override
    public void selectAttackers(Game game, UUID attackingPlayerId) {
        super.selectAttackers(game, attackingPlayerId);   // a decisão normal (inclui "ataco com tudo se der para matar")
        if (!chefe || game.isSimulation() || !isGameUnderControl()) return;
        try {
            atacarComTrocasJustas(game);
        } catch (Exception e) {
            // na dúvida, fica com a decisão da IA original
        }
    }

    /** Valor de uma criatura para comparar trocas: custo de mana + poder + resistência. */
    private static int valor(Permanent p, Game game) {
        return p.getManaValue() + Math.max(0, p.getPower().getValue()) + Math.max(0, p.getToughness().getValue());
    }

    private void atacarComTrocasJustas(Game game) {
        UUID defensor = null;
        for (UUID o : game.getOpponents(playerId, true)) {
            Player op = game.getPlayer(o);
            if (op != null && op.isInGame()) { defensor = o; break; }
        }
        if (defensor == null) return;
        Player op = game.getPlayer(defensor);
        List<Permanent> bloqueadores = op.getAvailableBlockers(game);
        List<Permanent> meus = getAvailableAttackers(defensor, game);
        if (meus.isEmpty()) return;
        int minhasCriaturas = 0, deles = 0;
        for (Permanent p : game.getBattlefield().getAllActivePermanents(playerId)) if (p.isCreature(game)) minhasCriaturas++;
        for (Permanent p : game.getBattlefield().getAllActivePermanents(defensor)) if (p.isCreature(game)) deles++;
        boolean ganhando = getLife() > op.getLife() && minhasCriaturas > deles;
        int margem = ganhando ? MARGEM_GANHANDO : MARGEM_TROCA;
        List<UUID> jaAtacando = new ArrayList<>(game.getCombat().getAttackers());
        for (Permanent a : meus) {
            if (jaAtacando.contains(a.getId()) || a.getPower().getValue() <= 0) continue;
            boolean vale = true;
            for (Permanent b : bloqueadores) {
                if (!b.canBlock(a.getId(), game)) continue;
                boolean bMataA = b.getPower().getValue() >= a.getToughness().getValue();
                if (!bMataA) continue;                                          // esse bloqueio não mata o atacante
                boolean aMataB = a.getPower().getValue() >= b.getToughness().getValue();
                if (!aMataB || valor(a, game) > valor(b, game) + margem) { vale = false; break; }   // morre de graça ou troca ruim
            }
            if (vale) declareAttacker(a.getId(), defensor, game, false);
        }
    }
}
