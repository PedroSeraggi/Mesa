package mage.game;

import mage.constants.MultiplayerAttackOption;
import mage.constants.RangeOfInfluence;
import mage.game.combat.Combat;
import mage.game.combat.CombatGroup;
import mage.game.mulligan.Mulligan;
import mage.game.permanent.Permanent;
import mage.players.Player;

import java.lang.reflect.Field;
import java.util.*;

/**
 * 2v2 Gigante (estilo Two-Headed Giant). Jogadores na ordem A1, A2, B1, B2 (ver MesaGiganteMatch).
 *  - o parceiro não é oponente: "cada oponente" não o pega, e não dá para atacá-lo;
 *  - vida do time: os dois ficam sempre com o mesmo total (60 no começo); a mudança de um vale para o outro, sem disparar efeitos;
 *  - se um perde, o parceiro perde junto;
 *  - ataque do time: no turno do 1º do time não há ataque; no turno do 2º os dois declaram atacantes;
 *  - defesa do time: quem é atacado e o parceiro dele declaram bloqueadores, e as criaturas do parceiro podem bloquear.
 * O enjoo fica como no Two-Headed Giant sem regra extra: o que o 1º conjurou no turno dele ainda está enjoado no turno do 2º.
 */
public class MesaGiganteJogo extends CommanderFreeForAll {

    final Map<UUID, UUID> parceiro = new HashMap<>();
    final Set<UUID> primeiros = new HashSet<>();

    public MesaGiganteJogo(MultiplayerAttackOption attackOption, RangeOfInfluence range, Mulligan mulligan, int startLife, int startHandSize) {
        super(attackOption, range, mulligan, startLife, startHandSize);
    }

    protected MesaGiganteJogo(final MesaGiganteJogo game) {
        super(game);
        parceiro.putAll(game.parceiro);
        primeiros.addAll(game.primeiros);
    }

    @Override
    public MesaGiganteJogo copy() {
        return new MesaGiganteJogo(this);
    }

    @Override
    protected void init(UUID choosingPlayerId) {
        // times pela ordem dos lugares: 1º e 2º são um time, 3º e 4º o outro
        List<UUID> ordem = new ArrayList<>(getState().getPlayerList());
        if (ordem.size() == 4) {
            parceiro.put(ordem.get(0), ordem.get(1)); parceiro.put(ordem.get(1), ordem.get(0));
            parceiro.put(ordem.get(2), ordem.get(3)); parceiro.put(ordem.get(3), ordem.get(2));
            primeiros.add(ordem.get(0)); primeiros.add(ordem.get(2));
            if (startingPlayerId == null) startingPlayerId = ordem.get(0);   // começa pelo 1º de um time: a rodada do time fica A1, A2
        }
        super.init(choosingPlayerId);
        try {   // troca o combate pelo do time (o XMage não tem como trocar de outro jeito)
            Field f = GameState.class.getDeclaredField("combat");
            f.setAccessible(true);
            f.set(getState(), new CombateGigante());
        } catch (Exception e) {
            informPlayers("[Mesa] Não consegui ativar o combate do time: " + e);
        }
        informPlayers("2v2 Gigante: os dois de cada time atacam juntos no turno do segundo, defendem um ao outro e dividem a vida.");
    }

    public UUID parceiroDe(UUID id) { return parceiro.get(id); }
    public boolean ehPrimeiro(UUID id) { return primeiros.contains(id); }

    // ---------- o parceiro não é oponente ----------
    @Override
    public Set<UUID> getOpponents(UUID playerId, boolean excludeDeadPlayers) {
        Set<UUID> s = new LinkedHashSet<>(super.getOpponents(playerId, excludeDeadPlayers));
        UUID p = parceiro.get(playerId);
        if (p != null) s.remove(p);
        return s;
    }

    @Override
    public boolean isOpponent(Player player, UUID playerToCheckId) {
        if (player != null && playerToCheckId != null && playerToCheckId.equals(parceiro.get(player.getId()))) return false;
        return super.isOpponent(player, playerToCheckId);
    }

    // ---------- vida do time e derrota do time ----------
    static Field campoVida;
    static void mudarVida(Player p, int v) {   // direto no valor: não conta como ganhar nem perder vida
        try {
            if (campoVida == null) { campoVida = mage.players.PlayerImpl.class.getDeclaredField("life"); campoVida.setAccessible(true); }
            campoVida.setInt(p, v);
        } catch (Exception ignored) { }
    }

