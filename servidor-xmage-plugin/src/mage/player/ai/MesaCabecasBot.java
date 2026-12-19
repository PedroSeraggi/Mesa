package mage.player.ai;

import mage.MageItem;
import mage.abilities.Ability;
import mage.abilities.ActivatedAbility;
import mage.abilities.SpellAbility;
import mage.abilities.StaticAbility;
import mage.abilities.common.PassAbility;
import mage.abilities.keyword.DeathtouchAbility;
import mage.abilities.keyword.DoubleStrikeAbility;
import mage.abilities.keyword.FirstStrikeAbility;
import mage.abilities.keyword.IndestructibleAbility;
import mage.abilities.keyword.TrampleAbility;
import mage.abilities.keyword.VigilanceAbility;
import mage.constants.CommanderCardType;
import mage.constants.Outcome;
import mage.constants.RangeOfInfluence;
import mage.counters.CounterType;
import mage.filter.StaticFilters;
import mage.game.Game;
import mage.game.combat.Combat;
import mage.game.combat.CombatGroup;
import mage.game.permanent.Permanent;
import mage.player.ai.score.ArtificialScoringSystem;
import mage.player.ai.score.GameStateEvaluator2;
import mage.players.Player;
import mage.target.Target;
import mage.target.TargetAmount;
import mage.util.RandomUtil;
import mage.watchers.common.CommanderInfoWatcher;

import java.io.Serializable;
import java.util.*;

/**
 * Bot do Two-Headed Giant (MesaCabecasJogo): o bot da Mesa, sabendo que tem parceiro. Só as salas desse modo o chamam; nos outros
 * segue o MesaComputerPlayer, sem mudança (ver compilar-bot-cabecas.cmd).
 *
 * A IA do XMage foi feita para duelo. O que muda aqui:
 *  1. a nota da partida soma os quatro: a vida é do time, e as cartas do parceiro valem como as dele (antes só contava o 1º oponente);
 *  2. ao pensar à frente, o parceiro não joga contra ele, e a vez continua com ele depois de cada mágica;
 *  3. nas escolhas, o que é do parceiro é "meu": efeito ruim vai para os adversários;
 *  4. ataque e bloqueio olham as criaturas dos dois adversários e o que o parceiro já declarou.
 *
 * simulatePriority, addActions, minimaxAB e calculateActions são os do XMage (ComputerPlayer6 e 7) sem os registros, com a nota
 * trocada: lá ela é um método estático, que não dá para substituir.
 */
public class MesaCabecasBot extends MesaComputerPlayer {

    private static final int MAX_NOS = 5100;       // MAX_SIMULATED_NODES_PER_ERROR do XMage
    private static final int VENENO_DO_TIME = 15;
    private static final int MARGEM = 1;   // quanto o meu bloqueador pode valer a mais numa troca

    public MesaCabecasBot(String name, RangeOfInfluence range, int skill) { super(name, range, skill); }

    public MesaCabecasBot(final MesaCabecasBot b) { super(b); }

    @Override
    public MesaCabecasBot copy() { return new MesaCabecasBot(this); }

    private boolean jogoPorMim(Game game) { return game.isSimulation() || isGameUnderControl(); }

    // ---------- os times ----------
    private static List<Player> time(UUID eu, Game game, boolean meu) {
        Set<UUID> contra = game.getOpponents(eu, false);
        List<Player> l = new ArrayList<>();
        for (Player p : game.getPlayers().values()) if (contra.contains(p.getId()) != meu) l.add(p);
        return l;
    }
    private List<Player> adversarios(Game game) {
        List<Player> l = time(playerId, game, false);
        l.removeIf(p -> !p.isInGame());
        return l;
    }
    private boolean nosso(UUID jogador, Game game) { return jogador != null && !game.getOpponents(playerId, false).contains(jogador); }

