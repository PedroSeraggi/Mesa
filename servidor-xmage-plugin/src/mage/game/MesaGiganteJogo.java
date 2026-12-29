package mage.game;

import mage.constants.MultiplayerAttackOption;
import mage.constants.RangeOfInfluence;
import mage.game.combat.Combat;
import mage.game.combat.CombatGroup;
import mage.game.events.GameEvent;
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
 *  - turno do time: o que dura "até o fim do turno" no turno do 1º vale até o fim do turno do 2º (ver EstadoGigante),
 *    e os gatilhos "no início da próxima etapa final" do turno do 1º disparam na etapa final do 2º;
 *    senão o pump/ímpeto/"não pode bloquear" e as fichas exiladas no fim do turno do 1º sumiam antes do ataque do time.
 */
public class MesaGiganteJogo extends CommanderFreeForAll {

    final Map<UUID, UUID> parceiro = new HashMap<>();
    final Set<UUID> primeiros = new HashSet<>();

    public MesaGiganteJogo(MultiplayerAttackOption attackOption, RangeOfInfluence range, Mulligan mulligan, int startLife, int startHandSize) {
        super(attackOption, range, mulligan, startLife, startHandSize);
        state = new EstadoGigante(state);   // já com os observadores que o GameImpl pôs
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
        informPlayers("2v2 Gigante: os dois de cada time atacam juntos no turno do segundo, defendem um ao outro e dividem a vida. "
                + "O que dura até o fim do turno no turno do primeiro vale até o fim do turno do segundo, e o que acontece \"no início da próxima etapa final\" espera a etapa final do segundo.");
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
            // veneno do time (Two-Headed Giant): os dois dividem os marcadores e o time perde com 15, não cada um com 10
            if (fora(a) || fora(b)) continue;
            String chaveV = "gigante:veneno:" + chave.substring(13);
            Integer antesV = (Integer) getState().getValue(chaveV);
            if (antesV == null) antesV = 0;
            int pa = veneno(a), pb = veneno(b), totalV = Math.max(0, antesV + (pa - antesV) + (pb - antesV));
            getState().setValue(chaveV, totalV);
            if (totalV >= VENENO_TIME) {
                informPlayers("O time de " + a.getLogName() + " e " + b.getLogName() + " chegou a " + totalV + " marcadores de veneno.");
                a.lost(this); b.lost(this);
            }
            // o XMage tira quem tem 10: durante a checagem cada um fica com no máximo 9, e depois volta ao total do time
            ajustarVeneno(a, Math.min(totalV, 9)); ajustarVeneno(b, Math.min(totalV, 9));
            venenoPendente.put(a.getId(), totalV); venenoPendente.put(b.getId(), totalV);
        }
        boolean r = super.checkStateBasedActions();
        for (Map.Entry<UUID, Integer> v : venenoPendente.entrySet()) { Player p = getPlayer(v.getKey()); if (p != null && !fora(p)) ajustarVeneno(p, v.getValue()); }
        venenoPendente.clear();
        for (Map.Entry<UUID, UUID> e : parceiro.entrySet()) {   // perdeu um, perde o time
            Player p = getPlayer(e.getKey()), q = getPlayer(e.getValue());
            // ...mas quem caiu ou saiu da partida não derruba o parceiro: ele continua sozinho pelo time
            if (p != null && q != null && p.hasLost() && !saiu(p) && !q.hasLost() && q.isInGame()) { q.lost(this); r = true; }
        }
        return r;
    }

    static final int VENENO_TIME = 15;
    private final Map<UUID, Integer> venenoPendente = new HashMap<>();
    static boolean fora(Player p) { return p.hasLost() || !p.isInGame(); }
    /** saiu da partida (desistiu, caiu, tempo esgotado), em vez de perder pelas regras do jogo */
    static boolean saiu(Player p) { return p.hasQuit() || p.hasLeft() || p.hasTimerTimeout() || p.hasIdleTimeout(); }
    static int veneno(Player p) { return p.getCountersCount(mage.counters.CounterType.POISON); }
    static Field campoMarc;
    static mage.counters.Counters marcadores(Player p) {
        try { if (campoMarc == null) { campoMarc = mage.players.PlayerImpl.class.getDeclaredField("counters"); campoMarc.setAccessible(true); }
            return (mage.counters.Counters) campoMarc.get(p); } catch (Exception e) { return null; }
    }
    static void ajustarVeneno(Player p, int n) {   // direto nos marcadores: não dispara "recebeu marcador"
        int v = veneno(p); mage.counters.Counters m = marcadores(p); if (m == null) return;
        if (v > n) m.removeCounter(mage.counters.CounterType.POISON, v - n);
        else if (v < n) m.addCounter(mage.counters.CounterType.POISON.createInstance(n - v));
    }
    /** o parceiro ainda está jogando (se caiu, quem ficou joga sozinho pelo time, com ataque em todo turno) */
    boolean parceiroAtivo(UUID id, Game game) {
        UUID p = parceiro.get(id); if (p == null) return false;
        Player pl = game.getPlayer(p);
        return pl != null && !fora(pl);
    }

    // ---------- turno do time: "até o fim do turno" ----------
    /** Cada um tem o próprio turno, mas o time ataca junto no turno do 2º. Os efeitos "até o fim do turno" (Giant Growth,
     *  ímpeto, "não pode bloquear neste turno"...) criados no turno do 1º ficam até a limpeza do turno do 2º, como no
     *  turno compartilhado do Two-Headed Giant. O dano marcado nas criaturas sai normalmente na limpeza de cada turno. */
    public static class EstadoGigante extends GameState {
        public EstadoGigante(final GameState s) { super(s); }

        @Override
        public EstadoGigante copy() { return new EstadoGigante(this); }

        @Override
        public void removeEotEffects(Game game) {
            if (game instanceof MesaGiganteJogo && ((MesaGiganteJogo) game).turnoDoTimeContinua(game)) return;
            super.removeEotEffects(game);
        }

        /** Gatilhos atrasados da etapa final ("no início da próxima etapa final": fichas com ímpeto exiladas, criatura
         *  sacrificada...) também esperam a etapa final do time, a do turno do 2º; senão sumiam antes do ataque. */
        @Override
        public void handleEvent(GameEvent event, Game game) {
            MesaGiganteJogo j = game instanceof MesaGiganteJogo ? (MesaGiganteJogo) game : null;
            boolean etapaFinal = event.getType() == GameEvent.EventType.END_TURN_STEP_PRE || event.getType() == GameEvent.EventType.END_TURN_STEP;
            if (j == null || !etapaFinal) { super.handleEvent(event, game); return; }
            if (j.turnoDoTimeContinua(game)) {
                // etapa final do 1º: os atrasados que disparariam agora ficam de fora e voltam logo depois
                List<mage.abilities.DelayedTriggeredAbility> guardados = new ArrayList<>();
                for (mage.abilities.DelayedTriggeredAbility d : getDelayed()) if (d.checkEventType(event, game)) guardados.add(d);
                getDelayed().removeAll(guardados);
                try { super.handleEvent(event, game); } finally { getDelayed().addAll(guardados); }
                return;
            }
            super.handleEvent(event, game);
            // etapa final do 2º = a do time: o que era "na sua próxima etapa final" do 1º também dispara agora
            UUID ativo = game.getActivePlayerId();
            UUID par = ativo == null ? null : j.parceiroDe(ativo);
            if (par != null && j.ehPrimeiro(par) && j.parceiroAtivo(ativo, game))
                getDelayed().checkTriggers(new GameEvent(event.getType(), event.getTargetId(), null, par), game);
        }
    }

    /** limpeza do turno do 1º do time, e o próximo turno é mesmo o do parceiro (sem turno extra nem turno pulado) */
    boolean turnoDoTimeContinua(Game game) {
        UUID ativo = game.getActivePlayerId();
        if (ativo == null || !ehPrimeiro(ativo) || !parceiroAtivo(ativo, game)) return false;
        UUID par = parceiro.get(ativo);
        for (mage.game.turn.TurnMod m : game.getState().getTurnMods()) {
            if (m.isExtraTurn()) return false;   // turno extra esperando: o próximo turno não é o do parceiro
            if (m.isSkipTurn() && par.equals(m.getPlayerId())) return false;
        }
        return true;
    }

    // ---------- combate do time ----------
    public static class CombateGigante extends MesaCombate {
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
            // turno do 1º do time: o time ataca junto no turno do 2º. Exceções: combate extra (Relentless Assault,
            // Aurelia...) no turno do 1º vale como ataque do time, e quem ficou sozinho (parceiro caiu) ataca em todo turno.
            String kc = "gigante:combates:" + game.getTurnNum();
            Integer nc = (Integer) game.getState().getValue(kc);
            nc = nc == null ? 1 : nc + 1;
            game.getState().setValue(kc, nc);
            if (!j.parceiroAtivo(ativo, game)) { super.selectAttackers(game); return; }
            if (j.ehPrimeiro(ativo) && nc == 1) return;
            // Os dois declaram e SÓ DEPOIS saem os avisos de "atacou" (resumeSelectAttackers). Antes o aviso saía
            // logo depois do 1º, e as criaturas do parceiro atacavam sem disparar nada (Mardu Ascendancy, samurais...).
            if (game.replaceEvent(GameEvent.getEvent(GameEvent.EventType.DECLARING_ATTACKERS, attackingPlayerId, attackingPlayerId))) return;
            Player a = game.getPlayer(ativo);
            if (a == null) return;
            if (!declararDe(a, game)) return;
            UUID par = j.parceiroDe(ativo);
            Player p = game.getPlayer(par);
            if (p != null && p.isInGame() && !p.hasLost() && !p.getAvailableAttackers(game).isEmpty()) {
                game.informPlayers(p.getLogName() + " ataca junto com o parceiro");
                if (!declararDe(p, game)) return;
            }
            game.getCombat().resumeSelectAttackers(game);
        }

        /** um jogador do time escolhe os atacantes (com as exigências e restrições de ataque, como no XMage); false = jogo parou */
        private boolean declararDe(Player pl, Game game) {
            Combat c = game.getCombat();
            if (c instanceof CombateGigante) ((CombateGigante) c).checkAttackRequirements(pl, game);
            do {
                if (!pl.getAvailableAttackers(game).isEmpty()) pl.selectAttackers(game, attackingPlayerId);
                if (game.isPaused() || game.checkIfGameIsOver() || game.executingRollback()) return false;
                c = game.getCombat();
            } while (c instanceof CombateGigante && !((CombateGigante) c).checkAttackRestrictions(pl, game));
            return true;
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
