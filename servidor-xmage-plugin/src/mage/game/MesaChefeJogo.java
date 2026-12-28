package mage.game;

import mage.MageObject;
import mage.abilities.Ability;
import mage.abilities.common.SimpleStaticAbility;
import mage.abilities.condition.Condition;
import mage.abilities.decorator.ConditionalContinuousEffect;
import mage.abilities.effects.OneShotEffect;
import mage.abilities.effects.common.CreateTokenEffect;
import mage.abilities.effects.common.EndTurnEffect;
import mage.abilities.effects.common.continuous.BoostControlledEffect;
import mage.abilities.triggers.BeginningOfUpkeepTriggeredAbility;
import mage.constants.Duration;
import mage.constants.MultiplayerAttackOption;
import mage.constants.Outcome;
import mage.constants.RangeOfInfluence;
import mage.constants.SubType;
import mage.constants.TargetController;
import mage.constants.Zone;
import mage.filter.common.FilterCreaturePermanent;
import mage.game.command.Emblem;
import mage.game.mulligan.Mulligan;
import mage.game.permanent.token.GoblinToken;
import mage.game.turn.TurnMod;
import mage.players.Player;

import java.util.UUID;

/**
 * Commander com chefe da campanha da Mesa. O jogador chamado "Exército de Krenko" recebe um emblema com:
 *  - no começo da manutenção dele, a cada 3 manutenções: cria duas fichas Goblin 1/1;
 *  - na primeira manutenção dele a partir do turno 5: cada oponente pula o próximo turno ("Guardas, segurem ele!");
 *  - enquanto ele tiver menos de 20 de vida: os Goblins dele ganham +1/+0.
 */
public class MesaChefeJogo extends CommanderFreeForAll {

    public static final String KRENKO = "Exército de Krenko";

    public MesaChefeJogo(MultiplayerAttackOption attackOption, RangeOfInfluence range, Mulligan mulligan, int startLife, int startHandSize) {
        super(attackOption, range, mulligan, startLife, startHandSize);
        MesaCombate.por(this);
    }

    protected MesaChefeJogo(final MesaChefeJogo game) {
        super(game);
    }