    // ---------- 1. a nota da partida ----------
    static int nota(UUID eu, Game game) {
        List<Player> nos = time(eu, game, true), eles = time(eu, game, false);
        if (eles.isEmpty()) return GameStateEvaluator2.WIN_GAME_SCORE;
        if (game.checkIfGameIsOver()) {
            if (venceu(nos) || todosFora(eles) && !todosFora(nos)) return GameStateEvaluator2.WIN_GAME_SCORE;
            if (venceu(eles) || todosFora(nos)) return GameStateEvaluator2.LOSE_GAME_SCORE;
        }
        int vidaNossa = vida(nos), vidaDeles = vida(eles);
        int n;
        if (vidaNossa <= 0) n = ArtificialScoringSystem.LOSE_GAME_SCORE;
        else if (vidaDeles <= 0) n = ArtificialScoringSystem.WIN_GAME_SCORE;
        else n = ArtificialScoringSystem.getLifeScore(vidaNossa) - ArtificialScoringSystem.getLifeScore(vidaDeles);
        return n + cartas(nos, game) - cartas(eles, game);
    }
    private static boolean venceu(List<Player> l) {
        for (Player p : l) if (p.hasWon()) return true;
        return false;
    }
    private static boolean todosFora(List<Player> l) {
        for (Player p : l) if (!p.hasLost() && !p.hasLeft()) return false;
        return true;
    }
    /** a vida é do time: o mesmo número nos dois */
    private static int vida(List<Player> l) {
        int v = Integer.MIN_VALUE;
        for (Player p : l) if (!p.hasLeft()) v = Math.max(v, p.getLife());
        return v == Integer.MIN_VALUE ? 0 : v;
    }
    private static int cartas(List<Player> l, Game game) {
        int n = 0;
        for (Player p : l) {
            n += p.getHand().size() * GameStateEvaluator2.HAND_CARD_SCORE;
            for (Permanent c : game.getBattlefield().getAllActivePermanents(p.getId())) {
                try { n += GameStateEvaluator2.evaluatePermanent(c, game, true); } catch (RuntimeException ignorado) { }   // como no XMage
            }
        }
        return n;
    }

    // ---------- 2. pensar à frente ----------
    @Override
    protected void calculateActions(Game game) {
        if (getNextAction(game)) return;
        currentScore = nota(playerId, game);
        Game sim = createSimulation(game);
        sim.getPlayerList().setCurrent(playerId);
        SimulationNode2.resetCount();
        root = new SimulationNode2(null, sim, maxDepth, playerId);
        addActionsTimed();
        if (root == null || root.children == null || root.children.isEmpty()) return;
        root = root.children.get(0);
        if (root.abilities == null) return;
        if (root.abilities.size() == 1) {   // não repete para sempre uma habilidade de graça
            Ability a = root.abilities.get(0);
            if (a.getManaCosts().manaValue() == 0 && a.getCosts().isEmpty() && actionCache.contains(a.getRule() + '_' + a.getSourceId())) return;
        }
        actions = new LinkedList<>(root.abilities);
        combat = root.combat;
        for (Ability a : actions) actionCache.add(a.getRule() + '_' + a.getSourceId());
    }

    @Override
    protected int addActions(SimulationNode2 node, int depth, int alpha, int beta) {
        Game game = node.getGame();
        if (!COMPUTER_DISABLE_TIMEOUT_IN_GAME_SIMULATIONS && Thread.currentThread().isInterrupted()) return nota(playerId, game);
        if (SimulationNode2.nodeCount > MAX_NOS) throw new IllegalStateException("AI ERROR: too much nodes (possible actions)");
        int val;
        if (depth <= 0 || SimulationNode2.nodeCount > maxNodes || game.checkIfGameIsOver()) {
            val = nota(playerId, game);
        } else if (!node.getChildren().isEmpty()) {
            val = minimaxAB(node, depth - 1, alpha, beta);
        } else {
            boolean fimDaEtapa = false;
            if (allPassed(game)) {
                if (!game.getStack().isEmpty()) resolve(node, depth, game); else fimDaEtapa = true;
            }
            if (fimDaEtapa || game.checkIfGameIsOver()) val = nota(playerId, game);
            else if (!node.getChildren().isEmpty()) val = minimaxAB(node, depth - 1, alpha, beta);
            else val = simulatePriority(node, game, depth, alpha, beta);
        }
        node.setScore(val);
        return val;
    }

    /** depois de cada efeito o XMage devolve a vez ao jogador ativo, que num time pode ser o parceiro */
    @Override
    protected void resolve(SimulationNode2 node, int depth, Game game) {
        super.resolve(node, depth, game);
        if (game.isActivePlayer(playerId)) game.getPlayerList().setCurrent(playerId);
    }

    @Override
    protected int minimaxAB(SimulationNode2 node, int depth, int alpha, int beta) {
        boolean nosso = nosso(node.getGame().getPlayerList().get(), node.getGame());
        SimulationNode2 melhor = null;
        for (SimulationNode2 filho : node.getChildren()) {
            Combat c = filho.getCombat();
            if (alpha >= beta) break;
            if (SimulationNode2.nodeCount > MAX_NOS) throw new IllegalStateException("AI ERROR: too much nodes (possible actions)");
            if (SimulationNode2.nodeCount > maxNodes) break;
            int val = addActions(filho, depth - 1, alpha, beta);
            if (nosso ? val > alpha : val < beta) {
                if (nosso) alpha = val; else beta = val;
                melhor = filho;
                if (node.getCombat() == null) { node.setCombat(c); melhor.setCombat(c); }
            }
            if (val == (nosso ? GameStateEvaluator2.WIN_GAME_SCORE : GameStateEvaluator2.LOSE_GAME_SCORE)) break;
        }
        node.children.clear();
        if (melhor != null) node.children.add(melhor);
        return nosso ? alpha : beta;
    }

