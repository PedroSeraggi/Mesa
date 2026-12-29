package mage.game;

import mage.MageObject;
import mage.abilities.Ability;
import mage.abilities.TriggeredAbilityImpl;
import mage.abilities.common.SimpleStaticAbility;
import mage.abilities.effects.common.ReturnFromGraveyardToBattlefieldTargetEffect;
import mage.abilities.effects.common.continuous.GainAbilityControlledEffect;
import mage.abilities.effects.mana.AddManaOfAnyTypeProducedEffect;
import mage.abilities.keyword.HasteAbility;
import mage.abilities.mana.TriggeredManaAbility;
import mage.constants.Duration;
import mage.constants.MultiplayerAttackOption;
import mage.constants.RangeOfInfluence;
import mage.constants.Zone;
import mage.filter.StaticFilters;
import mage.game.command.Emblem;
import mage.game.events.GameEvent;
import mage.game.events.TappedForManaEvent;
import mage.game.mulligan.Mulligan;
import mage.game.permanent.Permanent;
import mage.players.Player;
import mage.target.common.TargetCardInYourGraveyard;

import mage.abilities.effects.OneShotEffect;
import mage.cards.Card;
import mage.cards.Sets;
import mage.cards.repository.CardCriteria;
import mage.cards.repository.CardInfo;
import mage.cards.repository.CardRepository;
import mage.constants.CardType;
import mage.constants.Outcome;
import mage.constants.SubType;
import mage.game.permanent.token.Token;
import mage.util.RandomUtil;
import mage.util.functions.CopyTokenFunction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taverna da Mesa: Commander normal, e cada jogador começa com o emblema do modo da semana.
 *  - pressa: as suas criaturas têm ímpeto;
 *  - mana:   sempre que você vira um terreno para gerar mana, ele gera uma mana a mais do mesmo tipo;
 *  - volta:  a cada 2 turnos seus, no começo da fase principal, você pode devolver uma criatura do seu cemitério para o campo.
 */
public class MesaTavernaJogo extends CommanderFreeForAll {

    final String modo;
    /** Bolsa de ferramentas: cores escolhidas por jogador (nome -> "WUBRG"), vindas do nome do deck ("bolsa:WU"). */
    public final Map<String, String> coresBolsa = new HashMap<>();
    /** Arquinimigo: nome de quem é o vilão (deck com nome "vilao"); vazio = sorteio. */
    public String vilaoNome = "";
    UUID vilao;

    public MesaTavernaJogo(MultiplayerAttackOption attackOption, RangeOfInfluence range, Mulligan mulligan, int startLife, int startHandSize, String modo) {
        super(attackOption, range, mulligan, startLife, startHandSize);
        this.modo = modo == null ? "" : modo;
        MesaCombate.por(this);
    }

    protected MesaTavernaJogo(final MesaTavernaJogo game) {
        super(game);
        this.modo = game.modo;
        this.coresBolsa.putAll(game.coresBolsa);
        this.vilaoNome = game.vilaoNome; this.vilao = game.vilao;
    }

    @Override
    public MesaTavernaJogo copy() {
        return new MesaTavernaJogo(this);
    }

    /** "Taverna · Pressa geral · Sala do Pedro" -> "pressa". */
    public static String modoDoNome(String nome) {
        String n = nome == null ? "" : nome.toLowerCase();
        if (n.contains("pressa")) return "pressa";
        if (n.contains("mana em dobro")) return "mana";
        if (n.contains("volta")) return "volta";
        if (n.contains("evolu")) return "evolucao";
        if (n.contains("sele")) return "selecao";
        if (n.contains("aberra")) return "aberracao";
        if (n.contains("bolsa")) return "bolsa";
        if (n.contains("arquinimigo")) return "arqui";
        return "";
    }

