package mage.game;

import mage.MageInt;
import mage.MageObject;
import mage.ObjectColor;
import mage.abilities.Ability;
import mage.abilities.common.SimpleStaticAbility;
import mage.abilities.condition.Condition;
import mage.abilities.decorator.ConditionalContinuousEffect;
import mage.abilities.effects.OneShotEffect;
import mage.abilities.effects.common.DamageControllerEffect;
import mage.abilities.effects.common.continuous.BoostControlledEffect;
import mage.abilities.keyword.FlyingAbility;
import mage.abilities.keyword.HasteAbility;
import mage.abilities.triggers.BeginningOfEndStepTriggeredAbility;
import mage.abilities.triggers.BeginningOfUpkeepTriggeredAbility;
import mage.constants.CardType;
import mage.constants.Duration;
import mage.constants.Outcome;
import mage.constants.SubType;
import mage.constants.TargetController;
import mage.constants.Zone;
import mage.filter.StaticFilters;
import mage.game.command.CommandObject;
import mage.game.command.Emblem;
import mage.game.permanent.Permanent;
import mage.game.permanent.token.ElfWarriorToken;
import mage.game.permanent.token.FoodToken;
import mage.game.permanent.token.TokenImpl;
import mage.players.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Evento de Natal: o Papai Noel (jogador "Chefe · Papai Noel"), 1 contra 1.
 * Fase 1 (Oficina do Polo Norte):
 *  - Lista de bons e malcriados: no começo da manutenção dele, quem causou dano a ele desde o fim do turno anterior dele
 *    ganha um Carvão (artefato que causa 1 de dano ao dono em cada manutenção); quem não causou ganha um presente (Food).
 *  - Oficina: cria um Elfo Guerreiro 1/1 em cada manutenção; a cada 3 manutenções, uma Rena 2/2 voadora.
 *  - Deck de esquemas do Arquinimigo (EmblemaArqui da Taverna).
 * Fase 2 (Krampus): a primeira vez que a vida dele chega a 15 ou menos (mesmo um golpe "fatal"), ele volta para 45,
 *  os presentes viram contra o dono (sacrifica cada Food/Tesouro e toma 1 de dano por um), cada Carvão vira um Diabrete
 *  2/1 com ímpeto do Krampus; daí em diante todo mundo é malcriado, a oficina faz Diabretes e as criaturas dele têm +1/+0.
 */
public final class MesaChefeNatal {
    private MesaChefeNatal() { }

    public static final String NOME = "Papai Noel";
    static final String K_SACO = "natal:saco:", K_RESG = "natal:resgate:";   // + id do jogador: ids das cartas no saco; dano acumulado para o próximo resgate
    static final int SACO_MAX = 5, DANO_RESGATE = 5, MEIA_NOITE = 12;
    static final String K_LISTA = "natal:lista:", K_SUJOU = "natal:sujou:", K_PEND = "natal:pend:";   // + id do jogador
    static final String K_FASE = "natal:fase2", K_VIDA = "natal:vida", K_MANUT = "natal:manut", K_DOCES = "natal:doces:";   // + id do jogador: ids das Comidas que ele ganhou

    // ---------------- a Lista à vista: de -10 (muito bonzinho) a +10 (lista negra) ----------------
    static int lista(Game game, UUID quem) { Integer v = (Integer) game.getState().getValue(K_LISTA + quem); return v == null ? 0 : v; }
    static String nivel(int v) {
        return v >= 9 ? "Lista negra" : v >= 6 ? "Muito malcriado" : v >= 3 ? "Malcriado" : v >= -1 ? "Na corda bamba" : v >= -5 ? "Bonzinho" : "Muito bonzinho";
    }
    /** Muda a Lista e escreve no registro (a Mesa lê "Total: N" para mexer no medidor). */
    static void mudarLista(Game game, UUID quem, int delta, String motivo) {
        Player p = game.getPlayer(quem);
        if (p == null || delta == 0) return;
        int v = Math.max(-10, Math.min(10, lista(game, quem) + delta));
        game.getState().setValue(K_LISTA + quem, v);
        if (delta > 0) game.getState().setValue(K_SUJOU + quem, Boolean.TRUE);
        game.informPlayers("Lista do Papai Noel: " + p.getLogName() + " " + motivo + " (" + (delta > 0 ? "+" : "") + delta + "). Total: " + v + ", " + nivel(v) + ".");
    }
    /** Dano e criaturas abatidas ficam pendentes e entram de uma vez no fim do combate ou do turno (uma linha só no registro). */
    static void pendente(Game game, UUID quem, int dano, int mortes) {
        int[] p = pend(game, quem); p[0] += dano; p[1] += mortes;
        game.getState().setValue(K_PEND + quem, p[0] + "," + p[1]);
    }
    static int[] pend(Game game, UUID quem) {
        String x = (String) game.getState().getValue(K_PEND + quem);
        if (x == null || x.isEmpty()) return new int[]{0, 0};
        String[] a = x.split(","); return new int[]{Integer.parseInt(a[0]), Integer.parseInt(a[1])};
    }
    static void descarregar(Game game, UUID quem) {
        int[] p = pend(game, quem);
        if (p[0] == 0 && p[1] == 0) return;
        game.getState().setValue(K_PEND + quem, "");
        if (fase2(game)) {   // na fase 2 a Lista não conta mais: o dano no Krampus resgata cartas do saco
            for (Player n : game.getPlayers().values()) if (ehNoel(n) && n.isInGame()) resgatar(game, n, quem, p[0]);
            return;
        }
        int delta = (p[0] + 1) / 2 + p[1];
        String motivo = p[0] > 0 && p[1] > 0 ? "tirou " + p[0] + " de vida do Papai Noel e derrubou " + p[1] + (p[1] == 1 ? " ajudante" : " ajudantes")
                : p[0] > 0 ? "tirou " + p[0] + " de vida do Papai Noel" : "derrubou " + p[1] + (p[1] == 1 ? " ajudante dele" : " ajudantes dele");
        mudarLista(game, quem, delta, motivo);
    }
    /** Pele grossa: na fase 2 o Krampus perde no máximo 10 de vida por turno (MesaChefeJogo.replaceEvent). true = evento anulado. */
    static final int PELE_MAX = 10;
    static boolean peleGrossa(Game game, mage.game.events.GameEvent ev) {
        if (ev.getType() != mage.game.events.GameEvent.EventType.LOSE_LIFE || !fase2(game)) return false;
        Player p = game.getPlayer(ev.getPlayerId() != null ? ev.getPlayerId() : ev.getTargetId());
        if (!ehNoel(p) || ev.getAmount() <= 0) return false;
        String k = "natal:pele:" + game.getTurnNum();
        Integer ja = (Integer) game.getState().getValue(k);
        int usado = ja == null ? 0 : ja, resta = PELE_MAX - usado;
        if (resta <= 0) {
            if (!game.isSimulation() && game.getState().getValue(k + ":aviso") == null) {
                game.getState().setValue(k + ":aviso", Boolean.TRUE);
                game.informPlayers("Krampus: A pele do Krampus aguenta! (no máximo " + PELE_MAX + " de vida por turno)");
            }
            return true;
        }
        int vai = Math.min(resta, ev.getAmount());
        if (vai < ev.getAmount()) {
            ev.setAmount(vai);
            if (!game.isSimulation()) game.informPlayers("Krampus: A pele do Krampus aguenta! (no máximo " + PELE_MAX + " de vida por turno)");
        }
        if (!game.isSimulation()) game.getState().setValue(k, usado + vai);
        return false;
    }

