package mage.game;

import mage.MageObject;
import mage.abilities.Ability;
import mage.abilities.TriggeredAbilityImpl;
import mage.abilities.common.SimpleStaticAbility;
import mage.abilities.effects.ContinuousRuleModifyingEffectImpl;
import mage.abilities.effects.OneShotEffect;
import mage.abilities.effects.common.continuous.MaximumHandSizeControllerEffect;
import mage.cards.Card;
import mage.cards.Cards;
import mage.cards.CardsImpl;
import mage.constants.Duration;
import mage.constants.Outcome;
import mage.constants.Zone;
import mage.game.command.Emblem;
import mage.game.events.GameEvent;
import mage.game.permanent.Permanent;
import mage.players.Player;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Campanha, mundo 2, batalha 3: A Balança. A luta acontece numa pedra que flutua, e a mesa pende para o lado com mais poder em criaturas.
 * É um jogo de arriscar, como o 21. No fim do turno de cada jogador, pelo poder que as criaturas dele somam a mais que as do outro lado:
 *  - de PREMIO até LIMITE - 1: ele compra uma carta;
 *  - LIMITE ou mais: a mesa vira e todas as criaturas dele voltam para a mão dos donos (naquele turno ele não descarta pelo limite da mão).
 * O bot não enxerga uma regra que só pesa no fim do turno. Em vez de mexer na IA, o emblema dele proíbe as jogadas que fariam a mesa dele
 * virar (ver Cautela): o XMage tira essas mágicas da lista de jogadas possíveis, também quando a IA simula.
 */
public final class MesaChefeBalanca {
    private MesaChefeBalanca() { }

    static final int PREMIO = Integer.getInteger("mesa.balanca.premio", 5), LIMITE = Integer.getInteger("mesa.balanca.limite", 10);
    // só para comparar nos testes: o chefe sem a lição, ou os dois bots com ela
    static final boolean CAUTELA = !Boolean.getBoolean("mesa.balanca.semCautela"), CAUTELA_DOS_DOIS = Boolean.getBoolean("mesa.balanca.cautelaDosDois");

    /** sem o "ç": o nome passa pelo servidor e nem sempre volta com o acento certo */
    public static boolean ehBalanca(Player p) { return p != null && p.getName() != null && p.getName().contains("Balan"); }

    // ---------------- o peso ----------------
    static int peso(Game game, UUID jogador) {
        int n = 0;
        for (Permanent p : game.getBattlefield().getAllActivePermanents(jogador)) if (p.isCreature(game)) n += Math.max(0, p.getPower().getValue());
        return n;
    }
    /** quanto o lado dele pesa a mais que o lado mais pesado dos outros (negativo = está leve) */
    static int diferenca(Game game, UUID jogador) {
        int outro = 0;
        for (Player o : game.getPlayers().values()) if (!o.getId().equals(jogador) && o.isInGame()) outro = Math.max(outro, peso(game, o.getId()));
        return peso(game, jogador) - outro;
    }