    @Override
    protected void init(UUID choosingPlayerId) {
        if (modo.equals("arqui")) {   // o vilão: o marcado no lobby ou um sorteado; ele começa
            List<UUID> ordem = new ArrayList<>(getState().getPlayerList());
            for (UUID id : ordem) { Player p = getPlayer(id); if (p != null && p.getName().equals(vilaoNome)) vilao = id; }
            if (vilao == null && !ordem.isEmpty()) vilao = ordem.get(RandomUtil.nextInt(ordem.size()));
            if (startingPlayerId == null) startingPlayerId = vilao;
        }
        super.init(choosingPlayerId);
        if (modo.equals("arqui") && vilao != null) {
            Player v = getPlayer(vilao);
            if (v == null) return;
            MesaGiganteJogo.mudarVida(v, v.getLife() + 20);
            try {   // combate: os heróis não atacam um ao outro
                java.lang.reflect.Field f = GameState.class.getDeclaredField("combat");
                f.setAccessible(true);
                f.set(getState(), new CombateArqui());
            } catch (Exception e) { informPlayers("[Mesa] Não consegui ativar o combate do Arquinimigo: " + e); }
            MageObject fonte = null;
            for (UUID id : v.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
            if (fonte == null) fonte = v.getLibrary().getFromTop(this);
            if (fonte != null) addEmblem(new EmblemaArqui(), fonte, vilao);
            informPlayers("Taverna · Arquinimigo: " + v.getLogName() + " é o vilão (+20 de vida) e vira um esquema no começo de cada turno seu. Os outros jogam juntos contra ele.");
            return;
        }
        for (Player p : getPlayers().values()) {
            MageObject fonte = null;
            for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
            if (fonte == null) fonte = p.getLibrary().getFromTop(this);
            if (fonte == null) continue;
            Emblem e = modo.equals("pressa") ? new EmblemaPressa() : modo.equals("mana") ? new EmblemaMana() : modo.equals("volta") ? new EmblemaVolta() : modo.equals("evolucao") ? new EmblemaEvolucao() : modo.equals("selecao") ? new EmblemaSelecao() : modo.equals("aberracao") ? new EmblemaAberracao() : modo.equals("bolsa") ? new EmblemaBolsa(coresBolsa.getOrDefault(p.getName(), "")) : null;
            if (e != null) addEmblem(e, fonte, p.getId());
        }
        if (modo.equals("pressa")) informPlayers("Taverna · Pressa geral: todas as criaturas têm ímpeto.");
        if (modo.equals("mana")) informPlayers("Taverna · Mana em dobro: cada terreno virado para gerar mana gera uma a mais.");
        if (modo.equals("bolsa")) informPlayers("Taverna · Bolsa de ferramentas: no começo de cada turno seu, depois da compra, escolha 1 de 3 cartas para a mão.");
        if (modo.equals("evolucao")) informPlayers("Taverna · Teoria da Evolução: no começo do seu turno, suas criaturas evoluem para outra do mesmo tipo com +1 de valor de mana, com ímpeto. O comandante não evolui.");
        if (modo.equals("aberracao")) informPlayers("Taverna · Laboratório de Aberrações: uma vez por turno, no seu turno, pague X e monte uma criatura de custo X escolhendo até 3 tipos.");
        if (modo.equals("selecao")) informPlayers("Taverna · Seleção Natural: no começo do seu turno, você pode escolher uma criatura sua para evoluir (custo +1, com ímpeto). O comandante não evolui.");
        if (modo.equals("volta")) informPlayers("Taverna · A Volta dos que Não Foram: a cada 2 turnos seus, devolva uma criatura do seu cemitério para o campo.");
    }

    // ---------------- Arquinimigo ----------------
    public UUID getVilao() { return vilao; }
    boolean aliados(UUID a, UUID b) { return vilao != null && a != null && b != null && !a.equals(b) && !a.equals(vilao) && !b.equals(vilao); }

    @Override
    public Set<UUID> getOpponents(UUID playerId, boolean excludeDeadPlayers) {
        Set<UUID> s = new LinkedHashSet<>(super.getOpponents(playerId, excludeDeadPlayers));
        if (vilao != null) s.removeIf(o -> aliados(playerId, o));
        return s;
    }

    @Override
    public boolean isOpponent(Player player, UUID playerToCheckId) {
        if (player != null && aliados(player.getId(), playerToCheckId)) return false;
        return super.isOpponent(player, playerToCheckId);
    }

    public static class CombateArqui extends MesaCombate {
        public CombateArqui() { super(); }
        protected CombateArqui(final CombateArqui c) { super(c); }
        @Override public CombateArqui copy() { return new CombateArqui(this); }
        @Override
        public List<UUID> getAttackablePlayers(Game game) {
            List<UUID> l = new ArrayList<>(super.getAttackablePlayers(game));
            if (game instanceof MesaTavernaJogo && attackingPlayerId != null) { MesaTavernaJogo j = (MesaTavernaJogo) game; l.removeIf(o -> j.aliados(attackingPlayerId, o)); }
            return l;
        }
    }

    /** Os esquemas: [nome em português, carta de esquema de onde vem a arte, texto]. */
    public static final String[][] ESQUEMAS = {
        {"Minha horda desperta", "My Undead Horde Awakens", "Devolva a criatura de maior valor de mana do seu cemitério para o campo."},
        {"Os podres sitiam", "Rotted Ones, Lay Siege", "Crie três fichas de Zumbi 2/2 pretas."},
        {"Alimente a máquina", "Feed the Machine", "Cada oponente sacrifica uma criatura."},
        {"Suas mentes não alcançam", "Your Puny Minds Cannot Fathom", "Compre três cartas."},
        {"Olhem para o céu e desesperem", "Look Skyward and Despair", "Crie uma ficha de Dragão 4/4 vermelha com voar."},
        {"Só conheçam o fogo", "Know Naught but Fire", "Cause 3 de dano a cada oponente e a cada criatura que eles controlam."},
        {"Entreguem seus pensamentos", "Surrender Your Thoughts", "Cada oponente descarta duas cartas."},
        {"A carne mortal é fraca", "Mortal Flesh Is Weak", "Cada oponente perde 3 de vida. Você ganha a vida perdida."},
        {"Prendam esse insolente", "Imprison This Insolent Wretch", "Vire todas as criaturas dos oponentes."},
        {"Contemplem o poder da destruição", "Behold the Power of Destruction", "Cada oponente sacrifica um terreno."},
        {"Reinos à minha altura", "Realms Befitting My Majesty", "Crie três fichas de Tesouro."},
        {"Dente, garra e cauda", "Tooth, Claw, and Tail", "Destrua o artefato ou encantamento mais caro de cada oponente."},
        {"O próprio solo tremerá", "The Very Soil Shall Shake", "Contínuo: até o fim da partida, as suas criaturas recebem +1/+1 e têm atropelar."},
        {"Encharquem o solo de sangue", "Drench the Soil in Their Blood", "Até o fim do turno, as suas criaturas recebem +2/+0 e têm atropelar."}
    };
    /** Os mesmos 14 esquemas com cara de Natal (luta do Papai Noel): o efeito de cada posição é o mesmo. */
    public static final String[][] ESQUEMAS_NATAL = {
        {"O brinquedo volta consertado", "Some Disassembly Required", "Devolva a criatura de maior valor de mana do seu cemitério para o campo."},
        {"Bonecos de neve malvados", "Bog Humbugs", "Crie três fichas de Zumbi 2/2 pretas."},
        {"Hora da ceia", "Last-Minute Chopping", "Cada oponente sacrifica uma criatura."},
        {"Conferindo a lista duas vezes", "Topdeck the Halls", "Compre três cartas."},
        {"O trenó de fogo", "Goblin Sleigh Ride", "Crie uma ficha de Dragão 4/4 vermelha com voar."},
        {"Lareira acesa demais", "Season's Beatings", "Cause 3 de dano a cada oponente e a cada criatura que eles controlam."},
        {"Embrulhem tudo", "Chaos Wrap", "Cada oponente descarta duas cartas."},
        {"Biscoitos e leite", "Eggnogger's 'Stache", "Cada oponente perde 3 de vida. Você ganha a vida perdida."},
        {"Nevasca", "Snow Mercy", "Vire todas as criaturas dos oponentes."},
        {"Chaminé entupida", "Yule Ooze", "Cada oponente sacrifica um terreno."},
        {"Presentes dourados", "Gifts Given", "Crie três fichas de Tesouro."},
        {"Desmontem os brinquedos", "Mishra's Toy Workshop", "Destrua o artefato ou encantamento mais caro de cada oponente."},
        {"Espírito natalino", "Cheer", "Contínuo: até o fim da partida, as suas criaturas recebem +1/+1 e têm atropelar."},
        {"Renas em disparada", "Stocking Tiger", "Até o fim do turno, as suas criaturas recebem +2/+0 e têm atropelar."}
    };
    static final int[] BARALHO = {0,0,1,1,2,2,3,3,4,5,5,6,7,7,8,9,10,11,12,13};

    public static class EmblemaArqui extends EmblemaMesa {
        public EmblemaArqui() { super("Taverna: Esquemas do Arquinimigo"); this.getAbilities().add(new EsquemaAbility()); }
        private EmblemaArqui(final EmblemaArqui e) { super(e); }
        @Override public EmblemaArqui copy() { return new EmblemaArqui(this); }
    }
    /** Luta de Natal: o mesmo deck de esquemas, com nomes natalinos. */
    public static class EmblemaNatalEsquemas extends EmblemaMesa {
        public EmblemaNatalEsquemas() { super("Natal: Esquemas do Polo Norte"); this.getAbilities().add(new EsquemaAbility()); }
        private EmblemaNatalEsquemas(final EmblemaNatalEsquemas e) { super(e); }
        @Override public EmblemaNatalEsquemas copy() { return new EmblemaNatalEsquemas(this); }
    }

    /** No começo da fase principal do vilão: vira o próximo esquema. */
    public static class EsquemaAbility extends TriggeredAbilityImpl {
        public EsquemaAbility() { super(Zone.COMMAND, new EsquemaEffect(), false); }
        private EsquemaAbility(final EsquemaAbility a) { super(a); }
        @Override public EsquemaAbility copy() { return new EsquemaAbility(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.PRECOMBAT_MAIN_PHASE_PRE; }
        @Override
        public boolean checkTrigger(GameEvent event, Game game) {
            if (!game.isActivePlayer(getControllerId())) return false;
            String chave = "taverna:arqui:" + game.getTurnNum();
            if (game.getState().getValue(chave) != null) return false;
            game.getState().setValue(chave, Boolean.TRUE);
            return true;
        }
        @Override public String getRule() { return "No começo da sua fase principal, vire o próximo esquema do seu deck de esquemas."; }
    }

    public static class EsquemaEffect extends OneShotEffect {
        public EsquemaEffect() { super(Outcome.Benefit); staticText = "vire o próximo esquema"; }
        private EsquemaEffect(final EsquemaEffect e) { super(e); }
        @Override public EsquemaEffect copy() { return new EsquemaEffect(this); }

        @SuppressWarnings("unchecked")
        @Override
        public boolean apply(Game game, Ability source) {
            Player v = game.getPlayer(source.getControllerId());
            if (v == null) return false;
            String pl = (String) game.getState().getValue("taverna:arqui:pilha");
            List<Integer> pilha = new ArrayList<>();
            if (pl != null && !pl.isEmpty()) for (String x : pl.split(",")) pilha.add(Integer.parseInt(x));
            if (pilha.isEmpty()) { for (int i : BARALHO) pilha.add(i); Collections.shuffle(pilha, new Random(RandomUtil.nextInt())); }
            int idx = pilha.remove(0);
            if (idx == 12 && game.getState().getValue("taverna:arqui:continuo") != null) idx = 13;   // o contínuo vale uma vez só
            StringBuilder sb = new StringBuilder(); for (int x : pilha) { if (sb.length() > 0) sb.append(','); sb.append(x); }
            game.getState().setValue("taverna:arqui:pilha", sb.toString());
            String[] e = (MesaChefeNatal.ehNoel(v) ? ESQUEMAS_NATAL : ESQUEMAS)[idx];
            game.informPlayers("Esquema: " + e[0] + " [" + e[1] + "] - " + e[2]);
            Set<UUID> opos = game.getOpponents(v.getId());
            List<Permanent> campo = new ArrayList<>(game.getBattlefield().getAllActivePermanents());
            switch (idx) {
                case 0: {
                    Card melhor = null;
                    for (Card c : v.getGraveyard().getCards(game)) if (c.isCreature(game) && (melhor == null || c.getManaValue() > melhor.getManaValue())) melhor = c;
                    if (melhor != null) v.moveCards(melhor, Zone.BATTLEFIELD, source, game);
                    break;
                }
                case 1: new mage.game.permanent.token.ZombieToken().putOntoBattlefield(3, game, source, v.getId()); break;
                case 2: for (UUID o : opos) sacrificar(game, source, o, new mage.filter.common.FilterControlledCreaturePermanent()); break;
                case 3: v.drawCards(3, source, game); break;
                case 4: new mage.game.permanent.token.DragonToken().putOntoBattlefield(1, game, source, v.getId()); break;
                case 5:
                    for (UUID o : opos) { Player p = game.getPlayer(o); if (p != null) p.damage(3, source.getSourceId(), source, game); }
                    for (Permanent x : campo) if (x.isCreature(game) && opos.contains(x.getControllerId())) x.damage(3, source.getSourceId(), source, game);
                    break;
                case 6: for (UUID o : opos) { Player p = game.getPlayer(o); if (p != null) p.discard(2, false, false, source, game); } break;
                case 7: { int t = 0; for (UUID o : opos) { Player p = game.getPlayer(o); if (p != null) t += p.loseLife(3, game, source, false); } if (t > 0) v.gainLife(t, game, source); break; }
                case 8: for (Permanent x : campo) if (x.isCreature(game) && opos.contains(x.getControllerId())) x.tap(source, game); break;
                case 9: for (UUID o : opos) sacrificar(game, source, o, new mage.filter.common.FilterControlledLandPermanent()); break;
                case 10: new mage.game.permanent.token.TreasureToken().putOntoBattlefield(3, game, source, v.getId()); break;
                case 11:
                    for (UUID o : opos) {
                        Permanent melhor = null;
                        for (Permanent x : campo) if (x.getControllerId().equals(o) && (x.isArtifact(game) || x.isEnchantment(game)) && !x.isLand(game) && (melhor == null || x.getManaValue() > melhor.getManaValue())) melhor = x;
                        if (melhor != null) melhor.destroy(source, game);
                    }
                    break;
                case 12:
                    game.getState().setValue("taverna:arqui:continuo", Boolean.TRUE);
                    game.addEffect(new mage.abilities.effects.common.continuous.BoostControlledEffect(1, 1, Duration.EndOfGame), source);
                    game.addEffect(new GainAbilityControlledEffect(mage.abilities.keyword.TrampleAbility.getInstance(), Duration.EndOfGame, StaticFilters.FILTER_PERMANENT_CREATURES), source);
                    break;
                case 13:
                    game.addEffect(new mage.abilities.effects.common.continuous.BoostControlledEffect(2, 0, Duration.EndOfTurn), source);
                    game.addEffect(new GainAbilityControlledEffect(mage.abilities.keyword.TrampleAbility.getInstance(), Duration.EndOfTurn, StaticFilters.FILTER_PERMANENT_CREATURES), source);
                    break;
                default: break;
            }
            return true;
        }

        static void sacrificar(Game game, Ability source, UUID quem, mage.filter.common.FilterControlledPermanent filtro) {
            Player p = game.getPlayer(quem);
            if (p == null) return;
            mage.target.common.TargetControlledPermanent t = new mage.target.common.TargetControlledPermanent(1, 1, filtro, true);
            if (!t.canChoose(quem, source, game)) return;
            p.choose(Outcome.Sacrifice, t, source, game);
            Permanent x = game.getPermanent(t.getFirstTarget());
            if (x != null) x.sacrifice(source, game);
        }
    }

    /** Emblema próprio: a imagem vem da carta de origem (o XMage só conhece as fichas oficiais). */
    public abstract static class EmblemaMesa extends Emblem {
        EmblemaMesa(String nome) { super(nome); }
        EmblemaMesa(final EmblemaMesa e) { super(e); }
        @Override
        public void setSourceObjectAndInitImage(MageObject fonte) {
            this.sourceObject = fonte;
            if (fonte != null) { setExpansionSetCode(fonte.getExpansionSetCode()); setCardNumber(fonte.getCardNumber()); }
        }
    }

    public static class EmblemaPressa extends EmblemaMesa {
        public EmblemaPressa() {
            super("Taverna: Pressa geral");
            this.getAbilities().add(new SimpleStaticAbility(Zone.COMMAND, new GainAbilityControlledEffect(HasteAbility.getInstance(), Duration.WhileOnBattlefield, StaticFilters.FILTER_PERMANENT_CREATURES)));
        }
        private EmblemaPressa(final EmblemaPressa e) { super(e); }
        @Override public EmblemaPressa copy() { return new EmblemaPressa(this); }
    }

    public static class EmblemaMana extends EmblemaMesa {
        public EmblemaMana() {
            super("Taverna: Mana em dobro");
            this.getAbilities().add(new ManaDobro());
        }
        private EmblemaMana(final EmblemaMana e) { super(e); }
        @Override public EmblemaMana copy() { return new EmblemaMana(this); }
    }

    /** Como Mana Reflection, mas do emblema (zona de comando) e só para terrenos. */
    public static class ManaDobro extends TriggeredManaAbility {
        public ManaDobro() { super(Zone.COMMAND, new AddManaOfAnyTypeProducedEffect()); }
        private ManaDobro(final ManaDobro a) { super(a); }
        @Override public ManaDobro copy() { return new ManaDobro(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.TAPPED_FOR_MANA; }
        @Override
        public boolean checkTrigger(GameEvent event, Game game) {
            TappedForManaEvent e = (TappedForManaEvent) event;
            Permanent p = e.getPermanent();
            if (p == null || !p.isLand(game) || !p.isControlledBy(getControllerId())) return false;
            getEffects().setValue("mana", e.getMana());
            getEffects().setValue("tappedPermanent", p);
            return true;
        }
        @Override public String getRule() { return "Sempre que você vira um terreno para gerar mana, adicione uma mana a mais de um tipo que ele gerou."; }
    }

    public static class EmblemaVolta extends EmblemaMesa {
        public EmblemaVolta() {
            super("Taverna: A Volta dos que Não Foram");
            this.getAbilities().add(new VoltaAbility());
        }
        private EmblemaVolta(final EmblemaVolta e) { super(e); }
        @Override public EmblemaVolta copy() { return new EmblemaVolta(this); }
    }

    /** No começo da sua fase principal, a cada 2 turnos seus: você pode devolver uma criatura do seu cemitério para o campo. */
    public static class VoltaAbility extends TriggeredAbilityImpl {
        public VoltaAbility() {
            super(Zone.COMMAND, new VoltaEffect(), true);
            addTarget(new TargetCardInYourGraveyard(StaticFilters.FILTER_CARD_CREATURE_YOUR_GRAVEYARD));
        }
        private VoltaAbility(final VoltaAbility a) { super(a); }
        @Override public VoltaAbility copy() { return new VoltaAbility(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.PRECOMBAT_MAIN_PHASE_PRE; }
        @Override
        public boolean checkTrigger(GameEvent event, Game game) {
            if (!game.isActivePlayer(getControllerId())) return false;
            String chave = "taverna:volta:" + getControllerId() + ":" + game.getTurnNum();
            if (game.getState().getValue(chave) != null) return false;   // uma vez por turno
            game.getState().setValue(chave, Boolean.TRUE);
            String cont = "taverna:volta:" + getControllerId();
            Integer n = (Integer) game.getState().getValue(cont);
            n = (n == null ? 0 : n) + 1;
            game.getState().setValue(cont, n);
            return n % 2 == 0;
        }
        @Override public String getRule() { return "A cada 2 turnos seus, no começo da sua fase principal, você pode devolver uma criatura do seu cemitério para o campo."; }
    }

    public static class EmblemaEvolucao extends EmblemaMesa {
        public EmblemaEvolucao() {
            super("Taverna: Teoria da Evolução");
            this.getAbilities().add(new EvolucaoAbility());
        }
        private EmblemaEvolucao(final EmblemaEvolucao e) { super(e); }
        @Override public EmblemaEvolucao copy() { return new EmblemaEvolucao(this); }
    }

    /** No começo da sua manutenção: cada criatura sua (menos o comandante) vira outra aleatória de um dos seus tipos, com +1 de valor de mana e ímpeto. */
    public static class EvolucaoAbility extends TriggeredAbilityImpl {
        public EvolucaoAbility() { super(Zone.COMMAND, new EvolucaoEffect(), false); }
        private EvolucaoAbility(final EvolucaoAbility a) { super(a); }
        @Override public EvolucaoAbility copy() { return new EvolucaoAbility(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.UPKEEP_STEP_PRE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) { return game.isActivePlayer(getControllerId()); }
        @Override public String getRule() { return "No começo da sua manutenção, cada criatura sua (menos o comandante) evolui: vira uma criatura aleatória de um dos seus tipos com valor de mana 1 maior, com ímpeto."; }
    }

    public static class EvolucaoEffect extends OneShotEffect {
        static final Map<String, List<CardInfo>> CACHE = new ConcurrentHashMap<>();
        public EvolucaoEffect() { super(Outcome.Benefit); staticText = "suas criaturas evoluem"; }
        private EvolucaoEffect(final EvolucaoEffect e) { super(e); }
        @Override public EvolucaoEffect copy() { return new EvolucaoEffect(this); }

        static List<CardInfo> candidatos(SubType st, int mv) {
            String k = (st == null ? "*" : st.name()) + ":" + mv;
            return CACHE.computeIfAbsent(k, x -> {
                CardCriteria c = new CardCriteria().types(CardType.CREATURE).manaValue(mv);
                if (st != null) c.subtypes(st);
                List<CardInfo> l = new ArrayList<>();
                Set<String> nomes = new HashSet<>();
                for (CardInfo ci : CardRepository.instance.findCards(c)) {
                    try { if (!Sets.findSet(ci.getSetCode()).getSetType().isEternalLegal()) continue; } catch (Exception e) { continue; }
                    if (nomes.add(ci.getName())) l.add(ci);
                }
                return l;
            });
        }

        @Override
        public boolean apply(Game game, Ability source) {
            Player dono = game.getPlayer(source.getControllerId());
            if (dono == null || game.isSimulation()) return false;
            List<Permanent> criaturas = new ArrayList<>(game.getBattlefield().getAllActivePermanents(StaticFilters.FILTER_PERMANENT_CREATURE, source.getControllerId(), game));
            for (Permanent p : criaturas) evoluir(game, source, dono, p);
            return true;
        }

        /** Troca a criatura por uma aleatória de um dos seus tipos com valor de mana 1 maior (ficha com ímpeto). O comandante não evolui. */
        static boolean evoluir(Game game, Ability source, Player dono, Permanent p) {
            {
                if (dono.getCommandersIds().contains(p.getId())) return false;
                int mv = p.getManaValue() + 1;
                List<SubType> tipos = new ArrayList<>();
                if (p.isAllCreatureTypes(game)) tipos.add(null);
                else for (SubType st : p.getSubtype(game)) if (SubType.getCreatureTypes().contains(st)) tipos.add(st);
                Collections.shuffle(tipos);
                CardInfo nova = null;
                for (SubType st : tipos) {
                    List<CardInfo> l = new ArrayList<>(candidatos(st, mv));
                    l.removeIf(ci -> ci.getName().equals(p.getName()));
                    if (!l.isEmpty()) { nova = l.get(RandomUtil.nextInt(l.size())); break; }
                }
                if (nova == null) return false;
                Card carta = nova.createCard();
                if (carta == null) return false;
                Token t = CopyTokenFunction.createTokenCopy(carta, game);
                t.addAbility(HasteAbility.getInstance());
                String antes = p.getLogName();
                dono.moveCards(p, Zone.EXILED, source, game);
                t.putOntoBattlefield(1, game, source, source.getControllerId(), false, false);
                game.informPlayers(antes + " evoluiu para " + nova.getName() + ".");
            }
            return true;
        }
    }

    // ---------------- Laboratório de Aberrações: monte uma criatura juntando tipos ----------------
    public static class EmblemaAberracao extends EmblemaMesa {
        public EmblemaAberracao() {
            super("Taverna: Laboratório de Aberrações");
            mage.abilities.common.LimitedTimesPerTurnActivatedAbility a = new mage.abilities.common.LimitedTimesPerTurnActivatedAbility(Zone.COMMAND, new AberracaoEffect(), new mage.abilities.costs.mana.VariableManaCost(mage.abilities.costs.VariableCostType.NORMAL));
            a.setTiming(mage.constants.TimingRule.SORCERY);
            this.getAbilities().add(a);
        }
        private EmblemaAberracao(final EmblemaAberracao e) { super(e); }
        @Override public EmblemaAberracao copy() { return new EmblemaAberracao(this); }
    }

    public static class AberracaoEffect extends OneShotEffect {
        static final Map<Integer, List<CardInfo>> CRIATURAS = new ConcurrentHashMap<>();
        public AberracaoEffect() { super(Outcome.PutCreatureInPlay); staticText = "Criar aberração: monte uma criatura de valor de mana X escolhendo até 3 tipos (3 opções sorteadas por vez) e crie uma ficha cópia dela"; }
        private AberracaoEffect(final AberracaoEffect e) { super(e); }
        @Override public AberracaoEffect copy() { return new AberracaoEffect(this); }

        static List<CardInfo> criaturas(int mv) {
            return CRIATURAS.computeIfAbsent(mv, k -> {
                List<CardInfo> l = new ArrayList<>(); Set<String> nomes = new HashSet<>();
                for (CardInfo ci : CardRepository.instance.findCards(new CardCriteria().types(CardType.CREATURE).manaValue(mv))) {
                    try { if (!Sets.findSet(ci.getSetCode()).getSetType().isEternalLegal()) continue; } catch (Exception e) { continue; }
                    if (tipos(ci).isEmpty() || !nomes.add(ci.getName())) continue;
                    l.add(ci);
                }
                return l;
            });
        }
        static List<String> tipos(CardInfo ci) {
            List<String> t = new ArrayList<>();
            for (SubType s : ci.getSubTypes()) if (SubType.getCreatureTypes().contains(s)) t.add(s.toString());
            return t;
        }

        @Override
        public boolean apply(Game game, Ability source) {
            Player p = game.getPlayer(source.getControllerId());
            if (p == null || game.isSimulation()) return false;
            Object xo = mage.util.CardUtil.getSourceCostsTag(game, source, "X", 0);
            int x = xo instanceof Integer ? (Integer) xo : 0;
            List<CardInfo> cand = new ArrayList<>(criaturas(x));
            if (cand.isEmpty()) { game.informPlayers("Laboratório: não existe criatura de custo " + x + "."); return true; }
            List<String> pecas = new ArrayList<>();
            for (int passo = 1; passo <= 3; passo++) {
                Map<String, List<CardInfo>> porTipo = new HashMap<>();
                for (CardInfo ci : cand) for (String t : tipos(ci)) if (!pecas.contains(t)) porTipo.computeIfAbsent(t, k -> new ArrayList<>()).add(ci);
                if (porTipo.isEmpty()) break;
                List<String> ops = new ArrayList<>(porTipo.keySet());
                Collections.shuffle(ops, new Random(RandomUtil.nextInt()));
                if (ops.size() > 3) ops = ops.subList(0, 3);
                Map<String, String> chaves = new LinkedHashMap<>();
                for (String t : ops) { List<CardInfo> l = porTipo.get(t); chaves.put(t, t + "|" + l.size() + "|" + l.get(RandomUtil.nextInt(l.size())).getName()); }
                if (passo > 1) chaves.put("INVOCAR", "INVOCAR|" + cand.size() + "|" + cand.get(RandomUtil.nextInt(cand.size())).getName());
                mage.choices.ChoiceImpl ch = new mage.choices.ChoiceImpl(true);
                ch.setMessage("Laboratório · custo " + x + " · peça " + passo + " de 3");
                ch.setSubMessage(String.join(" + ", pecas) + "|" + cand.size());
                ch.setKeyChoices(chaves);
                if (!p.choose(Outcome.PutCreatureInPlay, ch, game)) break;
                String k = ch.getChoiceKey();
                if (k == null || "INVOCAR".equals(k) || !porTipo.containsKey(k)) break;
                pecas.add(k); cand = porTipo.get(k);
            }
            CardInfo nova = cand.get(RandomUtil.nextInt(cand.size()));
            Card carta = nova.createCard();
            if (carta == null) return false;
            Token t = CopyTokenFunction.createTokenCopy(carta, game);
            t.putOntoBattlefield(1, game, source, p.getId(), false, false);
            game.informPlayers(p.getLogName() + " montou uma aberração: " + (pecas.isEmpty() ? "?" : String.join(" + ", pecas)) + " = " + nova.getName() + ".");
            return true;
        }
    }

    // ---------------- Seleção Natural: só a criatura que você escolher evolui, se quiser ----------------
    public static class EmblemaSelecao extends EmblemaMesa {
        public EmblemaSelecao() { super("Taverna: Seleção Natural"); this.getAbilities().add(new SelecaoAbility()); }
        private EmblemaSelecao(final EmblemaSelecao e) { super(e); }
        @Override public EmblemaSelecao copy() { return new EmblemaSelecao(this); }
    }

    public static class SelecaoAbility extends TriggeredAbilityImpl {
        public SelecaoAbility() {
            super(Zone.COMMAND, new SelecaoEffect(), true);   // "você pode"
            addTarget(new mage.target.common.TargetControlledCreaturePermanent());
        }
        private SelecaoAbility(final SelecaoAbility a) { super(a); }
        @Override public SelecaoAbility copy() { return new SelecaoAbility(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.UPKEEP_STEP_PRE; }
        @Override public boolean checkTrigger(GameEvent event, Game game) { return game.isActivePlayer(getControllerId()); }
        @Override public String getRule() { return "No começo da sua manutenção, você pode escolher uma criatura sua (menos o comandante). Ela evolui: vira uma criatura aleatória de um dos seus tipos com valor de mana 1 maior, com ímpeto."; }
    }

    public static class SelecaoEffect extends OneShotEffect {
        public SelecaoEffect() { super(Outcome.Benefit); staticText = "a criatura escolhida evolui"; }
        private SelecaoEffect(final SelecaoEffect e) { super(e); }
        @Override public SelecaoEffect copy() { return new SelecaoEffect(this); }
        @Override
        public boolean apply(Game game, Ability source) {
            Player dono = game.getPlayer(source.getControllerId());
            Permanent p = game.getPermanent(getTargetPointer().getFirst(game, source));
            if (dono == null || p == null || game.isSimulation()) return false;
            if (dono.getCommandersIds().contains(p.getId())) { game.informPlayers("Seleção Natural: o comandante não evolui."); return false; }
            if (!EvolucaoEffect.evoluir(game, source, dono, p)) game.informPlayers("Seleção Natural: " + p.getLogName() + " não tem para onde evoluir.");
            return true;
        }
    }

    public static class EmblemaBolsa extends EmblemaMesa {
        public EmblemaBolsa(String cores) {
            super("Taverna: Bolsa de ferramentas");
            this.getAbilities().add(new BolsaAbility(cores));
        }
        private EmblemaBolsa(final EmblemaBolsa e) { super(e); }
        @Override public EmblemaBolsa copy() { return new EmblemaBolsa(this); }
    }

    public static class BolsaAbility extends TriggeredAbilityImpl {
        public BolsaAbility(String cores) { super(Zone.COMMAND, new BolsaEffect(cores), false); }
        private BolsaAbility(final BolsaAbility a) { super(a); }
        @Override public BolsaAbility copy() { return new BolsaAbility(this); }
        @Override public boolean checkEventType(GameEvent event, Game game) { return event.getType() == GameEvent.EventType.DRAW_STEP_POST; }
        @Override public boolean checkTrigger(GameEvent event, Game game) { return game.isActivePlayer(getControllerId()); }
        @Override public String getRule() { return "Depois da compra de cada turno seu, abra a Bolsa de ferramentas: escolha 1 de 3 cartas para a mão. O custo sobe com os seus turnos (1-2, 3-4, 5-6, 7+)."; }
    }

    public static class BolsaEffect extends OneShotEffect {
        static final Map<Integer, List<CardInfo>> CACHE = new ConcurrentHashMap<>();
        static final Set<String> BANIDAS = new HashSet<>(Arrays.asList(
            "Ancestral Recall", "Balance", "Biorhythm", "Black Lotus", "Braids, Cabal Minion", "Channel", "Chaos Orb", "Coalition Victory",
            "Emrakul, the Aeons Torn", "Erayo, Soratami Ascendant", "Falling Star", "Fastbond", "Flash", "Gifts Ungiven", "Golos, Tireless Pilgrim",
            "Griselbrand", "Hullbreacher", "Iona, Shield of Emeria", "Karakas", "Leovold, Emissary of Trest", "Library of Alexandria", "Limited Resources",
            "Lutri, the Spellchaser", "Mox Emerald", "Mox Jet", "Mox Pearl", "Mox Ruby", "Mox Sapphire", "Panoptic Mirror", "Paradox Engine",
            "Primeval Titan", "Prophet of Kruphix", "Recurring Nightmare", "Rofellos, Llanowar Emissary", "Shahrazad", "Sundering Titan",
            "Sylvan Primordial", "Time Vault", "Time Walk", "Tinker", "Tolarian Academy", "Trade Secrets", "Upheaval", "Worldfire", "Yawgmoth's Bargain",
            "Dockside Extortionist", "Jeweled Lotus", "Mana Crypt", "Nadu, Winged Wisdom"));
        final String cores;
        public BolsaEffect(String cores) { super(Outcome.DrawCard); this.cores = cores == null ? "" : cores.toUpperCase(); staticText = "abra a Bolsa de ferramentas"; }
        private BolsaEffect(final BolsaEffect e) { super(e); this.cores = e.cores; }
        @Override public BolsaEffect copy() { return new BolsaEffect(this); }

        static List<CardInfo> doCusto(int mv) {
            return CACHE.computeIfAbsent(mv, x -> {
                Calendar c = Calendar.getInstance(); c.set(2010, Calendar.JANUARY, 1); Date corte = c.getTime();
                CardCriteria cc = new CardCriteria().notTypes(CardType.LAND);
                if (mv < 7) cc.manaValue(mv);
                List<CardInfo> l = new ArrayList<>();
                Set<String> nomes = new HashSet<>();
                for (CardInfo ci : CardRepository.instance.findCards(cc)) {
                    if (mv >= 7 && ci.getManaValue() < 7) continue;
                    if (ci.getTypes().isEmpty() || ci.getTypes().contains(CardType.LAND) || BANIDAS.contains(ci.getName())) continue;
                    try {
                        mage.cards.ExpansionSet set = Sets.findSet(ci.getSetCode());
                        if (set == null || !set.getSetType().isEternalLegal() || set.getReleaseDate() == null || set.getReleaseDate().before(corte)) continue;
                    } catch (Exception e) { continue; }
                    List<String> regras = ci.getRules();
                    if (regras != null && regras.toString().toLowerCase().contains("ante")
                            && regras.toString().toLowerCase().matches(".*\\bante\\b.*")) continue;
                    if (nomes.add(ci.getName())) l.add(ci);
                }
                return l;
            });
        }

        boolean coresOk(CardInfo ci) {
            mage.ObjectColor cor = ci.getColor();
            if (cor == null || cor.isColorless()) return true;
            if (cor.isWhite() && cores.indexOf('W') < 0) return false;
            if (cor.isBlue() && cores.indexOf('U') < 0) return false;
            if (cor.isBlack() && cores.indexOf('B') < 0) return false;
            if (cor.isRed() && cores.indexOf('R') < 0) return false;
            if (cor.isGreen() && cores.indexOf('G') < 0) return false;
            return true;
        }

        static int grupo(CardInfo ci) {
            List<CardType> t = ci.getTypes();
            if (t.contains(CardType.CREATURE)) return 0;
            if (t.contains(CardType.INSTANT) || t.contains(CardType.SORCERY)) return 1;
            return 2;
        }

        @Override
        public boolean apply(Game game, Ability source) {
            Player eu = game.getPlayer(source.getControllerId());
            if (eu == null || game.isSimulation()) return false;
            String cont = "taverna:bolsa:" + eu.getId();
            Integer n = (Integer) game.getState().getValue(cont);
            n = (n == null ? 0 : n) + 1;
            game.getState().setValue(cont, n);
            int[] custos = n <= 3 ? new int[]{1, 2} : n <= 6 ? new int[]{3, 4} : n <= 9 ? new int[]{5, 6} : new int[]{7};
            boolean raras = n >= 7;
            List<CardInfo> pool = new ArrayList<>();
            for (int mv : custos) for (CardInfo ci : doCusto(mv)) {
                if (!coresOk(ci)) continue;
                if (raras && (ci.getRarity() == mage.constants.Rarity.COMMON || ci.getRarity() == mage.constants.Rarity.LAND)) continue;
                pool.add(ci);
            }
            if (pool.isEmpty()) return false;
            Collections.shuffle(pool, new Random(RandomUtil.nextInt(Integer.MAX_VALUE)));
            List<CardInfo> escolha = new ArrayList<>();
            for (int g = 0; g < 3; g++) for (CardInfo ci : pool) if (grupo(ci) == g) { escolha.add(ci); break; }
            for (CardInfo ci : pool) { if (escolha.size() >= 3) break; if (!escolha.contains(ci)) escolha.add(ci); }
            Collections.shuffle(escolha);
            Set<Card> novas = new LinkedHashSet<>();
            for (CardInfo ci : escolha) { Card c = ci.createCard(); if (c != null) novas.add(c); }
            if (novas.isEmpty()) return false;
            game.loadCards(novas, eu.getId());
            mage.cards.Cards opcoes = new mage.cards.CardsImpl(novas);
            mage.target.TargetCard alvo = new mage.target.TargetCard(0, 1, Zone.ALL, new mage.filter.FilterCard("Bolsa de ferramentas · seu turno " + n + ": escolha uma carta para a mão"));
            alvo.withNotTarget(true);
            Card pega = null;
            if (eu.isComputer()) {
                int mana = game.getBattlefield().getAllActivePermanents(StaticFilters.FILTER_LAND, eu.getId(), game).size() + 1;
                for (Card c : novas) if (c.getManaValue() <= mana && (pega == null || c.getManaValue() > pega.getManaValue())) pega = c;
                if (pega == null) pega = novas.iterator().next();
            } else if (eu.choose(Outcome.DrawCard, opcoes, alvo, source, game) && alvo.getFirstTarget() != null) {
                pega = game.getCard(alvo.getFirstTarget());
            }
            if (pega == null) { game.informPlayers(eu.getLogName() + " fechou a Bolsa de ferramentas sem pegar nada."); return true; }
            eu.moveCards(pega, Zone.HAND, source, game);
            game.informPlayers(eu.getLogName() + " tirou " + pega.getName() + " da Bolsa de ferramentas.");
            return true;
        }
    }

    /** Devolve do cemitério e avisa no log (a Mesa usa a frase para a animação). */
    public static class VoltaEffect extends ReturnFromGraveyardToBattlefieldTargetEffect {
        public VoltaEffect() { super(); }
        private VoltaEffect(final VoltaEffect e) { super(e); }
        @Override public VoltaEffect copy() { return new VoltaEffect(this); }
        @Override
        public boolean apply(Game game, Ability source) {
            Card c = game.getCard(getTargetPointer().getFirst(game, source));
            String nome = c == null ? null : c.getName();
            boolean ok = super.apply(game, source);
            if (ok && nome != null) game.informPlayers(nome + " voltou do cemitério.");
            return ok;
        }
    }
}
