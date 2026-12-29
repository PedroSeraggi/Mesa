import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Abre o Two-Headed Giant de teste neste PC, sem mexer no que está instalado: um servidor do XMage copiado, em outra porta, e 2 ou 4
 * Mesas ligadas nele, uma por jogador (ver LEIA-ME.md). Nada fala com o Zera. Tudo fica em testes/saida/jogo.
 */
public class JogarTeste {
    static final int PORTA_SERVIDOR = 17271, PORTA_AMIGOS = 17291, PORTA_MESA = 8801;
    static final String[] NOMES = {"Teste1", "Teste2", "Teste3", "Teste4"};
    static final List<Process> abertos = Collections.synchronizedList(new ArrayList<>());
    static final Process[] DA_MESA = new Process[4];

    public static void main(String[] args) throws Exception {
        int mesas = args.length > 0 && args[0].equals("4") ? 4 : 2;
        boolean semTela = Arrays.asList(args).contains("--sem-tela");
        Path aqui = Paths.get("").toAbsolutePath();
        for (Path d = aqui; d != null && !Files.exists(aqui.resolve("JogarTeste.java")); d = d.getParent()) {
            Path t = d.resolve("servidor-xmage-plugin").resolve("testes");
            if (Files.exists(t.resolve("JogarTeste.java"))) aqui = t;
        }
        if (!Files.exists(aqui.resolve("JogarTeste.java"))) { System.out.println("Rode pelo jogar-teste.cmd."); System.exit(2); }
        Path plugin = aqui.getParent(), repo = plugin.getParent(), jogo = aqui.resolve("saida").resolve("jogo");
        Path xmage = acharXmage(plugin);
        Path srvDe = xmage.resolve("xmage/mage-server"), cliDe = xmage.resolve("xmage/mage-client");
        System.out.println("XMage: " + xmage + " (so leitura)");
        if (ocupada(PORTA_SERVIDOR)) { System.out.println("A porta " + PORTA_SERVIDOR + " ja esta em uso: ha outro teste aberto?"); System.exit(2); }

        System.out.println("Preparando a copia do servidor (a primeira vez demora mais)...");
        Path xm = jogo.resolve("XMage"), srv = xm.resolve("xmage/mage-server");
        espelhar(srvDe.resolve("lib"), srv.resolve("lib"));
        espelhar(srvDe.resolve("plugins"), srv.resolve("plugins"));
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(plugin, "{mage-game-*,mage-player-ai-mesacabecas-*}.jar")) { for (Path p : ds) Files.copy(p, srv.resolve("plugins").resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
        for (String d : new String[]{"config", "db", "extensions", "gamesHistory", "saved"}) Files.createDirectories(srv.resolve(d));
        copiarPasta(srvDe.resolve("config"), srv.resolve("config"));
        String cfg = new String(Files.readAllBytes(srv.resolve("config/config.xml")), StandardCharsets.UTF_8)
                .replaceFirst("port=\"17171\"", "port=\"" + PORTA_SERVIDOR + "\"").replaceFirst("secondaryBindPort=\"[^\"]*\"", "secondaryBindPort=\"" + (PORTA_SERVIDOR + 1) + "\"");
        if (!cfg.contains("Commander Two-Headed Mesa")) cfg = cfg.replace("</gameTypes>", "    <gameType name=\"Commander Two-Headed Mesa\" jar=\"mage-game-mesagigante-1.4.63.jar\" className=\"mage.game.MesaCabecasMatch\" typeName=\"mage.game.MesaCabecasType\"/>\n    </gameTypes>");
        if (!cfg.contains("MesaCabecasBot")) cfg = cfg.replace("</playerTypes>", "    <playerType name=\"Computer - monte carlo\" jar=\"mage-player-ai-mesacabecas-1.4.63.jar\" className=\"mage.player.ai.MesaCabecasBot\"/>\n    </playerTypes>");
        Files.write(srv.resolve("config/config.xml"), cfg.getBytes(StandardCharsets.UTF_8));
        banco(srvDe.resolve("db"), srv.resolve("db"));

        Path classes = jogo.resolve("classes");
        compilar(repo.resolve("src/Ponte.java"), cliDe.resolve("lib"), classes);
        compilar(repo.resolve("servidor-amigos/Amigos.java"), cliDe.resolve("lib"), jogo.resolve("classes-amigos"));

        Runtime.getRuntime().addShutdownHook(new Thread(() -> { for (Process p : abertos) { p.descendants().forEach(ProcessHandle::destroy); p.destroy(); } }));
        String java = Files.exists(xmage.resolve("java/jre1.8.0_201/bin/java.exe")) ? xmage.resolve("java/jre1.8.0_201/bin/java.exe").toString() : ferramenta("java");
        String jar;
        try (Stream<Path> s = Files.list(srv.resolve("lib"))) { jar = "./lib/" + s.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("mage-server-")).findFirst().get(); }
        abrir(srv, jogo.resolve("servidor.log"), java, "-Xmx1500m", "-Dfile.encoding=UTF-8", "-jar", jar);
        // servidor de amigos local: times de quatro pessoas e a mao do parceiro
        Path am = jogo.resolve("amigos");
        Files.createDirectories(am);
        Files.createDirectories(srv.resolve("times"));
        ProcessBuilder pb = new ProcessBuilder(java, "-Xmx200m", "-Dfile.encoding=UTF-8", "-cp", jogo.resolve("classes-amigos") + File.pathSeparator + cliDe.resolve("lib") + File.separator + "*", "Amigos")
                .directory(am.toFile()).redirectErrorStream(true).redirectOutput(jogo.resolve("amigos.log").toFile());
        pb.environment().putAll(Map.of("PORTA", String.valueOf(PORTA_AMIGOS), "SENHA", "", "DADOS", am.resolve("dados.json").toString(), "TIMES", srv.resolve("times").toString(), "XMAGE", am.resolve("sem-fabrica").toString()));
        abertos.add(pb.start());
        System.out.println("Ligando o servidor...");
        for (int i = 0; i < 240 && !ocupada(PORTA_SERVIDOR); i++) {
            if (!abertos.get(0).isAlive()) { System.out.println("O servidor fechou. Veja " + jogo.resolve("servidor.log")); System.exit(3); }
            Thread.sleep(1000);
        }
        Thread.sleep(3000);

        for (int i = 0; i < mesas; i++) {
            Path m = jogo.resolve("mesa" + (i + 1)), cli = jogo.resolve("cliente" + (i + 1));
            for (Path p : new Path[]{m.resolve("decks"), cli.resolve("db")}) Files.createDirectories(p);
            banco(cliDe.resolve("db"), cli.resolve("db"));
            if (vazia(m.resolve("decks"))) for (Path de : new Path[]{repo.resolve("decks"), xmage.resolveSibling("mesa-xmage").resolve("decks")}) if (Files.isDirectory(de)) copiarPasta(de, m.resolve("decks"));
            if (!Files.exists(m.resolve("config.json"))) Files.write(m.resolve("config.json"), "{\"servidor\":\"zera\",\"botsNoServidor\":true}".getBytes(StandardCharsets.UTF_8));
            if (!Files.exists(m.resolve("perfil.json"))) Files.write(m.resolve("perfil.json"), ("{\"nome\":\"" + NOMES[i] + "\"}").getBytes(StandardCharsets.UTF_8));
            abrirMesa(i, java, jogo, repo, xm, cliDe);
        }
        for (int i = 0; i < mesas; i++) {
            for (int s = 0; s < 60 && !ocupada(PORTA_MESA + i); s++) Thread.sleep(500);
            String url = "http://localhost:" + (PORTA_MESA + i);
            System.out.println(NOMES[i] + ": " + url);
            if (!semTela) new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
        }
        System.out.println("\nNuma das Mesas: Jogar, modo \"Two-Headed Giant (teste)\", criar a sala. Nas outras: entrar nela.");
        System.out.println("Para ver uma queda: digite cair 2 (derruba a Mesa 2) e depois voltar 2. Para fechar tudo: sair");
        BufferedReader r = new BufferedReader(new InputStreamReader(System.in));
        for (String l; (l = r.readLine()) != null && !l.trim().equals("sair"); ) {
            String[] p = l.trim().split("\\s+");
            if (p.length != 2 || !p[1].matches("[1-4]") || Integer.parseInt(p[1]) > mesas) continue;
            int i = Integer.parseInt(p[1]) - 1;
            if (p[0].equals("cair")) { DA_MESA[i].destroyForcibly().waitFor(); System.out.println(NOMES[i] + " caiu"); }
            if (p[0].equals("voltar")) { abrirMesa(i, java, jogo, repo, xm, cliDe); System.out.println(NOMES[i] + " abriu a Mesa de novo: clique em Voltar para a partida"); }
        }
        System.exit(0);
    }