    @Override
    protected int simulatePriority(SimulationNode2 node, Game game, int depth, int alpha, int beta) {
        if (!COMPUTER_DISABLE_TIMEOUT_IN_GAME_SIMULATIONS && Thread.currentThread().isInterrupted()) return nota(playerId, game);
        node.setGameValue(game.getState().getValue(true).hashCode());
        SimulatedPlayer2 daVez = (SimulatedPlayer2) game.getPlayer(game.getPlayerList().get());
        boolean nosso = nosso(daVez.getId(), game);
        SimulationNode2 melhor = null;
        List<Ability> jogadas = daVez.simulatePriority(game);
        optimize(game, jogadas);
        int maior = Integer.MIN_VALUE;
        for (Ability jogada : jogadas) {
            if (!COMPUTER_DISABLE_TIMEOUT_IN_GAME_SIMULATIONS && Thread.currentThread().isInterrupted()) break;
            Game sim = game.createSimulationForAI();
            if (jogada instanceof StaticAbility || !sim.getPlayer(daVez.getId()).activateAbility((ActivatedAbility) jogada.copy(), sim)) continue;
            sim.applyEffects();
            if (repetida(sim, node, jogada, daVez.getId())) continue;
            if (!sim.checkIfGameIsOver() && (jogada.isUsesStack() || jogada instanceof PassAbility)) {
                // os outros passam até o efeito resolver
                UUID proximo = sim.getPlayerList().get();
                do {
                    sim.getPlayer(proximo).pass(game);
                    proximo = sim.getPlayerList().getNext();
                } while (!Objects.equals(proximo, playerId));
            }
            SimulationNode2 novo = new SimulationNode2(node, sim, jogada, depth, daVez.getId());
            sim.checkStateAndTriggered();
            int val = jogada instanceof PassAbility && sim.getStack().isEmpty() ? nota(playerId, sim) : addActions(novo, depth - 1, alpha, beta);
            if (nosso) {
                maior = Math.max(maior, val);
                if (depth == maxDepth && jogada instanceof PassAbility) val -= PASSIVITY_PENALTY;
                if (val > alpha || depth == maxDepth && val == alpha && RandomUtil.nextBoolean()) {
                    alpha = val;
                    melhor = novo;
                    melhor.setScore(val);
                    if (!novo.getChildren().isEmpty()) melhor.setCombat(novo.getChildren().get(0).getCombat());
                    if (depth == maxDepth) {   // já fica guardada: o tempo pode acabar antes do fim
                        node.children.clear();
                        node.children.add(melhor);
                        node.setScore(val);
                    }
                }
                if (val == GameStateEvaluator2.WIN_GAME_SCORE) break;
            } else {
                if (val < beta) {
                    beta = val;
                    melhor = novo;
                    melhor.setScore(val);
                    if (!novo.getChildren().isEmpty()) melhor.setCombat(novo.getChildren().get(0).getCombat());
                }
                if (val == GameStateEvaluator2.LOSE_GAME_SCORE) break;
            }
            if (alpha >= beta) break;
            if (SimulationNode2.nodeCount > MAX_NOS) throw new IllegalStateException("AI ERROR: too many nodes (possible actions)");
            if (SimulationNode2.nodeCount > maxNodes) break;
        }
        if (melhor != null) {
            node.children.clear();
            node.children.add(melhor);
            node.setScore(melhor.getScore());
        }
        return nosso ? maior : beta;
    }

    /** a mesma habilidade de novo, sem melhorar nada (checkForRepeatedAction do XMage, privado) */
    private boolean repetida(Game sim, SimulationNode2 node, Ability jogada, UUID quem) {
        if (jogada instanceof PassAbility || jogada instanceof SpellAbility || jogada.isManaAbility()) return false;
        for (SimulationNode2 n = node.getParent(); n != null; n = n.getParent()) {
            if (!n.getPlayerId().equals(quem) || n.getAbilities() == null || n.getAbilities().size() != 1 || n.getParent() == null) continue;
            if (jogada.toString().equals(n.getAbilities().get(0).toString()) && node.getGame() != null && nota(quem, node.getGame()) >= nota(quem, sim)) return true;
        }
        return false;
    }

