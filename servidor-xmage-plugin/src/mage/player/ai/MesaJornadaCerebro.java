package mage.player.ai;

import mage.abilities.keyword.DeathtouchAbility;
import mage.abilities.keyword.DoubleStrikeAbility;
import mage.abilities.keyword.FirstStrikeAbility;
import mage.abilities.keyword.FlyingAbility;
import mage.abilities.keyword.IndestructibleAbility;
import mage.abilities.keyword.LifelinkAbility;
import mage.abilities.keyword.TrampleAbility;
import mage.abilities.keyword.VigilanceAbility;
import mage.game.Game;
import mage.game.permanent.Permanent;
import mage.players.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Combate da Jornada. A IA do XMage compara poder com resistência cheia e não vê os ferimentos, que nesta luta não somem. Aqui as contas usam a
 * vida que resta: para cada ataque possível, imagina a melhor defesa do outro lado e escolhe o ataque que termina melhor.
 */
final class MesaJornadaCerebro {
    private MesaJornadaCerebro() { }

    static boolean ativa(Game game) { return game.getState().getValue("jornada:ativa") != null; }

    static final class Cria {
        final Permanent p; final int poder, resta, minBloq; final double vale; final boolean voa, inic, dupla, toque, elo, atropela, vigia, eterna;
        Cria(Permanent p, Game g) { this(p, g, 0); }
        Cria(Permanent p, Game g, int mais) {
            this.p = p; poder = Math.max(0, p.getPower().getValue() + mais); resta = Math.max(0, p.getToughness().getValue() - p.getDamage()); minBloq = p.getMinBlockedBy();
            voa = tem(p, g, FlyingAbility.getInstance()); dupla = tem(p, g, DoubleStrikeAbility.getInstance()); inic = dupla || tem(p, g, FirstStrikeAbility.getInstance());
            toque = tem(p, g, DeathtouchAbility.getInstance()); elo = tem(p, g, LifelinkAbility.getInstance()); atropela = tem(p, g, TrampleAbility.getInstance());
            vigia = tem(p, g, VigilanceAbility.getInstance()); eterna = tem(p, g, IndestructibleAbility.getInstance());
            vale = 1.5 + poder * (dupla ? 1.8 : 1) + resta * .6 + (voa ? 1 : 0) + (toque ? 1.5 : 0) + (inic ? .6 : 0) + (elo ? 1 : 0) + Math.min(3, p.getAbilities(g).size() * .2);
        }
        private static boolean tem(Permanent p, Game g, mage.abilities.Ability a) { return p.hasAbility(a, g); }
    }

    /** o fim de um combate: dano que passou e o que cada lado perdeu */
    static final class Fim { int passou, elo; double perdeAtaque, perdeDefesa; boolean[] morreA, morreD; }

