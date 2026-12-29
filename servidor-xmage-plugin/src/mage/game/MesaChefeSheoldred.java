package mage.game;

import mage.MageObject;
import mage.abilities.Ability;
import mage.abilities.TriggeredAbilityImpl;
import mage.abilities.common.SimpleStaticAbility;
import mage.abilities.effects.ContinuousRuleModifyingEffectImpl;
import mage.abilities.effects.OneShotEffect;
import mage.abilities.effects.ReplacementEffectImpl;
import mage.abilities.effects.RestrictionEffect;
import mage.abilities.effects.common.InfoEffect;
import mage.cards.Card;
import mage.cards.Cards;
import mage.constants.CardType;
import mage.constants.Duration;
import mage.constants.Outcome;
import mage.constants.Zone;
import mage.counters.CounterType;
import mage.filter.StaticFilters;
import mage.filter.common.FilterCreaturePermanent;
import mage.filter.predicate.permanent.ControllerIdPredicate;
import mage.game.command.Emblem;
import mage.game.events.GameEvent;
import mage.game.events.ZoneChangeEvent;
import mage.game.permanent.Permanent;
import mage.game.permanent.PermanentToken;
import mage.game.permanent.token.TokenImpl;
import mage.players.Player;
import mage.target.TargetPermanent;
import mage.target.common.TargetSacrifice;

import java.util.UUID;

/**
 * Campanha, mundo 2, batalha 15: Sheoldred. Ela tem quatro Vozes na mesa (fichas de planeswalker, para dar para atacar). Enquanto uma viver, a Sheoldred
 * não perde vida, não perde a partida e não pode ser atacada. No começo de cada turno dela canta uma Voz, sempre na mesma ordem; a que já se calou
 * pula a vez. Só dano cala uma Voz, e o canto dela vira uma vez a favor do jogador. Quando cai a última, a comandante desce de graça para a mesa.
 * Tudo é automático: a IA de cartas só joga Magic normal.
 */
public final class MesaChefeSheoldred {
    private MesaChefeSheoldred() { }

    public static final int VIDA = Integer.getInteger("mesa.sheoldred.vida", 30), VIDA_VOZ = Integer.getInteger("mesa.sheoldred.voz", 15), DOR = 2;
    public static final String[] VOZES = {"Voz da Dor", "Voz do Sacrifício", "Voz dos Mortos", "Voz do Esquecimento"};
    private static final String[] CANTOS = {
            "Canto: até o próximo turno da Sheoldred, cada carta que você comprar tira 2 de vida sua. Se você calar: cada carta que você comprar até o fim do seu próximo turno te dá 2 de vida.",
            "Canto: você sacrifica uma criatura. Se você calar: escolha uma criatura da Sheoldred para ser sacrificada.",
            "Canto: a criatura mais forte de qualquer cemitério volta do lado da Sheoldred. Se você calar: ela volta do seu lado.",
            "Canto: você descarta uma carta. Se você calar: a Sheoldred descarta uma carta e você compra uma."};
    private static final String K_POSTAS = "sheoldred:postas", K_VEZ = "sheoldred:vez", K_DOR = "sheoldred:dor", K_GRACA = "sheoldred:graca", K_FURIA = "sheoldred:furia", K_TROCOS = "sheoldred:trocos";

    public static boolean ehSheoldred(Player p) { return p != null && p.getName() != null && p.getName().contains("Sheoldred"); }

    static int qual(MageObject o) { if (o instanceof PermanentToken) for (int i = 0; i < VOZES.length; i++) if (VOZES[i].equals(o.getName())) return i; return -1; }
    private static boolean viva(int i, UUID dona, Game game) { for (Permanent p : game.getBattlefield().getAllActivePermanents(dona)) if (qual(p) == i) return true; return false; }
    static int vivas(UUID dona, Game game) { int n = 0; for (Permanent p : game.getBattlefield().getAllActivePermanents(dona)) if (qual(p) >= 0) n++; return n; }
    private static Player jogador(UUID dona, Game game) { for (UUID id : game.getState().getPlayersInRange(dona, game)) if (!id.equals(dona)) return game.getPlayer(id); return null; }
    private static boolean marca(Game game, String k) { return game.getState().getValue(k) != null && !"nao".equals(game.getState().getValue(k)); }

