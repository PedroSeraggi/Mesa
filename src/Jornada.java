import mage.cards.repository.CardCriteria;
import mage.cards.repository.CardInfo;
import mage.cards.repository.CardRepository;
import mage.constants.CardType;
import mage.constants.Rarity;
import mage.constants.SubType;
import mage.constants.SuperType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * As cartas da Jornada: quais criaturas servem (a luta não tem mão, mana nem grimório), os times para começar, os inimigos de cada luta e as
 * opções de evolução. A regra da luta mora no plugin (MesaJornadaJogo).
 */
final class Jornada {
    private Jornada() { }

    // ---------------- quais criaturas servem ----------------
    /** cada linha de regra tem que caber num destes jeitos; o resto da carta não faria nada aqui ou seria só desvantagem */
    private static final Pattern PALAVRAS = Pattern.compile("(?i)^(flying|first strike|double strike|vigilance|lifelink|deathtouch|trample|menace|haste|reach|indestructible|hexproof|shroud|intimidate|fear|skulk|flanking|wither|exalted|battle cry|melee|mentor|training|bushido \\d|rampage \\d|afflict \\d|renown \\d|bloodthirst \\d|protection from [a-z ]+|, | )+$");
    private static final Pattern EXPLICACAO = Pattern.compile("<i>.*?</i>|\\([^)]*\\)|<[^>]+>");
    private static final Pattern FORA = Pattern.compile("(?i)\\{(?!this)|\\b(draws?|cards?|mana|library|hands?|graveyards?|spells?|lands?|discards?|sacrifices?|enters|upkeep|pays?|equip|equipped|equipment|auras?|enchant\\w*|artifacts?|tokens?|poison|energy|scry|surveil|explores?|connives?|tempts|investigates?|goad|rad counters?|expend|sagas?|dice|die|rolls?|face up|incubate|battle|monarch|dungeon|exile[sd]?|return|transform|convert|can't attack|attacks each|attack each|can't block\\b(?!.*this turn)|loses? the game|defender|opening|cast|control of|destroy|tapped|untap|commander|planeswalkers?|team|unless|end step|remove|damage to (you|itself|\\{this\\})|if you|as long as you)\\b");
    private static final Pattern VALE = Pattern.compile("(?i)^(other .*creatures? you control (get|have|has)|.*creatures you control (get|have)|each other .*creature you control (gets|has)|when(ever)? .*(attacks?|blocks?|dies|deals? .*damage|is dealt damage|becomes blocked)\\b|\\{this\\} (can't be blocked (by|except)|can block|gets \\+|has|attacks)|prevent all)");
    static boolean serve(CardInfo ci) {
        if (!ci.getTypes().contains(CardType.CREATURE) || ci.getTypes().contains(CardType.LAND) || ci.isDoubleFaced() || ci.isSplitCard() || ci.getName().contains("//")) return false;
        int p, r; try { p = Integer.parseInt(ci.getPower()); r = Integer.parseInt(ci.getToughness()); } catch (Exception e) { return false; }
        if (p < 1 || r < 1) return false;
        for (String bruta : ci.getRules()) {
            String s = EXPLICACAO.matcher(bruta.replace("{this}", "\u0001").replace("<br>", " ")).replaceAll("").replace("\u0001", "{this}").replace("&mdash;", "-").trim();
            s = s.replace("{source}", "{this}");
            if (s.isEmpty() || PALAVRAS.matcher(s.replace(".", "")).matches()) continue;
            if (FORA.matcher(s).find() || !VALE.matcher(s).find()) return false;
        }
        return true;
    }
    /** força aproximada: corpo mais o que as regras dão */
    static double nota(CardInfo ci) {
        double n = Integer.parseInt(ci.getPower()) + Integer.parseInt(ci.getToughness()) * .8;
        String r = String.join(" ", ci.getRules()).toLowerCase();
        String[] k = {"double strike", "flying", "deathtouch", "first strike", "lifelink", "indestructible", "trample", "menace", "vigilance", "creatures you control"}; double[] v = {2.5, 1.2, 1.6, .8, 1.1, 3, .4, .6, .5, 1.4};
        for (int i = 0; i < k.length; i++) if (r.contains(k[i])) n += v[i];
        return n;
    }
    private static final Map<Integer, List<CardInfo>> POR_CUSTO = new ConcurrentHashMap<>();
    /** todas as que servem com este valor de mana, uma edição de cada, da mais fraca para a mais forte */
    static List<CardInfo> doCusto(int mv) {
        return POR_CUSTO.computeIfAbsent(mv, x -> {
            List<CardInfo> pronta = daLista(x); if (pronta != null) return pronta;
            Map<String, CardInfo> m = new LinkedHashMap<>();
            for (CardInfo ci : CardRepository.instance.findCards(new CardCriteria().types(CardType.CREATURE).manaValue(x))) {
                try { if (!mage.cards.Sets.findSet(ci.getSetCode()).getSetType().isEternalLegal()) continue; } catch (Exception e) { continue; }
                if (!m.containsKey(ci.getName()) && serve(ci)) m.put(ci.getName(), ci);
            }
            List<CardInfo> l = new ArrayList<>(m.values());
            l.sort(Comparator.comparingDouble(Jornada::nota).thenComparing(CardInfo::getName));
            return l;
        });
    }
    /** a lista pronta (web/jornada/cartas.txt, uma linha por custo): procurar no banco inteiro leva uns 15 segundos, e assim todos usam as mesmas cartas */
    private static List<CardInfo> daLista(int mv) {
        java.nio.file.Path f = java.nio.file.Paths.get(System.getProperty("mesa.jornada.cartas", System.getProperty("mesa.web", "web") + "/jornada/cartas.txt"));
        if (!java.nio.file.Files.exists(f)) return null;
        try {
            for (String l : java.nio.file.Files.readAllLines(f, java.nio.charset.StandardCharsets.UTF_8)) {
                if (!l.startsWith(mv + "=")) continue;
                List<CardInfo> r = new ArrayList<>();
                for (String k : l.substring(l.indexOf('=') + 1).split(" ")) { int i = k.indexOf(':'); CardInfo c = i < 0 ? null : CardRepository.instance.findCard(k.substring(0, i), k.substring(i + 1)); if (c != null) r.add(c); }
                return r;
            }
        } catch (java.io.IOException e) { return null; }
        return new ArrayList<>();
    }
    static List<SubType> tipos(CardInfo ci) {
        List<SubType> l = new ArrayList<>();
        for (SubType s : ci.getSubTypes()) if (SubType.getCreatureTypes().contains(s)) l.add(s);
        return l;
    }
    static List<CardInfo> daTribo(SubType t, int mv) { List<CardInfo> l = new ArrayList<>(); for (CardInfo ci : doCusto(mv)) if (ci.getSubTypes().contains(t)) l.add(ci); return l; }

