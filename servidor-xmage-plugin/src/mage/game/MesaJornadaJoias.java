package mage.game;

import mage.abilities.Ability;
import mage.abilities.SpecialAction;
import mage.abilities.costs.common.SacrificeSourceCost;
import mage.abilities.effects.Effect;
import mage.abilities.effects.OneShotEffect;
import mage.abilities.effects.common.DamageTargetEffect;
import mage.abilities.effects.common.DontUntapInControllersNextUntapStepTargetEffect;
import mage.abilities.effects.common.PreventDamageToTargetEffect;
import mage.abilities.effects.common.TapTargetEffect;
import mage.abilities.effects.common.continuous.GainAbilityTargetEffect;
import mage.abilities.effects.common.counter.AddCountersTargetEffect;
import mage.abilities.keyword.DeathtouchAbility;
import mage.abilities.keyword.DoubleStrikeAbility;
import mage.constants.CardType;
import mage.constants.Duration;
import mage.constants.Outcome;
import mage.constants.Zone;
import mage.counters.CounterType;
import mage.game.permanent.Permanent;
import mage.game.permanent.token.TokenImpl;
import mage.target.common.TargetControlledCreaturePermanent;
import mage.target.common.TargetOpponentsCreaturePermanent;

/**
 * As joias da Jornada: fichas que ficam nos saquinhos do jogador. Quebrar uma é uma ação especial, então vale na hora, sem pilha e sem resposta.
 * "Combate", para o jogador, é a luta inteira: por isso a esmeralda dá marcadores, e não um bônus que some no fim do turno (com o dano marcado,
 * a criatura morreria ao perder o bônus).
 */
public final class MesaJornadaJoias {
    private MesaJornadaJoias() { }
    static final String NOME = "Joia: ";

    static Joia criar(String k) {
        switch (k) {
            case "rubi": return new Joia("Rubi", false, new DamageTargetEffect(3));
            case "esmeralda": return new Joia("Esmeralda", true, new AddCountersTargetEffect(CounterType.P1P1.createInstance(2)));
            case "perola": return new Joia("Pérola", true, new Curar());
            case "safira": return new Joia("Safira", false, new TapTargetEffect(), new DontUntapInControllersNextUntapStepTargetEffect("that creature"));
            case "topazio": return new Joia("Topázio", true, new GainAbilityTargetEffect(DoubleStrikeAbility.getInstance(), Duration.EndOfTurn));
            case "onix": return new Joia("Ônix", true, new GainAbilityTargetEffect(DeathtouchAbility.getInstance(), Duration.EndOfTurn));
            case "diamante": return new Joia("Diamante", true, new PreventDamageToTargetEffect(Duration.EndOfTurn));
            default: return null;
        }
    }

    public static class Joia extends TokenImpl {
        Joia(String nome, boolean minha, Effect... efeitos) {
            super(NOME + nome, "joia");
            cardType.add(CardType.ARTIFACT);
            this.addAbility(new Quebrar(minha, efeitos));
        }
        private Joia(final Joia t) { super(t); }
        @Override public Joia copy() { return new Joia(this); }
    }

    public static class Quebrar extends SpecialAction {
        Quebrar(boolean minha, Effect... efeitos) {
            super(Zone.BATTLEFIELD);
            for (Effect e : efeitos) this.addEffect(e);
            this.addCost(new SacrificeSourceCost());
            this.addTarget(minha ? new TargetControlledCreaturePermanent() : new TargetOpponentsCreaturePermanent());
        }
        private Quebrar(final Quebrar a) { super(a); }
        @Override public Quebrar copy() { return new Quebrar(this); }
    }

    /** cura metade da vida (para cima) */
    static class Curar extends OneShotEffect {
        Curar() { super(Outcome.Benefit); staticText = "a criatura alvo recupera metade da vida"; }
        private Curar(final Curar e) { super(e); }
        @Override public Curar copy() { return new Curar(this); }
        @Override public boolean apply(Game game, Ability source) {
            Permanent p = game.getPermanent(getTargetPointer().getFirst(game, source));
            if (p == null) return false;
            MesaJornadaJogo.por(p, p.getDamage() - (p.getToughness().getValue() + 1) / 2);
            return true;
        }
    }
}
