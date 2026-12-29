package mage.game;

import mage.abilities.Ability;
import mage.abilities.effects.RequirementEffect;
import mage.filter.common.FilterCreatureForCombatBlock;
import mage.game.combat.Combat;
import mage.game.combat.CombatGroup;
import mage.game.events.DeclareBlockerEvent;
import mage.game.events.GameEvent;
import mage.game.permanent.Permanent;
import mage.players.Player;

import java.lang.reflect.Field;
import java.util.*;

/**
 * O combate do time no Two-Headed Giant (regra 805.10; ver MesaCabecasJogo). Os dois declaram um ataque só, e os dois
 * defensores um bloqueio só: as exigências e restrições olham o conjunto. O XMage tem UM jogador atacante; aqui
 * attackingPlayerId é a âncora do time, menos enquanto cada um declara e enquanto saem os avisos de ataque de cada um.
 */
public class MesaCabecasCombate extends MesaCombate {

    private static final FilterCreatureForCombatBlock PODEM_BLOQUEAR = new FilterCreatureForCombatBlock();
    private static final int TENTATIVAS_DO_BOT = 20;   // como no XMage

    /** de quem é o aviso de ataque que as cartas estão ouvindo, e quais são as criaturas dele */
    private UUID atacanteEmFoco = null;
    private Set<UUID> criaturasEmFoco = null;

    public MesaCabecasCombate() { super(); }

    protected MesaCabecasCombate(final MesaCabecasCombate c) {
        super(c);
        atacanteEmFoco = c.atacanteEmFoco;
        criaturasEmFoco = c.criaturasEmFoco == null ? null : new LinkedHashSet<>(c.criaturasEmFoco);
    }

    @Override
    public MesaCabecasCombate copy() { return new MesaCabecasCombate(this); }

    private static MesaCabecasCombate de(Game game) { return (MesaCabecasCombate) game.getCombat(); }   // pode ser trocado ao desfazer uma escolha
    private static UUID parceiro(Game game, UUID id) { return ((MesaCabecasJogo) game).parceiroDe(id); }
    private static boolean parou(Game game) { return game.isPaused() || game.checkIfGameIsOver() || game.executingRollback(); }

    private static List<UUID> jogandoNoTime(Game game, UUID id) {
        List<UUID> l = new ArrayList<>();
        for (UUID p : new UUID[]{id, parceiro(game, id)}) if (p != null && game.getPlayer(p) != null && game.getPlayer(p).isInGame()) l.add(p);
        return l;
    }

    // ---------- "o jogador atacante" ----------
    /** enquanto as cartas ouvem um aviso de ataque, o jogador atacante é o daquele aviso */
    void focar(UUID jogador, Game game) {
        atacanteEmFoco = null;
        criaturasEmFoco = null;
        if (jogador == null) return;
        Set<UUID> s = new LinkedHashSet<>();
        for (UUID id : getAttackers()) {
            Permanent p = game.getPermanent(id);
            if (p != null && p.isControlledBy(jogador)) s.add(id);
        }
        criaturasEmFoco = s;
        atacanteEmFoco = jogador;
    }

    @Override
    public UUID getAttackingPlayerId() { return atacanteEmFoco != null ? atacanteEmFoco : super.getAttackingPlayerId(); }

    /** "sempre que você ataca com duas ou mais criaturas" conta só as suas */
    @Override
    public Set<UUID> getAttackers() { return criaturasEmFoco != null ? new LinkedHashSet<>(criaturasEmFoco) : super.getAttackers(); }