    /** Observa a partida (MesaChefeJogo.fireEvent) sem usar a pilha: dano no Papai Noel, ajudantes dele morrendo no seu turno, doces comidos. */
    static void observar(Game game, mage.game.events.GameEvent ev) {
        if (game.isSimulation()) return;
        Player noel = null;
        for (Player p : game.getPlayers().values()) if (ehNoel(p) && p.isInGame()) noel = p;
        if (noel == null) return;
        switch (ev.getType()) {
            case DAMAGED_PLAYER: {   // fase 2: o comandante do Krampus enfia uma criatura no saco quando causa dano de combate
                if (!fase2(game) || !((mage.game.events.DamagedPlayerEvent) ev).isCombatDamage()) return;
                Permanent fonteP = game.getPermanent(ev.getSourceId());
                if (fonteP == null || !noel.getId().equals(fonteP.getControllerId()) || !noel.getCommandersIds().contains(fonteP.getMainCard().getId())) return;
                Player alvo = game.getPlayer(ev.getTargetId());
                Ability fonte = null;
                for (CommandObject co : game.getState().getCommand())
                    if (co instanceof NatalEmblema && co.getControllerId().equals(noel.getId()) && !co.getAbilities().isEmpty()) fonte = co.getAbilities().get(0);
                if (alvo != null && fonte != null) { game.informPlayers("Krampus: peguei você!"); ensacar(game, fonte, alvo); }
                return;
            }
            case LOST_LIFE: {   // dano também vira perda de vida: assim conta tudo uma vez só (combate, magias, drenos como o do Sephiroth)
                if (!noel.getId().equals(ev.getTargetId()) && !noel.getId().equals(ev.getPlayerId())) return;
                UUID dono = ev.getSourceId() == null ? null : game.getControllerId(ev.getSourceId());
                if (dono == null && ev.getSourceId() != null) dono = game.getOwnerId(ev.getSourceId());   // mágica que já foi para o cemitério
                if (dono == null && !noel.getId().equals(game.getActivePlayerId())) dono = game.getActivePlayerId();
                if (dono != null && !dono.equals(noel.getId()) && game.getPlayer(dono) != null) pendente(game, dono, ev.getAmount(), 0);
                return;
            }
            case ZONE_CHANGE: {
                mage.game.events.ZoneChangeEvent z = (mage.game.events.ZoneChangeEvent) ev;
                if (z.getFromZone() != Zone.BATTLEFIELD || z.getToZone() != Zone.GRAVEYARD || z.getTarget() == null) return;
                Permanent x = z.getTarget();
                UUID ativo = game.getActivePlayerId();
                if (!x.isCreature(game) || !noel.getId().equals(x.getControllerId()) || ativo == null || ativo.equals(noel.getId())) return;
                pendente(game, ativo, 0, 1);
                return;
            }
            case SACRIFICED_PERMANENT: {
                UUID quem = ev.getPlayerId();
                String l = quem == null ? null : (String) game.getState().getValue(K_DOCES + quem);
                if (!fase2(game) && l != null && ev.getTargetId() != null && l.contains(ev.getTargetId().toString())) mudarLista(game, quem, -1, "comeu um doce do Papai Noel");
                return;
            }
            case END_COMBAT_STEP_PRE: case END_TURN_STEP_PRE:
                for (UUID o : game.getOpponents(noel.getId())) descarregar(game, o);
                return;
            default:
        }
    }
    // ---------------- o Saco do Krampus (fase 2) ----------------
    static List<UUID> saco(Game game, UUID quem) {
        List<UUID> l = new ArrayList<>(); String x = (String) game.getState().getValue(K_SACO + quem);
        if (x != null && !x.isEmpty()) for (String a : x.split(",")) l.add(UUID.fromString(a));
        return l;
    }
    static void guardarSaco(Game game, UUID quem, List<UUID> l) {
        StringBuilder sb = new StringBuilder(); for (UUID id : l) { if (sb.length() > 0) sb.append(','); sb.append(id); }
        game.getState().setValue(K_SACO + quem, sb.toString());
    }
    /** Na manutenção do Krampus: a criatura mais forte do jogador (que não seja ficha nem comandante) vai para o saco, até 5. */
    static void ensacar(Game game, Ability source, Player op) {
        List<UUID> l = saco(game, op.getId());
        if (l.size() >= SACO_MAX) { game.informPlayers("Saco do Krampus: o saco de " + op.getName() + " está cheio. Saco: " + l.size() + "/" + SACO_MAX + "."); return; }
        Permanent melhor = null;
        for (Permanent x : game.getBattlefield().getAllActivePermanents(op.getId())) {
            if (!x.isCreature(game) || x instanceof mage.game.permanent.PermanentToken || op.getCommandersIds().contains(x.getId())) continue;
            if (melhor == null || x.getPower().getValue() > melhor.getPower().getValue()
                    || (x.getPower().getValue() == melhor.getPower().getValue() && x.getManaValue() > melhor.getManaValue())) melhor = x;
        }
        if (melhor == null) return;
        UUID id = melhor.getId(); String nome = melhor.getName();
        if (!melhor.moveToExile(null, "Saco do Krampus", source, game)) return;
        l.add(id); guardarSaco(game, op.getId(), l);
        game.informPlayers("Saco do Krampus: o Krampus enfiou " + nome + " no saco de " + op.getName() + ". Saco: " + l.size() + "/" + SACO_MAX + ".");
    }
    /** Tira a primeira carta do saco e devolve para o campo do dono. Devolve o nome (ou null se o saco estava vazio). */
    static String soltarDoSaco(Game game, Player op, Ability fonte) {
        List<UUID> l = saco(game, op.getId());
        while (!l.isEmpty()) {
            UUID id = l.remove(0);
            guardarSaco(game, op.getId(), l);
            mage.cards.Card c = game.getCard(id);
            if (c != null && game.getState().getZone(id) == Zone.EXILED && op.moveCards(c, Zone.BATTLEFIELD, fonte, game)) {
                game.informPlayers("Saco do Krampus: " + c.getName() + " fugiu do saco de " + op.getName() + "! Saco: " + l.size() + "/" + SACO_MAX + ".");
                return c.getName();
            }
        }
        return null;
    }
    /** Cada 5 de dano no Krampus resgata a primeira carta do saco (volta para o campo do dono). */
    static void resgatar(Game game, Player noel, UUID quem, int dano) {
        Player op = game.getPlayer(quem);
        if (op == null || dano <= 0) return;
        Ability fonte = null;
        for (CommandObject co : game.getState().getCommand())
            if (co instanceof NatalEmblema && co.getControllerId().equals(noel.getId()) && !co.getAbilities().isEmpty()) fonte = co.getAbilities().get(0);
        Integer r = (Integer) game.getState().getValue(K_RESG + quem);
        int total = (r == null ? 0 : r) + dano;
        List<UUID> l = saco(game, quem);
        String kt = "natal:resgTurno:" + quem;
        Integer ult = (Integer) game.getState().getValue(kt);
        if (total >= DANO_RESGATE && !l.isEmpty() && fonte != null && (ult == null || ult != game.getTurnNum())) {   // no máximo 1 resgate por turno
            total -= DANO_RESGATE;
            soltarDoSaco(game, op, fonte);
            game.getState().setValue(kt, game.getTurnNum());
            l = saco(game, quem);
        }
        total = Math.min(total, DANO_RESGATE * 2);   // não acumula crédito sem fim
        if (l.isEmpty()) total = Math.min(total, DANO_RESGATE - 1);   // saco vazio: não guarda crédito infinito
        game.getState().setValue(K_RESG + quem, total);
        game.informPlayers("Saco do Krampus: resgate de " + op.getName() + " " + total + "/" + DANO_RESGATE + ".");
    }