    @Override
    protected boolean checkStateBasedActions() {
        Set<UUID> feitos = new HashSet<>();
        for (Map.Entry<UUID, UUID> e : parceiro.entrySet()) {
            if (feitos.contains(e.getKey())) continue;
            feitos.add(e.getKey()); feitos.add(e.getValue());
            Player a = getPlayer(e.getKey()), b = getPlayer(e.getValue());
            if (a == null || b == null) continue;
            String chave = "gigante:vida:" + (a.getId().compareTo(b.getId()) < 0 ? a.getId() + "" + b.getId() : b.getId() + "" + a.getId());
            Integer antes = (Integer) getState().getValue(chave);
            if (antes == null) antes = Math.max(a.getLife(), b.getLife());
            int va = a.getLife(), vb = b.getLife(), agora;
            if (a.hasLost() || !a.isInGame()) agora = vb;
            else if (b.hasLost() || !b.isInGame()) agora = va;
            else agora = antes + (va - antes) + (vb - antes);   // soma o que mudou em cada um
            if (va != agora) mudarVida(a, agora);
            if (vb != agora) mudarVida(b, agora);
            getState().setValue(chave, agora);
        }
        boolean r = super.checkStateBasedActions();
        for (Map.Entry<UUID, UUID> e : parceiro.entrySet()) {   // perdeu um, perde o time
            Player p = getPlayer(e.getKey()), q = getPlayer(e.getValue());
            if (p != null && q != null && p.hasLost() && !q.hasLost() && q.isInGame()) { q.lost(this); r = true; }
        }
        return r;
    }

    // ---------- combate do time ----------
    public static class CombateGigante extends Combat {
        public CombateGigante() { super(); }
        protected CombateGigante(final CombateGigante c) { super(c); }

        @Override
        public CombateGigante copy() { return new CombateGigante(this); }

        static MesaGiganteJogo jogo(Game g) { return g instanceof MesaGiganteJogo ? (MesaGiganteJogo) g : null; }

        @Override
        public List<UUID> getAttackablePlayers(Game game) {   // só os do outro time
            List<UUID> l = new ArrayList<>(super.getAttackablePlayers(game));
            MesaGiganteJogo j = jogo(game);
            if (j != null && attackingPlayerId != null) l.remove(j.parceiroDe(attackingPlayerId));
            return l;
        }

        @Override
        public void selectAttackers(Game game) {
            MesaGiganteJogo j = jogo(game);
            UUID ativo = game.getActivePlayerId();
            if (j == null || ativo == null || j.parceiroDe(ativo) == null) { super.selectAttackers(game); return; }
            if (j.ehPrimeiro(ativo)) return;   // turno do 1º do time: o time ataca junto no turno do 2º
            super.selectAttackers(game);
            UUID par = j.parceiroDe(ativo);
            Player p = game.getPlayer(par);
            if (p != null && p.isInGame() && !p.hasLost() && !p.getAvailableAttackers(game).isEmpty() && !game.isPaused() && !game.checkIfGameIsOver()) {
                game.informPlayers(p.getLogName() + " ataca junto com o parceiro");
                p.selectAttackers(game, attackingPlayerId);
            }
        }

        @Override
        public Set<UUID> getPlayerDefenders(Game game) { return comParceiros(super.getPlayerDefenders(game), game); }

        @Override
        public Set<UUID> getPlayerDefenders(Game game, boolean includePlaneswalkers) { return comParceiros(super.getPlayerDefenders(game, includePlaneswalkers), game); }

        Set<UUID> comParceiros(Set<UUID> s, Game game) {   // o parceiro de quem é atacado também declara bloqueadores
            MesaGiganteJogo j = jogo(game);
            if (j == null) return s;
            Set<UUID> r = new LinkedHashSet<>(s);
            for (UUID d : s) {
                UUID p = j.parceiroDe(d);
                if (p != null && !p.equals(attackingPlayerId) && !p.equals(j.parceiroDe(attackingPlayerId))) {
                    Player pl = game.getPlayer(p);
                    if (pl != null && pl.isInGame() && !pl.hasLost()) r.add(p);
                }
            }
            return r;
        }

        @Override
        public void selectBlockers(Game game) {
            MesaGiganteJogo j = jogo(game);
            if (j != null) {   // grupos de combate que aceitam as criaturas do parceiro do defensor
                for (int i = 0; i < groups.size(); i++) if (!(groups.get(i) instanceof GrupoGigante)) groups.set(i, new GrupoGigante(groups.get(i)));
            }
            super.selectBlockers(game);
        }
    }

    public static class GrupoGigante extends CombatGroup {
        public GrupoGigante(final CombatGroup g) { super(g); }

        @Override
        public GrupoGigante copy() { return new GrupoGigante(this); }

        @Override
        public boolean canBlock(Permanent blocker, Game game) {
            if (super.canBlock(blocker, game)) return true;
            MesaGiganteJogo j = game instanceof MesaGiganteJogo ? (MesaGiganteJogo) game : null;
            if (j == null || defendingPlayerId == null || !blocker.getControllerId().equals(j.parceiroDe(defendingPlayerId))) return false;
            for (UUID atk : attackers) if (!blocker.canBlock(atk, game)) return false;   // as regras normais de bloqueio continuam
            return true;
        }
    }
}