    // ---------------- emblema ----------------
    public static class BalancaEmblema extends Emblem {
        public BalancaEmblema() {
            super("Emblema do Chefe: A Balança");
            this.getAbilities().add(new FimDoTurno(false));
            this.getAbilities().add(new FimDoTurno(true));
            if (CAUTELA) this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new Cautela()));
        }

        /** O XMage procura a imagem do emblema na lista oficial de fichas; este é nosso, então usa a imagem da carta de origem. */
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }

        private BalancaEmblema(final BalancaEmblema e) { super(e); }
        @Override public BalancaEmblema copy() { return new BalancaEmblema(this); }
    }

    /** Vai para a pilha: ainda dá para responder (sacrificar uma criatura para não virar, ou aliviar o outro lado para que ele vire). */
    public static class FimDoTurno extends TriggeredAbilityImpl {
        private final boolean vira;
        public FimDoTurno(boolean vira) { super(Zone.COMMAND, vira ? new Virada() : new Premio(), false); this.vira = vira; }
        private FimDoTurno(final FimDoTurno a) { super(a); this.vira = a.vira; }
        @Override public FimDoTurno copy() { return new FimDoTurno(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.END_TURN_STEP_PRE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) {
            int d = diferenca(game, game.getActivePlayerId());
            return vira ? d >= LIMITE : d >= PREMIO && d < LIMITE;
        }
        // a tela lê os dois números daqui (web/balanca.js)
        @Override public String getRule() {
            return vira ? "No fim do turno de cada jogador, com " + LIMITE + " ou mais de poder acima do outro lado, a mesa vira: todas as criaturas dele voltam para a mão dos donos."
                    : "No fim do turno de cada jogador, com " + PREMIO + " a " + (LIMITE - 1) + " de poder acima do outro lado, ele compra uma carta.";
        }
    }

    /** as mensagens são lidas pela tela: "compra uma carta: X", "a mesa vira: X" */
    static class Premio extends OneShotEffect {
        Premio() { super(Outcome.DrawCard); staticText = "quem pesa mais, sem exagerar, compra uma carta"; }
        private Premio(final Premio e) { super(e); }
        @Override public Premio copy() { return new Premio(this); }
        @Override
        public boolean apply(Game game, Ability source) {
            Player eu = game.getPlayer(game.getActivePlayerId());
            int d = eu == null ? 0 : diferenca(game, eu.getId());
            if (eu == null || d < PREMIO) { game.informPlayers("A Balança: a mesa voltou ao nível, sem carta."); return false; }
            game.informPlayers("A Balança: compra uma carta: " + eu.getLogName() + ", com " + d + " a mais.");
            conta(game, "premios", eu);
            return eu.drawCards(1, source, game) > 0;
        }
    }

    static class Virada extends OneShotEffect {
        Virada() { super(Outcome.ReturnToHand); staticText = "a mesa vira e todas as criaturas do lado pesado voltam para a mão dos donos"; }
        private Virada(final Virada e) { super(e); }
        @Override public Virada copy() { return new Virada(this); }

        @Override
        public boolean apply(Game game, Ability source) {
            Player eu = game.getPlayer(game.getActivePlayerId());
            if (eu == null) return false;
            int d = diferenca(game, eu.getId());
            if (d < LIMITE) { game.informPlayers("A Balança: a mesa se segurou por pouco."); return false; }
            Cards caem = new CardsImpl();
            for (Permanent p : game.getBattlefield().getAllActivePermanents(eu.getId())) if (p.isCreature(game)) caem.add(p.getId());
            game.informPlayers("A Balança: a mesa vira: " + eu.getLogName() + ", com " + d + " a mais. " + (caem.size() == 1 ? "A criatura dele cai." : "As " + caem.size() + " criaturas dele caem."));
            conta(game, "viradas", eu);
            // as cartas voltam no fim do turno: sem isto, quem virou ainda descartaria até ficar com sete
            Ability dele = source.copy(); dele.setControllerId(eu.getId());
            game.addEffect(new MaximumHandSizeControllerEffect(Integer.MAX_VALUE, Duration.EndOfTurn, MaximumHandSizeControllerEffect.HandSizeModification.SET), dele);
            return eu.moveCards(caem, Zone.HAND, source, game);
        }
    }
    private static void conta(Game game, String k, Player p) {   // para a bancada de bots
        if (game.isSimulation()) return;
        k = "balanca:" + k + ":" + p.getId();
        Integer n = (Integer) game.getState().getValue(k); game.getState().setValue(k, n == null ? 1 : n + 1);
        if (n == null) game.getState().setValue(k + ":1", game.getTurnNum());
    }

    /**
     * O que o bot aprende: no turno dele, não conjura o que faria a própria mesa virar. Conta o poder da criatura e, se a carta também tira uma
     * criatura do outro lado, o poder da maior de lá (aliviar o outro lado pesa no dele). Só vale para o bot dono do emblema.
     */
    static class Cautela extends ContinuousRuleModifyingEffectImpl {
        private static final Pattern TIRA = Pattern.compile("(destroy|exile|return) (up to one )?(other |another )?target (non\\w+,? )*(creature|permanent)|sacrifices? a creature|-1/-1 counters? on|gets? -\\d+/-\\d+");
        private static final Pattern TRAZ = Pattern.compile("library for .*creature card.*onto the battlefield");
        private static final Pattern ROUBA = Pattern.compile("gain control of target (non\\w+,? )*(creature|permanent)");   // sai de lá e entra aqui: pesa duas vezes
        Cautela() { super(Duration.WhileOnBattlefield, Outcome.Detriment, false, false); staticText = ""; }
        private Cautela(final Cautela e) { super(e); }
        @Override public Cautela copy() { return new Cautela(this); }
        @Override public boolean checksEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.CAST_SPELL; }

        @Override
        public boolean applies(GameEvent event, Ability source, Game game) {
            UUID eu = event.getPlayerId();
            if (eu == null || !eu.equals(game.getActivePlayerId()) || !CAUTELA_DOS_DOIS && !eu.equals(source.getControllerId())) return false;
            Player p = game.getPlayer(eu);
            Card c = game.getCard(event.getSourceId());
            if (p == null || p.isHuman() || c == null) return false;
            int pesa = c.isCreature(game) ? Math.max(0, c.getPower().getValue()) : 0;
            String texto = String.join(" ", c.getRules(game)).toLowerCase(java.util.Locale.ENGLISH);
            if (TRAZ.matcher(texto).find()) pesa += 3;   // busca outra criatura no grimório e já põe na mesa
            boolean rouba = ROUBA.matcher(texto).find();
            if (rouba || TIRA.matcher(texto).find()) {
                int maior = 0;
                for (Player o : game.getPlayers().values()) if (!o.getId().equals(eu))
                    for (Permanent x : game.getBattlefield().getAllActivePermanents(o.getId())) if (x.isCreature(game)) maior = Math.max(maior, x.getPower().getValue());
                pesa += rouba ? 2 * maior : maior;
            }
            return pesa > 0 && diferenca(game, eu) + pesa >= LIMITE;
        }
    }
}