    static void compilar(Path fonte, Path lib, Path destino) throws Exception {
        Files.createDirectories(destino);
        Process c = new ProcessBuilder(ferramenta("javac"), "--release", "8", "-proc:none", "-nowarn", "-encoding", "UTF-8", "-cp", lib + File.separator + "*", "-sourcepath", fonte.getParent().toString(), "-d", destino.toString(), fonte.toString()).redirectErrorStream(true).start();
        String erro = new String(c.getInputStream().readAllBytes());
        if (c.waitFor() != 0) { System.out.println(erro); System.exit(3); }
    }

    static void abrirMesa(int i, String java, Path jogo, Path repo, Path xm, Path cliDe) throws IOException {
        Path m = jogo.resolve("mesa" + (i + 1));
        Process p = iniciar(jogo.resolve("cliente" + (i + 1)), m.resolve("saida.log"), java, "-Xmx700m", "-Dfile.encoding=UTF-8", "-Dmesa.dir=" + m, "-Dxmage.dir=" + xm, "-Dmesa.web=" + repo.resolve("web"),
                "-Dmesa.porta=" + (PORTA_MESA + i), "-Dmesa.portaXmage=" + PORTA_SERVIDOR, "-Dmesa.zera=localhost", "-Dmesa.amigos=localhost:" + PORTA_AMIGOS, "-Dmesa.nomeServidor=" + NOMES[i],
                "-cp", jogo.resolve("classes") + File.pathSeparator + cliDe.resolve("lib") + File.separator + "*", "Ponte");
        DA_MESA[i] = p;
        abertos.add(p);
    }