    // ---------- 3. escolhas ----------
    /** Os alvos que convêm e os que não, com o que é do parceiro do lado certo. Só pelos métodos públicos do XMage: no servidor esta
     *  classe está em outro carregador, e os campos dele não são alcançáveis. */
    private static class AlvosDoTime {
        final PossibleTargetsSelector todos;
        final List<MageItem> bons, ruins;
        AlvosDoTime(Outcome outcome, Target target, UUID eu, Ability source, Game game) {
            todos = new PossibleTargetsSelector(outcome, target, eu, source, game);
            todos.findNewTargets(null);
            bons = new ArrayList<>(todos.getGoodTargets());
            ruins = new ArrayList<>(todos.getBadTargets());
            if (todos.getGoodTargets() == todos.getAny()) return;   // tanto faz de quem é (copiar, por exemplo)
            Set<UUID> contra = game.getOpponents(eu, false);
            List<MageItem> bonsDoParceiro = tirarDoParceiro(bons, eu, contra), ruinsDoParceiro = tirarDoParceiro(ruins, eu, contra);
            ruins.addAll(bonsDoParceiro);   // efeito ruim: o XMage o contava como oponente
            bons.addAll(ruinsDoParceiro);   // efeito bom: depois dos próprios
        }
        private static List<MageItem> tirarDoParceiro(List<MageItem> l, UUID eu, Set<UUID> contra) {
            List<MageItem> r = new ArrayList<>();
            for (MageItem item : l) {
                boolean outro = !PossibleTargetsSelector.isMyItem(eu, item);
                for (UUID c : contra) outro &= !PossibleTargetsSelector.isMyItem(c, item);
                if (outro) r.add(item);
            }
            l.removeAll(r);
            return r;
        }
        boolean servem() { return todos.hasAnyTargets() && todos.hasMinNumberOfTargets(); }
    }

    /** há algo do parceiro entre as opções? Se não, a escolha do XMage já serve. */
    private boolean parceiroNoMeio(Target target, Ability source, Game game) {
        UUID eu = target.getAffectedAbilityControllerId(playerId);
        Set<UUID> contra = game.getOpponents(eu, false);
        for (UUID id : target.possibleTargets(eu, source, game)) {
            UUID dono = game.getPlayer(id) != null ? id : game.getControllerId(id);
            if (dono == null && game.getCard(id) != null) dono = game.getOwnerId(id);
            if (dono != null && !dono.equals(eu) && !contra.contains(dono)) return true;
        }
        return false;
    }

    @Override
    public boolean choose(Outcome outcome, Target target, Ability source, Game game, Map<String, Serializable> options) {
        if (!jogoPorMim(game) || !parceiroNoMeio(target, source, game)) return super.choose(outcome, target, source, game, options);
        return escolher(outcome, target, source, game);
    }

    @Override
    public boolean choose(Outcome outcome, Target target, Ability source, Game game) {
        if (!jogoPorMim(game) || !parceiroNoMeio(target, source, game)) return super.choose(outcome, target, source, game);
        return escolher(outcome, target, source, game);
    }

    @Override
    public boolean chooseTarget(Outcome outcome, Target target, Ability source, Game game) {
        if (!jogoPorMim(game) || !parceiroNoMeio(target, source, game)) return super.chooseTarget(outcome, target, source, game);
        return escolher(outcome, target, source, game);
    }

    /** como makeChoice do XMage (privado): os bons, o quanto puder; os ruins, só o obrigatório */
    private boolean escolher(Outcome outcome, Target target, Ability source, Game game) {
        if ("Select a starting player".equals(target.getMessage(game))) { target.add(playerId, game); return true; }
        UUID eu = target.getAffectedAbilityControllerId(playerId);
        if (target.isChoiceCompleted(eu, source, game, null)) return false;
        AlvosDoTime alvos = new AlvosDoTime(outcome, target, eu, source, game);
        if (!alvos.servem()) return false;
        for (boolean bons : new boolean[]{true, false}) {
            for (MageItem item : bons ? alvos.bons : alvos.ruins) {
                if (!bons && target.isChosen(game)) break;
                if (target.contains(item.getId()) || !target.possibleTargets(eu, source, game).contains(item.getId())) continue;
                if (target.isNotTarget()) target.add(item.getId(), game); else target.addTarget(item.getId(), source, game);
                if (bons && target.isChoiceCompleted(eu, source, game, null)) return true;
            }
        }
        return target.isChosen(game) && !target.getTargets().isEmpty();
    }

