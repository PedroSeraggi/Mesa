import mage.cards.Sets;
import mage.cards.repository.CardCriteria;
import mage.cards.repository.CardInfo;
import mage.cards.repository.CardRepository;
import mage.constants.CardType;
import mage.constants.SubType;
import mage.ObjectColor;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Gera os 12 decks da Teoria da Evolução (Taverna): comandante lorde da tribo + criaturas da tribo de valor de mana 1 a 3
 * na identidade de cor dele (completa com metamorfos) + terrenos básicos. Rodar na pasta mage-client (usa o banco de cartas dela):
 *   java -cp "classes-ferramentas;lib/*" GerarEvolucao <pasta de saída>
 */
public class GerarEvolucao {
    static final String[][] TRIBOS = {
        {"Goblins", "Krenko, Mob Boss", "GOBLIN"},
        {"Elfos", "Lathril, Blade of the Elves", "ELF"},
        {"Zumbis", "Wilhelt, the Rotcleaver", "ZOMBIE"},
        {"Vampiros", "Edgar Markov", "VAMPIRE"},
        {"Tritões", "Kumena, Tyrant of Orazca", "MERFOLK"},
        {"Humanos", "Kyler, Sigardian Emissary", "HUMAN"},
        {"Magos", "Inalla, Archmage Ritualist", "WIZARD"},
        {"Felinos", "Arahbo, Roar of the World", "CAT"},
        {"Espíritos", "Millicent, Restless Revenant", "SPIRIT"},
        {"Cavaleiros", "Aryel, Knight of Windgrace", "KNIGHT"},
        {"Fractius", "Sliver Overlord", "SLIVER"},
        {"Fadas", "Oona, Queen of the Fae", "FAERIE"},
    };
    static final String[] BASICOS = {"Plains", "Island", "Swamp", "Mountain", "Forest"};

    static boolean legal(CardInfo ci) {
        try { return Sets.findSet(ci.getSetCode()).getSetType().isEternalLegal(); } catch (Exception e) { return false; }
    }
    static Set<String> identidade(CardInfo ci) {
        Set<String> r = new HashSet<>();
        mage.cards.Card c = ci.createCard();
        if (c == null) { r.add("X"); return r; }
        mage.filter.FilterMana f = mage.util.ManaUtil.getColorIdentity(c);
        if (f.isWhite()) r.add("W"); if (f.isBlue()) r.add("U"); if (f.isBlack()) r.add("B"); if (f.isRed()) r.add("R"); if (f.isGreen()) r.add("G");
        return r;
    }
    static final Set<String> BANIDAS = new HashSet<>(Arrays.asList("Dockside Extortionist", "Hullbreacher", "Leovold, Emissary of Trest", "Golos, Tireless Pilgrim", "Iona, Shield of Emeria", "Emrakul, the Aeons Torn", "Sylvan Primordial", "Braids, Cabal Minion", "Primeval Titan", "Sundering Titan", "Griselbrand", "Rofellos, Llanowar Emissary", "Erayo, Soratami Ascendant", "Lutri, the Spellchaser", "Nadu, Winged Wisdom", "Prophet of Kruphix", "Jeweled Lotus", "Mana Crypt"));
    static boolean dentro(CardInfo ci, Set<String> cores) { return cores.containsAll(identidade(ci)); }
    static CardInfo uma(String nome) {
        for (CardInfo ci : CardRepository.instance.findCards(new CardCriteria().name(nome))) if (legal(ci)) return ci;
        throw new IllegalStateException("carta não encontrada: " + nome);
    }

    public static void main(String[] a) throws Exception {
        Path saida = Paths.get(a[0]);
        Files.createDirectories(saida);
        List<CardInfo> metamorfos = new ArrayList<>();
        for (int mv = 1; mv <= 3; mv++)
            for (CardInfo ci : CardRepository.instance.findCards(new CardCriteria().types(CardType.CREATURE).manaValue(mv).rules("Changeling")))
                if (legal(ci) && metamorfos.stream().noneMatch(x -> x.getName().equals(ci.getName()))) metamorfos.add(ci);
        for (String[] t : TRIBOS) {
            CardInfo cmd = uma(t[1]);
            Set<String> cores = identidade(cmd);
            // curva: muitas baratas, mas também criaturas caras para quem perde o campo no fim do jogo ter algo à altura
            int[][] cota = {{1, 12}, {2, 16}, {3, 14}, {4, 9}, {5, 7}, {6, 3}, {7, 2}};
            List<CardInfo> lista = new ArrayList<>(), sobra = new ArrayList<>();
            Set<String> nomes = new HashSet<>();
            for (int[] q : cota) {
                List<CardInfo> l = CardRepository.instance.findCards(new CardCriteria().types(CardType.CREATURE).subtypes(SubType.valueOf(t[2])).manaValue(q[0]));
                Collections.shuffle(l, new Random(t[0].hashCode() + q[0]));
                int n = 0;
                for (CardInfo ci : l) {
                    if (!legal(ci) || BANIDAS.contains(ci.getName()) || !dentro(ci, cores) || ci.getName().equals(cmd.getName())) continue;
                    if (ci.getTypes().contains(CardType.LAND) || ci.getSupertypes().contains(mage.constants.SuperType.BASIC)) continue;
                    if (!nomes.add(ci.getName())) continue;
                    if (n < q[1]) { lista.add(ci); n++; } else sobra.add(ci);
                }
            }
            Collections.shuffle(sobra, new Random(t[0].hashCode()));
            for (CardInfo ci : sobra) { if (lista.size() >= 63) break; lista.add(ci); }   // faltou numa faixa: completa com as outras
            for (CardInfo m : metamorfos) {
                if (lista.size() >= 63) break;
                if (dentro(m, cores) && lista.stream().noneMatch(x -> x.getName().equals(m.getName()))) lista.add(m);
            }
            Map<Integer, Integer> curva = new TreeMap<>(); for (CardInfo ci : lista) curva.merge(ci.getManaValue(), 1, Integer::sum);
            System.out.println(t[0] + " curva " + curva);
            int terrenos = 99 - lista.size();
            List<String> cs = new ArrayList<>();
            String[] ordem = {"W", "U", "B", "R", "G"};
            for (int i = 0; i < 5; i++) if (cores.contains(ordem[i])) cs.add(BASICOS[i]);
            StringBuilder sb = new StringBuilder("NAME:Evolução - " + t[0] + "\n");
            for (CardInfo ci : lista) sb.append("1 [").append(ci.getSetCode()).append(":").append(ci.getCardNumber()).append("] ").append(ci.getName()).append("\n");
            for (int i = 0; i < cs.size(); i++) {
                int n = terrenos / cs.size() + (i < terrenos % cs.size() ? 1 : 0);
                if (n > 0) { CardInfo b = uma(cs.get(i)); sb.append(n).append(" [").append(b.getSetCode()).append(":").append(b.getCardNumber()).append("] ").append(b.getName()).append("\n"); }
            }
            sb.append("SB: 1 [").append(cmd.getSetCode()).append(":").append(cmd.getCardNumber()).append("] ").append(cmd.getName()).append("\n");
            Files.write(saida.resolve("evo-" + java.text.Normalizer.normalize(t[0], java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase() + ".dck"), sb.toString().getBytes(StandardCharsets.UTF_8));
            System.out.println(t[0] + ": " + lista.size() + " criaturas, " + terrenos + " terrenos, cores " + cores);
        }
    }
}