    static void darDoce(Game game, Ability source, UUID o) {
        FoodToken doce = new FoodToken();
        doce.putOntoBattlefield(1, game, source, o);
        guardarDoces(game, o, doce.getLastAddedTokenIds());
    }

    /** Guarda os ids das Comidas dadas a um jogador (para saber depois quantas ele comeu). */
    static void guardarDoces(Game game, UUID quem, List<UUID> ids) {
        String k = K_DOCES + quem, antes = (String) game.getState().getValue(k);
        StringBuilder sb = new StringBuilder(antes == null ? "" : antes);
        for (UUID id : ids) { if (sb.length() > 0) sb.append(','); sb.append(id); }
        game.getState().setValue(k, sb.toString());
    }
    /** Quantas das Comidas dadas pelo Papai Noel não estão mais no campo (comidas, sacrificadas ou destruídas). */
    static int docesComidos(Game game, UUID quem) {
        String l = (String) game.getState().getValue(K_DOCES + quem);
        if (l == null || l.isEmpty()) return 0;
        int n = 0;
        for (String x : l.split(",")) if (game.getPermanent(UUID.fromString(x)) == null) n++;
        return n;
    }

    public static boolean ehNoel(Player p) { return p != null && p.getName() != null && p.getName().contains(NOME); }

