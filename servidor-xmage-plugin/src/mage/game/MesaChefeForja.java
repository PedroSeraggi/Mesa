package mage.game;

import mage.MageObject;
import mage.abilities.Ability;
import mage.abilities.TriggeredAbilityImpl;
import mage.abilities.effects.ContinuousEffect;
import mage.abilities.effects.OneShotEffect;
import mage.abilities.effects.common.continuous.AddCardTypeTargetEffect;
import mage.cards.Card;
import mage.constants.CardType;
import mage.constants.Duration;
import mage.constants.Outcome;
import mage.constants.Zone;
import mage.counters.CounterType;
import mage.game.command.Emblem;
import mage.game.events.GameEvent;
import mage.game.events.ZoneChangeEvent;
import mage.game.permanent.Permanent;
import mage.game.permanent.token.GolemXXToken;
import mage.game.permanent.token.Token;
import mage.players.Player;
import mage.target.targetpointer.FixedTarget;
import mage.util.RandomUtil;

import java.util.UUID;

/**
 * Campanha, mundo 2, batalha 6: A Forja. É um leilão às escuras, como no pôquer. No começo de cada turno do jogador (a partir do segundo dele),
 * a criatura mais forte que morreu desde o último leilão vai para a bigorna; se nenhuma morreu, a forja põe um golem 2/2 lá.
 * Os dois apostam vida em segredo. Quem aposta mais paga e fica com ela, em metal (também artefato) e com dois marcadores +1/+1; o outro não paga
 * nada. No empate, leva o jogador. O fogo mostra o quanto o chefe quer a criatura, mas uma em cada quatro vezes ele mente.
 * A aposta do chefe é uma conta daqui (ver aposta), que nunca olha a do jogador: a IA de cartas não participa.
 */
public final class MesaChefeForja {
    private MesaChefeForja() { }

    static final int GOLEM = 2, MARCADORES = 2, TETO = 20, MENTIRA = 25;   // MENTIRA: chance em 100 de o fogo mostrar outra coisa
    private static final String K_MORTOS = "forja:mortos", K_BIGORNA = "forja:bigorna", K_RAIVA = "forja:raiva", EM_METAL = "Forjada em metal";

    public static boolean ehForja(Player p) { return p != null && p.getName() != null && p.getName().contains("Forja"); }

    // ---------------- quem está na bigorna ----------------
    /** anota as criaturas que morrem (só cartas: ficha não volta) e avisa quando a da bigorna muda */
    static void observar(Game game, GameEvent e) {
        if (e.getType() != GameEvent.EventType.ZONE_CHANGE || !(e instanceof ZoneChangeEvent) || game.getState().getValue("forja:ativa") == null) return;
        ZoneChangeEvent z = (ZoneChangeEvent) e; Permanent p = z.getTarget();
        if (z.getFromZone() == Zone.GRAVEYARD && z.getTargetId() != null && z.getTargetId().toString().equals(game.getState().getValue(K_BIGORNA))) { avisar(game); return; }   // saiu do cemitério antes do leilão
        if (!z.isDiesEvent() || p == null || p instanceof mage.game.permanent.PermanentToken || p.isCopy() || !p.isCreature(game)) return;
        String l = (String) game.getState().getValue(K_MORTOS);
        game.getState().setValue(K_MORTOS, (l == null ? "" : l) + p.getId() + ";");   // texto, e não lista: o estado é copiado nas simulações da IA
        avisar(game);
    }
    /** a mais forte (poder impresso; no empate, resistência e depois a última) que ainda está num cemitério */
    static Card melhor(Game game) {
        String l = (String) game.getState().getValue(K_MORTOS); Card m = null;
        if (l != null) for (String s : l.split(";")) {
            if (s.isEmpty()) continue;
            Card c = game.getCard(UUID.fromString(s));
            if (c == null || !c.isCreature(game) || game.getState().getZone(c.getId()) != Zone.GRAVEYARD) continue;
            int d = m == null ? 0 : c.getPower().getValue() != m.getPower().getValue() ? c.getPower().getValue() - m.getPower().getValue() : c.getToughness().getValue() - m.getToughness().getValue();
            if (d >= 0) m = c;
        }
        return m;
    }
    static int[] corpo(Card c) { return c == null ? new int[]{GOLEM, GOLEM} : new int[]{Math.max(0, c.getPower().getValue()), Math.max(0, c.getToughness().getValue())}; }
    private static String descreve(Card c) {   // lido pela tela (web/forja.js): Nome (6/4) [M10:178]
        int[] pt = corpo(c); return (c == null ? "Golem" : c.getName()) + " (" + pt[0] + "/" + pt[1] + ")" + (c == null ? "" : " [" + c.getExpansionSetCode() + ":" + c.getCardNumber() + "]");
    }
    private static void avisar(Game game) {
        Card m = melhor(game); String id = m == null ? "" : m.getId().toString();
        if (id.equals(game.getState().getValue(K_BIGORNA))) return;
        game.getState().setValue(K_BIGORNA, id);
        game.informPlayers("A Forja: na bigorna: " + descreve(m));
    }

