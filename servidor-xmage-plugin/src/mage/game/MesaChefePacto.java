package mage.game;

import mage.MageObject;
import mage.abilities.Ability;
import mage.abilities.TriggeredAbilityImpl;
import mage.abilities.effects.OneShotEffect;
import mage.cards.Card;
import mage.constants.Outcome;
import mage.constants.Zone;
import mage.counters.CounterType;
import mage.filter.StaticFilters;
import mage.game.command.Emblem;
import mage.game.events.GameEvent;
import mage.game.permanent.Permanent;
import mage.game.permanent.token.DemonFlyingToken;
import mage.game.permanent.token.TreasureToken;
import mage.game.permanent.token.ZombieToken;
import mage.players.Player;
import mage.util.RandomUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Campanha, mundo 2, batalha 9: O Pacto. No começo do turno do jogador, o Abismo oferece dois presentes: ele fica com um e o outro vai para o chefe.
 * Os presentes crescem com os pactos (1 a 3, 4 a 6, 7 em diante) e nunca repetem os da oferta anterior. O chefe não decide nada: recebe a sobra.
 * Só nos testes: -Dmesa.pacto.oferta=cartas,demonio fixa a oferta.
 */
public final class MesaChefePacto {
    private MesaChefePacto() { }

    public static boolean ehPacto(Player p) { return p != null && p.getName() != null && p.getName().contains("O Pacto"); }

    /** cada presente: quanto ele dá no nível 0, 1 e 2 */
    enum Presente {
        cartas(2, 3, 4), demonio(3, 5, 7), vida(6, 10, 15), tesouros(2, 3, 5), caca(1, 1, 2), volta(1, 1, 2), marcas(1, 2, 3), dreno(4, 7, 10), horda(2, 3, 5), descarte(1, 2, 3);
        final int[] n;
        Presente(int... n) { this.n = n; }

        String nome(int q) {
            switch (this) {
                case cartas: return q + " cartas";
                case demonio: return "um demônio " + q + "/" + q + " voador";
                case vida: return q + " de vida";
                case tesouros: return q + " Tesouros";
                case caca: return q == 1 ? "a caça (destrói a criatura mais forte do outro)" : "a caça (destrói as " + q + " criaturas mais fortes do outro)";
                case volta: return q == 1 ? "a volta (a criatura mais forte do próprio cemitério)" : "a volta (as " + q + " criaturas mais fortes do próprio cemitério)";
                case marcas: return "a coroa (+" + q + "/+" + q + " em todas as próprias criaturas)";
                case dreno: return "o cálice (tira " + q + " de vida do outro)";
                case horda: return q + " zumbis 2/2";
                default: return q == 1 ? "o esquecimento (o outro descarta uma carta)" : "o esquecimento (o outro descarta " + q + " cartas)";
            }
        }
        /** só entra na oferta o que serve para pelo menos um dos dois */
        boolean serve(Player a, Player b, int pacto, Game game) {
            switch (this) {
                case caca: return pacto >= 2 && !criaturas(a, game).isEmpty() | !criaturas(b, game).isEmpty();
                case marcas: return !criaturas(a, game).isEmpty() | !criaturas(b, game).isEmpty();
                case volta: return pacto >= 3 && !mortas(a, game).isEmpty() | !mortas(b, game).isEmpty();
                case descarte: return !a.getHand().isEmpty() | !b.getHand().isEmpty();
                default: return true;
            }
        }
        void da(Player quem, Player outro, int q, Ability source, Game game) {
            switch (this) {
                case cartas: quem.drawCards(q, source, game); break;
                case demonio: new DemonFlyingToken(q).putOntoBattlefield(1, game, source, quem.getId()); break;
                case vida: quem.gainLife(q, game, source); break;
                case tesouros: new TreasureToken().putOntoBattlefield(q, game, source, quem.getId()); break;
                case horda: new ZombieToken().putOntoBattlefield(q, game, source, quem.getId()); break;
                case dreno: outro.loseLife(q, game, source, false); break;
                case descarte: outro.discard(q, false, false, source, game); break;
                case marcas: for (Permanent p : criaturas(quem, game)) p.addCounters(CounterType.P1P1.createInstance(q), quem.getId(), source, game); break;
                case caca: { List<Permanent> l = criaturas(outro, game); for (Permanent p : l.subList(0, Math.min(q, l.size()))) p.destroy(source, game, false); break; }
                case volta: { List<Card> l = mortas(quem, game); for (Card c : l.subList(0, Math.min(q, l.size()))) quem.moveCards(c, Zone.BATTLEFIELD, source, game); break; }
            }
        }
    }
    /** da mais forte para a mais fraca (poder, depois resistência); a tela (web/pacto.js) usa a mesma ordem para dizer quem seria */
    static List<Permanent> criaturas(Player p, Game game) {
        List<Permanent> l = new ArrayList<>(game.getBattlefield().getAllActivePermanents(StaticFilters.FILTER_PERMANENT_CREATURE, p.getId(), game));
        l.sort(Comparator.comparingInt((Permanent x) -> -x.getPower().getValue()).thenComparingInt(x -> -x.getToughness().getValue())); return l;
    }
    static List<Card> mortas(Player p, Game game) {
        List<Card> l = new ArrayList<>(p.getGraveyard().getCards(StaticFilters.FILTER_CARD_CREATURE, game));
        l.sort(Comparator.comparingInt((Card x) -> -x.getPower().getValue()).thenComparingInt(x -> -x.getToughness().getValue())); return l;
    }