    /** "divida como quiser": mata o que der entre os deles e deixa o resto no primeiro; o que é bom vai para os nossos */
    @Override
    public boolean chooseTargetAmount(Outcome outcome, TargetAmount target, Ability source, Game game) {
        if (!jogoPorMim(game) || !parceiroNoMeio(target, source, game)) return super.chooseTargetAmount(outcome, target, source, game);
        target.prepareAmount(source, game);
        if (target.getAmountRemaining() <= 0 || target.getMaxNumberOfTargets() == 0 && target.getMinNumberOfTargets() == 0) return false;
        UUID eu = target.getAffectedAbilityControllerId(playerId);
        if (target.isChoiceCompleted(eu, source, game, null)) return false;
        AlvosDoTime alvos = new AlvosDoTime(outcome, target, eu, source, game);
        if (!alvos.servem()) return false;
        if (outcome == Outcome.Damage) {
            for (boolean jogador : new boolean[]{true, false}) for (MageItem item : alvos.bons) {
                if (item instanceof Player != jogador || target.contains(item.getId())) continue;
                int resta = PossibleTargetsComparator.getLifeForDamage(item, game);
                if (resta > 0 && resta <= target.getAmountRemaining()) target.addTarget(item.getId(), resta, source, game);
                if (target.getAmountRemaining() <= 0 || target.isChoiceCompleted(eu, source, game, null)) return true;
            }
        }
        for (boolean bons : new boolean[]{true, false}) for (MageItem item : bons ? alvos.bons : alvos.ruins) {
            if (target.getAmountRemaining() <= 0) return true;
            if (!bons && target.isChosen(game)) return !target.getTargets().isEmpty();
            if (!target.contains(item.getId())) target.addTarget(item.getId(), target.getAmountRemaining(), source, game);
        }
        return target.isChosen(game) && !target.getTargets().isEmpty();
    }

    // ---------- 4. combate ----------
    private static boolean tem(Permanent p, Ability a, Game game) { return p.hasAbility(a, game); }
    private static int poder(Permanent p) { return Math.max(0, p.getPower().getValue()); }
    private static int falta(Permanent p) { return p.getToughness().getValue() - p.getDamage(); }
    private static int dano(Permanent p, Game game) { return poder(p) * (tem(p, DoubleStrikeAbility.getInstance(), game) ? 2 : 1); }
    private static boolean batePrimeiro(Permanent p, Game game) { return tem(p, FirstStrikeAbility.getInstance(), game) || tem(p, DoubleStrikeAbility.getInstance(), game); }

    /** quanto vale numa troca: custo, tamanho e, se é comandante, um pouco mais */
    private static int valor(Permanent p, Game game) {
        return p.getManaValue() + poder(p) + Math.max(0, p.getToughness().getValue()) + (game.isCommanderObject(game.getPlayer(p.getOwnerId()), p) ? 2 : 0);
    }

    private static boolean poderiaMatar(Permanent a, Permanent b, Game game) {
        if (poder(a) == 0 || tem(b, IndestructibleAbility.getInstance(), game)) return false;
        return poder(a) >= falta(b) || tem(a, DeathtouchAbility.getInstance(), game);
    }
    /** num combate entre os dois, a mata b? */
    private static boolean mata(Permanent a, Permanent b, Game game) {
        if (!poderiaMatar(a, b, game)) return false;
        return !(batePrimeiro(b, game) && !batePrimeiro(a, game) && poderiaMatar(b, a, game));   // morre antes de bater
    }

    private static List<Permanent> criaturas(List<Player> donos, Game game) {
        List<Permanent> l = new ArrayList<>();
        for (Player p : donos) for (Permanent c : game.getBattlefield().getAllActivePermanents(p.getId())) if (c.isCreature(game)) l.add(c);
        return l;
    }
    private static final Comparator<Permanent> MAIS_FORTE = Comparator.comparingInt(MesaCabecasBot::poder).reversed().thenComparing(Permanent::getId);

    /** dano que passa se cada bloqueador segurar o mais forte que conseguir */
    private static int danoQuePassa(List<Permanent> atacantes, List<Permanent> bloqueadores, Game game) {
        List<Permanent> livres = new ArrayList<>(bloqueadores), ordem = new ArrayList<>(atacantes);
        ordem.sort(MAIS_FORTE);
        int total = 0;
        for (Permanent a : ordem) {
            Permanent quem = null;
            for (Permanent b : livres) if (b.canBlock(a.getId(), game)) { quem = b; break; }
            if (quem == null || a.getMinBlockedBy() > 1 && livres.size() < a.getMinBlockedBy()) total += dano(a, game);
            else {
                livres.remove(quem);
                if (tem(a, TrampleAbility.getInstance(), game)) total += Math.max(0, poder(a) - falta(quem));
            }
        }
        return total;
    }