    // ---------------- a aposta do chefe ----------------
    static int aposta(Game game, Player eu, Player outro, Card c) {
        Integer fixo = Integer.getInteger("mesa.forja.lance"); if (fixo != null) return Math.min(fixo, eu.getLife() - 1);   // só nos testes
        int quer = corpo(c)[0] - 2 + RandomUtil.nextInt(5);
        if (c != null && c.getManaValue() >= 6) quer++;
        int falta = forca(game, outro) - forca(game, eu);
        if (falta >= 5) quer += 1 + RandomUtil.nextInt(2);   // está perdendo na mesa: quer mais
        else if (falta <= -8) quer--;
        if (!eu.getId().equals(game.getActivePlayerId())) quer += raiva(game);   // o chefe sobe o lance a cada leilão perdido em seguida: apostar sempre o mesmo não basta
        return Math.max(0, Math.min(Math.min(quer, TETO), (eu.getLife() - 1) / 3));   // nunca mais que um terço da vida
    }
    private static int forca(Game game, Player p) {
        int n = 0; for (Permanent x : game.getBattlefield().getAllActivePermanents(p.getId())) if (x.isCreature(game)) n += Math.max(0, x.getPower().getValue()); return n;
    }
    private static int raiva(Game game) { Integer r = (Integer) game.getState().getValue(K_RAIVA); return r == null ? 0 : r; }
    static int fogo(int lance) { return lance <= 2 ? 1 : lance <= 5 ? 2 : 3; }

    // ---------------- emblema ----------------
    public static class ForjaEmblema extends Emblem {
        public ForjaEmblema() { super("Emblema do Chefe: A Forja"); this.getAbilities().add(new Leilao()); }
        /** O XMage procura a imagem do emblema na lista oficial de fichas; este é nosso, então usa a imagem da carta de origem. */
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }
        private ForjaEmblema(final ForjaEmblema e) { super(e); }
        @Override public ForjaEmblema copy() { return new ForjaEmblema(this); }
    }

    public static class Leilao extends TriggeredAbilityImpl {
        public Leilao() { super(Zone.COMMAND, new Martelo(), false); }
        private Leilao(final Leilao a) { super(a); }
        @Override public Leilao copy() { return new Leilao(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.UPKEEP_STEP_PRE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) { return game.getTurnNum() >= 3 && !game.getActivePlayerId().equals(getControllerId()); }
        @Override public String getRule() { return "No começo de cada turno do jogador, os dois apostam vida em segredo pela criatura mais forte que morreu. Quem aposta mais paga e fica com ela, em metal e com dois marcadores +1/+1."; }
    }

    static class Martelo extends OneShotEffect {
        Martelo() { super(Outcome.PutCreatureInPlay); staticText = "os dois apostam vida em segredo pela criatura na bigorna"; }
        private Martelo(final Martelo e) { super(e); }
        @Override public Martelo copy() { return new Martelo(this); }

        @Override
        public boolean apply(Game game, Ability source) {
            Player chefe = game.getPlayer(source.getControllerId()), eu = game.getPlayer(game.getActivePlayerId());
            if (chefe == null || eu == null || !chefe.isInGame() || !eu.isInGame()) return false;
            Card c = melhor(game);
            game.getState().setValue(K_MORTOS, ""); game.getState().setValue(K_BIGORNA, "");
            int dele = aposta(game, chefe, eu, c), real = fogo(dele), mostra = real;
            if (RandomUtil.nextInt(100) < MENTIRA) mostra = real == 2 ? RandomUtil.nextBoolean() ? 1 : 3 : 4 - real;
            // a tela troca este texto por uma cena; no cliente comum do XMage ele também se entende
            int meu = game.isSimulation() || eu.isComputer() ? aposta(game, eu, chefe, c)
                    : eu.getAmount(0, Math.min(TETO, Math.max(0, eu.getLife() - 1)), "A Forja: quanto de vida você aposta por " + descreve(c) + "? Fogo " + mostra + " de 3.", source, game);
            boolean levo = meu >= dele; Player vence = levo ? eu : chefe; int paga = levo ? meu : dele;
            game.informPlayers("A Forja: o martelo desce: " + eu.getLogName() + " apostou " + meu + ", " + chefe.getLogName() + " apostou " + dele + ". " + vence.getLogName() + " leva " + (c == null ? "Golem" : c.getName()) + "." + (mostra != real ? " O fogo mentiu." : ""));
            if (!game.isSimulation()) { conta(game, "leiloes", chefe, 1); conta(game, "leva", vence, 1); conta(game, "pago", vence, paga); if (c == null) conta(game, "golens", chefe, 1); }
            game.getState().setValue(K_RAIVA, levo ? Math.min(3, raiva(game) + 1) : 0);
            if (paga > 0) vence.loseLife(paga, game, source, false);
            Permanent p;
            if (c == null) {
                Token t = new GolemXXToken(GOLEM);
                if (!t.putOntoBattlefield(1, game, source, vence.getId()) || t.getLastAddedTokenIds().isEmpty()) return true;
                p = game.getPermanent(t.getLastAddedTokenIds().iterator().next());
            } else {
                if (!vence.moveCards(c, Zone.BATTLEFIELD, source, game)) return true;
                p = game.getPermanent(c.getId());
            }
            if (p == null) return true;
            p.addCounters(CounterType.P1P1.createInstance(MARCADORES), vence.getId(), source, game);
            p.addInfo("forja", EM_METAL, game);   // a tela reconhece por aqui e pinta a carta de metal
            ContinuousEffect metal = new AddCardTypeTargetEffect(Duration.Custom, CardType.ARTIFACT);
            metal.setTargetPointer(new FixedTarget(p, game));
            game.addEffect(metal, source);
            return true;
        }
    }
    private static void conta(Game game, String k, Player p, int n) {   // para a bancada de bots
        k = "forja:" + k + ":" + p.getId(); Integer v = (Integer) game.getState().getValue(k); game.getState().setValue(k, v == null ? n : v + n);
    }
}
