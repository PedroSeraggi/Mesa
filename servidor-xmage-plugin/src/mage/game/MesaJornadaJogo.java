package mage.game;

import mage.abilities.Ability;
import mage.abilities.common.SimpleStaticAbility;
import mage.abilities.effects.common.InfoEffect;
import mage.abilities.effects.common.continuous.BoostAllEffect;
import mage.cards.Card;
import mage.constants.Duration;
import mage.constants.MultiplayerAttackOption;
import mage.constants.PhaseStep;
import mage.constants.RangeOfInfluence;
import mage.constants.Zone;
import mage.filter.common.FilterAttackingCreature;
import mage.game.events.GameEvent;
import mage.game.events.ZoneChangeEvent;
import mage.game.mulligan.Mulligan;
import mage.game.permanent.Permanent;
import mage.game.permanent.PermanentImpl;
import mage.game.permanent.PermanentToken;
import mage.players.Player;
import mage.util.CardUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A Jornada: uma luta só com criaturas, sem mão, sem mana e sem compra. As criaturas começam na mesa; o dano fica nelas até a luta acabar;
 * quem derrota inimigos ganha experiência (a evolução acontece entre as lutas, na tela); as joias são fichas que se quebram a qualquer momento.
 * O inimigo recebe um reforço por turno e, da rodada FECHA em diante, a arena fecha: quem começa o turno perde vida, cada vez mais.
 *
 * Tudo o que muda de uma luta para outra chega no nome da mesa (MatchOptions.getName), montado pela ponte:
 *   Jornada|v=20|i=10|t=M10:12/0/0,LEA:5/1/1|e=M10:145,...|f=M10:150,...|j=rubi,esmeralda,perola
 *   v vida do jogador, i vida do inimigo, t time (carta/xp/desmaiou na luta anterior), e inimigos, f fila de reforços, j joias
 */
public class MesaJornadaJogo extends CommanderFreeForAll {

    public static final String PREFIXO = "Jornada|";
    static final int FECHA = Integer.getInteger("mesa.jornada.fecha", 5), REFORCO = Integer.getInteger("mesa.jornada.reforco", 4), MAX_MESA = 7, IMPETO = Integer.getInteger("mesa.jornada.impeto", 1), XP_BASE = Integer.getInteger("mesa.jornada.xpbase", 1);
    static final int XP_DERROTA = 2, XP_AJUDA = 1, XP_FERIR = 1, XP_FICAR = 1;

    private final String config;
    private UUID heroi, inimigo;

    public MesaJornadaJogo(String config, Mulligan mulligan) {
        super(MultiplayerAttackOption.MULTIPLE, RangeOfInfluence.ALL, mulligan, 20, 0);
        this.config = config;
        MesaCombate.por(this);
    }
    protected MesaJornadaJogo(final MesaJornadaJogo g) { super(g); this.config = g.config; this.heroi = g.heroi; this.inimigo = g.inimigo; }
    @Override public MesaJornadaJogo copy() { return new MesaJornadaJogo(this); }