    @Override
    protected void init(UUID choosingPlayerId) {
        // contra o Krenko o jogador sempre começa: assim o turno 5 é dele (é nele que os Guardas agem)
        boolean temChefe = false; UUID humano = null;
        for (Player p : getPlayers().values()) {
            if (p.getName() != null && (p.getName().contains("Krenko") || MesaChefeNatal.ehNoel(p) || MesaChefeBalanca.ehBalanca(p) || MesaChefeForja.ehForja(p) || MesaChefeRefeitos.ehRefeitos(p) || MesaChefeSheoldred.ehSheoldred(p) || MesaChefePacto.ehPacto(p))) temChefe = true;
            else if (p.isHuman() && humano == null) humano = p.getId();
        }
        if (temChefe && humano != null && startingPlayerId == null) startingPlayerId = humano;
        super.init(choosingPlayerId);
        for (Player p : getPlayers().values()) {
            if (MesaChefeForja.ehForja(p)) {   // mundo 2, batalha 6
                MageObject fonte = null;
                for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
                if (fonte == null) fonte = p.getLibrary().getFromTop(this);
                if (fonte == null) continue;
                getState().setValue("forja:ativa", "sim");
                addEmblem(new MesaChefeForja.ForjaEmblema(), fonte, p.getId());
                informPlayers("A Forja: a criatura mais forte que morrer vai para a bigorna. Quem apostar mais vida fica com ela, em metal.");
                continue;
            }
            if (MesaChefePacto.ehPacto(p)) {   // mundo 2, batalha 9
                MageObject fonte = null;
                for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
                if (fonte == null) fonte = p.getLibrary().getFromTop(this);
                if (fonte == null) continue;
                addEmblem(new MesaChefePacto.PactoEmblema(), fonte, p.getId());
                informPlayers("O Pacto: no começo do seu turno, o Abismo oferece dois presentes. Você fica com um, e o outro vai para o chefe.");
                continue;
            }
            if (MesaChefeRefeitos.ehRefeitos(p)) {   // mundo 2, batalha 12
                MageObject fonte = null;
                for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
                if (fonte == null) fonte = p.getLibrary().getFromTop(this);
                if (fonte == null) continue;
                addEmblem(new MesaChefeRefeitos.RefeitosEmblema(), fonte, p.getId());
                informPlayers("Os Refeitos: antes do combate, refaça uma criatura e ela ganha +2/+2. A chance cai a cada vez; se falhar, ela morre e volta do outro lado.");
                continue;
            }
            if (MesaChefeSheoldred.ehSheoldred(p)) {   // mundo 2, batalha 15
                MageObject fonte = null;
                for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
                if (fonte == null) fonte = p.getLibrary().getFromTop(this);
                if (fonte == null) continue;
                p.initLife(MesaChefeSheoldred.VIDA);
                addEmblem(new MesaChefeSheoldred.SheoldredEmblema(), fonte, p.getId());
                informPlayers("Sheoldred: cale as quatro Vozes. Enquanto uma viver, a Sheoldred não perde vida.");
                continue;
            }
            if (MesaChefeNatal.ehNoel(p)) {   // evento de Natal: emblema do Papai Noel (o deck de esquemas saiu: a luta ficava difícil demais)
                MageObject fonte = null;
                for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
                if (fonte == null) fonte = p.getLibrary().getFromTop(this);
                if (fonte == null) continue;
                addEmblem(new MesaChefeNatal.NatalEmblema(), fonte, p.getId());
                informPlayers("Papai Noel chegou com a Lista de bons e malcriados.");
                continue;
            }
            boolean balanca = MesaChefeBalanca.ehBalanca(p);
            if (!balanca && (p.getName() == null || !p.getName().contains("Krenko"))) continue;
            MageObject fonte = null;
            for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
            if (fonte == null) fonte = p.getLibrary().getFromTop(this);
            if (fonte == null) { informPlayers("[Mesa] Chefe sem carta de origem para o emblema"); continue; }
            if (balanca) { addEmblem(new MesaChefeBalanca.BalancaEmblema(), fonte, p.getId()); informPlayers("A Balança: vocês lutam numa pedra que flutua. Pesar mais dá carta; pesar demais vira a mesa."); continue; }   // mundo 2, batalha 3
            addEmblem(new KrenkoEmblema(), fonte, p.getId());
            informPlayers("Krenko recebe o Emblema do Chefe: Horda, Guardas e Fúria.");
        }
    }

    @Override
    public boolean replaceEvent(mage.game.events.GameEvent event) {
        if (MesaChefeNatal.peleGrossa(this, event)) return true;   // Krampus: no máximo 10 de vida por turno
        return super.replaceEvent(event);
    }

    @Override
    public void fireEvent(mage.game.events.GameEvent event) {
        MesaChefeNatal.observar(this, event);   // a Lista do Papai Noel observa a partida
        MesaChefeForja.observar(this, event);
        super.fireEvent(event);
    }

    /** quase toda mudança de zona vem em grupo, por aqui, e não por fireEvent */
    @Override
    public void addSimultaneousEvent(mage.game.events.GameEvent event) {
        MesaChefeForja.observar(this, event);   // a Forja anota quem morre
        super.addSimultaneousEvent(event);
    }

    @Override
    protected boolean checkStateBasedActions() {
        MesaChefeNatal.limitarCmd(this);         // contra o Papai Noel, dano de comandante só derruba em 40
        MesaChefeNatal.talvezDespertar(this);   // o Krampus desperta antes de o Papai Noel perder o jogo
        return super.checkStateBasedActions();
    }