    @Override
    public void selectAttackers(Game game, UUID attackingPlayerId) {
        if (!jogoPorMim(game)) { super.selectAttackers(game, attackingPlayerId); return; }
        List<Player> eles = adversarios(game);
        if (eles.isEmpty()) return;
        Map<UUID, Set<UUID>> podeAtacar = new LinkedHashMap<>();   // criatura -> quem
        List<Permanent> meus = new ArrayList<>();
        for (Player d : eles) for (Permanent a : getAvailableAttackers(d.getId(), game)) {
            if (a.isAttacking() || poder(a) == 0) continue;
            if (!podeAtacar.containsKey(a.getId())) meus.add(a);
            podeAtacar.computeIfAbsent(a.getId(), x -> new LinkedHashSet<>()).add(d.getId());
        }
        if (meus.isEmpty()) return;
        List<Permanent> bloqueadores = new ArrayList<>();
        for (Player d : eles) bloqueadores.addAll(d.getAvailableBlockers(game));

        // dá para ganhar agora? Conta o que o parceiro já declarou e, se ele também é bot, o que ele ainda vai declarar
        List<Permanent> todos = new ArrayList<>(meus);
        for (UUID id : game.getCombat().getAttackers()) if (game.getPermanent(id) != null) todos.add(game.getPermanent(id));
        for (Player p : time(playerId, game, true)) {
            if (p.getId().equals(playerId) || !p.isComputer() || !p.isInGame()) continue;
            for (Permanent a : p.getAvailableAttackers(eles.get(0).getId(), game)) if (!todos.contains(a)) todos.add(a);
        }
        boolean letal = danoQuePassa(todos, bloqueadores, game) >= vida(eles);

        List<Permanent> vao = new ArrayList<>();
        if (letal) vao.addAll(meus);
        else {
            List<Player> nos = time(playerId, game, true);
            vao.addAll(melhorAtaque(meus, bloqueadores, vida(eles), game));
            guardarDefesa(vao, nos, eles, game);
        }
        declararAtaque(vao, podeAtacar, eles, letal, game);
    }

    /** O conjunto que mais rende: o dano que passa, menos o que se perde nos bloqueios. Cada bloqueador segura um só, o que mais lhe
     *  convém; por isso muitas criaturas pequenas atacam onde uma sozinha não iria. */
    private static List<Permanent> melhorAtaque(List<Permanent> meus, List<Permanent> bloqueadores, int vidaDeles, Game game) {
        int n = meus.size(), m = bloqueadores.size();
        int[] dano = new int[n], valor = new int[n];
        int[][] perda = new int[m][n];   // o que se perde se b bloquear a (-1: não pode, ou não lhe convém)
        boolean[][] pode = new boolean[m][n];
        for (int a = 0; a < n; a++) {
            Permanent x = meus.get(a);
            dano[a] = dano(x, game); valor[a] = valor(x, game);
            for (int b = 0; b < m; b++) {
                Permanent y = bloqueadores.get(b);
                pode[b][a] = y.canBlock(x.getId(), game);
                perda[b][a] = !pode[b][a] ? -1 : (mata(y, x, game) ? valor[a] : 0) - (mata(x, y, game) ? valor(y, game) : 0);
            }
        }
        double porPonto = Math.max(.4, Math.min(3, 20.0 / Math.max(1, vidaDeles)));   // com pouca vida, cada ponto de dano vale mais
        boolean[] vai = new boolean[n];
        Arrays.fill(vai, true);
        double atual = saldo(vai, dano, perda, pode, porPonto);
        for (boolean mudou = true; mudou; ) {   // tira um por vez, enquanto melhora
            mudou = false;
            int sai = -1;
            for (int a = 0; a < n; a++) if (vai[a]) {
                vai[a] = false;
                double s = saldo(vai, dano, perda, pode, porPonto);
                vai[a] = true;
                if (s > atual) { atual = s; sai = a; }
            }
            if (sai >= 0) { vai[sai] = false; mudou = true; }
        }
        List<Permanent> l = new ArrayList<>();
        for (int a = 0; a < n; a++) if (vai[a]) l.add(meus.get(a));
        return l;
    }