    // ---------------- emblema ----------------
    public static class PactoEmblema extends Emblem {
        public PactoEmblema() { super("Emblema do Chefe: O Pacto"); getAbilities().add(new Momento()); }
        /** O XMage procura a imagem do emblema na lista oficial de fichas; este é nosso, então usa a imagem da carta de origem. */
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }
        private PactoEmblema(final PactoEmblema e) { super(e); }
        @Override public PactoEmblema copy() { return new PactoEmblema(this); }
    }

    public static class Momento extends TriggeredAbilityImpl {
        Momento() { super(Zone.COMMAND, new Oferta(), false); this.usesStack = false; }
        private Momento(final Momento a) { super(a); }
        @Override public Momento copy() { return new Momento(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.UPKEEP_STEP_PRE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) { return !game.isSimulation() && !game.getActivePlayerId().equals(getControllerId()); }
        @Override public String getRule() { return "No começo do turno do jogador, o Abismo oferece dois presentes. O jogador fica com um, e o outro vai para o chefe."; }
    }

    static class Oferta extends OneShotEffect {
        Oferta() { super(Outcome.Benefit); staticText = "o Abismo oferece dois presentes"; }
        private Oferta(final Oferta e) { super(e); }
        @Override public Oferta copy() { return new Oferta(this); }

        @Override
        public boolean apply(Game game, Ability source) {
            Player chefe = game.getPlayer(source.getControllerId()), eu = game.getPlayer(game.getActivePlayerId());
            if (chefe == null || eu == null || !eu.isInGame() || !chefe.isInGame()) return false;
            Integer antes = (Integer) game.getState().getValue("pacto:n"); int n = (antes == null ? 0 : antes) + 1, nivel = Math.min(2, (n - 1) / 3);
            Presente[] o = sorteia(eu, chefe, n, game);
            game.getState().setValue("pacto:n", n); game.getState().setValue("pacto:ult", o[0].name() + "," + o[1].name());
            int qa = o[0].n[nivel], qb = o[1].n[nivel];
            // os códigos entre colchetes são lidos por web/pacto.js
            boolean a = eu.chooseUse(Outcome.Benefit, "O Pacto " + n + ": [" + o[0] + " " + qa + "] " + o[0].nome(qa) + " ou [" + o[1] + " " + qb + "] " + o[1].nome(qb) + "? O outro vai para o chefe.",
                    null, maiuscula(o[0].nome(qa)), maiuscula(o[1].nome(qb)), source, game);
            Presente meu = a ? o[0] : o[1], dele = a ? o[1] : o[0]; int qm = a ? qa : qb, qd = a ? qb : qa;
            game.informPlayers("O Pacto: " + eu.getName() + " fica com " + meu.nome(qm) + ".");
            game.informPlayers("O Pacto: o chefe fica com " + dele.nome(qd) + ".");
            // a caça vem primeiro: a criatura que nasce no mesmo pacto não morre ao nascer
            if (dele == Presente.caca) { dele.da(chefe, eu, qd, source, game); meu.da(eu, chefe, qm, source, game); }
            else { meu.da(eu, chefe, qm, source, game); dele.da(chefe, eu, qd, source, game); }
            return true;
        }
    }
    private static String maiuscula(String s) { return s.substring(0, 1).toUpperCase() + s.substring(1); }

    static Presente[] sorteia(Player eu, Player chefe, int n, Game game) {
        String fixa = System.getProperty("mesa.pacto.oferta");
        if (fixa != null) { String[] f = fixa.split(","); return new Presente[]{Presente.valueOf(f[0]), Presente.valueOf(f[1])}; }
        String ult = (String) game.getState().getValue("pacto:ult"); List<String> fora = ult == null ? new ArrayList<>() : Arrays.asList(ult.split(","));
        List<Presente> l = new ArrayList<>();
        for (Presente p : Presente.values()) if (!fora.contains(p.name()) && p.serve(eu, chefe, n, game)) l.add(p);
        Presente a = l.remove(RandomUtil.nextInt(l.size()));
        if (a == Presente.caca) l.remove(Presente.volta); else if (a == Presente.volta) l.remove(Presente.caca);   // juntas, a morta de agora voltaria na hora
        Presente b = l.remove(RandomUtil.nextInt(l.size()));
        return new Presente[]{a, b};
    }
}
