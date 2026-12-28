package mage.game;

import mage.MageObject;
import mage.abilities.Ability;
import mage.abilities.TriggeredAbilityImpl;
import mage.abilities.effects.OneShotEffect;
import mage.abilities.effects.common.CreateTokenCopyTargetEffect;
import mage.cards.Card;
import mage.constants.Outcome;
import mage.constants.Zone;
import mage.counters.CounterType;
import mage.filter.common.FilterControlledCreaturePermanent;
import mage.game.command.Emblem;
import mage.game.events.GameEvent;
import mage.game.permanent.Permanent;
import mage.game.permanent.PermanentToken;
import mage.players.Player;
import mage.target.TargetPermanent;
import mage.util.RandomUtil;

import java.util.UUID;

/**
 * Campanha, mundo 2, batalha 12: Os Refeitos. Antes do próprio combate, cada jogador pode refazer uma criatura sua: ela ganha dois marcadores +1/+1.
 * Pode repetir na mesma criatura quantas vezes quiser, mas a chance de dar certo cai a cada vez (90, 75, 60, 45, 30, 15) e não volta a subir enquanto
 * ela estiver no campo. Se falhar, ela morre e volta do lado do outro (ficha: o outro ganha uma cópia; comandante: só morre).
 * Para ela só morrer, sem trocar de lado: -Dmesa.refeitos.soMorre=true.
 * O chefe decide por uma conta daqui (ver arrisca): a IA de cartas não participa.
 */
public final class MesaChefeRefeitos {
    private MesaChefeRefeitos() { }

    static final int MARCADORES = 2, COMECO = 90, QUEDA = 15, MINIMO = 10;

    public static boolean ehRefeitos(Player p) { return p != null && p.getName() != null && p.getName().contains("Refeitos"); }

    // ---------------- chance ----------------
    private static String chave(Permanent p, Game game) { return "refeitos:" + p.getId() + ":" + p.getZoneChangeCounter(game); }
    static int vezes(Permanent p, Game game) { Integer n = (Integer) game.getState().getValue(chave(p, game)); return n == null ? 0 : n; }
    static int chance(int vezes) { return Math.max(MINIMO, COMECO - QUEDA * vezes); }
    private static int dado() { Integer fixo = Integer.getInteger("mesa.refeitos.dado"); return fixo != null ? fixo : RandomUtil.nextInt(100); }   // fixo: só nos testes

    // ---------------- a conta do chefe ----------------
    /** quanto vale tentar: os dois marcadores, se der certo, contra a criatura perdida (com o que já ganhou) e a que o outro recebe */
    static double vale(Permanent p, Game game) {
        double ch = chance(vezes(p, game)) / 100.0, agora = Math.max(p.getPower().getValue(), p.getManaValue() * .7);
        Card c = p instanceof PermanentToken ? null : game.getCard(p.getId());
        double limpa = ehComandante(p, game) ? 2 /* não muda de lado: só paga de novo */ : c == null ? agora : Math.max(c.getPower().getValue(), c.getManaValue() * .7);
        return ch * (MARCADORES + .2) - (1 - ch) * (agora + .8 * limpa) + (p.canAttack(null, game) ? .4 : 0);
    }
    private static boolean ehComandante(Permanent p, Game game) { Player dono = game.getPlayer(p.getOwnerId()); return dono != null && game.isCommanderObject(dono, p); }
    private static Permanent escolheDoChefe(Player eu, Game game) {
        Permanent m = null; double v = 0;
        for (Permanent p : game.getBattlefield().getAllActivePermanents(eu.getId())) {
            if (!p.isCreature(game)) continue;
            double x = vale(p, game) + RandomUtil.nextInt(100) / 200.0;   // um pouco de acaso: nem sempre a mesma
            if (x > v) { v = x; m = p; }
        }
        return m;
    }
    /** de vez em quando ele é ganancioso e tenta uma a mais do que devia */
    private static boolean arrisca(Permanent p, Game game) {
        if (System.getProperty("mesa.refeitos.dado") != null) return vezes(p, game) == 0;
        return vale(p, game) > 0 || chance(vezes(p, game)) >= 60 && RandomUtil.nextInt(100) < 25;
    }

