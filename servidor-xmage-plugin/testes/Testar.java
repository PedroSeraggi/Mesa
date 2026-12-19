import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Compila os plugins da Mesa e os testes, monta a pasta de execução e roda tudo (ver LEIA-ME.md).
 * Só lê o XMage instalado e o código-fonte dele; o que é gerado fica em testes/saida.
 */
public class Testar {
    static final String VERSAO = "1.4.63", MARCA = "[teste] ";

    public static void main(String[] args) throws Exception {
        Path aqui = Paths.get(System.getProperty("jdk.launcher.sourcefile", "")).toAbsolutePath();
        if (!Files.exists(aqui.resolve("src"))) aqui = pastaDosTestes();
        Path plugin = aqui.getParent(), saida = aqui.resolve("saida");
        Path srv = achar("MESA_XMAGE", "o XMage instalado (a pasta XMage, com xmage\\mage-server)", p -> Files.isDirectory(p.resolve("xmage/mage-server/lib")), plugin,
                "XMage", "Games/Mesa/XMage").resolve("xmage/mage-server");
        Path fonte = achar("MESA_XMAGE_FONTE", "o codigo-fonte do XMage (veja o LEIA-ME.md)", p -> Files.isDirectory(p.resolve("Mage.Tests/src/test/java")), plugin,
                "xmage-" + VERSAO + "-fonte").resolve("Mage.Tests");
        System.out.println("XMage: " + srv + "\nFonte: " + fonte);

        // 1. plugins da Mesa, do código atual do repositório
        String libs = srv.resolve("lib") + File.separator + "*", plugs = srv.resolve("plugins") + File.separator + "*";
        Path cPlugin = limpar(saida.resolve("classes-plugin")), cTestes = limpar(saida.resolve("classes-testes"));
        compilar(Arrays.asList("--release", "8", "-cp", libs + File.pathSeparator + plugs), cPlugin, javas(plugin.resolve("src/mage/game")));
        // o bot do Two-Headed Giant estende o bot da Mesa, que vem pronto do jar
        String botMesa = plugin.resolve("mage-player-ai-mesa-" + VERSAO + ".jar").toString();
        compilar(Arrays.asList("--release", "8", "-cp", botMesa + File.pathSeparator + libs + File.pathSeparator + plugs), cPlugin, Arrays.asList(plugin.resolve("src/mage/player/ai/MesaCabecasBot.java")));
        // 2. testes (o -sourcepath puxa da bancada do XMage só o que eles usam)
        compilar(Arrays.asList("-cp", cPlugin + File.pathSeparator + botMesa + File.pathSeparator + libs + File.pathSeparator + plugs,
                "-sourcepath", aqui.resolve("src") + File.pathSeparator + fonte.resolve("src/test/java")), cTestes, javas(aqui.resolve("src/mesa")));

        // 3. pasta de execução: decks e config da bancada, e uma cópia do banco de cartas (sem ele, o XMage monta um: demora alguns minutos)
        Path exec = saida.resolve("execucao");
        for (String d : new String[]{"config", "db", "plugins", "saved"}) Files.createDirectories(exec.resolve(d));
        copiar(fonte.resolve("config/config.xml"), exec.resolve("config/config.xml"));
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(fonte, "*.dck")) { for (Path p : ds) copiar(p, exec.resolve(p.getFileName())); }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(srv.resolve("plugins"), "*-" + VERSAO + ".jar")) {   // o config da bancada usa os nomes sem a versão
            for (Path p : ds) copiar(p, exec.resolve("plugins").resolve(p.getFileName().toString().replace("-" + VERSAO, "")));
        }
        Path banco = exec.resolve("db/cards.h2.mv.db"), original = srv.resolve("db/cards.h2.mv.db");
        if (!Files.exists(banco) && Files.exists(original)) {
            Path tmp = exec.resolve("db/copia.tmp");
            try { Files.copy(original, tmp, StandardCopyOption.REPLACE_EXISTING); Files.move(tmp, banco); }
            catch (IOException e) { Files.deleteIfExists(tmp); System.out.println("O banco de cartas esta em uso: vou montar um novo (demora alguns minutos)."); }
        }

        // 4. roda num processo separado; a tela mostra só o resultado, o resto vai para o log
        List<String> classes = new ArrayList<>();
        for (Path p : javas(aqui.resolve("src/mesa"))) {
            String n = aqui.resolve("src").relativize(p).toString().replace(File.separatorChar, '.').replaceAll("\\.java$", "");
            if (n.endsWith("Test")) classes.add(n);
        }
        List<String> cmd = new ArrayList<>(Arrays.asList(ferramenta("java"), "-Xmx2g", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8",
                "-Dmesa.plugin=" + plugin, "-Dmesa.filtro=" + String.join(" ", args), "-Dmesa.botAntigo=" + Boolean.getBoolean("mesa.botAntigo"),
                "--add-opens", "java.base/java.lang=ALL-UNNAMED", "--add-opens", "java.base/java.util=ALL-UNNAMED",
                "-cp", cTestes + File.pathSeparator + cPlugin + File.pathSeparator + botMesa + File.pathSeparator + libs + File.pathSeparator + plugs, "mesa.testes.Roda"));
        cmd.addAll(classes);
        Path log = saida.resolve("log.txt");
        Process pr = new ProcessBuilder(cmd).directory(exec.toFile()).redirectErrorStream(true).start();
        boolean acabou = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream(), StandardCharsets.UTF_8)); BufferedWriter w = Files.newBufferedWriter(log)) {
            for (String l; (l = r.readLine()) != null; ) {
                w.write(l); w.newLine();
                if (l.startsWith(MARCA)) { System.out.println(l.substring(MARCA.length())); acabou |= l.startsWith(MARCA + "TOTAL"); }
            }
        }
        int cod = pr.waitFor();
        if (!acabou) { System.out.println("Os testes pararam no meio (codigo " + cod + ")."); cod = Math.max(cod, 1); }
        System.out.println("Log completo: " + log);
        System.exit(cod);
    }

    static Path pastaDosTestes() {   // rodando por "java caminho\Testar.java": acha a pasta pelo comando
        for (String p : System.getProperty("sun.java.command", "").split("(?<=Testar\\.java)")) {
            int i = p.lastIndexOf("Testar.java");
            if (i < 0) continue;
            String s = p.substring(0, i);
            int j = s.lastIndexOf("com.sun.tools.javac.launcher.Main ");
            if (j >= 0) s = s.substring(j + 34);
            Path d = Paths.get(s.trim()).toAbsolutePath().normalize();
            if (Files.exists(d.resolve("src"))) return d;
        }
        Path d = Paths.get("servidor-xmage-plugin", "testes").toAbsolutePath();
        if (Files.exists(d.resolve("src"))) return d;
        throw new IllegalStateException("Rode pelo testar.cmd ou a partir da raiz do repositorio.");
    }

    /** variável de ambiente, ou a pasta com esse nome ao lado do repositório (subindo a partir dele), ou dentro da pasta do usuário */
    static Path achar(String var, String oque, java.util.function.Predicate<Path> serve, Path de, String... nomes) {
        String v = System.getenv(var);
        if (v != null && !v.isEmpty()) {
            Path p = Paths.get(v);
            if (serve.test(p)) return p;
            System.out.println(var + " aponta para " + p + ", mas nao achei ali " + oque + ".");
            System.exit(2);
        }
        for (Path d = de; d != null; d = d.getParent()) for (String n : nomes) if (serve.test(d.resolve(n))) return d.resolve(n);
        for (String n : nomes) { Path p = Paths.get(System.getProperty("user.home"), n); if (serve.test(p)) return p; }
        System.out.println("Nao achei " + oque + ". Diga onde esta na variavel de ambiente " + var + ".");
        System.exit(2);
        return null;
    }

    static List<Path> javas(Path d) throws IOException {
        try (Stream<Path> s = Files.walk(d)) { return s.filter(p -> p.toString().endsWith(".java")).sorted().collect(Collectors.toList()); }
    }

    static void compilar(List<String> opcoes, Path destino, List<Path> arqs) throws Exception {
        List<String> c = new ArrayList<>(Arrays.asList(ferramenta("javac"), "-proc:none", "-nowarn", "-encoding", "UTF-8", "-d", destino.toString()));
        c.addAll(opcoes);
        for (Path p : arqs) c.add(p.toString());
        Process p = new ProcessBuilder(c).redirectErrorStream(true).start();
        String txt = new String(p.getInputStream().readAllBytes());
        if (p.waitFor() != 0) { System.out.println(txt); System.exit(3); }
    }

    static String ferramenta(String n) {
        Path p = Paths.get(System.getProperty("java.home"), "bin", n + (File.separatorChar == '\\' ? ".exe" : ""));
        return Files.exists(p) ? p.toString() : n;
    }

    static void copiar(Path de, Path para) throws IOException {
        if (Files.exists(para) && Files.size(para) == Files.size(de) && Files.getLastModifiedTime(para).compareTo(Files.getLastModifiedTime(de)) >= 0) return;
        Files.copy(de, para, StandardCopyOption.REPLACE_EXISTING);
    }

    static Path limpar(Path d) throws IOException {   // só pastas de classes geradas aqui
        if (Files.exists(d)) try (Stream<Path> s = Files.walk(d)) { for (Path p : s.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) Files.delete(p); }
        return Files.createDirectories(d);
    }
}