    // ---------------- evolução ----------------
    /** até 3 criaturas de um tipo em comum, com um a mais de valor de mana (ou o próximo que tiver), mais fortes que a de agora */
    static List<CardInfo> evoluir(CardInfo de, Random r) {
        double base = nota(de); List<CardInfo> l = new ArrayList<>(); Set<String> nomes = new HashSet<>(); nomes.add(de.getName());
        for (int mv = de.getManaValue() + 1; mv <= de.getManaValue() + 3 && l.size() < 3; mv++) {
            List<CardInfo> k = new ArrayList<>();
            for (SubType t : tipos(de)) for (CardInfo ci : daTribo(t, mv)) if (nota(ci) > base && nomes.add(ci.getName())) k.add(ci);
            Collections.shuffle(k, r);
            for (CardInfo ci : k) if (l.size() < 3) l.add(ci);
        }
        return l;
    }

    // ---------------- times para começar ----------------
    static final class Time { String tribo; List<CardInfo> cartas = new ArrayList<>(); }
    private static final SubType[] COMECOS = {SubType.SOLDIER, SubType.ELF, SubType.VAMPIRE, SubType.KNIGHT, SubType.CAT, SubType.ZOMBIE, SubType.WARRIOR, SubType.WOLF, SubType.BIRD, SubType.MERFOLK, SubType.CLERIC, SubType.ROGUE};
    /** 3 tribos diferentes, cada uma com duas criaturas de custo 1 e uma de custo 2 */
    static List<Time> comecos(Random r) {
        List<SubType> t = new ArrayList<>(Arrays.asList(COMECOS)); Collections.shuffle(t, r); List<Time> l = new ArrayList<>();
        for (SubType s : t) {
            List<CardInfo> um = meio(daTribo(s, 1)), dois = meio(daTribo(s, 2));
            if (um.size() < 2 || dois.isEmpty()) continue;
            Time x = new Time(); x.tribo = s.getDescription(); Collections.shuffle(um, r);
            x.cartas.add(um.get(0)); x.cartas.add(um.get(1)); x.cartas.add(dois.get(r.nextInt(dois.size()))); l.add(x);
            if (l.size() == 3) break;
        }
        return l;
    }
    /** nem as piores nem as melhores: os times começam parecidos em força */
    private static List<CardInfo> meio(List<CardInfo> l) { int n = l.size(); return n < 4 ? new ArrayList<>(l) : new ArrayList<>(l.subList(n / 4, Math.max(n / 4 + 2, n * 3 / 4 + 1))); }