    // ---------- ataque ----------
    @Override
    public void selectAttackers(Game game) {
        UUID ancora = attackingPlayerId;
        List<UUID> atacam = new ArrayList<>();
        for (UUID id : jogandoNoTime(game, ancora)) if (!game.replaceEvent(GameEvent.getEvent(GameEvent.EventType.DECLARING_ATTACKERS, id, id))) atacam.add(id);
        if (atacam.isEmpty()) return;
        boolean primeira = true, valido;
        do {
            for (UUID id : atacam) {
                Player p = game.getPlayer(id);
                de(game).attackingPlayerId = id;
                if (primeira) de(game).checkAttackRequirements(p, game);
                if (!primeira || !p.getAvailableAttackers(game).isEmpty()) p.selectAttackers(game, id);   // sem criatura que possa atacar, nem pergunta
                de(game).attackingPlayerId = ancora;
                if (parou(game)) return;
            }
            primeira = false;
            // 805.10b: a conferência é do conjunto, depois de os dois declararem
            valido = true;
            for (UUID id : atacam) {
                de(game).attackingPlayerId = id;   // é quem recebe o aviso do que está errado
                valido &= de(game).checkAttackRestrictions(game.getPlayer(id), game);
            }
            de(game).attackingPlayerId = ancora;
        } while (!valido);
        de(game).resumeSelectAttackers(game);
    }

    /** 508.4: o que já entra atacando (miríade, fichas "viradas e atacando") só vale, no XMage, se for d"o" jogador atacante, e é ele quem
     *  escolhe a quem ataca. Aqui vale o de quem controla a criatura. */
    @Override
    public void addEnteringAttackers(List<UUID> entram, Game game) {
        for (UUID id : entram) comoAtacante(id, game, () -> super.addEnteringAttackers(Collections.singletonList(id), game));
    }

    @Override
    public boolean addAttackingCreature(UUID id, Game game, UUID quem) {
        boolean[] entrou = {false};
        comoAtacante(id, game, () -> entrou[0] = super.addAttackingCreature(id, game, quem));
        return entrou[0];
    }

    private void comoAtacante(UUID criatura, Game game, Runnable r) {
        UUID antes = attackingPlayerId, par = antes == null ? null : parceiro(game, antes);
        Permanent p = game.getPermanent(criatura);
        if (p != null && par != null && p.isControlledBy(par)) attackingPlayerId = par;
        try { r.run(); } finally { attackingPlayerId = antes; }
    }

    /** Vira as criaturas e dá os avisos de ataque, em nome de quem controla cada uma. */
    @Override
    public void resumeSelectAttackers(Game game) {
        UUID ancora = attackingPlayerId, par = parceiro(game, ancora);
        List<CombatGroup> daAncora = new ArrayList<>(), doParceiro = new ArrayList<>();
        for (CombatGroup g : groups) {
            Permanent p = g.getAttackers().isEmpty() ? null : game.getPermanent(g.getAttackers().get(0));
            (p != null && p.isControlledBy(par) ? doParceiro : daAncora).add(g);
        }
        Set<UUID> viram = viradasPeloAtaque(), tambemViram = new HashSet<>(viram);   // o motor esvazia esta lista no fim de cada passada
        List<CombatGroup> todos = new ArrayList<>();
        if (!daAncora.isEmpty() || doParceiro.isEmpty()) todos.addAll(avisarAtaqueDe(ancora, daAncora, game));
        viram.addAll(tambemViram);
        if (!doParceiro.isEmpty()) todos.addAll(avisarAtaqueDe(par, doParceiro, game));
        viram.clear();
        groups.clear();
        groups.addAll(todos);
        attackingPlayerId = ancora;
    }

    private List<CombatGroup> avisarAtaqueDe(UUID id, List<CombatGroup> dele, Game game) {
        groups.clear();
        groups.addAll(dele);
        attackingPlayerId = id;
        super.resumeSelectAttackers(game);
        return new ArrayList<>(groups);   // o bando (banding) pode juntar grupos
    }

    private static Field campoViradas;
    @SuppressWarnings("unchecked")
    private Set<UUID> viradasPeloAtaque() {
        try {
            if (campoViradas == null) {
                campoViradas = Combat.class.getDeclaredField("attackersTappedByAttack");
                campoViradas.setAccessible(true);
            }
            return (Set<UUID>) campoViradas.get(this);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("O XMage mudou onde guarda as criaturas viradas pelo ataque", e);
        }
    }

    // ---------- defesa ----------
    /** O motor pergunta assim para saber quem declara bloqueadores: quem é atacado e o parceiro dele. */
    @Override
    public Set<UUID> getPlayerDefenders(Game game) {
        Set<UUID> s = new LinkedHashSet<>();
        for (UUID d : super.getPlayerDefenders(game, true)) s.addAll(jogandoNoTime(game, d));
        return s;
    }

