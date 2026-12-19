package mage.game;

import mage.abilities.Ability;
import mage.abilities.TriggeredAbilities;
import mage.abilities.TriggeredAbility;
import mage.abilities.effects.*;
import mage.abilities.effects.common.continuous.PlayAdditionalLandsAllEffect;
import mage.ApprovingObject;
import mage.constants.AsThoughEffectType;
import mage.constants.EffectType;
import mage.constants.PhaseStep;
import mage.game.events.BatchEvent;
import mage.game.events.GameEvent;
import mage.game.permanent.Permanent;
import mage.game.stack.StackObject;
import mage.players.Player;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.regex.Pattern;

/**
 * "É o seu turno?" para as cartas do Two-Headed Giant (ver MesaCabecasJogo.getActivePlayerId). A carta compara quem a controla com
 * "o" jogador ativo, e o turno é dos dois do time: a resposta certa não é quem está com a vez, é quem controla a carta que pergunta.
 * O XMage não diz ao jogo quem pergunta. Ele percorre as habilidades uma a uma antes de usar cada efeito, então as listas daqui
 * anotam de quem é a habilidade da vez, e só enquanto o motor está percorrendo.
 */
class MesaCabecasEfeitos extends ContinuousEffects {

    /** de quem é a habilidade que está sendo conferida agora, neste fio */
    private static class Pergunta {
        boolean aberta;
        Ability quem;
        GameEvent evento;   // nos gatilhos
    }
    private static final ThreadLocal<Pergunta> PERGUNTA = ThreadLocal.withInitial(Pergunta::new);