    private static double saldo(boolean[] vai, int[] dano, int[][] perda, boolean[][] pode, double porPonto) {
        boolean[] livre = vai.clone();
        double s = 0;
        for (int b = 0; b < perda.length; b++) {
            int quem = -1;
            double pior = 0;
            for (int a = 0; a < livre.length; a++) {
                if (!livre[a] || !pode[b][a]) continue;
                double custo = perda[b][a] + dano[a] * porPonto;   // o bloqueio também tira o dano dela
                if (perda[b][a] >= 0 && custo > pior) { pior = custo; quem = a; }
            }
            if (quem >= 0) { s -= perda[b][quem]; livre[quem] = false; }
        }
        for (int a = 0; a < livre.length; a++) if (livre[a]) s += dano[a] * porPonto;
        return s;
    }

    /** se o ataque abre a guarda para uma derrota na volta, fica gente em casa */
    private static void guardarDefesa(List<Permanent> vao, List<Player> nos, List<Player> eles, Game game) {
        List<Permanent> ameaca = new ArrayList<>();
        for (Permanent c : criaturas(eles, game)) if (poder(c) > 0 && c.canAttackInPrinciple(null, game)) ameaca.add(c);
        vao.sort(MAIS_FORTE);
        while (!vao.isEmpty()) {
            List<Permanent> casa = new ArrayList<>();
            for (Permanent c : criaturas(nos, game)) {
                boolean cansa = (vao.contains(c) || c.isAttacking()) && !tem(c, VigilanceAbility.getInstance(), game);
                if (!cansa && (!c.isTapped() || vao.contains(c))) casa.add(c);
            }
            if (danoQuePassa(ameaca, casa, game) < vida(nos)) return;
            vao.remove(vao.size() - 1);
        }
    }

    private void declararAtaque(List<Permanent> vao, Map<UUID, Set<UUID>> podeAtacar, List<Player> eles, boolean letal, Game game) {
        List<Permanent> livres = new ArrayList<>(vao);
        if (!letal) for (Player d : eles) {   // planeswalkers e batalhas primeiro, com o necessário
            List<Permanent> alvos = new ArrayList<>();
            for (Permanent p : game.getBattlefield().getActivePermanents(StaticFilters.FILTER_PERMANENT_PLANESWALKER, playerId, game)) if (p.canBeAttacked(null, d.getId(), game)) alvos.add(p);
            for (Permanent p : game.getBattlefield().getActivePermanents(StaticFilters.FILTER_PERMANENT_BATTLE, playerId, game)) if (p.canBeAttacked(null, d.getId(), game)) alvos.add(p);
            for (Permanent alvo : alvos) {
                int resta = alvo.getCounters(game).getCount(alvo.isPlaneswalker(game) ? CounterType.LOYALTY : CounterType.DEFENSE);
                for (Iterator<Permanent> i = livres.iterator(); i.hasNext() && resta > 0; ) {
                    Permanent a = i.next();
                    if (!podeAtacar.get(a.getId()).contains(d.getId())) continue;
                    declareAttacker(a.getId(), alvo.getId(), game, true);
                    if (a.isAttacking()) { resta -= poder(a); i.remove(); }
                }
            }
        }
        for (Permanent a : livres) {
            List<UUID> quem = new ArrayList<>(podeAtacar.get(a.getId()));
            quem.sort(Comparator.comparingInt((UUID d) -> danoDeComandante(a, d, game)).reversed());   // os 21 contam por jogador
            for (UUID d : quem) {
                declareAttacker(a.getId(), d, game, false);
                if (a.isAttacking()) break;
            }
        }
    }

    private static int danoDeComandante(Permanent a, UUID defensor, Game game) {
        Player dono = game.getPlayer(a.getOwnerId());
        if (dono == null || !game.getCommandersIds(dono, CommanderCardType.COMMANDER_OR_OATHBREAKER, false).contains(a.getId())) return 0;
        CommanderInfoWatcher w = game.getState().getWatcher(CommanderInfoWatcher.class, a.getId());
        return w == null ? 0 : w.getDamageToPlayer().getOrDefault(defensor, 0);
    }

    @Override
    public void selectBlockers(Ability source, Game game, UUID defendingPlayerId) {
        if (!jogoPorMim(game)) { super.selectBlockers(source, game, defendingPlayerId); return; }
        List<Permanent> livres = new ArrayList<>(getAvailableBlockers(game));
        livres.removeIf(b -> b.getBlocking() > 0);
        livres.sort(Comparator.comparingInt((Permanent b) -> valor(b, game)).thenComparing(Permanent::getId));   // o que vale menos primeiro
        List<CombatGroup> ataques = new ArrayList<>();
        for (CombatGroup g : game.getCombat().getGroups()) if (atacante(g, game) != null) ataques.add(g);
        ataques.sort(Comparator.comparingInt((CombatGroup g) -> valor(atacante(g, game), game)).reversed());
        boolean mudou = false;
        for (CombatGroup g : ataques) mudou |= bloquearBem(g, livres, game);
        // ainda morre? Segura os mais fortes com o que vale menos
        ataques.sort(Comparator.comparingInt((CombatGroup g) -> dano(atacante(g, game), game)).reversed());
        for (CombatGroup g : ataques) {
            if (!morre(ataques, game)) break;
            Permanent a = atacante(g, game);
            if (!g.getBlockers().isEmpty() || a.getMinBlockedBy() > 1 || !nosso(g.getDefenderId(), game)) continue;
            for (Permanent b : livres) if (b.canBlock(a.getId(), game)) { mudou |= bloquear(b, a, livres, game); break; }
        }
        if (mudou) game.getPlayers().resetPassed();
    }