    /** As cartas perguntam assim para saber quem foi atacado: sem o parceiro e, num aviso de ataque, só por quem atacou. */
    @Override
    public Set<UUID> getPlayerDefenders(Game game, boolean includePermanents) {
        if (criaturasEmFoco == null) return super.getPlayerDefenders(game, includePermanents);
        List<CombatGroup> todos = groups;
        groups = new ArrayList<>();
        for (CombatGroup g : todos) if (!Collections.disjoint(g.getAttackers(), criaturasEmFoco)) groups.add(g);
        try { return super.getPlayerDefenders(game, includePermanents); } finally { groups = todos; }
    }

    @Override
    public void selectBlockers(Game game) {
        for (int i = 0; i < groups.size(); i++) if (!(groups.get(i) instanceof Grupo)) groups.set(i, new Grupo(groups.get(i)));
        if (!game.replaceEvent(GameEvent.getEvent(GameEvent.EventType.DECLARING_BLOCKERS, attackingPlayerId, attackingPlayerId))) de(game).selectBlockers(null, null, game);
        for (UUID id : de(game).getAttackers()) {
            Permanent p = game.getPermanent(id);
            CombatGroup g = de(game).findGroup(id);
            if (p != null && g != null && !g.getBlocked()) game.fireEvent(GameEvent.getEvent(GameEvent.EventType.UNBLOCKED_ATTACKER, id, p.getControllerId()));
        }
    }

    /** Como o do XMage, mas os dois escolhem antes de o conjunto ser conferido (805.10d): um bloqueador de cada um vale contra ameaçar. */
    @Override
    public void selectBlockers(Player controlador, Ability source, Game game) {
        de(game).exigirBloqueios(game);
        List<Player> defensores = new ArrayList<>();
        for (UUID id : getPlayerDefenders(game)) if (game.getPlayer(id) != null) defensores.add(game.getPlayer(id));
        if (defensores.isEmpty()) return;
        for (int tentativa = 1; ; tentativa++) {
            for (Player d : defensores) {
                (controlador == null ? d : controlador).selectBlockers(source, game, d.getId());
                if (parou(game)) return;
            }
            Player errado = de(game).quemBloqueouErrado(defensores, controlador, game);
            if (errado == null) break;
            if (errado.isComputer() && tentativa >= TENTATIVAS_DO_BOT) {
                game.informPlayers(errado.getLogName() + ": WARNING - AI can't find good blocker combination and will skip it - " + game.getCombat());
                break;
            }
        }
        for (Player d : defensores) game.fireEvent(GameEvent.getEvent(GameEvent.EventType.DECLARED_BLOCKERS, d.getId(), d.getId()));
        if (!game.isSimulation()) de(game).registrarBloqueios(game);
    }

    /** null = o bloqueio do time vale; senão, quem precisa escolher de novo */
    private Player quemBloqueouErrado(List<Player> defensores, Player controlador, Game game) {
        Player primeiro = controlador == null ? defensores.get(0) : controlador;
        if (!checkBlockRestrictions(defensores.get(0), game)) return primeiro;
        for (Player d : defensores) {
            Player c = controlador == null ? d : controlador;
            // "precisa ser bloqueada": se ninguém bloqueou, o parceiro do atacado também responde por ela
            for (CombatGroup g : groups) if (g instanceof Grupo) ((Grupo) g).vistoPor(d.getId(), game);
            boolean vale;
            try { vale = checkBlockRequirementsAfter(d, c, game) && checkBlockRestrictionsAfter(d, c, game); }
            finally { for (CombatGroup g : groups) if (g instanceof Grupo) ((Grupo) g).vistoPor(null, game); }
            if (!vale) return c;
        }
        return null;
    }