    // ---------------- as Vozes ----------------
    public static class VozToken extends TokenImpl {
        public VozToken(int i) {
            super(VOZES[i], CANTOS[i]);
            cardType.add(CardType.PLANESWALKER); color.setBlack(true);
            setStartingLoyalty(VIDA_VOZ);
            addAbility(new SimpleStaticAbility(new InfoEffect(CANTOS[i])));
        }
        private VozToken(final VozToken t) { super(t); }
        @Override public VozToken copy() { return new VozToken(this); }
    }

    // ---------------- emblema ----------------
    public static class SheoldredEmblema extends Emblem {
        public SheoldredEmblema() {
            super("Emblema do Chefe: Sheoldred");
            getAbilities().add(new Momento(0)); getAbilities().add(new Momento(1)); getAbilities().add(new Calou()); getAbilities().add(new Comprou());
            getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new Protegida())); getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new SoDano()));
            getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new AtaqueAsVozes())); getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new AindaNaTorre()));
        }
        /** O XMage procura a imagem do emblema na lista oficial de fichas; este é nosso, então usa a imagem da carta de origem. */
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }
        private SheoldredEmblema(final SheoldredEmblema e) { super(e); }
        @Override public SheoldredEmblema copy() { return new SheoldredEmblema(this); }
    }

    /** 0: as Vozes entram na primeira manutenção da partida; 1: canta uma no começo de cada turno dela */
    public static class Momento extends TriggeredAbilityImpl {
        private final int m;
        Momento(int m) { super(Zone.COMMAND, m == 0 ? new Entram() : new Canta(), false); this.m = m; this.usesStack = false; }
        private Momento(final Momento a) { super(a); this.m = a.m; }
        @Override public Momento copy() { return new Momento(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.UPKEEP_STEP_PRE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) {
            return m == 0 ? !marca(game, K_POSTAS) : game.getActivePlayerId().equals(getControllerId()) && vivas(getControllerId(), game) > 0;
        }
        @Override public String getRule() { return m == 0 ? "A Sheoldred começa com quatro Vozes." : "No começo de cada turno da Sheoldred, canta uma Voz, sempre na mesma ordem. A que já se calou pula a vez."; }
    }
    static class Entram extends OneShotEffect {
        Entram() { super(Outcome.PutCreatureInPlay); staticText = "a Sheoldred começa com quatro Vozes"; }
        private Entram(final Entram e) { super(e); }
        @Override public Entram copy() { return new Entram(this); }
        @Override public boolean apply(Game game, Ability source) {
            game.getState().setValue(K_POSTAS, "sim");
            for (int i = 0; i < VOZES.length; i++) new VozToken(i).putOntoBattlefield(1, game, source, source.getControllerId());
            return true;
        }
    }

    static class Canta extends OneShotEffect {
        Canta() { super(Outcome.Benefit); staticText = "canta uma Voz"; }
        private Canta(final Canta e) { super(e); }
        @Override public Canta copy() { return new Canta(this); }
        @Override public boolean apply(Game game, Ability source) {
            Player ela = game.getPlayer(source.getControllerId()), eu = jogador(source.getControllerId(), game);
            if (ela == null || eu == null || !eu.isInGame()) return false;
            Integer v = (Integer) game.getState().getValue(K_VEZ); int i = v == null ? 0 : v;
            game.getState().setValue(K_VEZ, (i + 1) % VOZES.length); game.getState().setValue(K_DOR, "nao");
            if (!viva(i, ela.getId(), game)) { diz(game, "a " + VOZES[i] + " está calada: ninguém canta neste turno."); return true; }
            String c = "a " + VOZES[i] + " canta: ";
            switch (i) {
                case 0: game.getState().setValue(K_DOR, "sim"); diz(game, c + "cada carta que " + eu.getName() + " comprar tira " + DOR + " de vida."); break;
                case 1: {
                    if (game.getBattlefield().countAll(StaticFilters.FILTER_PERMANENT_CREATURE, eu.getId(), game) == 0) { diz(game, c + eu.getName() + " não tem criatura para sacrificar."); break; }
                    diz(game, c + eu.getName() + " sacrifica uma criatura.");
                    TargetSacrifice t = new TargetSacrifice(StaticFilters.FILTER_PERMANENT_CREATURE);
                    eu.choose(Outcome.Sacrifice, t, source, game);
                    Permanent p = game.getPermanent(t.getFirstTarget()); if (p != null) p.sacrifice(source, game);
                    break;
                }
                case 2: {
                    Card m = maisForte(game); if (m == null) { diz(game, c + "não há criatura em nenhum cemitério."); break; }
                    diz(game, c + m.getName() + " volta do lado de " + ela.getName() + "."); ela.moveCards(m, Zone.BATTLEFIELD, source, game); break;
                }
                default:
                    diz(game, c + eu.getName() + (eu.getHand().isEmpty() ? " não tem carta para descartar." : " descarta uma carta.")); eu.discard(1, false, false, source, game);
            }
            return true;
        }
    }
    static void diz(Game game, String s) { game.informPlayers("Sheoldred: " + s); }   // a tela (web/sheoldred.js) lê estas linhas
    /** a mais forte (poder impresso, depois resistência) entre os cemitérios de todos */
    static Card maisForte(Game game) {
        Card m = null;
        for (Player p : game.getPlayers().values()) for (Card c : p.getGraveyard().getCards(StaticFilters.FILTER_CARD_CREATURE, game)) {
            int d = m == null ? 1 : c.getPower().getValue() != m.getPower().getValue() ? c.getPower().getValue() - m.getPower().getValue() : c.getToughness().getValue() - m.getToughness().getValue();
            if (d > 0) m = c;
        }
        return m;
    }

    /** uma Voz se calou: o canto dela vira a favor do jogador; se era a última, a Sheoldred desce */
    public static class Calou extends TriggeredAbilityImpl {
        Calou() { super(Zone.COMMAND, new Troco(), false); this.usesStack = false; }
        private Calou(final Calou a) { super(a); }
        @Override public Calou copy() { return new Calou(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.ZONE_CHANGE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) {
            ZoneChangeEvent z = (ZoneChangeEvent) event; int i = z.getFromZone() == Zone.BATTLEFIELD ? qual(z.getTarget()) : -1;
            if (i < 0 || !z.getTarget().isControlledBy(getControllerId())) return false;   // uma cópia do lado do jogador não conta
            getEffects().setValue("voz", i); return true;
        }
        @Override public String getRule() { return "Quando uma Voz se cala, o canto dela vira a favor do jogador. Quando cai a última, a Sheoldred desce em pessoa para a mesa."; }
    }
    static class Troco extends OneShotEffect {
        Troco() { super(Outcome.Benefit); staticText = "o canto dela vira a favor do jogador"; }
        private Troco(final Troco e) { super(e); }
        @Override public Troco copy() { return new Troco(this); }
        @Override public boolean apply(Game game, Ability source) {
            Player ela = game.getPlayer(source.getControllerId()), eu = jogador(source.getControllerId(), game); Integer v = (Integer) getValue("voz");
            if (ela == null || eu == null || v == null) return false;
            int i = v; String c = "a " + VOZES[i] + " se calou: ";
            switch (i) {
                case 0:
                    game.getState().setValue(K_DOR, "nao"); game.getState().setValue(K_GRACA, game.getTurnNum() + (game.getActivePlayerId().equals(eu.getId()) ? 2 : 1));
                    diz(game, c + "cada carta que " + eu.getName() + " comprar até o fim do próximo turno dá " + DOR + " de vida."); break;
                case 1: {
                    FilterCreaturePermanent f = new FilterCreaturePermanent("criatura da Sheoldred para sacrificar"); f.add(new ControllerIdPredicate(ela.getId()));
                    if (game.getBattlefield().countAll(StaticFilters.FILTER_PERMANENT_CREATURE, ela.getId(), game) == 0) { diz(game, c + "ela não tem criatura para sacrificar."); break; }
                    diz(game, c + eu.getName() + " escolhe uma criatura dela para sacrificar.");
                    TargetPermanent t = new TargetPermanent(1, 1, f, true); eu.choose(Outcome.DestroyPermanent, t, source, game);
                    Permanent p = game.getPermanent(t.getFirstTarget()); if (p != null) p.sacrifice(source, game);
                    break;
                }
                case 2: {
                    Card m = maisForte(game); if (m == null) { diz(game, c + "não há criatura em nenhum cemitério."); break; }
                    diz(game, c + m.getName() + " volta do lado de " + eu.getName() + "."); eu.moveCards(m, Zone.BATTLEFIELD, source, game); break;
                }
                default:
                    diz(game, c + ela.getName() + " descarta uma carta e " + eu.getName() + " compra uma."); ela.discard(1, true, false, source, game); eu.drawCards(1, source, game);
            }
            // várias podem cair no mesmo combate: ela só desce depois do troco de todas, senão o do Sacrifício a mataria na chegada
            Integer ja = (Integer) game.getState().getValue(K_TROCOS); int feitos = (ja == null ? 0 : ja) | 1 << i; game.getState().setValue(K_TROCOS, feitos);
            if (feitos == (1 << VOZES.length) - 1 && vivas(ela.getId(), game) == 0 && !marca(game, K_FURIA)) {
                game.getState().setValue(K_FURIA, "sim"); game.getState().setValue(K_DOR, "nao");
                diz(game, "a última Voz se calou. Ela desce em pessoa para a mesa!");
                for (UUID id : ela.getCommandersIds()) { Card s = game.getCard(id); if (s != null && game.getState().getZone(id) != Zone.BATTLEFIELD) ela.moveCards(s, Zone.BATTLEFIELD, source, game); }
            }
            return true;
        }
    }

    public static class Comprou extends TriggeredAbilityImpl {
        Comprou() { super(Zone.COMMAND, new Doi(), false); this.usesStack = false; }
        private Comprou(final Comprou a) { super(a); }
        @Override public Comprou copy() { return new Comprou(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.DREW_CARD; }
        @Override public boolean checkTrigger(GameEvent event, Game game) { return !event.getPlayerId().equals(getControllerId()) && (marca(game, K_DOR) || graca(game)); }
        @Override public String getRule() { return "Enquanto o canto da Voz da Dor durar, cada carta comprada mexe na vida do jogador."; }
    }
    private static boolean graca(Game game) { Integer g = (Integer) game.getState().getValue(K_GRACA); return g != null && game.getTurnNum() <= g; }
    static class Doi extends OneShotEffect {
        Doi() { super(Outcome.LoseLife); staticText = "o jogador perde ou ganha 2 de vida"; }
        private Doi(final Doi e) { super(e); }
        @Override public Doi copy() { return new Doi(this); }
        @Override public boolean apply(Game game, Ability source) {
            Player eu = jogador(source.getControllerId(), game); if (eu == null) return false;
            if (marca(game, K_DOR)) eu.loseLife(DOR, game, source, false); else if (graca(game)) eu.gainLife(DOR, game, source);
            return true;
        }
    }

    // ---------------- enquanto uma Voz viver ----------------
    static class Protegida extends ReplacementEffectImpl {
        Protegida() { super(Duration.WhileOnBattlefield, Outcome.PreventDamage); staticText = "Enquanto uma Voz viver, a Sheoldred não perde vida nem a partida"; }
        private Protegida(final Protegida e) { super(e); }
        @Override public Protegida copy() { return new Protegida(this); }
        @Override public boolean checksEventType(GameEvent e, Game game) { return e.getType() == GameEvent.EventType.DAMAGE_PLAYER || e.getType() == GameEvent.EventType.LOSE_LIFE || e.getType() == GameEvent.EventType.LOSES; }
        @Override public boolean applies(GameEvent e, Ability source, Game game) {
            UUID alvo = e.getPlayerId() != null && e.getType() != GameEvent.EventType.DAMAGE_PLAYER ? e.getPlayerId() : e.getTargetId();
            return source.getControllerId().equals(alvo) && vivas(source.getControllerId(), game) > 0;
        }
        @Override public boolean replaceEvent(GameEvent e, Ability source, Game game) { return true; }
    }
    static class SoDano extends ReplacementEffectImpl {
        SoDano() { super(Duration.WhileOnBattlefield, Outcome.Benefit); staticText = "Só dano cala uma Voz"; }
        private SoDano(final SoDano e) { super(e); }
        @Override public SoDano copy() { return new SoDano(this); }
        @Override public boolean checksEventType(GameEvent e, Game game) { return e.getType() == GameEvent.EventType.ZONE_CHANGE || e.getType() == GameEvent.EventType.GAIN_CONTROL; }
        @Override public boolean applies(GameEvent e, Ability source, Game game) {
            Permanent p = game.getPermanent(e.getTargetId());
            return p != null && qual(p) >= 0 && p.getCounters(game).getCount(CounterType.LOYALTY) > 0 && (e.getType() == GameEvent.EventType.GAIN_CONTROL || ((ZoneChangeEvent) e).getFromZone() == Zone.BATTLEFIELD);
        }
        @Override public boolean replaceEvent(GameEvent e, Ability source, Game game) { return true; }
    }
    static class AtaqueAsVozes extends RestrictionEffect {
        AtaqueAsVozes() { super(Duration.WhileOnBattlefield); staticText = "Enquanto uma Voz viver, as criaturas só podem atacar as Vozes"; }
        private AtaqueAsVozes(final AtaqueAsVozes e) { super(e); }
        @Override public AtaqueAsVozes copy() { return new AtaqueAsVozes(this); }
        @Override public boolean applies(Permanent p, Ability source, Game game) { return !p.isControlledBy(source.getControllerId()) && vivas(source.getControllerId(), game) > 0; }
        @Override public boolean canAttack(Permanent atacante, UUID defensor, Ability source, Game game, boolean dialogos) { return defensor == null || !defensor.equals(source.getControllerId()); }
    }
    static class AindaNaTorre extends ContinuousRuleModifyingEffectImpl {
        AindaNaTorre() { super(Duration.WhileOnBattlefield, Outcome.Detriment); staticText = "A comandante da Sheoldred só entra na mesa quando a última Voz se calar"; }
        private AindaNaTorre(final AindaNaTorre e) { super(e); }
        @Override public AindaNaTorre copy() { return new AindaNaTorre(this); }
        @Override public boolean checksEventType(GameEvent e, Game game) { return e.getType() == GameEvent.EventType.CAST_SPELL; }
        @Override public boolean applies(GameEvent e, Ability source, Game game) {
            Player ela = game.getPlayer(source.getControllerId()); Card c = game.getCard(e.getSourceId());
            return ela != null && c != null && ela.getId().equals(e.getPlayerId()) && ela.getCommandersIds().contains(c.getMainCard().getId()) && vivas(ela.getId(), game) > 0;
        }
    }
}
