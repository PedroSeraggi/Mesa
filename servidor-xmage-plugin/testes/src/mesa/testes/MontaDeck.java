package mesa.testes;

import mage.cards.repository.CardInfo;
import mage.cards.repository.CardRepository;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Lista de nomes -> .dck do XMage (coleção e número de cada carta). Uso: MontaDeck lista.txt saida.dck */
public class MontaDeck {
    public static void main(String[] a) throws Exception {
        StringBuilder main = new StringBuilder(), sb = new StringBuilder();
        int n = 0; Set<String> vistos = new HashSet<>();
        for (String l : Files.readAllLines(Paths.get(a[0]), StandardCharsets.UTF_8)) {
            l = l.trim(); if (l.isEmpty() || l.startsWith("#")) continue;
            boolean cmd = l.startsWith("SB "); if (cmd) l = l.substring(3);
            int q = 1; if (l.matches("\\d+ .*")) { q = Integer.parseInt(l.substring(0, l.indexOf(' '))); l = l.substring(l.indexOf(' ') + 1); }
            CardInfo c = CardRepository.instance.findPreferredCoreExpansionCard(l);
            if (c == null) { System.out.println("NAO HA: " + l); continue; }
            if (!vistos.add(l)) System.out.println("REPETIDA: " + l);
            n += q;
            (cmd ? sb.append("SB: ") : main).append(q + " [" + c.getSetCode() + ":" + c.getCardNumber() + "] " + c.getName() + "\n");
        }
        Files.write(Paths.get(a[1]), (main.toString() + sb).getBytes(StandardCharsets.UTF_8));
        System.out.println(n + " cartas");
        System.exit(0);
    }
}
