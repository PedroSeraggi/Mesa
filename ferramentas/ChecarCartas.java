import mage.cards.Sets;
import mage.cards.repository.CardCriteria;
import mage.cards.repository.CardInfo;
import mage.cards.repository.CardRepository;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Confere uma lista de nomes de cartas no banco do XMage e escreve as linhas do .dck ("1 [SET:NUM] Nome").
 * Rodar na pasta mage-client:  java -cp "classes-ferramentas;lib/*" ChecarCartas <lista.txt>
 * Na lista: uma carta por linha, "N Nome" ou "Nome"; "CMD Nome" marca o comandante (vai para SB:).
 */
public class ChecarCartas {
    public static void main(String[] a) throws Exception {
        List<String> ok = new ArrayList<>(), falta = new ArrayList<>(); String cmd = null; int total = 0;
        for (String l : Files.readAllLines(Paths.get(a[0]), StandardCharsets.UTF_8)) {
            l = l.trim(); if (l.isEmpty() || l.startsWith("#")) continue;
            boolean ehCmd = l.startsWith("CMD "); if (ehCmd) l = l.substring(4).trim();
            int n = 1; java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)\\s+(.*)$").matcher(l);
            if (m.matches()) { n = Integer.parseInt(m.group(1)); l = m.group(2); }
            CardInfo melhor = null;
            for (CardInfo ci : CardRepository.instance.findCards(new CardCriteria().name(l))) {
                boolean eterno; try { eterno = Sets.findSet(ci.getSetCode()).getSetType().isEternalLegal(); } catch (Exception e) { eterno = false; }
                if (!eterno) continue;
                if (melhor == null || ci.getSetCode().compareTo(melhor.getSetCode()) < 0) melhor = ci;
            }
            if (melhor == null) { falta.add(l); continue; }
            String linha = n + " [" + melhor.getSetCode() + ":" + melhor.getCardNumber() + "] " + melhor.getName();
            if (ehCmd) cmd = "SB: " + linha; else { ok.add(linha); total += n; }
        }
        for (String s : ok) System.out.println(s);
        if (cmd != null) System.out.println(cmd);
        System.err.println("TOTAL " + total + (cmd != null ? " + comandante" : ""));
        for (String f : falta) System.err.println("FALTA " + f);
    }
}