    /** "Toda criatura que puder bloqueia esta": o mesmo do XMage (retrieveMustBlockAttackerRequirements, privado), valendo para o time do atacado. */
    private void exigirBloqueios(Game game) {
        if (!game.getContinuousEffects().existRequirementEffects()) return;
        for (Permanent b : game.getBattlefield().getActivePermanents(PODEM_BLOQUEAR, attackingPlayerId, game)) {
            for (Map.Entry<RequirementEffect, Set<Ability>> e : game.getContinuousEffects().getApplicableRequirementEffects(b, false, game).entrySet()) {
                if (!e.getKey().mustBlock(game)) continue;
                for (Ability a : e.getValue()) {
                    UUID id = e.getKey().mustBlockAttacker(a, game);
                    Player dono = game.getPlayer(b.getControllerId());
                    Permanent atacante = id == null ? null : game.getPermanent(id);
                    if (atacante == null || dono == null || !atacante.isAttacking() || !b.canBlock(id, game)) continue;
                    if (game.getContinuousEffects().checkIfThereArePayCostToAttackBlockEffects(new DeclareBlockerEvent(id, b.getId(), b.getControllerId()), game)) continue;
                    UUID atacado = getDefendingPlayerId(id, game);
                    if (atacado == null || !atacado.equals(dono.getId()) && !atacado.equals(parceiro(game, dono.getId()))) continue;
                    boolean nova = !creatureMustBlockAttackers.containsKey(b.getId());
                    creatureMustBlockAttackers.computeIfAbsent(b.getId(), x -> new HashSet<>()).add(id);
                    if (nova) dono.declareBlocker(dono.getId(), b.getId(), id, game, false);
                }
            }
        }
    }

    /** as mesmas linhas do registro do XMage (a tela traduz por elas) */
    private void registrarBloqueios(Game game) {
        Set<UUID> atacados = new LinkedHashSet<>();
        for (CombatGroup g : groups) atacados.add(g.getDefendingPlayerId());
        for (UUID d : atacados) {
            Player p = game.getPlayer(d);
            if (p != null) game.informPlayers("Attacked player: " + p.getLogName());
            for (CombatGroup g : groups) {
                if (d == null || !d.equals(g.getDefendingPlayerId())) continue;
                String atacantes = nomes(g.getAttackers(), game), bloqueadores = nomes(g.getBlockers(), game);
                if (!atacantes.isEmpty()) game.informPlayers("Attacker: " + atacantes + (bloqueadores.isEmpty() ? "unblocked" : "blocked by " + bloqueadores));
            }
        }
    }

    private static String nomes(List<UUID> ids, Game game) {
        StringBuilder sb = new StringBuilder();
        for (UUID id : ids) {
            Permanent p = game.getPermanent(id);
            if (p != null) sb.append(p.getLogName()).append(" (").append(p.getPower().getValue()).append('/').append(p.getToughness().getValue()).append(") ");
        }
        return sb.toString();
    }

    /** Uma criatura atacante e quem a bloqueia: aceita as criaturas do parceiro de quem é atacado. */
    public static class Grupo extends CombatGroup {

        private UUID vistoPor = null;

        public Grupo(final CombatGroup g) {
            super(g);
            if (g instanceof Grupo) vistoPor = ((Grupo) g).vistoPor;
        }

        @Override
        public Grupo copy() { return new Grupo(this); }

        @Override
        public boolean canBlock(Permanent blocker, Game game) {
            if (super.canBlock(blocker, game)) return true;
            if (defendingPlayerId == null || !blocker.getControllerId().equals(parceiro(game, defendingPlayerId))) return false;
            for (UUID atacante : attackers) if (!blocker.canBlock(atacante, game)) return false;   // as regras normais de bloqueio continuam
            return true;
        }

        /** durante a conferência das exigências de um defensor: o ataque ao parceiro dele, ainda sem bloqueio, conta como a ele */
        void vistoPor(UUID defensor, Game game) {
            vistoPor = defensor != null && defensor.equals(parceiro(game, defendingPlayerId)) && blockers.stream().allMatch(b -> defensor.equals(game.getControllerId(b))) ? defensor : null;
        }

        @Override
        public UUID getDefendingPlayerId() { return vistoPor != null ? vistoPor : super.getDefendingPlayerId(); }
    }
}