    @Override
    public MesaChefeJogo copy() {
        return new MesaChefeJogo(this);
    }

    // ---------------- emblema ----------------
    public static class KrenkoEmblema extends Emblem {
        public KrenkoEmblema() {
            super("Emblema do Chefe: Krenko");
            this.getAbilities().add(new BeginningOfUpkeepTriggeredAbility(Zone.COMMAND, TargetController.OPPONENT, new KrenkoGuardas(), false));
            this.getAbilities().add(new BeginningOfUpkeepTriggeredAbility(Zone.COMMAND, TargetController.YOU, new KrenkoManutencao(), false));
            FilterCreaturePermanent goblins = new FilterCreaturePermanent(SubType.GOBLIN, "Goblins");
            this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new ConditionalContinuousEffect(
                    new BoostControlledEffect(1, 0, Duration.WhileOnBattlefield, goblins, false),
                    new VidaAbaixoDe20(),
                    "Fúria: enquanto você tiver menos de 20 de vida, os Goblins que você controla recebem +1/+0")));
        }

        /** O XMage procura a imagem do emblema na lista oficial de fichas; este é nosso, então usa a imagem da carta de origem. */
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) {
                setExpansionSetCode(fonte.getExpansionSetCode());
                setCardNumber(fonte.getCardNumber());
            }
        }

        private KrenkoEmblema(final KrenkoEmblema e) {
            super(e);
        }

        @Override
        public KrenkoEmblema copy() {
            return new KrenkoEmblema(this);
        }
    }

    public static class VidaAbaixoDe20 implements Condition {
        @Override
        public boolean apply(Game game, Ability source) {
            Player p = game.getPlayer(source.getControllerId());
            return p != null && p.getLife() < 20;
        }

        @Override
        public String toString() {
            return "você tem menos de 20 de vida";
        }
    }

    /** Guardas: no primeiro turno de um oponente a partir do turno 5, o turno dele acaba na manutenção (ele perde o turno). */
    public static class KrenkoGuardas extends OneShotEffect {
        public KrenkoGuardas() {
            super(Outcome.Benefit);
            staticText = "Guardas: no primeiro turno de um oponente a partir do turno 5, esse oponente perde o turno";
        }

        private KrenkoGuardas(final KrenkoGuardas e) {
            super(e);
        }

        @Override
        public KrenkoGuardas copy() {
            return new KrenkoGuardas(this);
        }

        @Override
        public boolean apply(Game game, Ability source) {
            String chave = "mesaChefe:" + source.getControllerId() + ":guardas";
            if (game.getTurnNum() < 5 || game.getState().getValue(chave) != null) return false;
            game.getState().setValue(chave, Boolean.TRUE);
            game.informPlayers("Krenko: Guardas, segurem ele! (o turno de " + game.getPlayer(game.getActivePlayerId()).getName() + " acaba agora)");
            return new EndTurnEffect().apply(game, source);
        }
    }

    public static class KrenkoManutencao extends OneShotEffect {
        public KrenkoManutencao() {
            super(Outcome.Benefit);
            staticText = "Horda: a cada 3 manutenções suas, crie duas fichas Goblin 1/1 vermelhas";
        }

        private KrenkoManutencao(final KrenkoManutencao e) {
            super(e);
        }

        @Override
        public KrenkoManutencao copy() {
            return new KrenkoManutencao(this);
        }

        @Override
        public boolean apply(Game game, Ability source) {
            UUID eu = source.getControllerId();
            String chave = "mesaChefe:" + eu;
            Integer n = (Integer) game.getState().getValue(chave + ":manut");
            n = (n == null ? 0 : n) + 1;
            game.getState().setValue(chave + ":manut", n);
            if (n % 3 == 0) {
                new CreateTokenEffect(new GoblinToken(), 2).apply(game, source);
                game.informPlayers("Krenko: Mais goblins! Eu SEMPRE tenho mais!");
            }
            return true;
        }
    }
}