    static void abrir(Path dir, Path log, String... cmd) throws IOException { abertos.add(iniciar(dir, log, cmd)); }
    static Process iniciar(Path dir, Path log, String... cmd) throws IOException { return new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start(); }

    static Path acharXmage(Path de) {
        String v = System.getenv("MESA_XMAGE");
        List<Path> l = new ArrayList<>();
        if (v != null && !v.isEmpty()) l.add(Paths.get(v));
        else { for (Path d = de; d != null; d = d.getParent()) { l.add(d.resolve("XMage")); l.add(d.resolve("Games/Mesa/XMage")); } l.add(Paths.get(System.getProperty("user.home"), "Games/Mesa/XMage")); }
        for (Path p : l) if (Files.isDirectory(p.resolve("xmage/mage-server/lib")) && Files.isDirectory(p.resolve("xmage/mage-client/lib"))) return p;
        System.out.println("Nao achei o XMage instalado. Diga onde esta na variavel de ambiente MESA_XMAGE.");
        System.exit(2);
        return null;
    }

    static boolean ocupada(int porta) { try (Socket s = new Socket()) { s.connect(new InetSocketAddress("127.0.0.1", porta), 300); return true; } catch (IOException e) { return false; } }
    static boolean vazia(Path d) throws IOException { try (Stream<Path> s = Files.list(d)) { return !s.findAny().isPresent(); } }
    static String ferramenta(String n) { return Paths.get(System.getProperty("java.home"), "bin", n + (File.separatorChar == '\\' ? ".exe" : "")).toString(); }

    /** o banco de cartas, se não estiver em uso; sem ele o XMage monta um (demora alguns minutos) */
    static void banco(Path de, Path para) {
        Path f = para.resolve("cards.h2.mv.db"), tmp = para.resolve("copia.tmp");
        if (Files.exists(f) || !Files.exists(de.resolve("cards.h2.mv.db"))) return;
        try { Files.copy(de.resolve("cards.h2.mv.db"), tmp, StandardCopyOption.REPLACE_EXISTING); Files.move(tmp, f); } catch (IOException e) { try { Files.deleteIfExists(tmp); } catch (IOException ignored) { } }
    }

    static void espelhar(Path de, Path para) throws IOException {
        Files.createDirectories(para);
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(de, "*.jar")) {
            for (Path p : ds) { Path d = para.resolve(p.getFileName()); if (!Files.exists(d) || Files.size(d) != Files.size(p)) Files.copy(p, d, StandardCopyOption.REPLACE_EXISTING); }
        }
    }

    static void copiarPasta(Path de, Path para) throws IOException {
        List<Path> l;
        try (Stream<Path> s = Files.walk(de)) { l = s.collect(Collectors.toList()); }
        for (Path p : l) { Path d = para.resolve(de.relativize(p).toString()); if (Files.isDirectory(p)) Files.createDirectories(d); else Files.copy(p, d, StandardCopyOption.REPLACE_EXISTING); }
    }
}