    // ---------------- inimigos ----------------
    static final class Bando { String nome; int vida; List<CardInfo> mesa = new ArrayList<>(), fila = new ArrayList<>(); }
    private static final Object[][] BANDOS = {{SubType.GOBLIN, "Bando de Goblins"}, {SubType.ZOMBIE, "Cripta dos Zumbis"}, {SubType.SPIDER, "Ninho de Aranhas"}, {SubType.WOLF, "Alcateia"}, {SubType.PIRATE, "Tripulação Pirata"},
            {SubType.VAMPIRE, "Corte dos Vampiros"}, {SubType.ORC, "Horda de Orcs"}, {SubType.SNAKE, "Ninho de Serpentes"}, {SubType.ELEMENTAL, "Fúria dos Elementais"}, {SubType.BEAST, "Feras da Mata"}, {SubType.RAT, "Praga de Ratos"}, {SubType.ROGUE, "Ladrões da Estrada"}, {SubType.SKELETON, "Ossos Inquietos"}, {SubType.DEMON, "Portão dos Demônios"}, {SubType.DRAGON, "Covil dos Dragões"}, {SubType.GIANT, "Vale dos Gigantes"}};
    /** quantos pontos de mana o inimigo leva na luta n */
    static int[] custos(int n) {   // três de saída e a fila; cada luta soma força aos poucos
        int total = Integer.getInteger("mesa.jornada.base", 3) + (int) Math.round((n - 1) * Double.parseDouble(System.getProperty("mesa.jornada.passo", "2.0"))), q = Math.min(8, 3 + n / 2);
        int[] c = new int[q]; for (int i = 0; i < q; i++) c[i] = 1;
        for (int i = 0, falta = Math.max(0, total - q); falta > 0; i = (i + 1) % q) if (c[i] < 7) { c[i]++; falta--; } else if (i == q - 1 && c[0] >= 7) break;
        return c;
    }
    static Bando bando(int n, Random r, String evitar) {
        int[] c = custos(n); List<Object[]> op = new ArrayList<>(Arrays.asList(BANDOS)); Collections.shuffle(op, r);
        for (Object[] o : op) {
            if (o[1].equals(evitar)) continue;
            Bando b = new Bando(); b.nome = (String) o[1]; b.vida = 10 + 5 * (n - 1); boolean ok = true;
            for (int i = 0; i < c.length && ok; i++) {
                List<CardInfo> l = daTribo((SubType) o[0], c[i]);
                if (l.size() < 2) { ok = false; break; }
                if (n <= 3) l = l.subList(0, Math.min(l.size(), Math.max(5, l.size() * (n + 1) / 5)));   // no começo, só as mais fracas
                (i < (n < 4 ? 2 : n < 8 ? 3 : 4) ? b.mesa : b.fila).add(l.get(r.nextInt(l.size())));
            }
            if (ok) return b;
        }
        throw new IllegalStateException("Nenhum bando para a luta " + n);
    }

    static String chave(CardInfo c) { return c.getSetCode() + ":" + c.getCardNumber(); }
}