    static Map<String, String> ler(String config) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String x : config.split("\\|")) { int i = x.indexOf('='); if (i > 0) m.put(x.substring(0, i), x.substring(i + 1)); }
        return m;
    }
    /** experiência para evoluir: cresce um pouco a cada evolução */
    public static int precisa(int valorDeMana) { return Math.max(1, valorDeMana) + XP_BASE; }

    static Ability fonte(Player p) {
        Ability a = new SimpleStaticAbility(Zone.OUTSIDE, new InfoEffect("a jornada"));
        a.setControllerId(p.getId());
        return a;
    }

    // ---------------- começo ----------------
    @Override
    protected void init(UUID choosingPlayerId) {
        List<Player> l = new ArrayList<>(getPlayers().values());
        if (!l.get(0).isHuman() && l.get(1).isHuman()) Collections.reverse(l);   // o XMage embaralha a ordem: o herói é a pessoa; numa luta só de bots, o primeiro
        heroi = l.get(0).getId(); inimigo = l.get(1).getId();
        startingPlayerId = heroi;
        super.init(choosingPlayerId);
        Map<String, String> c = ler(config);
        Player eu = getPlayer(heroi), ele = getPlayer(inimigo);
        eu.initLife(Integer.parseInt(c.getOrDefault("v", "20"))); ele.initLife(Integer.parseInt(c.getOrDefault("i", "10")));
        getState().setValue("jornada:ativa", "sim");
        int n = 0;
        for (String s : lista(c.get("t"))) {
            String[] x = s.split("/"); Card k = tirar(eu, x[0]); if (k == null) { n++; continue; }
            CardUtil.putCardOntoBattlefieldWithEffects(fonte(eu), this, k, eu, false);
            getState().setValue("jornada:n:" + k.getId(), n);
            getState().setValue("jornada:xp:" + k.getId(), x.length > 1 ? Integer.parseInt(x[1]) : 0);
            getState().setValue("jornada:time:" + n, k.getId().toString());
            Permanent p = getPermanent(k.getId());
            if (p != null && x.length > 2 && "1".equals(x[2])) por(p, p.getToughness().getValue() / 2);   // desmaiou na luta passada: volta com metade da vida
            n++;
        }
        getState().setValue("jornada:total", n);
        for (String s : lista(c.get("e"))) { Card k = tirar(ele, s); if (k != null) CardUtil.putCardOntoBattlefieldWithEffects(fonte(ele), this, k, ele, false); }
        StringBuilder fila = new StringBuilder();
        for (String s : lista(c.get("f"))) { Card k = tirar(ele, s); if (k != null) fila.append(k.getId()).append(';'); }
        getState().setValue("jornada:fila", fila.toString());
        for (String s : lista(c.get("j"))) { MesaJornadaJoias.Joia t = MesaJornadaJoias.criar(s); if (t != null) t.putOntoBattlefield(1, this, fonte(eu), heroi); }
        getState().setValue("jornada:impeto", IMPETO);
        if (IMPETO > 0) addEffect(new BoostAllEffect(IMPETO, 0, Duration.EndOfGame, new FilterAttackingCreature("criaturas atacantes"), false), fonte(eu));   // quem ataca bate mais forte: sem isso os dois lados só esperavam
        applyEffects();
        for (Permanent p : getBattlefield().getAllActivePermanents(heroi)) mostrar(p);
        avisarFila();
        saveState(false);
    }
    private static String[] lista(String s) { return s == null || s.isEmpty() ? new String[0] : s.split(","); }
    /** tira do grimório a carta "SET:número" (a mesma carta pode aparecer mais de uma vez) */
    private Card tirar(Player p, String chave) {
        for (Card k : p.getLibrary().getCards(this)) {
            if (!(k.getExpansionSetCode() + ":" + k.getCardNumber()).equals(chave)) continue;
            p.getLibrary().remove(k.getId(), this); return k;
        }
        return null;
    }
    private void avisarFila() {   // a tela mostra quem vem a seguir
        StringBuilder s = new StringBuilder();
        for (UUID id : fila()) { Card k = getCard(id); if (k != null) s.append(s.length() > 0 ? ", " : "").append(k.getName()).append(" [").append(k.getExpansionSetCode()).append(':').append(k.getCardNumber()).append(']'); }
        informPlayers("Jornada: fila " + (s.length() == 0 ? "vazia" : s.toString()));
    }
    private List<UUID> fila() {
        List<UUID> l = new ArrayList<>(); String f = (String) getState().getValue("jornada:fila");
        if (f != null) for (String s : f.split(";")) if (!s.isEmpty()) l.add(UUID.fromString(s));
        return l;
    }

    // ---------------- vida que fica marcada ----------------
    @Override
    public boolean replaceEvent(GameEvent e) {
        switch (e.getType()) {
            case REMOVE_DAMAGE_EOT: return true;   // o ferimento só some quando a luta acaba
            case DRAW_CARD: return true;   // ninguém compra (o grimório é vazio)
            default: return super.replaceEvent(e);
        }
    }
    /** o XMage só sabe tirar todo o dano; aqui a criatura fica com exatamente n de dano, sem disparar nada */
    static void por(Permanent p, int n) {
        try { java.lang.reflect.Field f = PermanentImpl.class.getDeclaredField("damage"); f.setAccessible(true); f.setInt(p, Math.max(0, n)); }
        catch (ReflectiveOperationException x) { throw new IllegalStateException("Jornada: o XMage mudou o campo damage", x); }
    }

    // ---------------- experiência ----------------
    private Integer num(String k) { Object o = getState().getValue(k); return o instanceof Integer ? (Integer) o : null; }
    private void mostrar(Permanent p) {
        Integer xp = num("jornada:xp:" + p.getId()), n = num("jornada:n:" + p.getId());
        if (xp != null && n != null) p.addInfo("jornada", "Experiência: " + Math.min(xp, precisa(p.getManaValue())) + " de " + precisa(p.getManaValue()) + " (" + (n + 1) + ")", this);
    }
    private void ganhar(UUID id, int quanto, String motivo) {
        Integer xp = num("jornada:xp:" + id); Card k = getCard(id);
        if (xp == null || k == null) return;
        getState().setValue("jornada:xp:" + id, xp + quanto);
        Permanent p = getPermanent(id); if (p != null) mostrar(p);
        int max = precisa(k.getManaValue());
        informPlayers("Jornada: " + k.getName() + " (" + (num("jornada:n:" + id) + 1) + ") +" + quanto + " de experiência, " + motivo + (xp < max && xp + quanto >= max ? ". Pronta para evoluir!" : "."));
    }
    private void observar(GameEvent e) {
        if (inimigo == null) return;
        if (e.getType() == GameEvent.EventType.DAMAGED_PERMANENT) {
            Permanent v = getPermanent(e.getTargetId());
            if (v == null || !v.isControlledBy(inimigo) || num("jornada:xp:" + e.getSourceId()) == null) return;
            String k = "jornada:feriu:" + v.getId(), l = (String) getState().getValue(k), s = e.getSourceId().toString();
            getState().setValue(k, (l == null ? "" : l.replace(s + ";", "")) + s + ";");   // o último da lista deu o golpe mais recente
        } else if (e.getType() == GameEvent.EventType.DAMAGED_PLAYER) {
            if (!inimigo.equals(e.getTargetId()) || num("jornada:xp:" + e.getSourceId()) == null || getState().getValue("jornada:tocou:" + e.getSourceId()) != null) return;
            getState().setValue("jornada:tocou:" + e.getSourceId(), "sim");
            ganhar(e.getSourceId(), XP_FERIR, "acertou o inimigo");   // uma vez por luta
        } else if (e.getType() == GameEvent.EventType.ZONE_CHANGE && e instanceof ZoneChangeEvent) {
            ZoneChangeEvent z = (ZoneChangeEvent) e; Permanent v = z.getTarget();
            if (!z.isDiesEvent() || v == null || !v.isControlledBy(inimigo) || !v.isCreature(this)) return;
            String l = (String) getState().getValue("jornada:feriu:" + v.getId());
            if (l == null) return;
            String[] q = l.split(";");
            for (int i = 0; i < q.length; i++) if (!q[i].isEmpty()) ganhar(UUID.fromString(q[i]), i == q.length - 1 ? v instanceof PermanentToken ? 1 : XP_DERROTA : XP_AJUDA, (i == q.length - 1 ? "derrotou " : "ajudou contra ") + v.getName());
        }
    }
    @Override public void fireEvent(GameEvent e) { observar(e); super.fireEvent(e); }
    @Override public void addSimultaneousEvent(GameEvent e) { observar(e); super.addSimultaneousEvent(e); }

    // ---------------- fim ----------------
    @Override
    protected boolean checkStateBasedActions() {
        if (inimigo != null && !isSimulation() && getState().getValue("jornada:ativa") != null && getState().getValue("jornada:fim") == null) {
            Player eu = getPlayer(heroi), ele = getPlayer(inimigo);
            if (eu != null && ele != null && (eu.getLife() <= 0 || ele.getLife() <= 0)) {
                super.checkStateBasedActions();   // primeiro morre quem tinha que morrer neste golpe
                if (getState().getValue("jornada:fim") == null) relatorio(eu, eu.getLife() > 0);
            }
        }
        return super.checkStateBasedActions();
    }
    /** a última linha da luta, para a tela guardar o time: Jornada: fim venceu=1 vida=14 time=3/1,5/0,2/1 (xp/ficou de pé) */
    private void relatorio(Player eu, boolean venceu) {
        getState().setValue("jornada:fim", "sim");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < num("jornada:total"); i++) {
            String id = (String) getState().getValue("jornada:time:" + i); boolean dePe = id != null && getPermanent(UUID.fromString(id)) != null;
            int xp = id == null ? 0 : num("jornada:xp:" + id) + (dePe ? XP_FICAR : 0);
            s.append(i > 0 ? "," : "").append(xp).append('/').append(dePe ? 1 : 0);
        }
        informPlayers("Jornada: fim venceu=" + (venceu ? 1 : 0) + " vida=" + Math.max(0, eu.getLife()) + " time=" + s);
    }

    // ---------------- ritmo ----------------
    /**
     * Sem mão nem mana, quase todo passo é vazio. Aqui os passos correm sozinhos (as habilidades disparadas também) e o jogador só é chamado onde
     * uma joia faz diferença: na fase principal dele e depois dos bloqueios.
     */
    @Override
    public void playPriority(UUID ativo, boolean resuming) {
        if (resuming || isSimulation() || heroi == null) { super.playPriority(ativo, resuming); return; }
        PhaseStep passo = getTurnStepType();
        if (passo == PhaseStep.UPKEEP) comecoDoTurno(ativo);
        sozinho(ativo);
        if (checkIfGameIsOver() || isPaused()) return;
        boolean combate = passo == PhaseStep.DECLARE_BLOCKERS && !getCombat().getAttackers().isEmpty();
        if ((combate || passo == PhaseStep.PRECOMBAT_MAIN && ativo.equals(heroi)) && temJoia()) super.playPriority(ativo, false);
        else if (combate || passo == PhaseStep.DECLARE_ATTACKERS && !getCombat().getAttackers().isEmpty()) respirar(ativo.equals(heroi) ? 500 : 900);
        else if (passo == PhaseStep.COMBAT_DAMAGE) respirar(700);
    }
    private boolean temJoia() {
        for (Permanent p : getBattlefield().getAllActivePermanents(heroi)) if (p instanceof PermanentToken && p.getName().startsWith(MesaJornadaJoias.NOME)) return true;
        return false;
    }
    private void sozinho(UUID ativo) {
        applyEffects();
        for (int i = 0; i < 300 && !checkIfGameIsOver() && !isPaused(); i++) {
            boolean algo = checkStateAndTriggered(); applyEffects();
            if (getStack().isEmpty()) { if (algo) continue; break; }
            fireUpdatePlayersEvent(); respirar(600);
            resolve(); checkConcede(); applyEffects(); fireUpdatePlayersEvent();
        }
        resetShortLivingLKI(); resetLKI();
        fireUpdatePlayersEvent();
        if (getStack().isEmpty()) timeNoChao();
    }
    /** time inteiro no chão, acabou a luta: sem isso, quem perdia as criaturas ficava rodadas só olhando. O inimigo ainda conta com os reforços */
    private void timeNoChao() {
        if (isSimulation() || getState().getValue("jornada:fim") != null) return;
        Player eu = getPlayer(heroi), ele = getPlayer(inimigo);
        if (eu == null || ele == null || !eu.isInGame() || !ele.isInGame()) return;
        boolean euDePe = temCriatura(heroi), eleDePe = temCriatura(inimigo) || !fila().isEmpty();
        if (euDePe && eleDePe) return;
        boolean venceu = !eleDePe;   // os últimos dos dois lados caíram juntos: vale para o herói
        informPlayers("Jornada: " + (venceu ? ele : eu).getName() + " ficou sem ninguém de pé");
        relatorio(eu, venceu); (venceu ? ele : eu).lost(this);
    }
    private boolean temCriatura(UUID de) { for (Permanent x : getBattlefield().getAllActivePermanents(de)) if (x.isCreature(this)) return true; return false; }
    /** um tempo para a pessoa ver o que aconteceu; numa luta só de bots não espera */
    private void respirar(int ms) {
        Player p = getPlayer(heroi);
        if (p == null || !p.isHuman() || Boolean.getBoolean("mesa.jornada.semPausa")) return;
        fireUpdatePlayersEvent();
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    private void comecoDoTurno(UUID ativo) {
        Player p = getPlayer(ativo); int turno = getTurnNum(), rodada = (turno + 1) / 2;
        if (ativo.equals(inimigo) && turno >= REFORCO) {
            List<UUID> f = fila(); int n = 0;
            for (Permanent x : getBattlefield().getAllActivePermanents(inimigo)) if (x.isCreature(this)) n++;
            if (!f.isEmpty() && n < MAX_MESA) {
                Card k = getCard(f.remove(0)); StringBuilder s = new StringBuilder(); for (UUID id : f) s.append(id).append(';');
                getState().setValue("jornada:fila", s.toString());
                if (k != null) { informPlayers("Jornada: reforço " + k.getName()); CardUtil.putCardOntoBattlefieldWithEffects(fonte(p), this, k, p, false); Permanent x = getPermanent(k.getId()); if (x != null) enjoar(x); }
                avisarFila(); applyEffects(); respirar(500);
            }
        }
        if (rodada >= FECHA) {
            int n = rodada - FECHA + 1;
            informPlayers("Jornada: a arena fecha e " + p.getName() + " perde " + n + " de vida");
            p.loseLife(n, this, null, false); respirar(500);
        }
    }
    /** o reforço chega cansado: não ataca no turno em que entra (o começo do turno já passou, então o XMage o deixaria atacar) */
    private static void enjoar(Permanent p) {
        try { java.lang.reflect.Field f = PermanentImpl.class.getDeclaredField("controlledFromStartOfControllerTurn"); f.setAccessible(true); f.setBoolean(p, false); }
        catch (ReflectiveOperationException x) { throw new IllegalStateException("Jornada: o XMage mudou o campo controlledFromStartOfControllerTurn", x); }
    }
}