    /** estas falam do turno de OUTRO jogador: quem conjura, ou cada um no seu. Para elas vale quem está com a vez. */
    private static final Set<String> DE_OUTRO = new HashSet<>(Arrays.asList("DefenseGridCostModificationEffect", "ShareTheSpoilsPlayExiledCardEffect", "WeftwalkingEffect", "PlayAdditionalLandsAllEffect"));
    private static final Pattern TURNO_DE_OUTRO = Pattern.compile("\\b(their|that player's) (own )?turn", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORA_DO_SEU = Pattern.compile("\\b(not|isn't) your turn", Pattern.CASE_INSENSITIVE);

    /** quem do time ativo pergunta, ou null se não dá para dizer (e aí vale a regra geral do jogo) */
    static UUID quemPergunta(MesaCabecasJogo jogo, UUID ativo, UUID parceiro) {
        Pergunta p = PERGUNTA.get();
        if (!p.aberta || p.quem == null) return null;
        UUID dono = p.quem.getControllerId();
        if (dono == null) return null;
        if (dono.equals(ativo) || dono.equals(parceiro)) {
            return p.evento != null && TURNO_DE_OUTRO.matcher(p.quem.getRule()).find() ? null : dono;
        }
        return p.evento == null ? null : atacante(jogo, p.evento, ativo, parceiro);
    }

    /** ao levar dano de combate, "o jogador atacante" é o dono da criatura, e não o time */
    private static UUID atacante(MesaCabecasJogo jogo, GameEvent evento, UUID ativo, UUID parceiro) {
        if (evento.getType() != GameEvent.EventType.DAMAGED_PLAYER && evento.getType() != GameEvent.EventType.DAMAGED_BATCH_FOR_ONE_PLAYER) return null;
        Collection<UUID> fontes = evento instanceof BatchEvent ? ((BatchEvent<?>) evento).getSourceIds() : Collections.singleton(evento.getSourceId());
        UUID achado = null;
        for (UUID fonte : fontes) {
            UUID dono = jogo.getControllerId(fonte);
            if (dono != null && (dono.equals(ativo) || achado == null && dono.equals(parceiro))) achado = dono;
        }
        return achado;
    }

    /** "Se não for o seu turno": o aviso do parceiro não pode fazer disparar no turno do próprio time */
    static boolean soForaDoSeuTurno(TriggeredAbility a) { return FORA_DO_SEU.matcher(a.getRule()).find(); }

    // ---------- efeitos contínuos ----------
    private static final Field[] LISTAS;
    private static final Field COMO_SE;
    static {
        try {
            LISTAS = new Field[]{ContinuousEffects.class.getDeclaredField("layeredEffects"), ContinuousEffects.class.getDeclaredField("continuousRuleModifyingEffects"),
                    ContinuousEffects.class.getDeclaredField("replacementEffects"), ContinuousEffects.class.getDeclaredField("preventionEffects"),
                    ContinuousEffects.class.getDeclaredField("requirementEffects"), ContinuousEffects.class.getDeclaredField("restrictionEffects"),
                    ContinuousEffects.class.getDeclaredField("restrictionUntapNotMoreThanEffects"), ContinuousEffects.class.getDeclaredField("costModificationEffects"),
                    ContinuousEffects.class.getDeclaredField("spliceCardEffects")};
            for (Field f : LISTAS) f.setAccessible(true);
            COMO_SE = ContinuousEffects.class.getDeclaredField("asThoughEffectsMap");
            COMO_SE.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("O XMage mudou onde guarda os efeitos contínuos", e);
        }
    }

    /** a lista do XMage, que anota de quem é cada habilidade que entrega */
    private static class Lista<T extends ContinuousEffect> extends ContinuousEffectsList<T> {
        Lista(ContinuousEffectsList<T> l) { super(l); }

        @Override
        public Lista<T> copy() { return new Lista<>(this); }

        @Override
        public Set<Ability> getAbility(UUID efeito) {
            Set<Ability> s = super.getAbility(efeito);
            Pergunta p = PERGUNTA.get();
            if (!p.aberta || s == null || s.isEmpty()) return s;
            boolean anota = true;
            for (T e : this) if (e.getId().equals(efeito)) { anota = !DE_OUTRO.contains(e.getClass().getSimpleName()); break; }
            return new Anotadas(s, anota ? p : null);
        }
    }

    private static class Anotadas extends AbstractSet<Ability> {
        private final Set<Ability> s;
        private final Pergunta p;
        Anotadas(Set<Ability> s, Pergunta p) { this.s = s; this.p = p; }

        @Override
        public int size() { return s.size(); }

        @Override
        public boolean contains(Object o) { return s.contains(o); }

        @Override
        public Iterator<Ability> iterator() {
            Iterator<Ability> i = s.iterator();
            return new Iterator<Ability>() {
                @Override
                public boolean hasNext() {
                    boolean tem = i.hasNext();
                    if (!tem) PERGUNTA.get().quem = null;
                    return tem;
                }
                @Override
                public Ability next() {
                    Ability a = i.next();
                    PERGUNTA.get().quem = p == null ? null : a;
                    return a;
                }
                @Override
                public void remove() { i.remove(); }
            };
        }
    }

    MesaCabecasEfeitos(ContinuousEffects e) {
        super(e);
        try {
            allEffectsLists.clear();
            for (Field f : LISTAS) {
                f.set(this, anotar((ContinuousEffectsList<?>) f.get(this)));
                allEffectsLists.add((ContinuousEffectsList<?>) f.get(this));
            }
        } catch (IllegalAccessException x) { throw new IllegalStateException(x); }
        for (Map.Entry<AsThoughEffectType, ContinuousEffectsList<?>> m : comoSe().entrySet()) {
            m.setValue(anotar(m.getValue()));
            allEffectsLists.add(m.getValue());
        }
    }

    @Override
    public MesaCabecasEfeitos copy() { return new MesaCabecasEfeitos(this); }

    private static <T extends ContinuousEffect> ContinuousEffectsList<T> anotar(ContinuousEffectsList<T> l) { return l instanceof Lista ? l : new Lista<>(l); }

    @SuppressWarnings("unchecked")
    private Map<AsThoughEffectType, ContinuousEffectsList<?>> comoSe() {
        try { return (Map<AsThoughEffectType, ContinuousEffectsList<?>>) COMO_SE.get(this); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    @Override
    public synchronized void addEffect(ContinuousEffect effect, Ability source) {
        if (effect != null && effect.getEffectType() == EffectType.ASTHOUGH) {   // a lista de cada tipo nasce no primeiro uso
            Map<AsThoughEffectType, ContinuousEffectsList<?>> m = comoSe();
            AsThoughEffectType t = ((AsThoughEffect) effect).getAsThoughEffectType();
            if (!m.containsKey(t)) {
                m.put(t, new Lista<>(new ContinuousEffectsList<>()));
                allEffectsLists.add(m.get(t));
            }
        }
        super.addEffect(effect, source);
    }

    private interface Conta<T> { T faz(); }

    private static <T> T perguntando(boolean aberta, Ability quem, GameEvent evento, Conta<T> c) {
        Pergunta p = PERGUNTA.get();
        boolean antes = p.aberta;
        Ability quemAntes = p.quem;
        GameEvent eventoAntes = p.evento;
        p.aberta = aberta; p.quem = quem; p.evento = evento;
        try { return c.faz(); } finally { p.aberta = antes; p.quem = quemAntes; p.evento = eventoAntes; }
    }
    private static <T> T perguntando(Conta<T> c) { return perguntando(true, null, null, c); }

    /** "não desvira na etapa de desvirar de quem a controla" fala da etapa, que é de um de cada vez */
    private static <T> T foraDoDesvirar(Game game, Conta<T> c) { return perguntando(game.getTurnStepType() != PhaseStep.UNTAP, null, null, c); }

    @Override
    public synchronized void apply(Game game) {
        perguntando(() -> { super.apply(game); return null; });
        if (game instanceof MesaCabecasJogo) paraOParceiro((MesaCabecasJogo) game);
    }

    /** "Cada jogador, no turno dele": o XMage só dá ao jogador ativo, e aqui são dois */
    private void paraOParceiro(MesaCabecasJogo game) {
        for (ContinuousEffect e : getLayeredEffects(game, "mesa")) {
            if (!(e instanceof PlayAdditionalLandsAllEffect) && !e.getClass().getSimpleName().equals("WeftwalkingEffect")) continue;
            for (Ability a : getLayeredEffectAbilities(e)) {
                if (a.isInUseableZone(game, null, null)) game.comOParceiroDoAtivo(() -> e.apply(game, a));
            }
        }
    }

    @Override
    public synchronized List<ContinuousEffect> getLayeredEffects(Game game, String grupo) {
        List<ContinuousEffect> l = super.getLayeredEffects(game, grupo);
        PERGUNTA.get().quem = null;   // ele para no meio da lista
        return l;
    }

    @Override
    public boolean replaceEvent(GameEvent event, Game game) { return perguntando(() -> super.replaceEvent(event, game)); }

    @Override
    public boolean preventedByRuleModification(GameEvent event, Ability targetAbility, Game game, boolean silentMode) {
        return foraDoDesvirar(game, () -> super.preventedByRuleModification(event, targetAbility, game, silentMode));
    }

    @Override
    public void costModification(Ability ability, Game game) { perguntando(() -> { super.costModification(ability, game); return null; }); }

    @Override
    public Set<ApprovingObject> asThough(UUID objectId, AsThoughEffectType type, Ability affectedAbility, UUID controllerId, Game game) {
        return perguntando(() -> super.asThough(objectId, type, affectedAbility, controllerId, game));
    }

    @Override
    public Map<RequirementEffect, Set<Ability>> getApplicableRequirementEffects(Permanent permanent, boolean playerRelated, Game game) {
        return perguntando(() -> super.getApplicableRequirementEffects(permanent, playerRelated, game));
    }

    @Override
    public Map<RestrictionEffect, Set<Ability>> getApplicableRestrictionEffects(Permanent permanent, Game game) {
        return foraDoDesvirar(game, () -> super.getApplicableRestrictionEffects(permanent, game));
    }

    // ---------- gatilhos ----------
    static class Gatilhos extends TriggeredAbilities {
        private static final Method CONFERE;
        static {
            try {
                CONFERE = TriggeredAbilities.class.getDeclaredMethod("checkTrigger", TriggeredAbility.class, GameEvent.class, Game.class);
                CONFERE.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("O XMage mudou como confere os gatilhos", e);
            }
        }

        Gatilhos(TriggeredAbilities t) { super(t); }

        @Override
        public Gatilhos copy() { return new Gatilhos(this); }

        /** o mesmo do XMage, sem a checagem de integridade (que vem desligada), dizendo de quem é cada gatilho */
        @Override
        public void checkTriggers(GameEvent event, Game game) {
            for (TriggeredAbility a : new ArrayList<>(values())) {
                if (!a.checkEventType(event, game)) continue;
                perguntando(true, a, event, () -> {
                    try { CONFERE.invoke(this, a, event, game); }
                    catch (InvocationTargetException e) {
                        if (e.getCause() instanceof RuntimeException) throw (RuntimeException) e.getCause();
                        if (e.getCause() instanceof Error) throw (Error) e.getCause();
                        throw new IllegalStateException(e.getCause());
                    } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
                    return null;
                });
            }
        }
    }
}
