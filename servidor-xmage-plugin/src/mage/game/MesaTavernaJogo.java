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

    public MesaTavernaJogo(MultiplayerAttackOption attackOption, RangeOfInfluence range, Mulligan mulligan, int startLife, int startHandSize, String modo) {
        super(attackOption, range, mulligan, startLife, startHandSize);
        this.modo = modo == null ? "" : modo;
    }

    protected MesaTavernaJogo(final MesaTavernaJogo game) {
        super(game);
        this.modo = game.modo;
        this.coresBolsa.putAll(game.coresBolsa);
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
        if (n.contains("bolsa")) return "bolsa";
        return "";
    }

    @Override
    protected void init(UUID choosingPlayerId) {
        super.init(choosingPlayerId);
        for (Player p : getPlayers().values()) {
            MageObject fonte = null;
            for (UUID id : p.getCommandersIds()) { fonte = getCard(id); if (fonte != null) break; }
            if (fonte == null) fonte = p.getLibrary().getFromTop(this);
            if (fonte == null) continue;
            Emblem e = modo.equals("pressa") ? new EmblemaPressa() : modo.equals("mana") ? new EmblemaMana() : modo.equals("volta") ? new EmblemaVolta() : modo.equals("evolucao") ? new EmblemaEvolucao() : modo.equals("bolsa") ? new EmblemaBolsa(coresBolsa.getOrDefault(p.getName(), "")) : null;
            if (e != null) addEmblem(e, fonte, p.getId());
        }
        if (modo.equals("pressa")) informPlayers("Taverna · Pressa geral: todas as criaturas têm ímpeto.");
        if (modo.equals("mana")) informPlayers("Taverna · Mana em dobro: cada terreno virado para gerar mana gera uma a mais.");
        if (modo.equals("bolsa")) informPlayers("Taverna · Bolsa de ferramentas: no começo de cada turno seu, depois da compra, escolha 1 de 3 cartas para a mão.");
        if (modo.equals("evolucao")) informPlayers("Taverna · Teoria da Evolução: no começo do seu turno, suas criaturas evoluem para outra do mesmo tipo com +1 de valor de mana, com ímpeto. O comandante não evolui.");
        if (modo.equals("volta")) informPlayers("Taverna · A Volta dos que Não Foram: a cada 2 turnos seus, devolva uma criatura do seu cemitério para o campo.");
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
            for (Permanent p : criaturas) {
                if (dono.getCommandersIds().contains(p.getId())) continue;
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
                if (nova == null) continue;
                Card carta = nova.createCard();
                if (carta == null) continue;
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