    /** quem[d] = índice do atacante que o defensor d bloqueia, ou -1 */
    static Fim lutar(List<Cria> at, List<Cria> df, int[] quem) {
        Fim f = new Fim(); f.morreA = new boolean[at.size()]; f.morreD = new boolean[df.size()];
        for (int a = 0; a < at.size(); a++) {
            Cria x = at.get(a); List<Integer> bl = new ArrayList<>();
            for (int d = 0; d < quem.length; d++) if (quem[d] == a) bl.add(d);
            if (bl.isEmpty()) { int n = x.poder * (x.dupla ? 2 : 1); f.passou += n; if (x.elo) f.elo += n; continue; }
            bl.sort((i, j) -> df.get(i).resta - df.get(j).resta);
            int vx = x.resta; int[] vd = new int[bl.size()]; for (int i = 0; i < vd.length; i++) vd[i] = df.get(bl.get(i)).resta;
            for (int golpe = 0; golpe < 2; golpe++) {
                boolean bateX = vx > 0 && (golpe == 0 ? x.inic : !x.inic || x.dupla); int danoX = 0; boolean mata = false;
                for (int i = 0; i < vd.length; i++) { Cria y = df.get(bl.get(i)); if (vd[i] > 0 && (golpe == 0 ? y.inic : !y.inic || y.dupla)) { danoX += y.poder; if (y.toque && y.poder > 0) mata = true; } }
                if (bateX) { int r = x.poder; for (int i = 0; i < vd.length; i++) { if (vd[i] <= 0) continue; int q = Math.min(r, x.toque ? 1 : vd[i]); if (i == vd.length - 1 && !x.atropela) q = r; vd[i] -= x.toque && q > 0 ? 999 : q; r -= q; } if (x.atropela && r > 0) f.passou += r; if (x.elo) f.elo += x.poder; }
                vx -= mata ? 999 : danoX;
            }
            if (vx <= 0 && !x.eterna) { f.morreA[a] = true; f.perdeAtaque += x.vale; } else f.perdeAtaque += x.vale * .45 * Math.min(.9, (x.resta - vx) / (double) Math.max(1, x.resta));
            for (int i = 0; i < vd.length; i++) { Cria y = df.get(bl.get(i)); if (vd[i] <= 0 && !y.eterna) { f.morreD[bl.get(i)] = true; f.perdeDefesa += y.vale; } else f.perdeDefesa += y.vale * .45 * Math.min(.9, (y.resta - vd[i]) / (double) Math.max(1, y.resta)); }
        }
        return f;
    }
    /** quanto o defensor gosta deste fim (o atacante gosta do contrário) */
    static double notaDefesa(Fim f, int vidaDefensor, int vidaAtacante) {
        if (f.passou >= vidaDefensor) return -1000 + f.perdeAtaque - f.passou * .01;
        return f.perdeAtaque - f.perdeDefesa - peso(vidaDefensor) * f.passou - f.elo * peso(vidaAtacante) * .5;
    }
    static double peso(int vida) { return vida <= 5 ? 1.6 : vida <= 10 ? 1.1 : vida <= 15 ? .85 : .7; }

    static boolean vale(List<Cria> at, int[] quem) {   // ameaçar: precisa de dois ou mais bloqueadores
        for (int a = 0; a < at.size(); a++) { int n = 0; for (int q : quem) if (q == a) n++; if (n > 0 && n < at.get(a).minBloq) return false; }
        return true;
    }
    /** a melhor defesa que uma busca simples acha: muda um bloqueador por vez, ou dois juntos, enquanto melhorar */
    static int[] defender(List<Cria> at, List<Cria> df, boolean[][] pode, int vidaDef, int vidaAt) {
        int[] m = new int[df.size()]; java.util.Arrays.fill(m, -1);
        double nota = notaDefesa(lutar(at, df, m), vidaDef, vidaAt);
        for (int volta = 0; volta < 12; volta++) {
            int[] melhor = null; double nm = nota + 1e-6;
            for (int d = 0; d < df.size(); d++) for (int a = -1; a < at.size(); a++) {
                if (a == m[d] || a >= 0 && !pode[d][a]) continue;
                int[] t = m.clone(); t[d] = a;
                if (vale(at, t)) { double n = notaDefesa(lutar(at, df, t), vidaDef, vidaAt); if (n > nm) { nm = n; melhor = t; } }
                if (a >= 0) for (int e = d + 1; e < df.size(); e++) { if (!pode[e][a]) continue; int[] u = t.clone(); u[e] = a; if (!vale(at, u)) continue; double n = notaDefesa(lutar(at, df, u), vidaDef, vidaAt); if (n > nm) { nm = n; melhor = u; } }
            }
            if (melhor == null) break;
            m = melhor; nota = nm;
        }
        return m;
    }
    private static boolean[][] podem(List<Cria> at, List<Cria> df, Game g) {
        boolean[][] r = new boolean[df.size()][at.size()];
        for (int d = 0; d < df.size(); d++) for (int a = 0; a < at.size(); a++) r[d][a] = df.get(d).p.canBlock(at.get(a).p.getId(), g);
        return r;
    }
    private static List<Cria> crias(List<Permanent> l, Game g) { List<Cria> r = new ArrayList<>(); for (Permanent p : l) r.add(new Cria(p, g)); return r; }

