package mage.game;

import mage.abilities.Ability;
import mage.abilities.effects.RestrictionEffect;
import mage.filter.common.FilterCreatureForCombatBlock;
import mage.game.combat.Combat;
import mage.game.combat.CombatGroup;
import mage.game.permanent.Permanent;
import mage.players.Player;

import java.lang.reflect.Field;
import java.util.*;

/**
 * O combate do XMage, sem a trava do bloqueio ilegal. Quando o bloqueio de uma pessoa não vale, o motor avisa e manda ela escolher de
 * novo, mas só pergunta a quem ainda tem criatura livre: com todas já bloqueando, o aviso se repetia para sempre e a partida parava
 * (Tromokratis bloqueada sem todas as criaturas, "não pode bloquear sozinha", criatura obrigada a bloquear outra atacante).
 * Aqui o bloqueio que não vale é desfeito nesse caso, e a pergunta volta. Os outros bloqueios ficam.
 */
public class MesaCombate extends Combat {

    private static final FilterCreatureForCombatBlock LIVRE = new FilterCreatureForCombatBlock();   // o mesmo filtro do HumanPlayer

    public MesaCombate() { super(); }

    protected MesaCombate(final MesaCombate c) { super(c); }

    @Override
    public MesaCombate copy() { return new MesaCombate(this); }

    /** troca o combate da partida (o XMage não tem como trocar de outro jeito) */
    static void por(Game game) {
        try {
            Field f = GameState.class.getDeclaredField("combat");
            f.setAccessible(true);
            f.set(game.getState(), new MesaCombate());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("O XMage mudou onde guarda o combate", e);
        }
    }

    @Override
    public boolean checkBlockRequirementsAfter(Player player, Player controller, Game game) {
        if (super.checkBlockRequirementsAfter(player, controller, game)) return true;
        if (controller.isHuman()) desfazer(creatureMustBlockAttackers.keySet(), player, game);
        return false;
    }

    @Override
    public boolean checkBlockRestrictionsAfter(Player player, Player controller, Game game) {
        if (super.checkBlockRestrictionsAfter(player, controller, game)) return true;
        if (controller.isHuman()) desfazer(bloqueiosIlegais(game), player, game);
        return false;
    }

    /** as mesmas perguntas do checkBlockRestrictionsAfter, que para na primeira e não diz de quem é o erro */
    private Set<UUID> bloqueiosIlegais(Game game) {
        Set<UUID> s = new LinkedHashSet<>();
        for (UUID id : getBlockers()) {
            Permanent b = game.getPermanent(id);
            if (b != null && proibido(b, game, false)) s.add(id);
        }
        for (CombatGroup g : getGroups()) for (UUID id : g.getAttackers()) {
            Permanent a = game.getPermanent(id);
            if (a != null && proibido(a, game, true)) s.addAll(g.getBlockers());
        }
        return s;
    }

    private static boolean proibido(Permanent p, Game game, boolean atacante) {
        for (Map.Entry<RestrictionEffect, Set<Ability>> e : game.getContinuousEffects().getApplicableRestrictionEffects(p, game).entrySet())
            for (Ability a : e.getValue())
                if (atacante ? !e.getKey().canBeBlockedCheckAfter(p, a, game, false) : !e.getKey().canBlockCheckAfter(a, game, false)) return true;
        return false;
    }

    /** solta estas criaturas, mas só as de quem não tem outra livre: quem tem já vai ser perguntado, e pode preferir completar o bloqueio */
    private void desfazer(Collection<UUID> erradas, Player player, Game game) {
        Set<UUID> semEscolha = new HashSet<>();
        for (UUID id : getBlockers()) {
            UUID dono = game.getControllerId(id);
            if (dono != null && !temLivre(dono, game)) semEscolha.add(dono);
        }
        for (UUID id : new ArrayList<>(erradas)) {
            Permanent p = game.getPermanent(id);
            if (p != null && p.getBlocking() > 0 && semEscolha.contains(p.getControllerId())) removeBlocker(id, game);
        }
        if (temLivre(player.getId(), game)) return;
        for (UUID id : new ArrayList<>(getBlockers())) if (player.getId().equals(game.getControllerId(id))) removeBlocker(id, game);   // nada solto ainda: recomeça do zero
    }

    private static boolean temLivre(UUID jogador, Game game) {
        for (Permanent p : game.getBattlefield().getAllActivePermanents(jogador)) if (LIVRE.match(p, game)) return true;
        return false;
    }
}