    static boolean fase2(Game game) { return game.getState().getValue(K_FASE) != null; }

    // ---------------- emblema ----------------
    public static class NatalEmblema extends Emblem {
        public NatalEmblema() {
            super("Emblema do Chefe: Papai Noel");
            this.getAbilities().add(new BeginningOfUpkeepTriggeredAbility(Zone.COMMAND, TargetController.YOU, new NatalManutencao(), false));
            this.getAbilities().add(new BeginningOfEndStepTriggeredAbility(Zone.COMMAND, TargetController.YOU, new NatalGuardaVida(), false, null));
            this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new ConditionalContinuousEffect(
                    new BoostControlledEffect(1, 0, Duration.WhileOnBattlefield, StaticFilters.FILTER_PERMANENT_CREATURES, false),
                    new EmFase2(), "Krampus: enquanto ele estiver desperto, as criaturas que você controla recebem +1/+0")));
            // sem limite de cartas na mão (não descarta no fim do turno)
            this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new mage.abilities.effects.common.continuous.MaximumHandSizeControllerEffect(
                    Integer.MAX_VALUE, Duration.WhileOnBattlefield, mage.abilities.effects.common.continuous.MaximumHandSizeControllerEffect.HandSizeModification.SET)));
            mage.filter.common.FilterCreaturePermanent fichas = new mage.filter.common.FilterCreaturePermanent("fichas de criatura que você controla");
            fichas.add(mage.filter.predicate.permanent.TokenPredicate.TRUE);
            fichas.add(TargetController.YOU.getControllerPredicate());
            this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new mage.abilities.effects.common.continuous.GainAbilityAllEffect(
                    new mage.abilities.common.AttacksEachCombatStaticAbility(), Duration.WhileOnBattlefield, fichas,
                    "Ajudantes sem medo: as fichas de criatura que você controla atacam em todo combate, se puderem")));
            mage.filter.common.FilterCreaturePermanent cmd = new mage.filter.common.FilterCreaturePermanent("seu comandante");
            cmd.add(mage.filter.predicate.mageobject.CommanderPredicate.instance);
            cmd.add(TargetController.YOU.getControllerPredicate());
            this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new ConditionalContinuousEffect(
                    new mage.abilities.effects.common.continuous.BoostAllEffect(3, 3, Duration.WhileOnBattlefield, cmd, false),
                    new EmFase2(), "Krampus, o Verdadeiro: seu comandante recebe +3/+3")));
            this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new ConditionalContinuousEffect(
                    new mage.abilities.effects.common.continuous.GainAbilityAllEffect(mage.abilities.keyword.TrampleAbility.getInstance(), Duration.WhileOnBattlefield, cmd),
                    new EmFase2(), "e tem atropelar")));
        }

        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }

        private NatalEmblema(final NatalEmblema e) { super(e); }
        @Override public NatalEmblema copy() { return new NatalEmblema(this); }
    }

    public static class EmFase2 implements Condition {
        @Override public boolean apply(Game game, Ability source) { return fase2(game); }
        @Override public String toString() { return "o Krampus despertou"; }
    }

    /** Fim do turno do Papai Noel: guarda a vida dele (a Lista compara com a próxima manutenção). */
    public static class NatalGuardaVida extends OneShotEffect {
        public NatalGuardaVida() { super(Outcome.Benefit); staticText = "guarde sua vida para a Lista de bons e malcriados"; }
        private NatalGuardaVida(final NatalGuardaVida e) { super(e); }
        @Override public NatalGuardaVida copy() { return new NatalGuardaVida(this); }
        @Override
        public boolean apply(Game game, Ability source) {
            Player eu = game.getPlayer(source.getControllerId());
            if (eu != null) game.getState().setValue(K_VIDA, eu.getLife());
            return true;
        }
    }

    public static class NatalManutencao extends OneShotEffect {
        public NatalManutencao() {
            super(Outcome.Benefit);
            staticText = "Lista de bons e malcriados: conforme a nota de cada oponente na Lista, ele ganha presentes (bonzinho) ou Carvões (malcriado). "
                    + "Oficina: crie um Elfo Guerreiro 1/1; a cada 3 manutenções, uma Rena 2/2 voadora";
        }
        private NatalManutencao(final NatalManutencao e) { super(e); }
        @Override public NatalManutencao copy() { return new NatalManutencao(this); }

        @Override
        public boolean apply(Game game, Ability source) {
            Player eu = game.getPlayer(source.getControllerId());
            if (eu == null) return false;
            Integer n = (Integer) game.getState().getValue(K_MANUT);
            n = (n == null ? 0 : n) + 1;
            game.getState().setValue(K_MANUT, n);
            if (n == 1 && eu.getHand().size() < 7) {   // a IA às vezes faz mulligan até 5: o saco de presentes completa a mão
                int falta = 7 - eu.getHand().size();
                eu.drawCards(falta, source, game);
                game.informPlayers("Papai Noel: Ho, ho, ho! O saco de presentes nunca está vazio. (compra " + falta + (falta == 1 ? " carta)" : " cartas)"));
            }
            boolean krampus = fase2(game);
            if (n > 1) eu.drawCards(1, source, game);   // compra 2 por turno (a normal + esta)
            // Relógio da meia-noite: ficar parado montando exército tem preço
            if (n < MEIA_NOITE) game.informPlayers("Relógio do Papai Noel: " + n + "/" + MEIA_NOITE + ". Faltam " + (MEIA_NOITE - n) + " turnos dele para a meia-noite.");
            for (UUID o : game.getOpponents(eu.getId())) {
                Player op = game.getPlayer(o);
                if (op == null || !op.isInGame()) continue;
                if (n == MEIA_NOITE) {
                    int metade = (op.getLife() + 1) / 2;
                    op.loseLife(metade, game, source, false);
                    game.informPlayers("Relógio do Papai Noel: " + MEIA_NOITE + "/" + MEIA_NOITE + ". MEIA-NOITE! " + op.getLogName() + " perde metade da vida (" + metade + ").");
                } else if (n > MEIA_NOITE) {
                    op.loseLife(5, game, source, false);
                    game.informPlayers("Relógio do Papai Noel: " + MEIA_NOITE + "/" + MEIA_NOITE + ". Passou da meia-noite: " + op.getLogName() + " perde 5 de vida.");
                }
                // Nevasca: 10 criaturas ou mais do jogador recebem -2/-2 até o fim do turno
                int bichos = 0;
                for (Permanent x : game.getBattlefield().getAllActivePermanents(o)) if (x.isCreature(game)) bichos++;
                if (bichos >= 10) {
                    mage.filter.common.FilterCreaturePermanent f = new mage.filter.common.FilterCreaturePermanent();
                    f.add(new mage.filter.predicate.permanent.ControllerIdPredicate(o));
                    game.addEffect(new mage.abilities.effects.common.continuous.BoostAllEffect(-2, -2, Duration.EndOfTurn, f, false), source);
                    game.informPlayers("Nevasca! " + op.getLogName() + " tem " + bichos + " criaturas: todas recebem -2/-2 até o fim do turno.");
                }
            }
            for (UUID o : game.getOpponents(eu.getId())) {
                Player op = game.getPlayer(o);
                if (op == null || !op.isInGame()) continue;
                descarregar(game, o);   // o que ainda estava pendente da Lista entra antes do julgamento
                // quem passou a rodada sem aprontar melhora; o Krampus piora todo mundo
                if (krampus) {   // fase 2: sem Lista; todo turno um Carvão e uma criatura para o saco
                    new CarvaoToken().putOntoBattlefield(1, game, source, o);
                    game.informPlayers("Krampus: " + op.getLogName() + " é malcriado. Ganhou um Carvão!");
                    ensacar(game, source, op);
                    continue;
                }
                if (game.getState().getValue(K_SUJOU + o) == null && n > 1) mudarLista(game, o, -2, "passou a rodada sem aprontar");
                game.getState().setValue(K_SUJOU + o, null);
                int v = lista(game, o);
                if (krampus && v < 3) v = 3;   // na fase 2 ninguém escapa do Carvão
                String nm = op.getLogName();
                if (v >= 9) {
                    new CarvaoToken().putOntoBattlefield(2, game, source, o);
                    new DiabreteToken().putOntoBattlefield(1, game, source, eu.getId());
                    game.informPlayers((krampus ? "Krampus: " : "Papai Noel: ") + nm + " está na LISTA NEGRA. Ganhou um Carvão! Dois, na verdade. E um Diabrete veio buscar.");
                } else if (v >= 6) {
                    new CarvaoToken().putOntoBattlefield(2, game, source, o);
                    game.informPlayers((krampus ? "Krampus: " : "Papai Noel: ") + nm + " foi muito malcriado. Ganhou um Carvão! Dois, na verdade.");
                } else if (v >= 3) {
                    new CarvaoToken().putOntoBattlefield(1, game, source, o);
                    game.informPlayers((krampus ? "Krampus: " : "Papai Noel: ") + nm + " foi malcriado. Ganhou um Carvão!");
                } else if (v >= -1) {
                    if (n > 1) game.informPlayers("Papai Noel: " + nm + " está na corda bamba... estou de olho.");
                } else if (v <= -6) {
                    darDoce(game, source, o);
                    new CaixaToken().putOntoBattlefield(1, game, source, o);
                    game.informPlayers("Papai Noel: " + nm + " foi muito bonzinho. Ganhou um presente! E uma caixa misteriosa!");
                } else if (mage.util.RandomUtil.nextInt(100) < 30) {   // às vezes o presente é uma caixa misteriosa
                    new CaixaToken().putOntoBattlefield(1, game, source, o);
                    game.informPlayers("Papai Noel: " + nm + " se comportou. Ganhou uma caixa misteriosa!");
                } else {
                    darDoce(game, source, o);
                    game.informPlayers("Papai Noel: " + nm + " se comportou. Ganhou um presente!");
                }
            }
            if (krampus) {
                new DiabreteToken().putOntoBattlefield(1, game, source, eu.getId());
                game.informPlayers("Krampus: a oficina agora faz Diabretes.");
            } else {
                int bichos = 0;
                for (Permanent x : game.getBattlefield().getAllActivePermanents(eu.getId())) if (x.isCreature(game)) bichos++;
                if (bichos <= 2) {   // oficina de emergência: depois de uma limpeza de campo ele se reergue
                    new ElfWarriorToken().putOntoBattlefield(3, game, source, eu.getId());
                    game.informPlayers("Papai Noel: Destruíram minha oficina? Elfos, turno extra!");
                } else new ElfWarriorToken().putOntoBattlefield(1, game, source, eu.getId());
                if (n % 3 == 0) {
                    new RenaToken().putOntoBattlefield(1, game, source, eu.getId());
                    game.informPlayers("Papai Noel: Ho ho ho! As renas estão prontas!");
                }
            }
            return true;
        }
    }

    /** Dano de comandante contra o Papai Noel/Krampus só derruba em 40 (não 21): o que passa de 20 fica guardado
     *  à parte ("natal:cmdExtra:" + comandante) e o contador do XMage fica em 20 até a soma chegar a 40. */
    static final int CMD_LIMITE = 40;
    static void limitarCmd(Game game) {
        if (game.isSimulation()) return;
        for (Player p : game.getPlayers().values()) {
            if (!ehNoel(p) || !p.isInGame()) continue;
            for (UUID o : game.getOpponents(p.getId())) {
                Player op = game.getPlayer(o); if (op == null) continue;
                for (UUID cid : op.getCommandersIds()) {
                    mage.watchers.common.CommanderInfoWatcher w = game.getState().getWatcher(mage.watchers.common.CommanderInfoWatcher.class, cid);
                    Integer dmg = w == null ? null : w.getDamageToPlayer().get(p.getId());
                    if (dmg == null || dmg <= 20) continue;
                    String k = "natal:cmdExtra:" + cid;
                    Integer ex = (Integer) game.getState().getValue(k);
                    int extra = (ex == null ? 0 : ex) + dmg - 20, total = 20 + extra;
                    if (total >= CMD_LIMITE) { w.getDamageToPlayer().put(p.getId(), total); game.getState().setValue(k, 0); continue; }   // chegou a 40: vale a regra normal
                    game.getState().setValue(k, extra);
                    w.getDamageToPlayer().put(p.getId(), 20);
                    mage.MageObject c = game.getObject(cid);
                    game.informPlayers("Dano de comandante: " + (c == null ? "o comandante" : c.getName()) + " já causou " + total + " de " + CMD_LIMITE + " em " + (fase2(game) ? "Krampus" : "Papai Noel") + " (nesta luta são " + CMD_LIMITE + ", não 21).");
                }
            }
        }
    }

    /** Chamado antes das ações baseadas em estado: vida do Papai Noel em 15 ou menos (mesmo abaixo de 0) desperta o Krampus. */
    static void talvezDespertar(Game game) {
        if (fase2(game) || game.isSimulation()) return;
        for (Player p : game.getPlayers().values()) {
            int teste = Integer.getInteger("mesa.natalTeste", 0);   // só para testes: desperta a partir desse turno, com qualquer vida
            if (!ehNoel(p) || !p.isInGame()) continue;
            // o Krampus desperta antes de qualquer derrota do Papai Noel: vida 15 ou menos, 21 de dano de um comandante ou 10 de veneno
            int maxCmd = 0;
            for (UUID o : game.getOpponents(p.getId())) {
                Player op = game.getPlayer(o); if (op == null) continue;
                for (UUID cid : op.getCommandersIds()) {
                    mage.watchers.common.CommanderInfoWatcher w = game.getState().getWatcher(mage.watchers.common.CommanderInfoWatcher.class, cid);
                    Integer dmg = w == null ? null : w.getDamageToPlayer().get(p.getId());
                    if (dmg != null) maxCmd = Math.max(maxCmd, dmg);
                }
            }
            int veneno = p.getCountersAsCopy().getCount(mage.counters.CounterType.POISON);
            boolean porVida = p.getLife() <= 15, porCmd = maxCmd >= 21, porVeneno = veneno >= 10;
            if (!porVida && !porCmd && !porVeneno && !(teste > 0 && game.getTurnNum() >= teste)) continue;
            Ability fonte = null;
            for (CommandObject co : game.getState().getCommand())
                if (co instanceof NatalEmblema && co.getControllerId().equals(p.getId()) && !co.getAbilities().isEmpty()) fonte = co.getAbilities().get(0);
            if (fonte == null) return;
            game.getState().setValue(K_FASE, Boolean.TRUE);
            p.setLife(45, game, fonte);
            // a fase 2 começa do zero: dano de comandante e veneno contra ele zeram
            for (UUID o : game.getOpponents(p.getId())) {
                Player op = game.getPlayer(o); if (op == null) continue;
                for (UUID cid : op.getCommandersIds()) {
                    mage.watchers.common.CommanderInfoWatcher w = game.getState().getWatcher(mage.watchers.common.CommanderInfoWatcher.class, cid);
                    if (w != null && w.getDamageToPlayer().containsKey(p.getId())) w.getDamageToPlayer().put(p.getId(), 0);
                    game.getState().setValue("natal:cmdExtra:" + cid, 0);
                }
            }
            if (veneno > 0) p.loseAllCounters(mage.counters.CounterType.POISON.getName(), fonte, game);
            if (porCmd) game.informPlayers("Krampus: um golpe de comandante? Isso só acordou a fera!");
            if (porVeneno) game.informPlayers("Krampus: veneno? Eu sou feito de veneno!");
            game.getState().setValue(K_VIDA, 45);
            game.informPlayers("Krampus desperta: o Papai Noel era só um disfarce! Vida de volta para 45.");
            new DiabreteToken().putOntoBattlefield(3, game, fonte, p.getId());
            game.informPlayers("Krampus: meus Diabretes chegaram para a festa.");
            // o comandante (agora Krampus, o Verdadeiro) entra no campo na hora, de onde estiver
            for (UUID cid : p.getCommandersIds()) {
                mage.cards.Card c = game.getCard(cid);
                Zone z = game.getState().getZone(cid);
                if (c == null || z == Zone.BATTLEFIELD) continue;
                if (z == Zone.COMMAND || z == Zone.GRAVEYARD || z == Zone.EXILED || z == Zone.HAND || z == Zone.LIBRARY) {
                    if (p.moveCards(c, Zone.BATTLEFIELD, fonte, game)) game.informPlayers("Krampus, o Verdadeiro, entra em campo!");
                }
            }
            MageObject origem = null;
            for (UUID id : p.getCommandersIds()) { origem = game.getCard(id); if (origem != null) break; }
            if (origem != null) for (UUID o : game.getOpponents(p.getId())) game.addEmblem(new ElfosEmblema(), origem, o);
            game.informPlayers("Elfos da Resistência: os elfos verdadeiros do Papai Noel se revoltaram e vão ajudar quem lutar contra o Krampus.");
            for (UUID o : game.getOpponents(p.getId())) {
                Player op = game.getPlayer(o);
                if (op == null) continue;
                int comidos = docesComidos(game, o);   // os doces que ele já comeu estavam envenenados
                if (comidos > 0) {
                    op.damage(comidos, p.getId(), fonte, game);
                    game.informPlayers("Krampus: os doces que " + op.getLogName() + " comeu estavam envenenados! (" + comidos + " de dano)");
                }
                int presentes = 0, carvoes = 0;
                List<Permanent> dele = new ArrayList<>(game.getBattlefield().getAllActivePermanents(o));
                for (Permanent x : dele) {
                    if (x.hasSubtype(SubType.FOOD, game) || x.hasSubtype(SubType.TREASURE, game) || "Caixa Misteriosa".equals(x.getName())) { if (x.sacrifice(fonte, game)) presentes++; }
                    else if ("Carvão".equals(x.getName())) { if (x.moveToExile(null, "", fonte, game)) carvoes++; }
                }
                if (presentes > 0) {
                    op.damage(presentes, p.getId(), fonte, game);
                    game.informPlayers("Krampus: os presentes de " + op.getLogName() + " eram armadilhas (" + presentes + " de dano).");
                }
                if (carvoes > 0) {
                    new DiabreteToken().putOntoBattlefield(carvoes, game, fonte, p.getId());
                    game.informPlayers("Krampus: o carvão de " + op.getLogName() + " virou " + carvoes + (carvoes == 1 ? " Diabrete." : " Diabretes."));
                }
            }
        }
    }

    // ---------------- Elfos da Resistência (fase 2, para os jogadores) ----------------
    public static class ElfosEmblema extends Emblem {
        public ElfosEmblema() {
            super("Natal: Elfos da Resistência");
            this.getAbilities().add(new mage.abilities.common.LimitedTimesPerTurnActivatedAbility(Zone.COMMAND, new ChamarElfo(), new mage.abilities.costs.mana.GenericManaCost(3)));
        }
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }
        private ElfosEmblema(final ElfosEmblema e) { super(e); }
        @Override public ElfosEmblema copy() { return new ElfosEmblema(this); }
    }

    /** Um elfo aleatório ajuda: Ladrão (resgata do saco), Curandeiro (4 de vida e tira um Carvão), Arqueiro (3 de dano numa criatura do Krampus), Mensageiro (compra 2). */
    public static class ChamarElfo extends OneShotEffect {
        public ChamarElfo() { super(Outcome.Benefit); staticText = "um elfo da resistência aleatório vem ajudar: Ladrão (resgata uma carta do Saco do Krampus), Curandeiro (você ganha 4 de vida e um Carvão seu some), Arqueiro (3 de dano numa criatura do Krampus) ou Mensageiro (você compra duas cartas). Uma vez por turno"; }
        private ChamarElfo(final ChamarElfo e) { super(e); }
        @Override public ChamarElfo copy() { return new ChamarElfo(this); }
        @Override
        public boolean apply(Game game, Ability source) {
            Player eu = game.getPlayer(source.getControllerId());
            if (eu == null) return false;
            Player noel = null;
            for (Player p : game.getPlayers().values()) if (ehNoel(p) && p.isInGame()) noel = p;
            List<Integer> ops = new ArrayList<>();
            if (!saco(game, eu.getId()).isEmpty()) ops.add(0);
            ops.add(1); ops.add(3);
            if (noel != null) for (Permanent x : game.getBattlefield().getAllActivePermanents(noel.getId())) if (x.isCreature(game)) { ops.add(2); break; }
            int e = ops.get(mage.util.RandomUtil.nextInt(ops.size()));
            String nm = eu.getName();
            switch (e) {
                case 0: {
                    String c = soltarDoSaco(game, eu, source);
                    game.informPlayers("Elfos da Resistência: o Elfo Ladrão entrou no saco e trouxe " + (c == null ? "nada" : c) + " de volta para " + nm + ".");
                    break;
                }
                case 1: {
                    eu.gainLife(4, game, source);
                    Permanent carvao = null;
                    for (Permanent x : game.getBattlefield().getAllActivePermanents(eu.getId())) if ("Carvão".equals(x.getName())) { carvao = x; break; }
                    if (carvao != null) carvao.moveToExile(null, "", source, game);
                    game.informPlayers("Elfos da Resistência: o Elfo Curandeiro cuidou de " + nm + " (+4 de vida" + (carvao != null ? " e um Carvão a menos" : "") + ").");
                    break;
                }
                case 2: {
                    mage.filter.common.FilterCreaturePermanent f = new mage.filter.common.FilterCreaturePermanent("criatura do Krampus");
                    f.add(new mage.filter.predicate.permanent.ControllerIdPredicate(noel.getId()));
                    mage.target.TargetPermanent t = new mage.target.TargetPermanent(1, 1, f, true);
                    Permanent alvo = null;
                    if (t.canChoose(eu.getId(), source, game) && eu.choose(Outcome.Damage, t, source, game)) alvo = game.getPermanent(t.getFirstTarget());
                    if (alvo != null) {
                        alvo.damage(3, source.getSourceId(), source, game);
                        game.informPlayers("Elfos da Resistência: o Elfo Arqueiro acertou " + alvo.getName() + " (3 de dano).");
                    }
                    break;
                }
                default:
                    eu.drawCards(2, source, game);
                    game.informPlayers("Elfos da Resistência: o Elfo Mensageiro trouxe duas cartas para " + nm + ".");
            }
            return true;
        }
    }

    // ---------------- fichas ----------------
    public static class CarvaoToken extends TokenImpl {
        public CarvaoToken() {
            super("Carvão", "ficha de encantamento Carvão com \"No começo da sua manutenção, Carvão causa 1 de dano a você.\"");
            cardType.add(CardType.ENCHANTMENT);
            addAbility(new BeginningOfUpkeepTriggeredAbility(new DamageControllerEffect(1), false));
        }
        private CarvaoToken(final CarvaoToken t) { super(t); }
        @Override public CarvaoToken copy() { return new CarvaoToken(this); }
    }

    /** Caixa misteriosa: {1}, vire, sacrifique: metade das vezes é um presente de verdade (compre 2 cartas), metade é um Diabrete 2/1 do Papai Noel. */
    public static class CaixaToken extends TokenImpl {
        public CaixaToken() {
            super("Caixa Misteriosa", "ficha de artefato Caixa Misteriosa com \"{1}, {T}, sacrifique: abra a caixa.\"");
            cardType.add(CardType.ARTIFACT);
            mage.abilities.common.SimpleActivatedAbility a = new mage.abilities.common.SimpleActivatedAbility(Zone.BATTLEFIELD, new AbrirCaixa(), new mage.abilities.costs.mana.GenericManaCost(1));
            a.addCost(new mage.abilities.costs.common.TapSourceCost());
            a.addCost(new mage.abilities.costs.common.SacrificeSourceCost());
            addAbility(a);
        }
        private CaixaToken(final CaixaToken t) { super(t); }
        @Override public CaixaToken copy() { return new CaixaToken(this); }
    }

    public static class AbrirCaixa extends OneShotEffect {
        public AbrirCaixa() { super(Outcome.Benefit); staticText = "abra a caixa: metade das vezes você compra duas cartas; na outra metade, sai um Diabrete 2/1 com ímpeto para o Papai Noel"; }
        private AbrirCaixa(final AbrirCaixa e) { super(e); }
        @Override public AbrirCaixa copy() { return new AbrirCaixa(this); }
        @Override
        public boolean apply(Game game, Ability source) {
            Player eu = game.getPlayer(source.getControllerId());
            if (eu == null) return false;
            Player noel = null;
            for (Player p : game.getPlayers().values()) if (ehNoel(p) && p.isInGame()) noel = p;
            if (noel == null || mage.util.RandomUtil.nextBoolean()) {
                eu.drawCards(2, source, game);
                game.informPlayers("Caixa misteriosa: era um presente de verdade! " + eu.getLogName() + " compra duas cartas.");
            } else {
                new DiabreteToken().putOntoBattlefield(1, game, source, noel.getId());
                game.informPlayers("Caixa misteriosa: era uma armadilha! Um Diabrete pulou da caixa.");
            }
            return true;
        }
    }

    public static class RenaToken extends TokenImpl {
        public RenaToken() {
            super("Rena", "ficha de criatura Rena verde 2/2 com voar");
            cardType.add(CardType.CREATURE); subtype.add(SubType.ELK); color.setGreen(true);
            power = new MageInt(2); toughness = new MageInt(2);
            addAbility(FlyingAbility.getInstance());
        }
        private RenaToken(final RenaToken t) { super(t); }
        @Override public RenaToken copy() { return new RenaToken(this); }
    }

    public static class DiabreteToken extends TokenImpl {
        public DiabreteToken() {
            super("Diabrete", "ficha de criatura Diabrete preta 2/1 com ímpeto");
            cardType.add(CardType.CREATURE); subtype.add(SubType.DEVIL); color.setBlack(true);
            power = new MageInt(2); toughness = new MageInt(1);
            addAbility(HasteAbility.getInstance());
        }
        private DiabreteToken(final DiabreteToken t) { super(t); }
        @Override public DiabreteToken copy() { return new DiabreteToken(this); }
    }
}