    static void bloquear(MesaComputerPlayer eu, Game game) {
        List<Permanent> at = new ArrayList<>(); UUID de = game.getCombat().getAttackingPlayerId();
        for (UUID id : game.getCombat().getAttackers()) { Permanent p = game.getPermanent(id); if (p != null) at.add(p); }
        List<Permanent> meus = eu.getAvailableBlockers(game);
        if (at.isEmpty() || meus.isEmpty()) return;
        List<Cria> a = crias(at, game), d = crias(meus, game); Player outro = game.getPlayer(de);
        int[] q = defender(a, d, podem(a, d, game), eu.getLife(), outro == null ? 20 : outro.getLife());
        for (int i = 0; i < q.length; i++) if (q[i] >= 0) eu.declareBlocker(eu.getId(), meus.get(i).getId(), at.get(q[i]).getId(), game);
    }

    static void atacar(MesaComputerPlayer eu, Game game) {
        UUID alvo = null; for (UUID o : game.getOpponents(eu.getId(), true)) { Player p = game.getPlayer(o); if (p != null && p.isInGame()) { alvo = o; break; } }
        if (alvo == null) return;
        Player outro = game.getPlayer(alvo);
        List<Permanent> posso = new ArrayList<>(); for (Permanent p : eu.getAvailableAttackers(alvo, game)) if (p.getPower().getValue() > 0) posso.add(p);
        if (posso.isEmpty()) return;
        if (posso.size() > 8) posso = posso.subList(0, 8);
        Integer im = (Integer) game.getState().getValue("jornada:impeto"); int impeto = im == null ? 0 : im;   // quem ataca ganha poder
        List<Cria> todos = new ArrayList<>(); for (Permanent p : posso) todos.add(new Cria(p, game, impeto));
        List<Cria> df = crias(outro.getAvailableBlockers(game), game); boolean[][] pode = podem(todos, df, game);
        List<Cria> deles = new ArrayList<>(), ficam = new ArrayList<>();
        for (Permanent p : game.getBattlefield().getAllActivePermanents(alvo)) if (p.isCreature(game)) deles.add(new Cria(p, game, impeto));
        for (Permanent p : game.getBattlefield().getAllActivePermanents(eu.getId())) if (p.isCreature(game) && !p.isTapped()) ficam.add(new Cria(p, game));
        int melhor = 0; double nm = -1e9;
        for (int s = 0; s < 1 << todos.size(); s++) {
            List<Cria> at = new ArrayList<>(); List<Integer> ix = new ArrayList<>();
            for (int i = 0; i < todos.size(); i++) if ((s >> i & 1) == 1) { at.add(todos.get(i)); ix.add(i); }
            boolean[][] pd = new boolean[df.size()][at.size()]; for (int d = 0; d < df.size(); d++) for (int a = 0; a < at.size(); a++) pd[d][a] = pode[d][ix.get(a)];
            Fim f = lutar(at, df, defender(at, df, pd, outro.getLife(), eu.getLife()));
            double n = -notaDefesa(f, outro.getLife(), eu.getLife()) + at.size() * .15;   // no empate, prefere atacar: luta parada não tem graça
            // o contra-ataque: quem atacou fica virado e não defende na volta
            int golpe = 0; for (Cria c : deles) { boolean morreu = false; for (int d = 0; d < df.size(); d++) if (df.get(d).p == c.p && f.morreD[d]) morreu = true; if (!morreu) golpe += c.poder; }
            int guarda = 0; for (Cria c : ficam) { int i = at.indexOf(acha(at, c)); if (i < 0) guarda += c.resta + 1; else if (at.get(i).vigia && !f.morreA[i]) guarda += c.resta + 1; }
            int leva = Math.max(0, golpe - guarda);
            if (f.passou < outro.getLife()) n -= leva >= eu.getLife() ? 60 : leva * peso(eu.getLife()) * .55;
            if (n > nm) { nm = n; melhor = s; }
        }
        for (int i = 0; i < todos.size(); i++) if ((melhor >> i & 1) == 1) eu.declareAttacker(posso.get(i).getId(), alvo, game, false);
    }
    private static Cria acha(List<Cria> l, Cria c) { for (Cria x : l) if (x.p.getId().equals(c.p.getId())) return x; return null; }
}