    private static Permanent atacante(CombatGroup g, Game game) { return g.getAttackers().isEmpty() ? null : game.getPermanent(g.getAttackers().get(0)); }

    private boolean bloquear(Permanent b, Permanent a, List<Permanent> livres, Game game) {
        declareBlocker(playerId, b.getId(), a.getId(), game);
        livres.remove(b);
        return b.getBlocking() > 0;
    }

    private boolean bloquearBem(CombatGroup g, List<Permanent> livres, Game game) {
        Permanent a = atacante(g, game);
        List<Permanent> podem = new ArrayList<>();
        for (Permanent b : livres) if (b.canBlock(a.getId(), game)) podem.add(b);
        if (podem.isEmpty()) return false;
        int forcaDoParceiro = 0;
        for (UUID id : g.getBlockers()) if (game.getPermanent(id) != null) forcaDoParceiro += poder(game.getPermanent(id));
        if (!g.getBlockers().isEmpty()) {   // o parceiro já segura: só entra se for para matar junto
            if (forcaDoParceiro >= falta(a) || tem(a, IndestructibleAbility.getInstance(), game)) return false;
            for (Permanent b : podem) if (forcaDoParceiro + poder(b) >= falta(a) && (!mata(a, b, game) || valor(b, game) <= valor(a, game))) return bloquear(b, a, livres, game);
            return false;
        }
        int minimo = a.getMinBlockedBy();
        if (minimo <= 1) {
            Permanent melhor = null;
            int nota = 0;   // 3: mata e vive; 2: vive; 1: troca justa
            for (Permanent b : podem) {
                boolean vive = !mata(a, b, game), mata = mata(b, a, game);
                int n = vive && mata ? 3 : vive ? 2 : mata && valor(b, game) <= valor(a, game) + MARGEM ? 1 : 0;
                if (n > nota) { nota = n; melhor = b; }
            }
            if (melhor != null) return bloquear(melhor, a, livres, game);
        }
        // dois contra um grande, se juntos matam e o que se perde vale menos
        if (minimo <= 2 && !tem(a, IndestructibleAbility.getInstance(), game)) {
            for (int i = 0; i < podem.size(); i++) for (int j = i + 1; j < podem.size(); j++) {
                Permanent b = podem.get(i), c = podem.get(j);
                if (poder(b) + poder(c) < falta(a)) continue;
                boolean caemOsDois = poder(a) >= falta(b) + falta(c);
                if ((caemOsDois ? valor(b, game) + valor(c, game) : Math.max(valor(b, game), valor(c, game))) > valor(a, game)) continue;
                boolean um = bloquear(b, a, livres, game);
                return bloquear(c, a, livres, game) | um;
            }
        }
        return false;
    }

    /** o que está passando mata o time, pela vida ou pelo veneno, ou alguém pelos 21 de um comandante? */
    private boolean morre(List<CombatGroup> ataques, Game game) {
        int vida = 0, veneno = getCountersCount(CounterType.POISON);
        for (CombatGroup g : ataques) {
            Permanent a = atacante(g, game);
            if (!nosso(g.getDefenderId(), game)) continue;   // planeswalker
            int d = dano(a, game);
            if (!g.getBlockers().isEmpty()) {
                int segura = 0;
                for (UUID id : g.getBlockers()) if (game.getPermanent(id) != null) segura += Math.max(0, falta(game.getPermanent(id)));
                d = tem(a, TrampleAbility.getInstance(), game) ? Math.max(0, poder(a) - segura) : 0;
            }
            if (d > 0 && danoDeComandante(a, g.getDefenderId(), game) + d >= 21) return true;
            if (a.getAbilities(game).stream().anyMatch(x -> "Infect".equalsIgnoreCase(x.getRule().split(" ")[0]))) veneno += d; else vida += d;
        }
        return vida >= getLife() || veneno >= VENENO_DO_TIME;
    }
}
