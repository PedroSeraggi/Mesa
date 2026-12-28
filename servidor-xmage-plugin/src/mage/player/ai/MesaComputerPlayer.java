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
 * 5. Comandante que voltaria para a mão fica na mão: a IA original sempre o mandava para a zona de comando e pagava 2 a mais
 *    na vez seguinte. Com a mão cheia ele vai para a zona, senão seria descartado no fim do turno.
 *
 * Entra no lugar do "Computer - mad" no config.xml do servidor (a ponte da Mesa ajusta isso sozinha).
 *
 * 6. A nota de uma jogada só sai com a pilha vazia: a IA original parava de olhar no limite de jogadas mesmo com a mágica ainda na pilha.
 *    Com a mesa cheia (3 jogadas à frente), uma mágica que disparasse outra habilidade ("sempre que você conjurar...") nunca chegava a
 *    resolver na conta, parecia só mana gasta, e o bot ficava com a mão cheia sem jogar nada.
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

    @Override
    public boolean chooseUse(mage.constants.Outcome outcome, String message, mage.abilities.Ability source, Game game) {
        if (message != null && message.endsWith("to command zone instead of your hand?")) return getHand().size() >= 7;
        return super.chooseUse(outcome, message, source, game);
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

    /**
     * Mão inicial dos chefes do mundo 2: a regra do XMage aceita 2 terrenos em 7 cartas, e o chefe passava a luta parado.
     * Com 7 cartas ele quer de 3 a 5 terrenos; com menos que isso, vale a regra de sempre.
     */
    @Override
    public boolean chooseMulligan(Game game) {
        if (!doMundo2(getName()) || isTestMode() || getHand().size() < 7) return super.chooseMulligan(game);
        int t = terrenosNaMao(game);
        return t < 3 || t > 5;
    }

    private int terrenosNaMao(Game game) {
        int t = 0;
        for (mage.cards.Card c : getHand().getCards(game)) if (c.isLand(game)) t++;
        return t;
    }

    /** a carta que vai para o fundo depois de trocar a mão: terreno só se sobrar (mais de 4), senão a mágica mais cara */
    @Override
    public boolean chooseTarget(mage.constants.Outcome outcome, mage.target.Target target, mage.abilities.Ability source, Game game) {
        if (source == null && doMundo2(getName()) && target instanceof mage.target.common.TargetCardInHand && String.valueOf(target.getMessage(game)).contains("bottom of your library")) {
            boolean sobra = terrenosNaMao(game) > 4;
            mage.cards.Card pior = null;
            for (mage.cards.Card c : getHand().getCards(game)) if (c.isLand(game) == sobra && (pior == null || c.getManaValue() > pior.getManaValue())) pior = c;
            if (pior != null) { target.add(pior.getId(), game); return true; }
        }
        return super.chooseTarget(outcome, target, source, game);
    }

    /** as batalhas normais do mundo 2: também atacam como chefes */
    static final java.util.Set<String> MUNDO2 = new java.util.HashSet<>(java.util.Arrays.asList("Praga de Ratos", "Jardim Podre", "Os Afogados", "Circo de Sangue", "Ninho das Aranhas",
            "Ilha Adormecida", "A Infecção", "Os Que Não Morrem", "Devoradores do Vazio", "Legião Caída"));
    /** todos os 15 chefes do mundo 2 (os cinco especiais também) */
    static boolean doMundo2(String n) {
        return n != null && (MUNDO2.contains(n) || n.equals("A Balança") || n.equals("A Forja") || n.equals("O Pacto") || n.equals("Os Refeitos") || n.equals("Sheoldred"));
    }

    static boolean ehChefe(String nome) {
        return nome != null && (nome.startsWith("Chefe · ") || nome.contains("Krenko") || nome.contains("Balan") || nome.contains("Forja") || nome.contains("Refeitos") || nome.contains("Sheoldred") || nome.contains("O Pacto") || MUNDO2.contains(nome) || nome.contains("Papai Noel"));
    }

    private static final int PILHA_MAX = 12;   // resoluções extras no fim da conta (disparos que se repetem não podem prender o bot)

    @Override
    protected int addActions(SimulationNode2 node, int depth, int alpha, int beta) {
        if (depth <= 0 || SimulationNode2.getCount() > maxNodes) esvaziarPilha(node.getGame());
        return super.addActions(node, depth, alpha, beta);
    }

    /** resolve o que ficou na pilha da simulação, para a nota contar o efeito da jogada */
    private void esvaziarPilha(Game game) {
        for (int i = 0; i < PILHA_MAX && !game.getStack().isEmpty(); i++) {
            if (Thread.currentThread().isInterrupted() || game.checkIfGameIsOver()) return;
            mage.game.stack.StackObject o = game.getStack().getFirst();
            o.resolve(game);
            if (o instanceof mage.game.stack.StackAbility) game.getStack().remove(o, game);
            game.applyEffects();
            game.checkStateAndTriggered();
        }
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
        if (MesaJornadaCerebro.ativa(game)) { MesaJornadaCerebro.atacar(this, game); return; }   // a Jornada tem combate próprio (dano que não some)
        super.selectAttackers(game, attackingPlayerId);   // a decisão normal (inclui "ataco com tudo se der para matar")
        if (!chefe || game.isSimulation() || !isGameUnderControl()) return;
        try {
            atacarComTrocasJustas(game);
        } catch (Exception e) {
            // na dúvida, fica com a decisão da IA original
        }
    }

    @Override
    public void selectBlockers(mage.abilities.Ability source, Game game, UUID defendingPlayerId) {
        if (MesaJornadaCerebro.ativa(game)) MesaJornadaCerebro.bloquear(this, game);
        else super.selectBlockers(source, game, defendingPlayerId);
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