    // ---------------- emblema ----------------
    public static class RefeitosEmblema extends Emblem {
        public RefeitosEmblema() { super("Emblema do Chefe: Os Refeitos"); this.getAbilities().add(new AntesDoCombate()); }
        /** O XMage procura a imagem do emblema na lista oficial de fichas; este é nosso, então usa a imagem da carta de origem. */
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }
        private RefeitosEmblema(final RefeitosEmblema e) { super(e); }
        @Override public RefeitosEmblema copy() { return new RefeitosEmblema(this); }
    }

    public static class AntesDoCombate extends TriggeredAbilityImpl {
        public AntesDoCombate() { super(Zone.COMMAND, new Aposta(), false); this.usesStack = false; }   // abre na hora, sem esperar ninguém passar
        private AntesDoCombate(final AntesDoCombate a) { super(a); }
        @Override public AntesDoCombate copy() { return new AntesDoCombate(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.BEGIN_COMBAT_STEP_PRE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) {
            for (Permanent p : game.getBattlefield().getAllActivePermanents(game.getActivePlayerId())) if (p.isCreature(game)) return true;
            return false;
        }
        @Override public String getRule() { return "Antes do próprio combate, cada jogador pode refazer uma criatura sua: ela ganha dois marcadores +1/+1, e a chance de dar certo cai a cada vez. Se falhar, ela morre e volta do lado do outro."; }
    }

    static class Aposta extends OneShotEffect {
        Aposta() { super(Outcome.BoostCreature); staticText = "o jogador do turno pode refazer uma criatura"; }
        private Aposta(final Aposta e) { super(e); }
        @Override public Aposta copy() { return new Aposta(this); }

        @Override
        public boolean apply(Game game, Ability source) {
            if (game.isSimulation()) return true;   // a IA não faz conta com o dado
            Player eu = game.getPlayer(game.getActivePlayerId()), outro = null;
            for (UUID id : game.getState().getPlayersInRange(source.getControllerId(), game)) if (!id.equals(game.getActivePlayerId())) outro = game.getPlayer(id);
            if (eu == null || outro == null || !eu.isInGame() || !outro.isInGame()) return false;
            boolean bot = eu.isComputer() || ehRefeitos(eu);
            Permanent p;
            if (bot) p = escolheDoChefe(eu, game);
            else {
                // quem escolhe é o dono do turno; a tela troca este pedido e o de baixo por uma cena
                TargetPermanent t = new TargetPermanent(0, 1, new FilterControlledCreaturePermanent("Os Refeitos: criatura para refazer"), true);
                if (!eu.choose(Outcome.BoostCreature, t, source, game)) return true;
                p = game.getPermanent(t.getFirstTarget());
            }
            while (p != null && eu.isInGame()) {
                int n = vezes(p, game), ch = chance(n);
                String quem = p.getName() + " (" + p.getPower().getValue() + "/" + p.getToughness().getValue() + ")" + (p instanceof PermanentToken ? "" : " [" + p.getExpansionSetCode() + ":" + p.getCardNumber() + "]");
                if (bot ? !arrisca(p, game) : !eu.chooseUse(Outcome.BoostCreature, "Os Refeitos: refazer " + quem + "? Chance " + ch + ".", source, game)) break;
                String inicio = "Os Refeitos: " + eu.getName() + " refaz " + quem + " com chance " + ch + ": ";
                conta(game, "tentativas", eu);
                if (dado() >= ch) { conta(game, "falhas", eu); falha(p, eu, outro, inicio, source, game); break; }
                p.addCounters(CounterType.P1P1.createInstance(MARCADORES), eu.getId(), source, game);
                game.getState().setValue(chave(p, game), n + 1);
                p.addInfo("refeitos", "Refeita " + (n + 1) + (n == 0 ? " vez" : " vezes"), game);   // a tela lê daqui
                game.processAction();
                p = game.getPermanent(p.getId());
                game.informPlayers(inicio + "deu certo, " + (p == null ? "e sumiu" : p.getPower().getValue() + "/" + p.getToughness().getValue()) + ".");
            }
            return true;
        }

        private static void falha(Permanent p, Player eu, Player outro, String inicio, Ability source, Game game) {
            boolean ficha = p instanceof PermanentToken || p.isCopy(), troca = !Boolean.getBoolean("mesa.refeitos.soMorre") && !ehComandante(p, game);
            Permanent era = p.copy(); Card c = ficha ? null : game.getCard(p.getId());
            p.sacrifice(source, game);
            Permanent nova = null;
            if (troca && ficha) {
                CreateTokenCopyTargetEffect copia = new CreateTokenCopyTargetEffect(outro.getId()); copia.setSavedPermanent(era);
                if (copia.apply(game, source) && !copia.getAddedPermanents().isEmpty()) nova = copia.getAddedPermanents().iterator().next();
            } else if (troca && c != null && game.getState().getZone(c.getId()) == Zone.GRAVEYARD && outro.moveCards(c, Zone.BATTLEFIELD, source, game)) nova = game.getPermanent(c.getId());
            if (nova != null) nova.addInfo("refeitos", "Levada pelos Refeitos", game);
            game.informPlayers(inicio + (nova != null ? "falhou, passa para " + outro.getName() + "." : "falhou, morreu."));
        }
    }
    private static void conta(Game game, String k, Player p) {   // para a bancada de bots
        k = "refeitos:" + k + ":" + p.getId(); Integer v = (Integer) game.getState().getValue(k); game.getState().setValue(k, v == null ? 1 : v + 1);
    }
}
