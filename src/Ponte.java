import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import mage.cards.decks.DeckCardLists;
import mage.cards.decks.importer.DeckImporter;
import mage.choices.Choice;
import mage.constants.*;
import mage.game.match.MatchOptions;
import mage.interfaces.MageClient;
import mage.interfaces.callback.ClientCallback;
import mage.interfaces.callback.ClientCallbackMethod;
import mage.players.PlayerType;
import mage.remote.Connection;
import mage.remote.SessionImpl;
import mage.util.MultiAmountMessage;
import mage.utils.MageVersion;
import mage.view.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Ponte entre o servidor do XMage (regras) e a interface web da Mesa.
 * Conecta como cliente "sem tela", traduz o estado do jogo para JSON e
 * devolve as respostas do jogador ao servidor.
 */
public class Ponte implements MageClient {

    static int PORTA_WEB = 8792;
    static Path WEB;
    static final int PORTA_XMAGE = Integer.getInteger("mesa.portaXmage", 17171);   // testes: outra porta
    static final Gson GSON = new GsonBuilder().serializeNulls().create();

    // modo site (mesa.seraggi.com.br): esta Ponte roda no servidor, uma por jogador, atrás da Portaria.
    // O nome é o da conta do site e não muda; a Portaria bloqueia as rotas que só fazem sentido no PC.
    static final boolean SITE = Boolean.getBoolean("mesa.site");
    static Path MESA;      // Desktop\mesa-xmage
    static Path XMAGE;     // Desktop\XMage
    static Path DECKS;     // Desktop\XMage\decks-grimorio
    static Path CACHE;     // mesa-xmage\cache
    static Path GRIMORIO;  // Commander\cards.json (decks do Grimório)

    final MageVersion version = new MageVersion(MageClient.class);
    SessionImpl session;
    UUID roomId, tableId, gameId, playerId;
    volatile UUID gameChatId;
    volatile UUID salaChatId;   // chat da mesa na sala de espera (o XMage tem um chat por mesa, separado do da partida)
    final LinkedList<Map<String, Object>> chatSala = new LinkedList<>();
    String meuNome = "Voce";
    boolean pingLigado = false;

    // ----- estado exposto para a interface -----
    final Object trava = new Object();
    String fase = "lobby";               // lobby | conectando | iniciando | jogo | fim
    String erro = null;
    volatile Map<String, Object> jogo = null;     // última foto da mesa
    Map<String, Object> prompt = null;   // pergunta pendente
    int promptSeq = 0;
    final LinkedList<Map<String, Object>> log = new LinkedList<>();
    final LinkedList<Map<String, Object>> avisos = new LinkedList<>();
    Map<String, Object> pedido = null;   // pedido de outro jogador (ex.: voltar o turno)
    UserRequestMessage pedidoMsg = null;
    int avisoSeq = 0;
    Map<String, Object> resultado = null;
    String statusServidor = "";

    final List<OutputStream> ouvintes = new CopyOnWriteArrayList<>();
    final ScheduledExecutorService agenda = Executors.newSingleThreadScheduledExecutor();
    volatile boolean envioPendente = false;

    // =====================================================================
    public static void main(String[] args) throws Exception {
        MESA = Paths.get(System.getProperty("mesa.dir", "C:\\Users\\pedro\\Desktop\\mesa-xmage")).toAbsolutePath().normalize();
        XMAGE = Paths.get(System.getProperty("xmage.dir", "C:\\Users\\pedro\\Desktop\\XMage"));
        PORTA_WEB = Integer.parseInt(System.getProperty("mesa.porta", "8792"));
        WEB = Paths.get(System.getProperty("mesa.web", MESA.resolve("web").toString())).toAbsolutePath().normalize();
        DECKS = MESA.resolve("decks");          // os decks de quem usa esta Mesa
        GRIMORIO = Paths.get(System.getProperty("grimorio.cards", "C:\\Users\\pedro\\Desktop\\Commander\\cards.json"));
        CACHE = Paths.get(System.getProperty("mesa.cache", MESA.resolve("cache").toString()));   // site: uma pasta de imagens para todos
        Files.createDirectories(CACHE);
        // a Ponte roda escondida (javaw): grava a saída e os erros em ponte.log para dar para ver o que quebrou
        if (!Boolean.getBoolean("mesa.semLog")) try {
            Path lg = MESA.resolve("ponte.log"), velho = MESA.resolve("ponte-anterior.log");
            if (Files.exists(lg)) Files.move(lg, velho, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            java.io.PrintStream ps = new java.io.PrintStream(new java.io.FileOutputStream(lg.toFile(), true), true, "UTF-8");
            System.setOut(ps); System.setErr(ps);
            System.out.println("=== Ponte iniciada " + new java.util.Date() + " · Java " + System.getProperty("java.version") + " · memória máx " + (Runtime.getRuntime().maxMemory() >> 20) + " MB");
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> { System.err.println("Erro na thread " + t.getName() + ":"); e.printStackTrace(); });
        } catch (Exception ignored) { }
        prepararCartas();
        Files.createDirectories(DECKS);
        // primeira vez: traz os decks que já tinham sido exportados para o XMage
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DECKS)) {
            if (!ds.iterator().hasNext()) {
                Path antigos = XMAGE.resolve("decks-grimorio");
                if (Files.isDirectory(antigos)) {
                    try (DirectoryStream<Path> a = Files.newDirectoryStream(antigos, "*.dck")) {
                        for (Path f : a) Files.copy(f, DECKS.resolve(f.getFileName().toString()));
                    }
                }
            }
        }
        Ponte p = new Ponte();
        // decks de draft valem só para a partida do draft: se a Mesa fechou no meio, apaga os que sobraram
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DECKS, "Draft - *.dck")) { for (Path f : ds) Files.deleteIfExists(f); } catch (Exception ignored) { }
        p.iniciarWeb();
        new Thread(p::lacoAmigos, "amigos").start();
        new Thread(Ponte::cartasNovasNoBanco, "cartas-novas").start();
        // já liga o XMage deste PC em segundo plano: partidas contra bots e o Chefe do dia rodam aqui, e assim
        // não esperam ~1 minuto ao começar (fica desligado com "botsNoServidor": true no config.json)
        new Thread(() -> { try { if (p.temXmageLocal() && !(p.config().has("botsNoServidor") && p.config().get("botsNoServidor").getAsBoolean())) p.ligarServidorLocal(true); } catch (Throwable t) { System.out.println("XMage local não ligou agora: " + t.getMessage()); } }, "xmage-local").start();
        System.out.println("Mesa no ar: http://localhost:" + PORTA_WEB);
    }

    // =====================================================================
    // Cartas que o XMage ainda não tem (cartas/cartas-mesa-<versão>.jar, feito em xmage-cartas): o jar traz classes novas
    // e algumas do XMage alteradas, então precisa vir ANTES dos jars dele. O servidor local recebe o jar no começo do
    // classpath; aqui na Ponte só a pasta classes/ vem antes dos jars, então as classes são abertas nela.
    static final String VERSAO_XMAGE = "1.4.63", JAR_CARTAS = "cartas-mesa-" + VERSAO_XMAGE + ".jar";
    static final String[] COLECOES_NOVAS = {"mage.sets.StarTrek", "mage.sets.StarTrekCommander"};
    static Path pastaClasses() throws Exception { return Paths.get(Ponte.class.getProtectionDomain().getCodeSource().getLocation().toURI()); }
    /** o jar das cartas, ou null se não há (ou se o XMage instalado é de outra versão) */
    static Path jarCartas() {
        try {
            Path j = pastaClasses().getParent().resolve("cartas").resolve(JAR_CARTAS);
            return Files.exists(j) && System.getProperty("java.class.path").contains("mage-sets-" + VERSAO_XMAGE + ".jar") ? j : null;
        } catch (Exception e) { return null; }
    }
    /** abre o jar das cartas em classes/ quando ele muda, e tira o que a versão anterior tinha posto lá */
    static void prepararCartas() {
        try {
            Path dir = pastaClasses(), marca = dir.resolve("cartas-mesa.lista"), jar = jarCartas();
            if (!Files.isDirectory(dir)) return;
            List<String> antes = Files.exists(marca) ? Files.readAllLines(marca, StandardCharsets.UTF_8) : new ArrayList<>();
            String sha = jar == null ? "" : sha256(jar);
            if (antes.isEmpty() ? jar == null : antes.get(0).equals(sha)) return;
            for (int i = 1; i < antes.size(); i++) Files.deleteIfExists(dir.resolve(antes.get(i)));
            Files.deleteIfExists(marca);
            if (jar == null) return;
            List<String> lista = new ArrayList<>(); lista.add(sha);
            try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
                for (java.util.zip.ZipEntry e : Collections.list(z.entries())) if (!e.isDirectory() && !e.getName().startsWith("META-INF/") && !e.getName().contains("..")) lista.add(e.getName());
                Files.write(marca, ("abrindo\n" + String.join("\n", lista.subList(1, lista.size())) + "\n").getBytes(StandardCharsets.UTF_8));   // se parar no meio, a próxima vez refaz
                for (String n : lista.subList(1, lista.size())) {
                    Path d = dir.resolve(n); Files.createDirectories(d.getParent());
                    try (InputStream in = z.getInputStream(z.getEntry(n))) { Files.copy(in, d, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
                }
            }
            Files.write(marca, (String.join("\n", lista) + "\n").getBytes(StandardCharsets.UTF_8));
            System.out.println("Cartas da Mesa abertas: " + (lista.size() - 1) + " arquivos");
        } catch (Throwable t) { System.out.println("Não consegui preparar as cartas da Mesa: " + t); }
    }
    /** o banco de cartas deste lado (o servidor completa o dele sozinho ao ligar) */
    static void cartasNovasNoBanco() {
        if (jarCartas() == null && !Files.exists(Paths.get(System.getProperty("java.class.path").split(File.pathSeparator)[0], "cartas-mesa.lista"))) return;
        try {
            mage.cards.repository.CardRepository rep = mage.cards.repository.CardRepository.instance;
            List<mage.cards.repository.CardInfo> novas = new ArrayList<>();
            for (String nome : COLECOES_NOVAS) {
                mage.cards.ExpansionSet set = (mage.cards.ExpansionSet) Class.forName(nome).getMethod("getInstance").invoke(null);
                for (mage.cards.ExpansionSet.SetCardInfo i : set.getSetCardInfo()) if (rep.findCard(set.getCode(), i.getCardNumber(), false) == null) {
                    mage.cards.Card c = mage.cards.CardImpl.createCard(i.getCardClass(), new mage.cards.CardSetInfo(i.getName(), set.getCode(), i.getCardNumber(), i.getRarity(), i.getGraphicInfo()));
                    if (c != null) novas.add(new mage.cards.repository.CardInfo(c));
                }
            }
            if (!novas.isEmpty()) { rep.saveCards(novas, rep.getContentVersionConstant()); System.out.println("Cartas novas no banco: " + novas.size()); }
        } catch (Throwable t) { System.out.println("Não consegui pôr as cartas novas no banco: " + t); }
    }

    // =====================================================================
    // Servidor web
    void iniciarWeb() throws IOException {
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", PORTA_WEB), 50);
        srv.setExecutor(Executors.newCachedThreadPool());
        srv.createContext("/", this::estatico);
        srv.createContext("/api/estado", ex -> json(ex, 200, estado()));
        srv.createContext("/api/eventos", this::eventos);
        srv.createContext("/api/decks", ex -> json(ex, 200, listarDecksInfo()));
        srv.createContext("/api/deck", this::rotaDeck);
        srv.createContext("/api/cartasInfo", this::rotaCartasInfo);   // client novo: tipo, custo, cores e raridade de cada carta, do próprio XMage
        srv.createContext("/api/perfil", this::rotaPerfil);
        srv.createContext("/api/ia", this::rotaIa);
        srv.createContext("/api/mundo", this::rotaMundo);
        srv.createContext("/api/draft", this::rotaDraft);
        srv.createContext("/api/atividade", ex -> {   // a página conta a tela aberta e há quanto tempo ninguém mexe (web/atividade.js)
            JsonObject b = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
            try {
                String t = b.has("tela") ? b.get("tela").getAsString() : "";
                telaAberta = t.matches("[a-zA-Z-]{0,30}") ? t : "";
                mexeuEm = System.currentTimeMillis() - 1000 * Math.max(0, Math.min(864000, b.has("parado") ? b.get("parado").getAsLong() : 0));
                paginaVisivel = !b.has("visivel") || b.get("visivel").getAsBoolean();
            } catch (RuntimeException ignored) { }
            json(ex, 200, Collections.singletonMap("ok", true));
        });
        srv.createContext("/api/versao", ex -> {   // versão instalada (versao.txt vem no instalador; sem ele = cópia de desenvolvimento)
            String v = "dev";
            try { Path f = MESA.resolve("versao.txt"); if (Files.exists(f)) v = new String(Files.readAllBytes(f), StandardCharsets.UTF_8).trim(); } catch (Exception ignored) { }
            json(ex, 200, Collections.singletonMap("versao", v));
        });
        srv.createContext("/api/atualizar", this::rotaAtualizar);
        srv.createContext("/api/atualizacao", ex -> {   // GET = como está a atualização automática; POST {acao:"aplicar"|"procurar"}
            try {
                if ("POST".equals(ex.getRequestMethod())) {
                    String acao = corpo(ex).get("acao").getAsString();
                    if ("aplicar".equals(acao)) { json(ex, 200, Collections.singletonMap("resultado", aplicarAtualizacao())); return; }
                    if ("procurar".equals(acao)) new Thread(this::procurarAtualizacao, "atualizador").start();
                }
                json(ex, 200, att);
            } catch (Throwable t) { json(ex, 200, Collections.singletonMap("erro", mensagem(t))); }
        });
        if (!SITE) new Thread(() -> {   // procura ao abrir e depois a cada 3 horas (Mesa aberta o dia todo)
            try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
            while (true) {
                if (!"pronta".equals(att.get("fase")) && !"reiniciando".equals(att.get("fase"))) procurarAtualizacao();
                Object f = att.get("fase");
                try { Thread.sleep("aguardando".equals(f) ? 5 * 60_000L : "erro".equals(f) ? 10 * 60_000L : 3 * 3600_000L); } catch (InterruptedException e) { return; }
            }
        }, "atualizador").start();
        srv.createContext("/api/amigos", this::rotaAmigos);
        srv.createContext("/api/natal", ex -> {   // evento de Natal: GET = ranking; POST {deck} = enfrentar o Papai Noel
            try {
                if ("POST".equals(ex.getRequestMethod())) {
                    String deck = corpo(ex).get("deck").getAsString();
                    synchronized (trava) { fase = "conectando"; erro = null; }
                    mudou();
                    new Thread(() -> { try { enfrentarNatal(deck); }
                        catch (Throwable t) { t.printStackTrace(); synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    json(ex, 200, Collections.singletonMap("ok", true));
                } else {
                    JsonObject c = new JsonObject(); c.addProperty("id", idMesa());
                    json(ex, 200, GSON.fromJson(postAmigos("natal", c), Map.class));
                }
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor da Mesa. Confira a internet." : mensagem(e)));
            }
        });
        // chefes que já passaram pelo Chefe do dia (para escolher como deck dos bots)
        srv.createContext("/api/chefesPassados", ex -> {
            try { json(ex, 200, GSON.fromJson(postAmigos("chefesPassados", corpoId()), Map.class)); }
            catch (Exception e) { json(ex, 200, Collections.singletonMap("chefes", Collections.emptyList())); }
        });
        // mundo 2, batalha 3 (A Balança): por enquanto só para testar, com um deck seu
        for (String luta : LUTAS.keySet()) srv.createContext("/api/" + luta, ex -> {
            JsonObject b = corpo(ex); String deck = b.get("deck").getAsString();
            synchronized (trava) { fase = "conectando"; erro = null; }
            mudou();
            new Thread(() -> { try { enfrentarLuta(luta, deck); }
                catch (Throwable t) { t.printStackTrace(); synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
            json(ex, 200, Collections.singletonMap("ok", true));
        });
        srv.createContext("/api/chefe", ex -> {
            try {
                if ("POST".equals(ex.getRequestMethod())) {
                    JsonObject b = corpo(ex);
                    String deck = b.get("deck").getAsString();
                    synchronized (trava) { fase = "conectando"; erro = null; }
                    mudou();
                    new Thread(() -> { try { enfrentarChefe(deck); }
                        catch (Throwable t) { t.printStackTrace(); synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    json(ex, 200, Collections.singletonMap("ok", true));
                } else json(ex, 200, infoChefe("1".equals(query(ex.getRequestURI().getRawQuery()).get("forcar"))));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor da Mesa. Confira a internet." : mensagem(e)));
            }
        });
        srv.createContext("/api/deckDia", ex -> {
            try {
                if ("POST".equals(ex.getRequestMethod())) {
                    synchronized (trava) { fase = "conectando"; erro = null; }
                    mudou();
                    new Thread(() -> { try { jogarDeckDia(); }
                        catch (Throwable t) { t.printStackTrace(); synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    json(ex, 200, Collections.singletonMap("ok", true));
                } else json(ex, 200, infoDeckDia("1".equals(query(ex.getRequestURI().getRawQuery()).get("forcar"))));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor da Mesa. Confira a internet." : mensagem(e)));
            }
        });
        srv.createContext("/api/maoParceiro", ex -> {   // 2v2: manda a minha mão e traz a do parceiro (via Zera)
            try {
                UUID g = gameId;
                if (!modo2v2 || assistindo || g == null) { json(ex, 200, Collections.singletonMap("parceiros", new ArrayList<>())); return; }
                JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); c.addProperty("jogo", g.toString()); c.addProperty("jogador", meuNome);
                c.add("cartas", minhaMaoJson());
                json(ex, 200, postAmigos("mao", c));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", "sem conexão com o servidor do grupo"));
            }
        });
        srv.createContext("/api/foils", ex -> {   // foils na partida: aviso as minhas e trago as de todos (via Zera)
            try {
                UUID g = gameId;
                if (g == null) { json(ex, 200, Collections.singletonMap("jogadores", new ArrayList<>())); return; }
                JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); c.addProperty("jogo", g.toString());
                if (!assistindo) c.addProperty("jogador", meuNome);
                json(ex, 200, postAmigos("foils", c));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", "sem conexão com o servidor do grupo"));
            }
        });
        srv.createContext("/api/loja", ex -> {   // economia: saldo, comprar e abrir booster, coleção (tudo no Zera)
            try {
                JsonObject c = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
                c.addProperty("id", idMesa());
                json(ex, 200, postAmigos("loja", c));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor do grupo." : mensagem(e)));
            }
        });
        srv.createContext("/api/troca", ex -> {   // troca de cartas entre amigos (sessão no Zera)
            try {
                JsonObject c = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
                if (c.has("id")) { c.addProperty("trocaId", c.get("id").getAsString()); }
                c.addProperty("id", idMesa());
                json(ex, 200, postAmigos("troca", c));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor do grupo." : mensagem(e)));
            }
        });
        srv.createContext("/api/bazar", ex -> {   // o Bazar: mercadoria do dia, lista de desejos, desmanchar (no Zera)
            try {
                JsonObject c = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
                c.addProperty("id", idMesa());
                json(ex, 200, postAmigos("bazar", c));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor do grupo." : mensagem(e)));
            }
        });
        srv.createContext("/api/nivel", ex -> {   // trilha de níveis: prêmios, molduras, carta à escolha (no Zera)
            try {
                JsonObject c = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
                c.addProperty("id", idMesa());
                json(ex, 200, postAmigos("nivel", c));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor do grupo." : mensagem(e)));
            }
        });
        if (JORNADA) srv.createContext("/api/jornada", this::rotaJornada);
        srv.createContext("/api/campanha", ex -> {   // campanha: deck inicial e progresso (no Zera)
            try {
                JsonObject c = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
                c.addProperty("id", idMesa());
                if (c.has("acao") && "jogar".equals(c.get("acao").getAsString())) {   // começa a batalha n
                    int n = c.get("n").getAsInt();
                    if (ABISMO_LIVRE && c.has("deck")) deckAbismo = c.get("deck").getAsString();
                    synchronized (trava) { fase = "conectando"; erro = null; }
                    mudou();
                    new Thread(() -> { try { jogarCampanha(n); }
                        catch (Throwable t) { t.printStackTrace(); synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    json(ex, 200, Collections.singletonMap("ok", true));
                    return;
                }
                json(ex, 200, postAmigos("campanha", c));
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor do grupo." : mensagem(e)));
            }
        });
        srv.createContext("/api/playmat", ex -> {   // o meu playmat: modelo pronto ou foto (vai para o Zera, todos veem)
            try {
                JsonObject c = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
                c.addProperty("id", idMesa());
                if (meuNome != null) c.addProperty("jogador", meuNome);
                json(ex, 200, postAmigos("playmat", c));
                synchronized (playmatsCache) { playmatsCache.clear(); }
            } catch (Exception e) {
                json(ex, 200, Collections.singletonMap("erro", e instanceof IOException ? "Sem conexão com o servidor do grupo." : mensagem(e)));
            }
        });
        srv.createContext("/api/playmats", ex -> {   // playmat de cada jogador da partida (nomes do XMage)
            try {
                String q = query(ex.getRequestURI().getRawQuery()).getOrDefault("n", "");
                long agora = System.currentTimeMillis();
                synchronized (playmatsCache) {
                    Object[] c = playmatsCache.get(q);
                    if (c != null && agora - (Long) c[0] < 60_000) { json(ex, 200, c[1]); return; }
                }
                JsonObject c = new JsonObject(); c.addProperty("id", idMesa());
                com.google.gson.JsonArray js = new com.google.gson.JsonArray();
                for (String n : q.split("\\|")) if (!n.isEmpty()) js.add(n);
                c.add("jogadores", js);
                Object r = GSON.fromJson(postAmigos("playmats", c), Map.class);
                synchronized (playmatsCache) { playmatsCache.put(q, new Object[]{agora, r}); }
                json(ex, 200, r);
            } catch (Exception e) { json(ex, 200, new JsonObject()); }
        });
        srv.createContext("/api/playmatImg", ex -> {   // imagem do playmat (baixa do Zera uma vez por versão e guarda)
            try {
                Map<String, String> q = query(ex.getRequestURI().getRawQuery());
                String cod = q.getOrDefault("c", ""), ver = q.getOrDefault("v", "0");
                if (!cod.matches("[A-Za-z0-9]{3,12}") || !ver.matches("\\d{1,15}")) { ex.sendResponseHeaders(404, -1); ex.close(); return; }
                Path dir = CACHE.resolve("playmats"); Files.createDirectories(dir);
                Path f = dir.resolve(cod + "_" + ver + ".jpg");
                if (!Files.exists(f)) {
                    HttpURLConnection hc = (HttpURLConnection) new URL(enderecoAmigos() + "/playmatImg?c=" + cod).openConnection();
                    hc.setConnectTimeout(4000); hc.setReadTimeout(15000);
                    if (hc.getResponseCode() != 200) { ex.sendResponseHeaders(404, -1); ex.close(); return; }
                    byte[] d; try (InputStream in = hc.getInputStream()) { d = lerTudo(in); }
                    try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, cod + "_*.jpg")) { for (Path v : ds) Files.deleteIfExists(v); }   // versões antigas
                    Files.write(f, d);
                }
                byte[] d = Files.readAllBytes(f);
                ex.getResponseHeaders().set("Content-Type", "image/jpeg");
                ex.getResponseHeaders().set("Cache-Control", "max-age=31536000");
                ex.sendResponseHeaders(200, d.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(d); }
            } catch (Exception e) { try { ex.sendResponseHeaders(500, -1); } catch (Exception ignored) { } ex.close(); }
        });
        srv.createContext("/api/prefs", ex -> {   // configurações da tela (cursor, música, volume...) num arquivo: não somem se o navegador limpar os dados
            Path f = MESA.resolve("prefs.json");
            try {
                synchronized (travaPrefs) {
                    JsonObject o = Files.exists(f) ? JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
                    if ("POST".equals(ex.getRequestMethod())) {
                        JsonObject b = corpo(ex);
                        String k = b.get("k").getAsString();
                        if (b.has("v") && !b.get("v").isJsonNull()) o.addProperty(k, b.get("v").getAsString()); else o.remove(k);
                        Files.write(f, GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
                    }
                    json(ex, 200, o);
                }
            } catch (Exception e) { json(ex, 200, new JsonObject()); }
        });
        srv.createContext("/api/reconectar", ex -> {   // voltar para a partida em andamento (caiu, fechou ou travou)
            try {
                if ("POST".equals(ex.getRequestMethod())) {
                    new Thread(() -> reconectar(false)).start();
                    json(ex, 200, Collections.singletonMap("ok", true));
                } else json(ex, 200, partidaSalvaInfo());
            } catch (Throwable t) { json(ex, 200, Collections.singletonMap("erro", mensagem(t))); }
        });
        srv.createContext("/api/chat", ex -> {   // manda mensagem no chat da partida (todos os jogadores recebem)
            try {
                JsonObject b = corpo(ex);
                if (session == null || gameChatId == null) throw new IllegalStateException("Fora de partida: o chat da mesa só funciona durante um jogo.");
                String t = b.get("texto").getAsString();
                if (t.length() > 1000) t = t.substring(0, 1000);
                boolean ok = session.sendChatMessage(gameChatId, t);
                json(ex, 200, Collections.singletonMap("ok", ok));
            } catch (Throwable t) {
                json(ex, 200, Collections.singletonMap("erro", mensagem(t)));
            }
        });
        srv.createContext("/api/salasRede", ex -> {   // salas anunciadas por outras Mesas na rede (Radmin/LAN)
            List<Map<String, Object>> l = new ArrayList<>();
            long agora = System.currentTimeMillis();
            synchronized (salasRede) {
                salasRede.values().removeIf(x -> agora - (Long) x.get("_t") > 7000);
                for (Map<String, Object> x : salasRede.values()) { Map<String, Object> c = new LinkedHashMap<>(x); c.remove("_t"); l.add(c); }
            }
            json(ex, 200, l);
        });
        srv.createContext("/api/novo", this::novo);
        srv.createContext("/api/acao", this::acao);
        srv.createContext("/api/sair", ex -> {
            new Thread(this::abandonar).start();
            json(ex, 200, Collections.singletonMap("ok", true));
        });
        srv.createContext("/img", this::imagem);
        srv.createContext("/api/paradas", this::rotaParadas);
        srv.createContext("/api/config", this::rotaConfig);
        srv.createContext("/api/mesas", this::rotaMesas);
        srv.createContext("/api/mesa", this::rotaMesa);
        srv.createContext("/api/musicas", ex -> {   // música de fundo: tudo que estiver em web\musica
            List<String> l = new ArrayList<>();
            Path d = WEB.resolve("musica");
            if (Files.isDirectory(d)) {
                try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
                    for (Path f : ds) {
                        String n = f.getFileName().toString().toLowerCase();
                        if (n.endsWith(".mp3") || n.endsWith(".ogg") || n.endsWith(".opus") || n.endsWith(".m4a") || n.endsWith(".wav")) l.add("musica/" + f.getFileName());
                    }
                }
            }
            Collections.sort(l);
            json(ex, 200, l);
        });
        srv.createContext("/api/fundos", ex -> {   // imagens de fundo do menu: tudo que estiver em web\fundos
            List<String> l = new ArrayList<>();
            Path d = WEB.resolve("fundos");
            if (Files.isDirectory(d)) {
                try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
                    for (Path f : ds) {
                        String n = f.getFileName().toString().toLowerCase();
                        if (n.endsWith(".webp") || n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")) l.add("fundos/" + f.getFileName());
                    }
                }
            }
            Collections.sort(l);
            json(ex, 200, l);
        });
        srv.createContext("/api/desligar", ex -> {
            json(ex, 200, Collections.singletonMap("ok", true));
            new Thread(this::desligar).start();
        });
        srv.start();
        iniciarDescoberta();
    }

    void estatico(HttpExchange ex) throws IOException {
        String p = ex.getRequestURI().getPath();
        if (p.equals("/")) p = "/index.html";
        Path f = WEB.resolve(p.substring(1)).normalize();
        if (!f.startsWith(WEB) || !Files.isRegularFile(f)) {
            ex.sendResponseHeaders(404, -1);
            ex.close();
            return;
        }
        String tipo = p.endsWith(".html") ? "text/html; charset=utf-8" : p.endsWith(".js") ? "application/javascript" :
                p.endsWith(".css") ? "text/css" : p.endsWith(".svg") ? "image/svg+xml" :
                p.endsWith(".webp") ? "image/webp" : p.endsWith(".png") ? "image/png" :
                (p.endsWith(".jpg") || p.endsWith(".jpeg")) ? "image/jpeg" :
                p.endsWith(".mp3") ? "audio/mpeg" : (p.endsWith(".ogg") || p.endsWith(".opus")) ? "audio/ogg" :
                p.endsWith(".m4a") ? "audio/mp4" : p.endsWith(".wav") ? "audio/wav" : "application/octet-stream";
        byte[] b = Files.readAllBytes(f);
        if (JORNADA && p.equals("/index.html")) b = new String(b, StandardCharsets.UTF_8).replace("</body>", "<link rel=\"stylesheet\" href=\"jornada/jornada.css\"><script src=\"jornada/jornada.js\"></script></body>").getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", tipo);
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    static void json(HttpExchange ex, int code, Object o) throws IOException {
        byte[] b = GSON.toJson(o).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    static JsonObject corpo(HttpExchange ex) throws IOException {
        String s = new String(readAll(ex.getRequestBody()), StandardCharsets.UTF_8);
        return s.isEmpty() ? new JsonObject() : JsonParser.parseString(s).getAsJsonObject();
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    void eventos(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "text/event-stream");
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, 0);
        OutputStream out = ex.getResponseBody();
        try {
            enviar(out, GSON.toJson(estado()));
            ouvintes.add(out);
            while (ouvintes.contains(out)) {   // mantém a conexão viva
                Thread.sleep(15000);
                synchronized (out) {
                    out.write(": ping\n\n".getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
            }
        } catch (Exception e) {
            ouvintes.remove(out);
        } finally {
            try { ex.close(); } catch (Exception ignored) { }
        }
    }

    static void enviar(OutputStream out, String dados) throws IOException {
        synchronized (out) {
            out.write(("data: " + dados + "\n\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
    }

    /** Agrupa várias mudanças seguidas num envio só. */
    void mudou() {
        if (envioPendente) return;
        envioPendente = true;
        agenda.schedule(() -> {
            envioPendente = false;
            String s = GSON.toJson(estado());
            for (OutputStream o : ouvintes) {
                try { enviar(o, s); } catch (Exception e) { ouvintes.remove(o); }
            }
        }, 60, TimeUnit.MILLISECONDS);
    }

    Map<String, Object> estado() {
        synchronized (trava) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fase", fase);
            m.put("erro", erro);
            m.put("servidor", statusServidor);
            m.put("eu", playerId == null ? null : playerId.toString());
            m.put("jogo", jogo);
            m.put("prompt", prompt);
            m.put("log", new ArrayList<>(log));
            { Estatisticas st = stats; if (st != null) m.put("danoCmd", st.danoDeCmd.lista()); }
            m.put("avisos", new ArrayList<>(avisos));
            m.put("resultado", resultado);
            if (JORNADA) m.put("jornada", lutaJornada);
            m.put("pedido", pedido);
            m.put("reconexao", reconexao);
            m.put("assistindo", assistindo);
            m.put("modo2v2", modo2v2); m.put("gigante", modo2v2 && gigante2v2); m.put("cabecas", modo2v2 && cabecas2v2); m.put("oferecerCabecas", servidorTemCabecas());
            if (modo2v2 && timesJogo != null) m.put("times", timesJogo);
            if ("lobby".equals(fase)) m.put("partidaSalva", partidaSalvaInfo());
            m.put("cartoes", "jogo".equals(fase) || "fim".equals(fase) ? cartoesPartida : null);
            if ("sala".equals(fase)) synchronized (chatSala) { m.put("chatSala", new ArrayList<>(chatSala)); }
            return m;
        }
    }

    void aviso(String texto) {
        synchronized (trava) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", ++avisoSeq);
            a.put("texto", texto);
            avisos.add(a);
            while (avisos.size() > 8) avisos.removeFirst();
        }
        mudou();
    }

    List<String> listarDecks() throws IOException {
        List<String> r = new ArrayList<>();
        if (Files.isDirectory(DECKS)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(DECKS)) {
                for (Path p : ds) {
                    String n = p.getFileName().toString();
                    if (n.endsWith(".dck") || n.endsWith(".txt")) r.add(n);
                }
            }
            // decks ganhos derrotando o Chefe do dia ficam em decks\chefes
            Path ch = DECKS.resolve("chefes");
            if (Files.isDirectory(ch)) try (DirectoryStream<Path> ds = Files.newDirectoryStream(ch, "*.dck")) { for (Path p : ds) r.add("chefes/" + p.getFileName()); }
        }
        Collections.sort(r, String.CASE_INSENSITIVE_ORDER);
        return r;
    }

    // =====================================================================
    // Meus decks: lista, detalhes, importar do Grimório, colar lista, apagar
    /**
     * Em que seção da lista estamos ("Commander", "Deck", "Sideboard"). A Mesa grava "Sideboard" + comandante nos .txt;
     * nos outros sites (e no Exportar) vem "Commander" antes, e aí "Sideboard" são mesmo as cartas de fora.
     */
    static class SecaoLista {
        String secao = "deck"; boolean temCmd = false; int nCmd = 0;
        /** Linha de cabeçalho? Muda de seção. A linha vazia depois do comandante volta para o deck. */
        boolean cabecalho(String l) {
            if (l.isEmpty() && secao.equals("cmd") && temCmd) { secao = "deck"; return true; }
            String c = l.replaceAll("\\s*:?\\s*(\\(\\d+\\))?$", "").toLowerCase();
            if (c.matches("commanders?|comandantes?")) secao = "cmd";
            else if (c.matches("deck|main|mainboard")) secao = "deck";
            else if (c.equals("sideboard")) secao = "side";
            else return false;
            return true;
        }
        /** Depois de ler cada carta. Comandantes são no máximo 2 (parceiros): lista sem linha vazia nem "Deck" segue como deck. */
        void carta() { if (secao.equals("cmd")) { temCmd = true; if (++nCmd == 2) secao = "deck"; } }
        boolean fora() { return secao.equals("side") && temCmd; }
        boolean comandante() { return secao.equals("cmd") || secao.equals("side") && !temCmd; }
    }

    /** Lê um deck (.dck do XMage ou .txt de texto) e devolve as cartas: [qtd, nome, set, num, éComandante]. */
    static List<Object[]> lerCartas(Path p) throws IOException {
        List<Object[]> r = new ArrayList<>();
        SecaoLista secao = new SecaoLista();
        for (String bruta : new String(Files.readAllBytes(p), StandardCharsets.UTF_8).split("\r?\n")) {
            String l = bruta.trim();
            if (secao.cabecalho(l) || l.isEmpty() || l.startsWith("NAME:") || l.startsWith("//") || l.startsWith("#")) continue;
            if (secao.fora()) continue;   // sideboard de verdade: sai no lerSide
            boolean sb = secao.comandante();
            secao.carta();
            if (l.startsWith("SB:")) { sb = true; l = l.substring(3).trim(); }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)x?\\s+(?:\\[([^:\\]]*):([^\\]]*)\\]\\s+)?(.+)$").matcher(l);
            if (!m.matches()) continue;
            r.add(new Object[]{Integer.parseInt(m.group(1)), m.group(4).trim(), m.group(2) == null ? "" : m.group(2), m.group(3) == null ? "" : m.group(3), sb});
        }
        return r;
    }

    // Sideboard da Mesa: fica no próprio arquivo do deck, em linhas de comentário ("# SIDEBOARD: 1 [SET:NUM] Nome").
    // Não dá para usar o "SB:" do XMage: no Commander ele marca o comandante. Assim o sideboard não entra na partida
    // nem na conta das 100 cartas (o lerCartas pula linhas com "#").
    static final String PREFIXO_SIDE = "# SIDEBOARD: ";
    /** Cartas do sideboard: [qtd, nome, set, num]. */
    static List<Object[]> lerSide(Path p) throws IOException {
        List<Object[]> r = new ArrayList<>();
        SecaoLista secao = new SecaoLista();
        for (String bruta : new String(Files.readAllBytes(p), StandardCharsets.UTF_8).split("\r?\n")) {
            String l = bruta.trim();
            if (secao.cabecalho(l)) continue;
            if (l.startsWith(PREFIXO_SIDE)) l = l.substring(PREFIXO_SIDE.length()).trim();
            else { if (!secao.fora()) { if (l.matches("\\d+x?\\s.+")) secao.carta(); continue; } }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)x?\\s+(?:\\[([^:\\]]*):([^\\]]*)\\]\\s+)?(.+)$").matcher(l);
            if (!m.matches()) continue;
            r.add(new Object[]{Integer.parseInt(m.group(1)), m.group(4).trim(), m.group(2) == null ? "" : m.group(2), m.group(3) == null ? "" : m.group(3)});
        }
        return r;
    }
    /**
     * Exportar: o mesmo deck como lista simples (.txt, com "Commander", "Deck" e "Sideboard", que os outros sites entendem)
     * e como .dck do XMage. O XMage descarta sem avisar a linha de .dck sem edição, então quem não tem ganha uma aqui;
     * as que ele não conhece voltam em "faltam".
     */
    static Map<String, Object> exportarDeck(Path p, String nome) throws IOException {
        Map<String, Integer> cmd = new LinkedHashMap<>(), deck = new LinkedHashMap<>(), side = new LinkedHashMap<>();
        StringBuilder dck = new StringBuilder("NAME:" + nome + "\n"), dckCmd = new StringBuilder(), dckSide = new StringBuilder();
        Set<String> faltam = new LinkedHashSet<>();
        List<Object[]> cartas = new ArrayList<>(lerCartas(p));
        int nDeck = cartas.size();
        cartas.addAll(lerSide(p));
        for (int i = 0; i < cartas.size(); i++) {
            Object[] c = cartas.get(i);
            int q = (Integer) c[0];
            String n = (String) c[1], set = (String) c[2], num = (String) c[3];
            boolean fora = i >= nDeck, ehCmd = !fora && (Boolean) c[4];
            List<mage.cards.repository.CardInfo> ci = mage.cards.repository.CardRepository.instance.findCards(n);
            if (ci.isEmpty()) faltam.add(n);
            else {
                n = ci.get(0).getName();   // nome inteiro das cartas divididas ("Wear // Tear")
                if (set.isEmpty() || num.isEmpty()) { set = ci.get(0).getSetCode(); num = ci.get(0).getCardNumber(); }
            }
            (fora ? side : ehCmd ? cmd : deck).merge(n, q, Integer::sum);
            (fora ? dckSide.append(PREFIXO_SIDE) : ehCmd ? dckCmd.append("SB: ") : dck).append(q).append(" [").append(set).append(':').append(num).append("] ").append(n).append('\n');
        }
        StringBuilder txt = new StringBuilder();
        String[] titulos = {"Commander", "Deck", "Sideboard"};
        List<Map<String, Integer>> secoes = Arrays.asList(cmd, deck, side);
        for (int i = 0; i < 3; i++) {
            if (secoes.get(i).isEmpty()) continue;
            txt.append(txt.length() > 0 ? "\n" : "").append(titulos[i]).append('\n');
            secoes.get(i).forEach((n, q) -> txt.append(q).append(' ').append(n).append('\n'));
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("arquivo", arquivoSeguro(nome));
        r.put("txt", txt.toString());
        r.put("dck", dck.append(dckCmd).append(dckSide).toString());
        r.put("faltam", new ArrayList<>(faltam));
        return r;
    }

    /** As linhas de sideboard de um deck já salvo (para não perder ao reimportar do Grimório). */
    static String linhasSide(Path p) {
        StringBuilder sb = new StringBuilder();
        try { if (Files.exists(p)) for (String l : new String(Files.readAllBytes(p), StandardCharsets.UTF_8).split("\r?\n")) if (l.trim().startsWith(PREFIXO_SIDE)) sb.append(l.trim()).append('\n'); } catch (IOException ignored) { }
        return sb.toString();
    }

    static String nomeDoArquivo(String arquivo) {
        return arquivo.replaceFirst("^chefes/", "").replaceAll("\\.(dck|txt)$", "").replaceAll("\\s+", " ").trim();
    }

    List<Map<String, Object>> listarDecksInfo() throws IOException {
        List<Map<String, Object>> r = new ArrayList<>();
        for (String a : listarDecks()) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("arquivo", a);
            d.put("nome", nomeDoArquivo(a));
            if (a.startsWith("chefes/")) d.put("chefe", true);
            try { d.put("quando", Files.getLastModifiedTime(DECKS.resolve(a)).toMillis()); } catch (Exception ignored) { }   // ordem "mais recentes"
            try {
                List<Object[]> cs = lerCartas(DECKS.resolve(a));
                int total = 0;
                List<Map<String, Object>> cmd = new ArrayList<>(), amostra = new ArrayList<>();
                for (Object[] c : cs) {
                    total += (Integer) c[0];
                    Map<String, Object> x = new LinkedHashMap<>();
                    x.put("nome", c[1]); x.put("set", c[2]); x.put("num", c[3]);
                    if ((Boolean) c[4]) cmd.add(x);
                    else if (!String.valueOf(c[1]).matches("(Snow-Covered )?(Plains|Island|Swamp|Mountain|Forest|Wastes)")) amostra.add(x);   // deckbox: cartas que saem da caixa
                }
                d.put("amostra", amostra);
                d.put("cartas", total);
                d.put("comandantes", cmd);
                String errado = cmdDesconhecido(cs);
                if (!errado.isEmpty()) d.put("cmdErrado", errado);   // a tela avisa antes de tentar jogar
            } catch (Exception e) {
                d.put("erro", "não consegui ler");
            }
            r.add(d);
        }
        return r;
    }

    Path arquivoDeck(String arquivo) {
        if (arquivo.startsWith("@chefe/")) {
            Path pc = CACHE.resolve("chefe").resolve(arquivo.substring(7)).normalize();
            if (!pc.startsWith(CACHE.resolve("chefe")) || !arquivo.endsWith(".dck")) throw new IllegalArgumentException("deck inválido");
            return pc;
        }
        if (arquivo.startsWith("@evolucao/")) {   // decks prontos da Teoria da Evolução (vêm com a Mesa)
            Path base = WEB.resolve("evolucao");
            Path pe = base.resolve(arquivo.substring(10)).normalize();
            if (!pe.startsWith(base) || !arquivo.endsWith(".dck")) throw new IllegalArgumentException("deck inválido");
            return pe;
        }
        Path p = DECKS.resolve(arquivo).normalize();
        if (!p.startsWith(DECKS) || !(arquivo.endsWith(".dck") || arquivo.endsWith(".txt"))) throw new IllegalArgumentException("deck inválido");
        return p;
    }

    /** Recebe decks escolhidos no PC (site): {arquivos:[{nome, conteudo}]}. Não sobrescreve: repete o nome com (2), (3)... */
    Map<String, Object> receberDecks(JsonObject b) throws IOException {
        List<String> salvos = new ArrayList<>(), recusados = new ArrayList<>();
        Files.createDirectories(DECKS);
        if (b.has("arquivos")) for (JsonElement e : b.getAsJsonArray("arquivos")) {
            if (salvos.size() >= 100) break;
            JsonObject a = e.getAsJsonObject();
            String nome = a.has("nome") ? a.get("nome").getAsString() : "", txt = a.has("conteudo") ? a.get("conteudo").getAsString() : "";
            String ext = nome.toLowerCase().endsWith(".txt") ? ".txt" : ".dck";
            String base = arquivoSeguro(nome.replaceAll("(?i)\\.(dck|txt)$", "")).replaceAll("^\\.+", "");
            // precisa ter cara de lista de cartas: linhas "1 Nome" ou "1 [SET:N] Nome"
            int linhas = 0;
            for (String l : txt.split("\\r?\\n")) if (l.trim().replaceFirst("^SB:\\s*", "").matches("\\d+\\s+.+")) linhas++;
            if (txt.length() > 300_000 || linhas == 0 || base.isEmpty()) { recusados.add(nome); continue; }
            Path f = DECKS.resolve(base + ext);
            for (int i = 2; Files.exists(f); i++) f = DECKS.resolve(base + " (" + i + ")" + ext);
            if (!f.normalize().startsWith(DECKS)) { recusados.add(nome); continue; }
            Files.write(f, txt.getBytes(StandardCharsets.UTF_8));
            salvos.add(f.getFileName().toString());
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("salvos", salvos); r.put("recusados", recusados);
        return r;
    }

    static String arquivoSeguro(String nome) {
        String n = nome.replaceAll("[\\\\/:*?\"<>|]", "").replaceAll("\\s+", " ").trim();
        if (n.isEmpty()) n = "Deck";
        return n.length() > 80 ? n.substring(0, 80) : n;
    }

    static String semAcento(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    // o XMage tem esta carta? (nomes do Scryfall: "Frente // Verso" vira "Frente"); guarda a resposta
    final Map<String, Boolean> cacheExiste = new java.util.concurrent.ConcurrentHashMap<>();
    boolean cartaExiste(String nome) {
        if (nome == null || nome.trim().isEmpty()) return true;
        return cacheExiste.computeIfAbsent(nome.trim(), n -> {
            try {
                if (!mage.cards.repository.CardRepository.instance.findCards(n).isEmpty()) return true;
                int i = n.indexOf(" // ");
                if (i > 0 && !mage.cards.repository.CardRepository.instance.findCards(n.substring(0, i)).isEmpty()) return true;
                return false;
            } catch (Throwable t) { return true; }   // na dúvida não acusa
        });
    }
    /** Comandantes que o XMage não conhece (nome escrito errado, como "1 Edgar Markov", ou carta que ainda não existe lá). Vazio: tudo certo. */
    String cmdDesconhecido(List<Object[]> cartas) {
        StringBuilder r = new StringBuilder();
        for (Object[] c : cartas) if ((Boolean) c[4] && !cartaExiste((String) c[1])) r.append(r.length() > 0 ? " + " : "").append(c[1]);
        return r.toString();
    }
    void rotaDeck(HttpExchange ex) throws IOException {
        String acao = ex.getRequestURI().getPath().replaceFirst("^/api/deck/?", "");
        try {
            if (acao.isEmpty() || acao.equals("ver")) {
                Map<String, String> q = query(ex.getRequestURI().getRawQuery());
                List<Map<String, Object>> cs = new ArrayList<>();
                for (Object[] c : lerCartas(arquivoDeck(q.get("arquivo")))) {
                    Map<String, Object> x = new LinkedHashMap<>();
                    x.put("qtd", c[0]); x.put("nome", c[1]); x.put("set", c[2]); x.put("num", c[3]); x.put("comandante", c[4]);
                    cs.add(x);
                }
                for (Object[] c : lerSide(arquivoDeck(q.get("arquivo")))) {
                    Map<String, Object> x = new LinkedHashMap<>();
                    x.put("qtd", c[0]); x.put("nome", c[1]); x.put("set", c[2]); x.put("num", c[3]); x.put("comandante", false); x.put("side", true);
                    cs.add(x);
                }
                json(ex, 200, cs);
            } else if (acao.equals("exportar")) {
                String a = query(ex.getRequestURI().getRawQuery()).get("arquivo");
                json(ex, 200, exportarDeck(arquivoDeck(a), nomeDoArquivo(a)));
            } else if (acao.equals("faltam")) {   // POST {nomes:[...]} -> nomes que o XMage não tem (cartas ainda não programadas)
                JsonObject b = corpo(ex);
                List<String> faltam = new ArrayList<>();
                if (b.has("nomes")) for (JsonElement e : b.getAsJsonArray("nomes")) {
                    String n = e.getAsString();
                    if (!cartaExiste(n)) faltam.add(n);
                }
                json(ex, 200, faltam);
            } else if (acao.equals("enviar")) {   // site: decks (.dck/.txt) que a pessoa escolheu no PC dela
                json(ex, 200, receberDecks(corpo(ex)));
            } else if (acao.equals("importar")) {
                json(ex, 200, importarGrimorio());
            } else if (acao.equals("colar")) {
                JsonObject b = corpo(ex);
                json(ex, 200, colarLista(b.get("nome").getAsString(), b.has("comandante") ? b.get("comandante").getAsString() : "", b.get("lista").getAsString()));
            } else if (acao.equals("salvar")) {
                json(ex, 200, salvarDeck(corpo(ex)));
            } else if (acao.equals("tokens")) {   // arte escolhida de cada token, por deck (tokens-decks.json)
                Path f = MESA.resolve("tokens-decks.json");
                String arq = query(ex.getRequestURI().getRawQuery()).get("arquivo");
                JsonObject todos;
                synchronized (this) {
                    todos = Files.exists(f) ? JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
                    if ("POST".equals(ex.getRequestMethod())) {
                        JsonObject b = corpo(ex);
                        arq = b.get("arquivo").getAsString();
                        todos.add(arq, b.getAsJsonObject("tokens"));
                        Files.write(f, GSON.toJson(todos).getBytes(StandardCharsets.UTF_8));
                    }
                }
                json(ex, 200, arq != null && todos.has(arq) ? todos.get(arq) : new JsonObject());
            } else if (acao.equals("historico")) {   // o que entrou/saiu de cada deck, salvo em historico-decks.json
                Path f = MESA.resolve("historico-decks.json");
                JsonObject todos; String arqResp = query(ex.getRequestURI().getRawQuery()).get("arquivo");
                synchronized (this) {
                    todos = Files.exists(f) ? JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
                    if ("POST".equals(ex.getRequestMethod())) {
                        JsonObject b = corpo(ex);
                        String arq = b.get("arquivo").getAsString();
                        if (b.has("arquivoAntigo") && !b.get("arquivoAntigo").isJsonNull()) {      // deck renomeado: leva o histórico junto
                            String ant = b.get("arquivoAntigo").getAsString();
                            if (!ant.equals(arq) && todos.has(ant)) { todos.add(arq, todos.get(ant)); todos.remove(ant); }
                        }
                        com.google.gson.JsonArray l = todos.has(arq) ? todos.getAsJsonArray(arq) : new com.google.gson.JsonArray();
                        if (b.has("registro")) l.add(b.get("registro"));
                        while (l.size() > 60) l.remove(0);
                        todos.add(arq, l); arqResp = arq;
                        Files.write(f, GSON.toJson(todos).getBytes(StandardCharsets.UTF_8));
                    }
                }
                json(ex, 200, arqResp != null && todos.has(arqResp) ? todos.get(arqResp) : new com.google.gson.JsonArray());
            } else if (acao.equals("apagar")) {
                JsonObject b = corpo(ex);
                Files.deleteIfExists(arquivoDeck(b.get("arquivo").getAsString()));
                json(ex, 200, Collections.singletonMap("ok", true));
            } else {
                json(ex, 404, Collections.singletonMap("erro", "rota desconhecida"));
            }
        } catch (Exception e) {
            json(ex, 400, Collections.singletonMap("erro", mensagem(e)));
        }
    }

    /** Lê os decks do Grimório (cards.json) e grava um .dck para cada um. */
    Map<String, Object> importarGrimorio() throws IOException {
        if (!Files.exists(GRIMORIO)) throw new IllegalStateException("Não achei o Grimório em " + GRIMORIO);
        JsonObject g = JsonParser.parseString(new String(Files.readAllBytes(GRIMORIO), StandardCharsets.UTF_8)).getAsJsonObject();
        List<String> feitos = new ArrayList<>();
        java.util.regex.Pattern uri = java.util.regex.Pattern.compile("scryfall\\.com/card/([^/]+)/([^/]+)/");
        for (com.google.gson.JsonElement de : g.getAsJsonArray("decks")) {
            JsonObject dk = de.getAsJsonObject();
            String nomeDeck = dk.get("nome").getAsString();
            String cmd = dk.has("commander") && !dk.get("commander").isJsonNull() ? dk.get("commander").getAsString() : "";
            // artes já escolhidas na Mesa para este deck: a importação mantém (nome da carta -> [set, num])
            Map<String, String[]> artes = new HashMap<>();
            Path existente = DECKS.resolve(arquivoSeguro(nomeDeck) + ".dck");
            if (Files.exists(existente)) {
                for (Object[] x : lerCartas(existente)) {
                    if (!((String) x[2]).isEmpty() && !((String) x[3]).isEmpty()) artes.put((String) x[1], new String[]{(String) x[2], (String) x[3]});
                }
            }
            StringBuilder sb = new StringBuilder();
            for (com.google.gson.JsonElement ce : dk.getAsJsonArray("cartas")) {
                JsonObject c = ce.getAsJsonObject();
                String nome = semAcento(c.get("nome").getAsString().split(" // ")[0]);
                int qtd = c.has("qtd") ? c.get("qtd").getAsInt() : 1;
                String set = "", num = "";
                if (c.has("scryfall") && c.get("scryfall").isJsonObject()) {
                    JsonObject s = c.getAsJsonObject("scryfall");
                    if (s.has("scryfall_uri") && !s.get("scryfall_uri").isJsonNull()) {
                        java.util.regex.Matcher m = uri.matcher(s.get("scryfall_uri").getAsString());
                        if (m.find()) { set = m.group(1).toUpperCase(); num = m.group(2); }
                    }
                }
                if (artes.containsKey(nome)) { set = artes.get(nome)[0]; num = artes.get(nome)[1]; }
                boolean ehCmd = "COMMANDER".equals(c.has("grupo") ? c.get("grupo").getAsString() : "") || nome.equals(semAcento(cmd));
                sb.append(ehCmd ? "SB: " : "").append(qtd).append(set.isEmpty() ? " " : " [" + set + ":" + num + "] ").append(nome).append('\n');
            }
            String arq = arquivoSeguro(nomeDeck) + ".dck";
            String side = linhasSide(existente);   // o Grimório não tem o sideboard da Mesa: mantém o que já estava
            if (!side.isEmpty()) sb.append('\n').append(side);
            Files.write(DECKS.resolve(arq), sb.toString().getBytes(StandardCharsets.UTF_8));
            feitos.add(nomeDoArquivo(arq));
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", true);
        r.put("decks", feitos);
        return r;
    }

    /** Editor de deck: grava {nome, cartas:[{qtd, nome, set, num, comandante}]} como .dck (com edição quando conhecida). */
    Map<String, Object> salvarDeck(JsonObject b) throws IOException {
        String nome = b.get("nome").getAsString().trim();
        if (nome.isEmpty()) throw new IllegalArgumentException("Dê um nome ao deck.");
        StringBuilder sb = new StringBuilder(), sideTxt = new StringBuilder();
        int total = 0;
        boolean semEdicao = false;
        for (com.google.gson.JsonElement e : b.getAsJsonArray("cartas")) {
            JsonObject c = e.getAsJsonObject();
            String n = semAcento(c.get("nome").getAsString().split(" // ")[0]);
            int q = c.get("qtd").getAsInt();
            if (q <= 0) continue;
            String set = c.has("set") && !c.get("set").isJsonNull() ? c.get("set").getAsString().toUpperCase() : "";
            String num = c.has("num") && !c.get("num").isJsonNull() ? c.get("num").getAsString() : "";
            if (c.has("side") && c.get("side").getAsBoolean()) {   // sideboard: comentário, fora da partida e da conta
                sideTxt.append(PREFIXO_SIDE).append(q).append(set.isEmpty() || num.isEmpty() ? "" : " [" + set + ":" + num + "]").append(' ').append(n).append('\n');
                continue;
            }
            boolean cmd = c.has("comandante") && c.get("comandante").getAsBoolean();
            if (set.isEmpty() || num.isEmpty()) {
                try {
                    List<mage.cards.repository.CardInfo> ci = mage.cards.repository.CardRepository.instance.findCards(n);
                    if (!ci.isEmpty()) { set = ci.get(0).getSetCode(); num = ci.get(0).getCardNumber(); }
                } catch (Exception ignored) { }
            }
            if (set.isEmpty() || num.isEmpty()) semEdicao = true;
            sb.append(cmd ? "SB: " : "").append(q).append(set.isEmpty() || num.isEmpty() ? " [:]" : " [" + set + ":" + num + "]").append(' ').append(n).append('\n');
            total += q;
        }
        String texto = sb.toString();
        String ext = ".dck";
        if (semEdicao) {   // alguma carta sem edição: grava em texto simples, que o XMage acha só pelo nome
            StringBuilder main = new StringBuilder(), side = new StringBuilder();
            for (String l : texto.split("\n")) {
                if (l.isEmpty()) continue;
                boolean cmd = l.startsWith("SB: ");
                String x = (cmd ? l.substring(4) : l).replaceFirst(" \\[[^\\]]*\\]", "");
                (cmd ? side : main).append(x).append('\n');
            }
            texto = main + "\nSideboard\n" + side;
            ext = ".txt";
        }
        if (sideTxt.length() > 0) texto += "\n" + sideTxt;
        String arq = arquivoSeguro(nome) + ext;
        Files.write(DECKS.resolve(arq), texto.getBytes(StandardCharsets.UTF_8));
        // renomeou ou trocou de formato: apaga o arquivo antigo
        if (b.has("arquivoAntigo") && !b.get("arquivoAntigo").isJsonNull()) {
            String antigo = b.get("arquivoAntigo").getAsString();
            if (!antigo.isEmpty() && !antigo.equals(arq)) {
                Files.deleteIfExists(arquivoDeck(antigo));
                // as artes dos tokens são guardadas pelo nome do arquivo: vão junto com o deck renomeado
                try {
                    Path f = MESA.resolve("tokens-decks.json");
                    synchronized (this) {
                        if (Files.exists(f)) {
                            JsonObject t = JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject();
                            if (t.has(antigo)) {
                                if (!t.has(arq)) t.add(arq, t.get(antigo));
                                t.remove(antigo);
                                Files.write(f, GSON.toJson(t).getBytes(StandardCharsets.UTF_8));
                            }
                        }
                    }
                } catch (Exception ignored) { }
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", true);
        r.put("arquivo", arq);
        r.put("cartas", total);
        return r;
    }

    /** Salva uma lista colada ("1 Sol Ring", uma por linha) como deck de texto. */
    Map<String, Object> colarLista(String nome, String comandante, String lista) throws IOException {
        StringBuilder main = new StringBuilder(), side = new StringBuilder();
        int total = 0;
        String cmd = semAcento(comandante.trim().replaceFirst("^\\d+x?\\s+", "").split(" // ")[0].trim());   // colado da lista: "1 Frente // Verso"
        boolean achouCmd = false;
        SecaoLista secao = new SecaoLista();
        StringBuilder fora = new StringBuilder();
        for (String bruta : lista.split("\r?\n")) {
            String l = bruta.trim();
            if (secao.cabecalho(l) || l.isEmpty() || l.matches("(?i)^(deck|sideboard|commander|comandante)\\s*:?$")) continue;
            // export do Archidekt: "1x Nome (set) 123 *F* [Commander{top}] ^Tag,#cor^" -> categoria marca comandante / talvez
            String cat = "";
            java.util.regex.Matcher mc = java.util.regex.Pattern.compile("\\[([^\\]]*)\\]").matcher(l);
            while (mc.find()) cat += "," + mc.group(1);
            l = l.replaceAll("\\^[^^]*\\^", "").replaceAll("\\[[^\\]]*\\]", "").replaceAll("\\*[A-Za-z]+\\*", "").trim();
            if (cat.matches("(?i).*\\b(maybeboard|sideboard)\\b.*")) continue;
            boolean catCmd = cat.matches("(?i).*\\bcommander\\b.*");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)x?\\s+(.+?)(\\s+\\([A-Za-z0-9]+\\)\\s*\\S*)?$").matcher(l);
            int q; String n;
            if (m.matches()) { q = Integer.parseInt(m.group(1)); n = m.group(2); } else { q = 1; n = l; }
            n = semAcento(n.split(" // ")[0].trim());
            if (secao.fora()) { fora.append(PREFIXO_SIDE).append(q).append(' ').append(n).append('\n'); continue; }   // lista com "Commander" e "Sideboard"
            if (secao.secao.equals("cmd")) catCmd = true;
            secao.carta();
            total += q;
            if (catCmd && cmd.isEmpty()) cmd = n;
            if (catCmd || (!cmd.isEmpty() && n.equalsIgnoreCase(cmd) && !achouCmd)) {   // categoria Commander: vale também para a dupla de parceiros
                side.append(q).append(' ').append(n).append('\n'); achouCmd = true; }
            else main.append(q).append(' ').append(n).append('\n');
        }
        if (!cmd.isEmpty() && !achouCmd) { side.append("1 ").append(cmd).append('\n'); total++; }
        String arq = arquivoSeguro(nome) + ".txt";
        Files.write(DECKS.resolve(arq), (main + "\nSideboard\n" + side + (fora.length() > 0 ? "\n" + fora : "")).getBytes(StandardCharsets.UTF_8));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", true);
        r.put("arquivo", arq);
        r.put("cartas", total);
        r.put("comandante", achouCmd || !cmd.isEmpty());
        return r;
    }

    // =====================================================================
    // Perfil: nome no servidor, cor do avatar e estatísticas das partidas
    final Object travaPerfil = new Object();
    JsonObject perfil = null;
    // =====================================================================
    /**
     * Dano de comandante de cada um em cada um. O XMage escreve o total no histórico ("X did 8 combat damage to Y during the game")
     * e nas regras da carta. Conta pelo id da carta: o nome muda quando ela se transforma ou vira cópia de outra.
     */
    static class DanoCmd {
        static class Cmd {
            String dono, nome, verso; final Set<String> ids = new HashSet<>();
            boolean chama(String a, String b) { return nome.equals(a) || nome.equals(b) || verso != null && (verso.equals(a) || verso.equals(b)); }
        }
        static class Golpe { int turno, total; String id, carta, vitima; }
        final List<Cmd> cmds = new ArrayList<>();
        final List<Golpe> golpes = new ArrayList<>();
        int turno = 0;

        static final String MARCA = "<b>Commander</b>";
        static final java.util.regex.Pattern LINHA = java.util.regex.Pattern.compile("^(?:<font[^>]*object_id='([^']+)'[^>]*>)?(.+?)(?: \\[\\w+\\])? did (\\d+) combat damage to (.+?) during the game");
        static final java.util.regex.Pattern REGRA = java.util.regex.Pattern.compile("^Commander did (\\d+) combat damage to player (.+?)\\.$");
        static final java.util.regex.Pattern VOLTOU = java.util.regex.Pattern.compile("Rolling back to start of turn (\\d+)");

        static String limpo(String s) { return s.replaceAll("<[^>]+>", "").trim(); }

        synchronized void linha(String bruta) {
            java.util.regex.Matcher m;
            if ((m = LINHA.matcher(bruta.trim())).find()) anota(m.group(1), limpo(m.group(2)), limpo(m.group(4)), Integer.parseInt(m.group(3)));
            else if ((m = VOLTOU.matcher(bruta)).find()) { int t = Integer.parseInt(m.group(1)); golpes.removeIf(g -> g.turno >= t); turno = t; }
        }

        void anota(String id, String carta, String vitima, int total) {
            Golpe g = new Golpe(); g.turno = turno; g.id = id; g.carta = carta; g.vitima = vitima; g.total = total; golpes.add(g);
        }

        /** Aprende quem é comandante de quem. Serve também para quem entrou no meio da partida e não tem o histórico. */
        @SuppressWarnings("unchecked")
        synchronized void foto(List<Map<String, Object>> js, int t) {
            turno = t;
            for (String zona : new String[]{"comando", "campo", "cemiterio", "exilio"}) for (Map<String, Object> p : js)
                for (Object o : (List<Object>) p.getOrDefault(zona, Collections.emptyList())) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> c = (Map<String, Object>) o;
                    if (!(c.get("regras") instanceof List)) continue;
                    List<Object> regras = (List<Object>) c.get("regras");
                    if (regras.stream().noneMatch(r -> String.valueOf(r).startsWith(MARCA))) continue;
                    Cmd cmd = acha(c, String.valueOf(p.get("nome")), zona.equals("comando"));
                    if (cmd == null) continue;
                    String id = String.valueOf(c.get("id")); cmd.ids.add(id);
                    for (Object r : regras) {
                        java.util.regex.Matcher m = REGRA.matcher(limpo(String.valueOf(r)));
                        if (m.find() && Integer.parseInt(m.group(1)) > total(cmd, m.group(2))) anota(id, cmd.nome, m.group(2), Integer.parseInt(m.group(1)));
                    }
                }
        }

        Cmd acha(Map<String, Object> c, String jogador, boolean noComando) {
            String id = String.valueOf(c.get("id")), nome = String.valueOf(c.get("nome")), verso = c.get("nomeVerso") == null ? null : String.valueOf(c.get("nomeVerso"));
            for (Cmd x : cmds) if (x.ids.contains(id)) return x;
            for (Cmd x : cmds) if (x.dono.equals(jogador) && x.chama(nome, verso)) return x;
            if (!noComando) {   // pode estar com outro jogador, ou com o nome de uma carta copiada
                for (Cmd x : cmds) if (x.chama(nome, verso)) return x;
                List<Cmd> dele = new ArrayList<>(); for (Cmd x : cmds) if (x.dono.equals(jogador)) dele.add(x);
                if (!dele.isEmpty()) return dele.size() == 1 ? dele.get(0) : null;
            }
            Cmd x = new Cmd(); x.dono = jogador;
            boolean virada = Boolean.TRUE.equals(c.get("verso")) && verso != null;
            x.nome = virada ? verso : nome; x.verso = virada ? nome : verso;
            cmds.add(x); return x;
        }

        int total(Cmd c, String vitima) {
            for (int i = golpes.size() - 1; i >= 0; i--) {
                Golpe g = golpes.get(i);
                if (g.vitima.equals(vitima) && (g.id != null && c.ids.contains(g.id) || g.id == null && c.chama(g.carta, null))) return g.total;
            }
            return 0;
        }

        /** [{dono, nome, em: {vítima: total}}] */
        synchronized List<Map<String, Object>> lista() {
            List<Map<String, Object>> r = new ArrayList<>();
            for (Cmd c : cmds) {
                Map<String, Object> m = new LinkedHashMap<>(); m.put("dono", c.dono); m.put("nome", c.nome);
                Map<String, Integer> em = new LinkedHashMap<>();
                for (Golpe g : golpes) { int n = total(c, g.vitima); if (n > 0) em.put(g.vitima, n); }
                m.put("em", em); r.add(m);
            }
            return r;
        }
    }

    // =====================================================================
    // Resumo da partida: a ponte lê o histórico ("X loses 3 life at combat from Y [id]", "TURN 5 for Z (40 - 38)"...)
    // e as fotos da mesa, e monta dano entre jogadores, eliminações, vida por turno e destaques.
    static class Estatisticas {
        String gameId; long inicio = System.currentTimeMillis();
        List<String> ordem = new ArrayList<>();
        Map<String, Map<String, Integer>> dano = new LinkedHashMap<>(), danoCmd = new LinkedHashMap<>();
        Map<String, Integer> magias = new HashMap<>(), compras = new HashMap<>(), vidaGanha = new HashMap<>(), ataques = new HashMap<>();
        Map<String, String> donoCarta = new HashMap<>();          // [id] da carta -> jogador
        Map<String, String> ultimoAgressor = new HashMap<>();     // vítima -> quem tirou vida por último
        Map<String, Integer> danoPorCarta = new HashMap<>();      // "jogador|carta" -> dano total
        Map<String, Object[]> maiorGolpe = new HashMap<>();       // jogador -> {n, carta, vítima, turno}
        List<Map<String, Object>> eliminacoes = new ArrayList<>();
        List<Map<String, Object>> vidaPorTurno = new ArrayList<>();
        Set<String> comandantes = new HashSet<>();
        final DanoCmd danoDeCmd = new DanoCmd();
        Map<String, Set<String>> cmdsDe = new HashMap<>();       // jogador -> nomes dos comandantes dele
        Map<String, List<Map<String, Object>>> cmdCartas = new HashMap<>();   // jogador -> {nome, set, num} dos comandantes dele (os níveis de comandante contam por aqui)
        Map<String, Integer> taxa = new java.util.concurrent.ConcurrentHashMap<>();   // "jogador|comandante" -> vezes conjurado
        Map<String, Integer> criaturasDerrotadas = new HashMap<>();
        // recordes da partida (para as conquistas): dano num turno, criaturas em campo, vida
        Map<String, Integer> danoNoTurno = new HashMap<>(), maxDanoTurno = new HashMap<>(), maxCriaturas = new HashMap<>(), maxVida = new HashMap<>();
        // para os efeitos da tela: golpes recentes, a carta do último golpe em cada um e a última mágica conjurada
        final List<Map<String, Object>> golpes = Collections.synchronizedList(new ArrayList<>()); int seqGolpe = 0;
        Map<String, String> ultimaCartaEm = new HashMap<>(); volatile Map<String, Object> ultimaMagia = null; int seqMagia = 0;
        Map<String, String> criaturaDono = new HashMap<>(), criaturaAtacando = new HashMap<>();
        String atacante = null; int turno = 0;

        static final java.util.regex.Pattern TURNO = java.util.regex.Pattern.compile("^TURN (\\d+) for (.+?) \\(([-\\d ]+)\\)");
        static final java.util.regex.Pattern ATACA = java.util.regex.Pattern.compile("^(.+?) attacks (.+?) with \\d+ creature");
        static final java.util.regex.Pattern PERDE = java.util.regex.Pattern.compile("^(.+?) loses (\\d+) life( at combat)? from (.+?) \\[([0-9a-f]+)\\]");
        static final java.util.regex.Pattern LANCA = java.util.regex.Pattern.compile("^(.+?) casts (.+?) \\[([0-9a-f]+)\\]");
        static final java.util.regex.Pattern POE = java.util.regex.Pattern.compile("^(.+?) (?:plays|puts) (.+?) \\[([0-9a-f]+)\\]");
        static final java.util.regex.Pattern COMPRA = java.util.regex.Pattern.compile("^(.+?) draws (a|\\d+) cards?");
        static final java.util.regex.Pattern GANHA = java.util.regex.Pattern.compile("^(.+?) gains (\\d+) life");

        // como cada um perdeu: o XMage escreve "has conceded" ou "wants to concede" só para quem desistiu, e o motivo no veneno e no baralho vazio
        static final java.util.regex.Pattern DESISTE = java.util.regex.Pattern.compile("^(.+?) (?:has conceded|wants to concede|has timed out)");
        static final java.util.regex.Pattern SAIU = java.util.regex.Pattern.compile("^(.+?) (?:quits the match|has run out of time|was idle for too long)");   // vem logo depois do "has lost the game"
        static final java.util.regex.Pattern MOTIVO = java.util.regex.Pattern.compile("^(.+?) lost the game due .*?(poison|empty library)");
        static final java.util.regex.Pattern PERDEU = java.util.regex.Pattern.compile("^(.+?) has lost the game$");
        final Set<String> desistiu = new HashSet<>(), perdeu = new HashSet<>();
        final Map<String, String> motivo = new HashMap<>();
        String perdeuAgora = null;   // quem perdeu na linha anterior

        /** como: "vida", "comandante", "veneno", "baralho", "efeito" (uma carta fez perder) ou "saiu" (desistiu ou caiu da partida). */
        void comoPerdeu(Map<String, Object> e, int vida) {
            String nome = (String) e.get("nome"), por = null, carta = null, como;
            if (vida <= 0) { como = "vida"; por = ultimoAgressor.get(nome); carta = ultimaCartaEm.get(nome); }
            else if (desistiu.contains(nome)) como = "saiu";
            else if (motivo.containsKey(nome)) como = motivo.get(nome);
            else {
                como = perdeu.contains(nome) ? "efeito" : "saiu";
                if (perdeu.contains(nome)) for (Map<String, Object> c : danoDeCmd.lista()) {
                    Object n = ((Map<?, ?>) c.get("em")).get(nome);
                    if (!(n instanceof Integer) || (Integer) n < 21) continue;
                    como = "comandante"; carta = (String) c.get("nome");
                    por = nome.equals(c.get("dono")) ? ultimoAgressor.get(nome) : (String) c.get("dono");
                }
            }
            e.put("como", como); e.put("por", por);
            if (carta != null) e.put("carta", carta);
        }

        static void soma(Map<String, Integer> m, String k, int n) { m.merge(k, n, Integer::sum); }
        static void soma2(Map<String, Map<String, Integer>> m, String a, String b, int n) { m.computeIfAbsent(a, x -> new LinkedHashMap<>()).merge(b, n, Integer::sum); }

        void linha(String bruta) {
            danoDeCmd.linha(bruta);
            String t = bruta.replaceAll("<[^>]+>", "").trim();
            java.util.regex.Matcher m;
            if ((m = DESISTE.matcher(t)).find()) desistiu.add(m.group(1));
            else if ((m = MOTIVO.matcher(t)).find()) motivo.put(m.group(1), m.group(2).equals("poison") ? "veneno" : "baralho");
            else if ((m = SAIU.matcher(t)).find() && m.group(1).equals(perdeuAgora)) desistiu.add(m.group(1));
            perdeuAgora = (m = PERDEU.matcher(t)).find() ? m.group(1) : null;
            if (perdeuAgora != null) perdeu.add(perdeuAgora);
            if ((m = TURNO.matcher(t)).find()) {
                turno = Integer.parseInt(m.group(1)); atacante = null; danoNoTurno.clear();
                String[] v = m.group(3).trim().split("\\s*-\\s*");
                // quem já foi eliminado some da linha "TURN": usa só os que continuam vivos, na mesma ordem
                List<String> vivos = new ArrayList<>(ordem);
                if (vivos.size() != v.length) vivos.removeIf(n -> eliminacoes.stream().anyMatch(e -> n.equals(e.get("nome"))));
                if (vivos.size() == v.length) {
                    Map<String, Object> f = new LinkedHashMap<>(); f.put("turno", turno);
                    Map<String, Integer> vidas = new LinkedHashMap<>();
                    for (int i = 0; i < v.length; i++) try { vidas.put(vivos.get(i), Integer.parseInt(v[i].trim())); } catch (NumberFormatException ignored) { }
                    f.put("vidas", vidas); vidaPorTurno.add(f);
                }
            } else if ((m = ATACA.matcher(t)).find()) {
                atacante = m.group(1); soma(ataques, atacante, 1);
            } else if ((m = PERDE.matcher(t)).find()) {
                String vitima = m.group(1), carta = m.group(4), id = m.group(5);
                int n = Integer.parseInt(m.group(2));
                String quem = donoCarta.get(id);
                if (quem == null && m.group(3) != null) quem = atacante;
                if (quem == null || quem.equals(vitima)) return;
                soma2(dano, quem, vitima, n);
                int nt = danoNoTurno.merge(quem, n, Integer::sum); maxDanoTurno.merge(quem, nt, Math::max);
                ultimaCartaEm.put(vitima, carta);
                if (n >= 10) {
                    Map<String, Object> gp = new LinkedHashMap<>(); gp.put("seq", ++seqGolpe); gp.put("quem", quem); gp.put("vitima", vitima); gp.put("n", n); gp.put("carta", carta);
                    golpes.add(gp); while (golpes.size() > 10) golpes.remove(0);
                }
                if (m.group(3) != null && comandantes.contains(carta)) soma2(danoCmd, quem, vitima, n);
                ultimoAgressor.put(vitima, quem);
                soma(danoPorCarta, quem + "|" + carta, n);
                Object[] g = maiorGolpe.get(quem);
                if (g == null || (Integer) g[0] < n) maiorGolpe.put(quem, new Object[]{n, carta, vitima, turno});
            } else if ((m = LANCA.matcher(t)).find()) {
                soma(magias, m.group(1), 1); donoCarta.put(m.group(3), m.group(1));
                { Map<String, Object> um = new LinkedHashMap<>(); um.put("seq", ++seqMagia); um.put("quem", m.group(1)); um.put("carta", m.group(2)); ultimaMagia = um; }
                if (cmdsDe.getOrDefault(m.group(1), Collections.emptySet()).contains(m.group(2))) taxa.merge(m.group(1) + "|" + m.group(2), 1, Integer::sum);
            } else if ((m = POE.matcher(t)).find()) {
                donoCarta.put(m.group(3), m.group(1));
            } else if ((m = COMPRA.matcher(t)).find()) {
                if (turno > 0) soma(compras, m.group(1), m.group(2).equals("a") ? 1 : Integer.parseInt(m.group(2)));
            } else if ((m = GANHA.matcher(t)).find()) {
                soma(vidaGanha, m.group(1), Integer.parseInt(m.group(2)));
            }
        }

        @SuppressWarnings("unchecked")
        /** Os avatares da Taverna e os emblemas também moram na zona de comando: comandante é carta lendária. */
        void guardaCmd(String jogador, Map<String, Object> c) {
            if (Boolean.TRUE.equals(c.get("emblema")) || !String.valueOf(c.get("tipo")).contains("Legendary")) return;
            List<Map<String, Object>> l = cmdCartas.computeIfAbsent(jogador, k -> new ArrayList<>());
            String nome = String.valueOf(c.get("nome")).split(" // ")[0];
            if (l.size() >= 2 || l.stream().anyMatch(x -> nome.equals(x.get("nome")))) return;
            Map<String, Object> m = new LinkedHashMap<>(); m.put("nome", nome); m.put("set", c.get("set")); m.put("num", c.get("num")); l.add(m);
        }
        void foto(Map<String, Object> jogo) {
            if (jogo == null) return;
            List<Map<String, Object>> js = (List<Map<String, Object>>) jogo.get("jogadores");
            if (js == null) return;
            if (ordem.isEmpty()) for (Map<String, Object> p : js) ordem.add((String) p.get("nome"));
            int t = jogo.get("turno") instanceof Number ? ((Number) jogo.get("turno")).intValue() : turno;
            danoDeCmd.foto(js, t);
            // criaturas que saíram do campo: conta para o jogador do turno (se não era dele) ou para quem ela atacava
            Map<String, String> donoAgora = new HashMap<>(), atacandoAgora = new HashMap<>();
            for (Map<String, Object> p : js)
                for (Object c : (List<Object>) p.getOrDefault("campo", Collections.emptyList()))
                    if (c instanceof Map && Boolean.TRUE.equals(((Map<String, Object>) c).get("criatura"))) donoAgora.put(String.valueOf(((Map<String, Object>) c).get("id")), (String) p.get("nome"));
            for (Object cb : (List<Object>) jogo.getOrDefault("combate", Collections.emptyList())) if (cb instanceof Map) {
                Map<String, Object> cm = (Map<String, Object>) cb;
                for (Object a : (List<Object>) cm.getOrDefault("atacantes", Collections.emptyList())) atacandoAgora.put(String.valueOf(a), String.valueOf(cm.get("defensor")));
            }
            String ativo = jogo.get("ativo") == null ? null : String.valueOf(jogo.get("ativo"));
            for (Map.Entry<String, String> e : criaturaDono.entrySet()) {
                if (donoAgora.containsKey(e.getKey())) continue;
                String dono = e.getValue(), credito = null;
                if (ativo != null && !ativo.equals(dono)) credito = ativo;
                else if (criaturaAtacando.containsKey(e.getKey())) credito = criaturaAtacando.get(e.getKey());
                if (credito != null && !credito.equals(dono) && ordem.contains(credito)) soma(criaturasDerrotadas, credito, 1);
            }
            criaturaDono = donoAgora;
            for (Map.Entry<String, String> e : atacandoAgora.entrySet()) criaturaAtacando.put(e.getKey(), e.getValue());
            criaturaAtacando.keySet().retainAll(donoAgora.keySet());
            for (Map<String, Object> p : js) {
                String nome = (String) p.get("nome");
                for (Object c : (List<Object>) p.getOrDefault("comando", Collections.emptyList()))
                    if (c instanceof Map) {
                        comandantes.add(String.valueOf(((Map<String, Object>) c).get("nome")));
                        if (((Map<String, Object>) c).get("nomeVerso") != null) comandantes.add(String.valueOf(((Map<String, Object>) c).get("nomeVerso")));   // transformado, ataca com o nome do verso
                        if (!Boolean.TRUE.equals(((Map<String, Object>) c).get("emblema"))) cmdsDe.computeIfAbsent(nome, k -> new HashSet<>()).add(String.valueOf(((Map<String, Object>) c).get("nome")));
                        guardaCmd(nome, (Map<String, Object>) c);
                    }
                int vida = p.get("vida") instanceof Number ? ((Number) p.get("vida")).intValue() : 1;
                maxVida.merge(nome, vida, Math::max);
                int nCri = 0; for (Object c : (List<Object>) p.getOrDefault("campo", Collections.emptyList())) if (c instanceof Map && Boolean.TRUE.equals(((Map<String, Object>) c).get("criatura"))) nCri++;
                maxCriaturas.merge(nome, nCri, Math::max);
                boolean saiu = Boolean.TRUE.equals(p.get("saiu"));
                for (Map<String, Object> e : eliminacoes) if (nome.equals(e.get("nome")) && ("saiu".equals(e.get("como")) || "efeito".equals(e.get("como")))) comoPerdeu(e, vida);   // o motivo pode chegar depois da foto
                if ((vida <= 0 || saiu) && eliminacoes.stream().noneMatch(e -> nome.equals(e.get("nome")))) {
                    Map<String, Object> e = new LinkedHashMap<>();
                    e.put("nome", nome); e.put("turno", t);
                    comoPerdeu(e, vida);
                    eliminacoes.add(e);
                }
            }
        }

        Map<String, Object> resumo(Map<String, Object> jogo, String vencedorTexto) {
            foto(jogo);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("turnos", turno);
            r.put("minutos", Math.max(1, (System.currentTimeMillis() - inicio) / 60000));
            r.put("ordem", ordem);
            r.put("dano", dano); r.put("danoCmd", danoCmd);
            r.put("eliminacoes", eliminacoes);
            r.put("vidaPorTurno", vidaPorTurno);
            List<Map<String, Object>> jog = new ArrayList<>();
            for (String nome : ordem) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("nome", nome);
                int causado = dano.getOrDefault(nome, Collections.emptyMap()).values().stream().mapToInt(Integer::intValue).sum();
                int recebido = 0; for (Map<String, Integer> d : dano.values()) recebido += d.getOrDefault(nome, 0);
                int cmd = danoCmd.getOrDefault(nome, Collections.emptyMap()).values().stream().mapToInt(Integer::intValue).sum();
                x.put("danoCausado", causado); x.put("danoRecebido", recebido); x.put("danoCmd", cmd);
                x.put("magias", magias.getOrDefault(nome, 0)); x.put("compras", compras.getOrDefault(nome, 0));
                x.put("vidaGanha", vidaGanha.getOrDefault(nome, 0)); x.put("ataques", ataques.getOrDefault(nome, 0));
                x.put("criaturas", criaturasDerrotadas.getOrDefault(nome, 0));
                x.put("maxDanoTurno", maxDanoTurno.getOrDefault(nome, 0)); x.put("maxCriaturas", maxCriaturas.getOrDefault(nome, 0)); x.put("maxVida", maxVida.getOrDefault(nome, 0));
                Map<Object, Integer> elimTurno = new HashMap<>(); int maxElim = 0;
                for (Map<String, Object> e : eliminacoes) if (nome.equals(e.get("por"))) maxElim = Math.max(maxElim, elimTurno.merge(e.get("turno"), 1, Integer::sum));
                x.put("maxElimTurno", maxElim);
                Object[] g = maiorGolpe.get(nome);
                if (g != null) { Map<String, Object> gm = new LinkedHashMap<>(); gm.put("n", g[0]); gm.put("carta", g[1]); gm.put("em", g[2]); gm.put("turno", g[3]); x.put("maiorGolpe", gm); }
                String mvp = null; int mvpN = 0;
                for (Map.Entry<String, Integer> e : danoPorCarta.entrySet()) if (e.getKey().startsWith(nome + "|") && e.getValue() > mvpN) { mvpN = e.getValue(); mvp = e.getKey().substring(nome.length() + 1); }
                if (mvp != null) { Map<String, Object> mm = new LinkedHashMap<>(); mm.put("carta", mvp); mm.put("dano", mvpN); x.put("mvp", mm); }
                List<String> matou = new ArrayList<>();
                for (Map<String, Object> e : eliminacoes) if (nome.equals(e.get("por"))) matou.add((String) e.get("nome"));
                x.put("eliminou", matou);
                eliminacoes.stream().filter(e -> nome.equals(e.get("nome"))).findFirst().ifPresent(e -> x.put("eliminado", e));
                try {
                    for (Map<String, Object> p : (List<Map<String, Object>>) jogo.get("jogadores")) if (nome.equals(p.get("nome"))) x.put("vidaFinal", p.get("vida"));
                } catch (Exception ignored) { }
                jog.add(x);
            }
            r.put("jogadores", jog);
            r.put("texto", vencedorTexto);
            return r;
        }
    }
    volatile Estatisticas stats = null;
    // ---------------- Chefe do dia (1 contra 1, deck forte vindo do Zera) ----------------
    static final int NIVEL_CHEFE = SITE ? 7 : 10;  // nível da IA do chefe (o "difícil" comum é 8); o nível só muda quantas jogadas ela testa na fase
    volatile String chefeCiclo = null, chefeNome = null;
    volatile Object chefeCache = null; volatile long chefeCacheEm = 0;
    Object infoChefe(boolean forcar) throws IOException {
        if (!forcar && chefeCache != null && System.currentTimeMillis() - chefeCacheEm < 60_000) return chefeCache;
        JsonObject c = new JsonObject(); c.addProperty("id", idMesa());
        JsonObject r = postAmigos("chefe", c);
        r.remove("deck"); r.remove("lacaios");   // a tela não precisa da lista
        chefeCache = GSON.fromJson(r, Map.class); chefeCacheEm = System.currentTimeMillis();
        return chefeCache;
    }
    JsonObject corpoId() { JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); return c; }
    /** "@passado/<arquivo do chefe>": baixa o deck daquele chefe antigo do servidor e devolve o caminho dele no cache. */
    String deckDeChefePassado(String deck) throws Exception {
        if (deck == null || !deck.startsWith("@passado/")) return deck;
        String arq = deck.substring(9);
        if (!arq.matches("[A-Za-z0-9._-]+\\.json")) throw new IllegalArgumentException("deck inválido");
        JsonObject c = corpoId(); c.addProperty("arq", arq);
        JsonObject r = postAmigos("chefesPassados", c);
        com.google.gson.JsonArray l = r.getAsJsonArray("chefes");
        if (l == null || l.size() == 0 || !l.get(0).getAsJsonObject().has("deck")) throw new IllegalStateException("Não achei o deck desse chefe.");
        Path dir = CACHE.resolve("chefe"); Files.createDirectories(dir);
        JsonObject ch = l.get(0).getAsJsonObject();
        String nome = arquivoSeguro(ch.has("nome") ? ch.get("nome").getAsString() : arq.replace(".json", "")) + ".dck";   // o nome do arquivo vira o nome do bot
        Files.write(dir.resolve(nome), ch.get("deck").getAsString().getBytes(StandardCharsets.UTF_8));
        return "@chefe/" + nome;
    }
    void enfrentarChefe(String meuDeck) throws Exception {
        JsonObject c = new JsonObject(); c.addProperty("id", idMesa());
        JsonObject ch = postAmigos("chefe", c);
        if (ch.has("vazio")) throw new IllegalStateException("Ainda não tem chefe cadastrado no servidor do grupo.");
        String ciclo = ch.get("ciclo").getAsString();
        Path dir = CACHE.resolve("chefe"); Files.createDirectories(dir);
        String arq = "chefe-" + ciclo + ".dck";
        Files.write(dir.resolve(arq), ch.get("deck").getAsString().getBytes(StandardCharsets.UTF_8));
        chefeCiclo = ciclo; chefeNome = ch.get("nome").getAsString();
        criarPartida(meuDeck, Collections.singletonList("@chefe/" + arq), NIVEL_CHEFE);
        ultimaCriacao = new LinkedHashMap<>();
        ultimaCriacao.put("tipo", "chefe"); ultimaCriacao.put("deck", meuDeck); ultimaCriacao.put("nivel", NIVEL_CHEFE); ultimaCriacao.put("ciclo", ciclo);
    }
    // ---------------- Evento de Natal: o Papai Noel (deck em web/natal, emblema no plugin dos chefes) ----------------
    static final String DECK_NATAL = "natal-papai-noel.dck";
    volatile boolean natalAtivo = false;
    void enfrentarNatal(String meuDeck) throws Exception {
        Path dir = CACHE.resolve("chefe"); Files.createDirectories(dir);
        Files.copy(WEB.resolve("natal").resolve("papai-noel.dck"), dir.resolve(DECK_NATAL), StandardCopyOption.REPLACE_EXISTING);
        chefeCiclo = null; chefeNome = null;
        natalAtivo = true;
        criarPartida(meuDeck, Collections.singletonList("@chefe/" + DECK_NATAL), NIVEL_CHEFE);
        ultimaCriacao = new LinkedHashMap<>();
        ultimaCriacao.put("tipo", "natal"); ultimaCriacao.put("deck", meuDeck); ultimaCriacao.put("nivel", NIVEL_CHEFE);
    }
    // ---------------- Mundo 2, batalha 3: A Balança (deck em web/balanca, regra no plugin dos chefes) ----------------
    static final Map<String, String> LUTAS = new LinkedHashMap<>();   // pasta em web/ -> nome do chefe na mesa
    static { LUTAS.put("balanca", "A Balança"); LUTAS.put("forja", "A Forja"); LUTAS.put("refeitos", "Os Refeitos"); LUTAS.put("sheoldred", "Sheoldred"); LUTAS.put("pacto", "O Pacto"); }
    void enfrentarLuta(String luta, String meuDeck) throws Exception {
        Path dir = CACHE.resolve("chefe"); Files.createDirectories(dir);
        String arq = LUTAS.get(luta) + ".dck";
        Files.copy(WEB.resolve(luta).resolve("deck.dck"), dir.resolve(arq), StandardCopyOption.REPLACE_EXISTING);
        chefeCiclo = null; chefeNome = null; natalAtivo = false;
        trocasGratis = 1;
        try { criarPartida(meuDeck, Collections.singletonList("@chefe/" + arq), 7); } finally { trocasGratis = 0; }
    }
    /** trocas de mão grátis da próxima partida contra bots */
    volatile int trocasGratis = 0;
    // ---------------- Deck do dia (você joga com um deck do Zera contra um bot normal) ----------------
    static final int NIVEL_DECK_DIA = 7;
    volatile String deckDiaCiclo = null;
    volatile Object deckDiaCache = null; volatile long deckDiaCacheEm = 0;
    Object infoDeckDia(boolean forcar) throws IOException {
        if (!forcar && deckDiaCache != null && System.currentTimeMillis() - deckDiaCacheEm < 60_000) return deckDiaCache;
        JsonObject c = new JsonObject(); c.addProperty("id", idMesa());
        JsonObject r = postAmigos("deckDia", c);
        if (r.has("deck")) {   // a tela mostra a lista (Ver lista), mas sem as linhas do .dck
            List<String> l = new ArrayList<>();
            for (String ln : r.get("deck").getAsString().split("\n")) {
                String t = ln.trim(); if (t.isEmpty()) continue;
                boolean sb = t.startsWith("SB:"); if (sb) t = t.substring(3).trim();
                l.add(t.replaceAll("\\[[^\\]]*\\]\\s*", ""));
            }
            r.remove("deck"); r.add("lista", GSON.toJsonTree(l));
        }
        deckDiaCache = GSON.fromJson(r, Map.class); deckDiaCacheEm = System.currentTimeMillis();
        return deckDiaCache;
    }
    void jogarDeckDia() throws Exception {
        JsonObject c = new JsonObject(); c.addProperty("id", idMesa());
        JsonObject dd = postAmigos("deckDia", c);
        if (dd.has("vazio")) throw new IllegalStateException("O Deck do dia ainda não foi escolhido no servidor do grupo.");
        String ciclo = dd.get("ciclo").getAsString();
        Path dir = CACHE.resolve("chefe"); Files.createDirectories(dir);
        String arq = "deckdia-" + ciclo + ".dck";
        Files.write(dir.resolve(arq), dd.get("deck").getAsString().getBytes(StandardCharsets.UTF_8));
        // o bot joga com um dos seus decks, sorteado
        List<String> meus = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DECKS, "*.dck")) { for (Path f : ds) meus.add(f.getFileName().toString()); }
        if (meus.isEmpty()) throw new IllegalStateException("Você precisa ter pelo menos um deck para o bot usar.");
        String bot = meus.get(new Random().nextInt(meus.size()));
        criarPartida("@chefe/" + arq, Collections.singletonList(bot), NIVEL_DECK_DIA);
        deckDiaCiclo = ciclo;
        ultimaCriacao = new LinkedHashMap<>();
        ultimaCriacao.put("tipo", "deckDia"); ultimaCriacao.put("nivel", NIVEL_DECK_DIA); ultimaCriacao.put("ciclo", ciclo);
    }

    // ---------------- Campanha (Mundo 1): seu deck da campanha contra os decks da batalha ----------------
    volatile int campanhaBatalha = 0;
    /** O importador do XMage se perde com "SB:" na primeira linha: põe o comandante no fim. */
    static String comandanteNoFim(String dck) {
        StringBuilder main = new StringBuilder(), sb = new StringBuilder();
        for (String l : dck.split("\\r?\\n")) { if (l.trim().isEmpty()) continue; (l.startsWith("SB:") ? sb : main).append(l).append('\n'); }
        return main.toString() + sb;
    }
    /** As batalhas do mundo 2 (O Abismo) usam o mesmo caminho das do mundo 1, com 100 somado: 103 = batalha 3 do mundo 2. */
    static final int ABISMO = 100;
    /** mesa de teste do mundo 2: joga com um deck seu em vez do deck da campanha */
    static final boolean ABISMO_LIVRE = Boolean.getBoolean("mesa.abismo.livre");
    volatile String deckAbismo = null;
    void jogarCampanha(int n) throws Exception {
        String meuDeck = ABISMO_LIVRE && n > ABISMO ? deckAbismo : null;
        JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); c.addProperty("acao", "batalha"); c.addProperty("n", n);
        JsonObject b = postAmigos("campanha", c);
        if (b.has("erro")) throw new IllegalStateException(b.get("erro").getAsString());
        Path dir = CACHE.resolve("chefe"); Files.createDirectories(dir);
        if (meuDeck == null && !b.has("jogador")) throw new IllegalStateException("Escolha o seu deck inicial primeiro.");
        if (meuDeck == null) Files.write(dir.resolve("campanha-jogador.dck"), comandanteNoFim(b.get("jogador").getAsString()).getBytes(StandardCharsets.UTF_8));
        List<String> ops = new ArrayList<>();
        com.google.gson.JsonArray bots = b.getAsJsonArray("bots");
        for (int i = 0; i < bots.size(); i++) {
            JsonObject bo = bots.get(i).getAsJsonObject();
            String arq = arquivoSeguro(bo.get("nome").getAsString()) + ".dck";
            Files.write(dir.resolve(arq), comandanteNoFim(bo.get("deck").getAsString()).getBytes(StandardCharsets.UTF_8));
            ops.add("@chefe/" + arq);
        }
        int nivel = b.get("nivel").getAsInt();
        if (n > ABISMO) { chefeCiclo = null; chefeNome = null; natalAtivo = false; }
        trocasGratis = b.has("trocas") ? b.get("trocas").getAsInt() : 0;   // no Abismo a primeira troca de mão é grátis para os dois
        try { criarPartida(meuDeck != null ? meuDeck : "@chefe/campanha-jogador.dck", ops, nivel, meuDeck == null); }   // campanha roda no PC do jogador
        finally { trocasGratis = 0; }
        campanhaBatalha = n;
        ultimaCriacao = new LinkedHashMap<>();
        ultimaCriacao.put("tipo", "campanha"); ultimaCriacao.put("n", n);
        if (gameId != null) salvarPartida();   // a partida pode ter começado antes desta marca: anota de novo, já como campanha
    }

    volatile boolean assistindo = false;
    /** Assistir a uma partida (sem ver mãos, sem jogar). O servidor responde com WATCHGAME. */
    void assistir(UUID mesa) throws Exception {
        usarPcLocal = false;
        sairDoJogoAtual();
        sairDaSala();
        conectar();
        synchronized (trava) { fase = "iniciando"; erro = null; jogo = null; prompt = null; resultado = null; log.clear(); avisos.clear(); }
        status("Entrando como espectador...");
        mudou();
        assistindo = true; tableId = mesa; playerId = null;
        try { String nmT = session.getTable(roomId, mesa).map(TableView::getTableName).orElse(""); modo2v2 = nmT != null && nmT.startsWith(PREFIXO_2V2); gigante2v2 = modo2v2 && nmT.startsWith(PREFIXO_2V2 + "Gigante"); cabecas2v2 = modo2v2 && nmT.startsWith(PREFIXO_CABECAS); } catch (Exception e) { modo2v2 = false; gigante2v2 = false; cabecas2v2 = false; }
        timesJogo = null;
        if (!session.watchTable(roomId, mesa)) {
            assistindo = false; tableId = null;
            synchronized (trava) { fase = "lobby"; }
            mudou();
            throw new IllegalStateException("Não deu para assistir: a partida pode ter acabado.");
        }
    }
    // para a revanche: como foi criada a última partida
    Map<String, Object> ultimaCriacao = null;

    String deckAtual = "";
    List<String> oponentesAtuais = new ArrayList<>();

    JsonObject perfil() {
        synchronized (travaPerfil) {
            if (perfil == null) {
                try {
                    Path f = MESA.resolve("perfil.json");
                    perfil = Files.exists(f) ? JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
                } catch (Exception e) {
                    perfil = new JsonObject();
                }
                if (!perfil.has("nome")) perfil.addProperty("nome", "Voce");
                if (SITE && System.getProperty("mesa.nomeServidor") != null) perfil.addProperty("nome", System.getProperty("mesa.nomeServidor"));
                if (!perfil.has("cor")) perfil.addProperty("cor", "#C0982F");
                if (!perfil.has("partidas")) perfil.add("partidas", new com.google.gson.JsonArray());
            }
            return perfil;
        }
    }

    void salvarPerfil() {
        synchronized (travaPerfil) {
            try { Files.write(MESA.resolve("perfil.json"), GSON.toJson(perfil()).getBytes(StandardCharsets.UTF_8)); } catch (IOException ignored) { }
        }
    }

    /** Nome usado no servidor do XMage: só letras e números. */
    String nomeServidor() {
        String fixo = System.getProperty("mesa.nomeServidor");   // PTB/testes: outro nome no XMage (o mesmo nome não pode entrar duas vezes)
        if (fixo != null && !fixo.trim().isEmpty()) return fixo.trim();
        String n = semAcento(perfil().get("nome").getAsString()).replaceAll("[^A-Za-z0-9_]", "");
        if (n.length() < 3) n = "Voce";
        return n.length() > 14 ? n.substring(0, 14) : n;
    }

    void rotaPerfil(HttpExchange ex) throws IOException {
        if ("POST".equals(ex.getRequestMethod())) {
            JsonObject b = corpo(ex);
            synchronized (travaPerfil) {
                if (b.has("nome") && !SITE) {
                    String n = b.get("nome").getAsString().trim();
                    if (n.length() > 20) n = n.substring(0, 20);
                    if (!n.isEmpty()) perfil().addProperty("nome", n);
                }
                if (b.has("cor")) perfil().addProperty("cor", b.get("cor").getAsString());
                if (b.has("frase")) { String f = b.get("frase").getAsString().trim(); perfil().addProperty("frase", f.length() > 60 ? f.substring(0, 60) : f); }
                // foto e banner chegam já reduzidos pela tela (data:image/...); limite de segurança de ~700 KB cada
                for (String k : new String[]{"avatar", "banner"}) if (b.has(k)) {
                    String v = b.get(k).isJsonNull() ? "" : b.get(k).getAsString();
                    if (v.isEmpty()) perfil().remove(k);
                    else if ((v.startsWith("data:image/") && v.length() < 1_200_000) || v.matches("fundos/[A-Za-z0-9_.-]+")) perfil().addProperty(k, v);
                }
                if (b.has("zerar") && b.get("zerar").getAsBoolean()) perfil().add("partidas", new com.google.gson.JsonArray());
            }
            salvarPerfil();
        }
        JsonObject r;
        synchronized (travaPerfil) { r = perfil().deepCopy(); }
        r.addProperty("nomeServidor", nomeServidor());
        json(ex, 200, r);
    }

    void registrarPartida(boolean venceu, int turnos) {
        if (naJornada) return;   // a Jornada ainda é teste: não conta no perfil nem no ranking
        synchronized (travaPerfil) {
            JsonObject p = new JsonObject();
            p.addProperty("data", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date()));
            p.addProperty("venceu", venceu);
            p.addProperty("deck", nomeDoArquivo(deckAtual));
            com.google.gson.JsonArray ops = new com.google.gson.JsonArray();
            List<String> outros = outrosJogadores();
            if (!outros.isEmpty()) for (String o : outros) ops.add(o);
            else for (String o : oponentesAtuais) ops.add(nomeDoArquivo(o));
            p.add("oponentes", ops);
            p.addProperty("turnos", turnos);
            com.google.gson.JsonArray l = perfil().getAsJsonArray("partidas");
            l.add(p);
            while (l.size() > 200) l.remove(0);
        }
        salvarPerfil();
        enviarPartidaAoZera(venceu, turnos);
    }
    @SuppressWarnings("unchecked")
    List<String> outrosJogadores() {
        List<String> r = new ArrayList<>();
        try { for (Map<String, Object> p : (List<Map<String, Object>>) jogo.get("jogadores")) if (!Boolean.TRUE.equals(p.get("eu"))) r.add(String.valueOf(p.get("nome"))); } catch (Exception ignored) { }
        return r;
    }
    static boolean ehBot(String nome) { return nome != null && (nome.matches("^(IA|Bot) \\d+ .*") || nome.startsWith("Chefe · ")); }
    /** XP: o Zera calcula e guarda (nível, missões, recordes). Contra bots vale 30/40/50% (fácil/normal/difícil). */
    @SuppressWarnings("unchecked")
    void enviarPartidaAoZera(boolean venceu, int turnos) {
        final Estatisticas st = stats;
        final UUID gid = gameId;
        final Map<String, Object> jg = jogo;
        if (st == null || gid == null) return;
        new Thread(() -> {
            try {
                Map<String, Object> res = st.resumo(jg, "");
                Map<String, Object> eu = null;
                for (Map<String, Object> x : (List<Map<String, Object>>) res.get("jogadores")) if (meuNome != null && meuNome.equals(x.get("nome"))) eu = x;
                if (eu == null) return;
                List<String> nomes = (List<String>) res.get("ordem");
                boolean temBot = nomes.stream().anyMatch(Ponte::ehBot);
                int humanos = (int) nomes.stream().filter(n -> !ehBot(n)).count();
                double mult = 1.0;
                if (temBot) {
                    int nivel = ultimaCriacao != null && ultimaCriacao.get("nivel") instanceof Number ? ((Number) ultimaCriacao.get("nivel")).intValue() : 7;
                    mult = nivel >= 8 ? 0.5 : nivel <= 4 ? 0.3 : 0.4;   // fácil 4 = 30%, normal 7 = 40%, difícil 8 = 50%
                    if (ultimaCriacao != null && ("chefe".equals(ultimaCriacao.get("tipo")) || "natal".equals(ultimaCriacao.get("tipo")))) mult = 0.7;   // Chefe do dia e Natal: 70%
                }
                JsonObject p = new JsonObject();
                p.addProperty("gameId", gid.toString());
                p.addProperty("data", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date()));
                p.addProperty("venceu", venceu); p.addProperty("turnos", turnos);
                p.addProperty("deck", nomeDoArquivo(deckAtual)); p.addProperty("multiplicador", mult); p.addProperty("humanos", humanos);
                p.add("eliminou", GSON.toJsonTree(eu.getOrDefault("eliminou", new ArrayList<>())));
                if (st.cmdCartas.get(meuNome) != null) p.add("comandantes", GSON.toJsonTree(st.cmdCartas.get(meuNome)));
                Object el = eu.get("eliminado");
                if (el instanceof Map && ((Map<String, Object>) el).get("por") != null) p.addProperty("eliminadoPor", String.valueOf(((Map<String, Object>) el).get("por")));
                p.addProperty("criaturas", ((Number) eu.getOrDefault("criaturas", 0)).intValue());
                p.addProperty("compras", ((Number) eu.getOrDefault("compras", 0)).intValue());
                p.addProperty("magias", ((Number) eu.getOrDefault("magias", 0)).intValue());
                p.addProperty("dano", ((Number) eu.getOrDefault("danoCausado", 0)).intValue());
                if (eu.get("vidaFinal") instanceof Number) p.addProperty("vida", ((Number) eu.get("vidaFinal")).intValue());
                p.addProperty("danoCmd", ((Number) eu.getOrDefault("danoCmd", 0)).intValue());
                if (eu.get("maiorGolpe") != null) p.add("maiorGolpe", GSON.toJsonTree(eu.get("maiorGolpe")));
                for (String k : new String[]{"maxDanoTurno", "maxCriaturas", "maxVida", "maxElimTurno"}) if (eu.get(k) instanceof Number) p.addProperty(k, ((Number) eu.get(k)).intValue());
                if (resultado != null && Boolean.TRUE.equals(resultado.get("time"))) p.addProperty("time", true);
                p.add("jogadores", GSON.toJsonTree(nomes));
                if (chefeCiclo != null && ultimaCriacao != null && "chefe".equals(ultimaCriacao.get("tipo"))) p.addProperty("chefe", chefeCiclo);
                if (deckDiaCiclo != null && ultimaCriacao != null && "deckDia".equals(ultimaCriacao.get("tipo"))) p.addProperty("deckDia", deckDiaCiclo);
                if (campanhaBatalha > 0 && ultimaCriacao != null && "campanha".equals(ultimaCriacao.get("tipo"))) p.addProperty("campanha", campanhaBatalha);
                if (natalAtivo && ultimaCriacao != null && "natal".equals(ultimaCriacao.get("tipo"))) p.addProperty("natal", true);
                JsonObject c = new JsonObject();
                c.addProperty("id", idMesa()); c.add("partida", p);
                Map<String, Object> r = GSON.fromJson(postAmigos("partida", c), Map.class);
                // primeira vitória contra o chefe: o deck dele vira seu (decks\chefes)
                Object dg = r.get("deckGanho");
                if (dg instanceof Map) {
                    Map<?, ?> m = (Map<?, ?>) dg;
                    Path pasta = DECKS.resolve("chefes"); Files.createDirectories(pasta);
                    Path arq = pasta.resolve(arquivoSeguro(String.valueOf(m.get("nome"))) + ".dck");
                    if (!Files.exists(arq)) Files.write(arq, String.valueOf(m.get("deck")).getBytes(StandardCharsets.UTF_8));
                    r.put("deckGanhoNome", String.valueOf(m.get("nome")));
                    r.remove("deckGanho");
                }
                if (Boolean.TRUE.equals(r.get("natalPremio"))) {   // primeira vitória no Natal: o deck do Papai Noel vira seu também
                    Path pasta = DECKS.resolve("chefes"); Files.createDirectories(pasta);
                    Path arq = pasta.resolve("Papai Noel.dck");
                    if (!Files.exists(arq)) Files.copy(WEB.resolve("natal").resolve("papai-noel.dck"), arq);
                }
                synchronized (trava) { if (resultado != null) resultado.put("xp", r); }
                mudou();
            } catch (Exception e) {
                synchronized (trava) { if (resultado != null) resultado.put("xpErro", "Sem conexão com o servidor do grupo: o XP desta partida não foi contado."); }
                mudou();
            }
        }).start();
    }

    // =====================================================================
    // Servidor XMage: liga se precisar e conecta
    static boolean portaAberta(String host, int porta) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, porta), 3000);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static boolean portaAberta(int porta) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", porta), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Servidor do XMage: "localhost" (você é o anfitrião) ou o IP do anfitrião na VPN (Radmin/Tailscale). */
    // Tudo roda no servidor do grupo (Zera). Só partidas contra bots e o Chefe do dia caem para o PC
    // da pessoa se o Zera não responder (usarPcLocal). Salas com amigos são sempre no Zera.
    volatile boolean usarPcLocal = false;
    String servidor() { return usarPcLocal ? "localhost" : enderecoZera(); }
    String servidorBruto() { return usarPcLocal ? "localhost" : "zera"; }
    // Servidor do grupo (o Zera, ligado 24h): pelo Tailscale (amigos de fora) ou pela rede de casa
    // desde a 1.7.12 o servidor do grupo é o mesmo do site (Oracle): XMage na porta 17171 e amigos pelo HTTPS do site
    static final String[] ENDERECOS_ZERA = {"mesa.seraggi.com.br"};
    static final String URL_AMIGOS = "https://mesa.seraggi.com.br/amigos";
    volatile String zeraEscolhido = null; volatile long zeraQuando = 0;
    String enderecoZera() {
        String dev = System.getProperty("mesa.zera");   // testes: aponta para outro servidor XMage (a lista de amigos continua no Zera)
        if (dev != null && !dev.isEmpty()) return dev;
        return enderecoZeraReal();
    }
    /** Servidor de amigos: o Zera (ou -Dmesa.amigos=host:porta, para testes com uma cópia local). */
    String enderecoAmigos() {
        String dev = System.getProperty("mesa.amigos");
        return dev != null && !dev.isEmpty() ? "http://" + dev : URL_AMIGOS;
    }
    String enderecoZeraReal() {
        if (zeraEscolhido != null && System.currentTimeMillis() - zeraQuando < 60_000) return zeraEscolhido;
        String achou = null;
        for (String ip : ENDERECOS_ZERA) {
            try (Socket so = new Socket()) { so.connect(new InetSocketAddress(ip, PORTA_XMAGE), 1500); achou = ip; break; } catch (IOException ignored) { }
        }
        if (achou == null) return zeraEscolhido != null ? zeraEscolhido : ENDERECOS_ZERA[0];
        zeraEscolhido = achou; zeraQuando = System.currentTimeMillis();
        return achou;
    }
    boolean souAnfitriao() {
        String h = servidor();
        return h.equals("localhost") || h.equals("127.0.0.1");
    }
    JsonObject config = null;
    synchronized JsonObject config() {
        if (config == null) {
            try {
                Path f = MESA.resolve("config.json");
                config = Files.exists(f) ? JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
            } catch (Exception e) { config = new JsonObject(); }
        }
        return config;
    }

    void garantirServidor() throws Exception {
        if (!souAnfitriao()) {
            if ("zera".equalsIgnoreCase(servidorBruto()) && !portaAberta(servidor(), PORTA_XMAGE)) throw new IllegalStateException("Não consegui alcançar o servidor da Mesa. Confira a internet deste PC.");
            if (!portaAberta(servidor(), PORTA_XMAGE)) throw new IllegalStateException("Não consegui alcançar o servidor em " + servidor() + ":" + PORTA_XMAGE
                    + ". Confira se o anfitrião está com a Mesa aberta, se vocês estão na mesma rede (Radmin/Tailscale) e o IP.");
            return;
        }
        ligarServidorLocal();
    }

    /** O XMage que vem com a Mesa existe neste PC (instalação normal; em desenvolvimento pode faltar). */
    boolean temXmageLocal() { return Files.isDirectory(XMAGE.resolve("xmage").resolve("mage-server").resolve("lib")); }

    // Bot da Mesa (servidor-xmage-plugin/MesaComputerPlayer): passa na hora quando não tem resposta e pensa no
    // máximo 10 s por decisão. Entra no lugar do "Computer - mad" no config.xml; a IA original continua carregada
    // numa linha antes (o XMage põe todos os plugins no mesmo classloader e o bot da Mesa estende a classe dela).
    static final String JAR_BOT_MESA = "mage-player-ai-mesa-1.4.63.jar";
    static final String JAR_BOT_CABECAS = "mage-player-ai-mesacabecas-1.4.63.jar";   // estende o bot da Mesa: a linha dele vem depois
    static final String LINHA_BOT_CABECAS = "<playerType name=\"Computer - monte carlo\" jar=\"" + JAR_BOT_CABECAS + "\" className=\"mage.player.ai.MesaCabecasBot\"/>";
    static final String JAR_CABECAS = "mage-game-mesagigante-1.4.63.jar";
    static final String LINHA_CABECAS = "<gameType name=\"Commander Two-Headed Mesa\" jar=\"" + JAR_CABECAS + "\" className=\"mage.game.MesaCabecasMatch\" typeName=\"mage.game.MesaCabecasType\"/>";
    // O XMage só aceita os nomes de bot que já conhece ("Computer - mad"...), então a linha do "Computer - mad" passa
    // a apontar para o jar da Mesa; esse jar já leva junto as classes da IA original (ver compilar-bot.cmd).
    static final String JAR_MAD = "mage-player-ai-mad-1.4.63.jar", CLASSE_MAD = "mage.player.ai.ComputerPlayerControllableProxy";
    void prepararBotMesa(Path dirServidor) {
        try {
            Path cfg = dirServidor.resolve("config").resolve("config.xml");
            if (!Files.exists(cfg)) return;
            String x = new String(Files.readAllBytes(cfg), StandardCharsets.UTF_8);
            // versão antiga deste ajuste: uma linha "Computer - mad (original)", que derruba o servidor
            String novo = x.replaceAll("[ \\t]*<playerType name=\"Computer - mad \\(original\\)\"[^>]*/>\\r?\\n?", "");
            boolean temJar = Files.exists(dirServidor.resolve("plugins").resolve(JAR_BOT_MESA));
            String linha = temJar ? "<playerType name=\"Computer - mad\" jar=\"" + JAR_BOT_MESA + "\" className=\"mage.player.ai.MesaComputerPlayer\"/>"
                                  : "<playerType name=\"Computer - mad\" jar=\"" + JAR_MAD + "\" className=\"" + CLASSE_MAD + "\"/>";
            novo = novo.replaceFirst("<playerType name=\"Computer - mad\" jar=\"[^\"]+\" className=\"[^\"]+\"\\s*/>", java.util.regex.Matcher.quoteReplacement(linha));
            // Two-Headed Giant novo: a atualização traz o jar, mas não o config.xml
            if (Files.exists(dirServidor.resolve("plugins").resolve(JAR_CABECAS)) && !novo.contains("\"Commander Two-Headed Mesa\"")) novo = novo.replaceFirst("(?m)^([ \\t]*)</gameTypes>", java.util.regex.Matcher.quoteReplacement("        " + LINHA_CABECAS + System.lineSeparator()) + "$1</gameTypes>");
            if (temJar && Files.exists(dirServidor.resolve("plugins").resolve(JAR_BOT_CABECAS)) && !novo.contains(JAR_BOT_CABECAS)) novo = novo.replaceFirst("(?m)^([ \\t]*)</playerTypes>", java.util.regex.Matcher.quoteReplacement("        " + LINHA_BOT_CABECAS + System.lineSeparator()) + "$1</playerTypes>");
            if (!novo.equals(x)) {
                Files.write(cfg, novo.getBytes(StandardCharsets.UTF_8));
                System.out.println(temJar ? "Bot da Mesa ativado no XMage deste PC." : "Bot da Mesa desativado (jar não encontrado).");
            }
        } catch (Exception e) {
            System.out.println("Não consegui ajustar o bot da Mesa no config.xml: " + e);
        }
    }

    /** Liga o XMage deste PC (se ainda não estiver ligado). */
    void ligarServidorLocal() throws Exception { ligarServidorLocal(false); }
    // trava própria (não o "this"): ligar o XMage leva até alguns minutos e não pode segurar o config() e cia.
    final Object travaXmageLocal = new Object();
    volatile boolean ligandoXmageLocal = false;
    void ligarServidorLocal(boolean silencioso) throws Exception {
        if (!silencioso && ligandoXmageLocal) status("Terminando de ligar o servidor de regras do XMage neste PC...");
        synchronized (travaXmageLocal) {
            ligandoXmageLocal = true;
            try { ligarServidorLocalJa(silencioso); } finally { ligandoXmageLocal = false; }
        }
    }
    private void ligarServidorLocalJa(boolean silencioso) throws Exception {
        if (portaAberta(PORTA_XMAGE)) return;
        Path dir = XMAGE.resolve("xmage").resolve("mage-server");
        prepararBotMesa(dir);
        Path java = XMAGE.resolve("java").resolve("jre1.8.0_201").resolve("bin").resolve("java.exe");
        String jar = null;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir.resolve("lib"), "mage-server-*.jar")) {
            for (Path p : ds) jar = "./lib/" + p.getFileName();
        }
        ProcessBuilder pb = new ProcessBuilder(Files.exists(java) ? java.toString() : "java",
                "-Xmx" + memoriaServidorMb() + "m", "-Dfile.encoding=UTF-8", "-Dsun.jnu.encoding=UTF-8", "-jar", jar);
        Path cartas = jarCartas();   // com cartas da Mesa: o jar delas na frente dos do XMage
        if (cartas != null) { List<String> c = pb.command(); int n = c.size(); c.set(n - 2, "-cp"); c.set(n - 1, cartas + File.pathSeparator + jar); c.add("mage.server.Main"); }
        pb.directory(dir.toFile());
        pb.redirectErrorStream(true);
        pb.redirectOutput(MESA.resolve("servidor-xmage.log").toFile());
        servidorLigadoPorMim = pb.start();
        if (!silencioso) status("Ligando o servidor de regras do XMage (leva ~1 minuto na primeira vez)...");
        for (int i = 0; i < 240; i++) {
            if (portaAberta(PORTA_XMAGE)) {
                Thread.sleep(3000);
                return;
            }
            Thread.sleep(1000);
        }
        throw new IllegalStateException("O servidor do XMage não ligou em 4 minutos. Veja mesa-xmage\\servidor-xmage.log");
    }

    void status(String s) {
        synchronized (trava) { statusServidor = s; }
        mudou();
    }

    String hostConectado = null;
    void conectar() throws Exception {
        // trocou o servidor ou o nome no perfil: reconecta
        if (session != null && session.isConnected() && (!servidor().equals(hostConectado) || !meuNome.startsWith(nomeServidor()))) {
            try { session.connectStop(false, false); } catch (Exception ignored) { }
            session = null;
        }
        if (session != null && session.isConnected()) return;
        garantirServidor();
        status("Conectando no servidor...");
        // sessão antiga que caiu: fecha antes de abrir outra (senão o servidor pode achar que você ainda está conectado)
        if (session != null) { try { session.connectStop(false, false); } catch (Exception ignored) { } }
        session = new SessionImpl(this);
        conectandoAgora = true; ultimoErroConexao = null;
        try {
        for (int t = 0; t < 6; t++) {
            // as 4 primeiras tentativas usam o seu nome (rede instável ou sessão antiga que o servidor ainda não soltou);
            // só depois tenta outro nome ("Kaldrax2"), para ainda conseguir jogar
            String base = nomeServidor();
            int extra = t < 4 ? 0 : t - 2;
            if (t > 0) { status("Conectando no servidor... (tentativa " + (t + 1) + " de 6)"); Thread.sleep(t < 4 ? 1500L * t : 1000L); }
            Connection c = new Connection();
            c.setHost(servidor());
            c.setPort(PORTA_XMAGE);
            c.setUsername(usuarioForcado != null ? usuarioForcado : (extra == 0 ? base : base + extra));
            c.setProxyType(Connection.ProxyType.NONE);
            c.setUserData(montarUserData());   // em quais fases o jogo para pra você agir
            if (session.connectStart(c)) {
                meuNome = c.getUsername();
                hostConectado = servidor();
                roomId = session.getMainRoomId();
                if (!pingLigado) {   // o servidor derruba quem não manda sinal de vida
                    pingLigado = true;
                    agenda.scheduleAtFixedRate(() -> {
                        try { if (session != null && session.isConnected()) session.ping(); } catch (Throwable ignored) { }
                    }, 5, 5, TimeUnit.SECONDS);
                }
                status("Conectado");
                return;
            }
        }
        } finally { conectandoAgora = false; }
        String e = ultimoErroConexao == null ? "" : ultimoErroConexao.toLowerCase();
        if (e.contains("already connected")) throw new IllegalStateException("O servidor ainda acha que você está conectado (outra Mesa ou o site aberto com o mesmo nome?). Feche a outra janela e tente de novo em um minuto.");
        throw new IllegalStateException("Não consegui conectar no servidor (" + servidor() + "). Confira sua internet e tente de novo.");
    }

    // =====================================================================
    // Paradas: em quais fases o jogo te dá a vez (o resto passa sozinho)
    static final String[] FASES = {"manutencao", "compra", "principal1", "inicioCombate", "fimCombate", "principal2", "final"};
    final Map<String, Boolean> paradas = paradasPadrao();

    static Map<String, Boolean> paradasPadrao() {
        Map<String, Boolean> m = new LinkedHashMap<>();
        for (String f : FASES) {
            m.put("eu_" + f, f.equals("principal1") || f.equals("principal2"));   // no seu turno: só as fases principais
            m.put("op_" + f, false);                                              // no turno dos outros: nada
        }
        m.put("atacantes", true);     // seu turno: para pra declarar atacantes
        m.put("bloqueadores", true);  // quando te atacam e você tem permanentes: para pra bloquear
        m.put("pilha", true);         // quando algo novo entra na pilha: para pra você poder responder
        return m;
    }

    void carregarParadas() {
        try {
            Path f = MESA.resolve("paradas.json");
            if (Files.exists(f)) {
                JsonObject o = JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject();
                for (String k : paradas.keySet()) if (o.has(k)) paradas.put(k, o.get(k).getAsBoolean());
            }
        } catch (Exception ignored) { }
    }

    static void aplicar(mage.players.net.SkipPrioritySteps s, Map<String, Boolean> p, String pre) {
        s.setUpkeep(p.get(pre + "manutencao"));
        s.setDraw(p.get(pre + "compra"));
        s.setMain1(p.get(pre + "principal1"));
        s.setBeforeCombat(p.get(pre + "inicioCombate"));
        s.setEndOfCombat(p.get(pre + "fimCombate"));
        s.setMain2(p.get(pre + "principal2"));
        s.setEndOfTurn(p.get(pre + "final"));
    }

    mage.players.net.UserData montarUserData() {
        if (!paradasCarregadas) { carregarParadas(); paradasCarregadas = true; }
        mage.players.net.UserData d = mage.players.net.UserData.getDefaultUserDataView();
        mage.players.net.UserSkipPrioritySteps s = d.getUserSkipPrioritySteps();
        aplicar(s.getYourTurn(), paradas, "eu_");
        aplicar(s.getOpponentTurn(), paradas, "op_");
        s.setStopOnDeclareAttackersDuringSkipActions(paradas.get("atacantes"));
        s.setStopOnDeclareBlockersWithAnyPermanents(paradas.get("bloqueadores"));
        s.setStopOnDeclareBlockersWithZeroPermanents(false);
        s.setStopOnStackNewObjects(paradas.get("pilha"));
        s.setStopOnAllMainPhases(false);
        s.setStopOnAllEndPhases(false);
        return d;
    }
    boolean paradasCarregadas = false;

    void rotaParadas(HttpExchange ex) throws IOException {
        if (!paradasCarregadas) { carregarParadas(); paradasCarregadas = true; }
        if ("POST".equals(ex.getRequestMethod())) {
            JsonObject b = corpo(ex);
            for (String k : paradas.keySet()) if (b.has(k)) paradas.put(k, b.get(k).getAsBoolean());
            if (b.has("padrao") && b.get("padrao").getAsBoolean()) paradas.putAll(paradasPadrao());
            Files.write(MESA.resolve("paradas.json"), GSON.toJson(paradas).getBytes(StandardCharsets.UTF_8));
            try {
                if (session != null && session.isConnected()) session.updatePreferencesForServer(montarUserData());
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        json(ex, 200, paradas);
    }

    // =====================================================================
    // Jogar com amigos: configuração do servidor, lista de mesas, criar, entrar, começar
    void rotaConfig(HttpExchange ex) throws IOException {
        if ("POST".equals(ex.getRequestMethod())) {
            JsonObject b = corpo(ex);
            synchronized (this) {
                if (b.has("servidor")) config().addProperty("servidor", b.get("servidor").getAsString().trim());
                Files.write(MESA.resolve("config.json"), GSON.toJson(config()).getBytes(StandardCharsets.UTF_8));
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("servidor", servidor());
        r.put("anfitriao", souAnfitriao());
        r.put("grupo", !usarPcLocal);
        r.put("conectado", session != null && session.isConnected() ? hostConectado : null);
        r.put("meusIps", meusIps());
        r.put("temGrimorio", Files.exists(GRIMORIO));
        json(ex, 200, r);
    }

    /** IPs deste PC (para o anfitrião passar aos amigos): destaca os da VPN (Radmin 26.x, Tailscale 100.x). */
    static List<Map<String, Object>> meusIps() {
        List<Map<String, Object>> r = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address)) continue;
                    String ip = a.getHostAddress();
                    String nome = ni.getDisplayName();
                    String tipo = ip.startsWith("26.") || nome.toLowerCase().contains("radmin") ? "Radmin VPN"
                            : ip.startsWith("100.") || nome.toLowerCase().contains("tailscale") ? "Tailscale"
                            : nome.toLowerCase().contains("zerotier") ? "ZeroTier" : "Rede local";
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("ip", ip); m.put("tipo", tipo); m.put("placa", nome);
                    r.add(m);
                }
            }
        } catch (Exception ignored) { }
        r.sort((x, y) -> ("Rede local".equals(x.get("tipo")) ? 1 : 0) - ("Rede local".equals(y.get("tipo")) ? 1 : 0));
        return r;
    }

    static Map<String, Object> mesaJson(TableView t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getTableId().toString());
        m.put("nome", t.getTableName());
        m.put("dono", t.getControllerName());
        m.put("estado", t.getTableState() == null ? "" : t.getTableState().name());
        m.put("tipo", t.getGameType());
        List<Map<String, Object>> lugares = new ArrayList<>();
        int livres = 0;
        // dono que escolhe o deck na sala só senta ao começar: o primeiro lugar de gente vazio é dele
        // com gente sentada, o XMage manda "dono, jogador 2, jogador 3..." neste campo: o dono é o primeiro
        String dono = t.getControllerName() == null ? null : t.getControllerName().split(", ")[0];
        boolean reservar = t.getTableState() == TableState.WAITING && dono != null && !dono.isEmpty()
                && t.getSeats().stream().noneMatch(sv -> dono.equals(sv.getPlayerName()));
        for (SeatView sv : t.getSeats()) {
            Map<String, Object> l = new LinkedHashMap<>();
            String n = sv.getPlayerName();
            boolean bot = sv.getPlayerType() != null && sv.getPlayerType() != PlayerType.HUMAN;
            if (reservar && (n == null || n.isEmpty()) && !bot) {
                l.put("nome", dono); l.put("bot", false); l.put("reservado", true);
                lugares.add(l); reservar = false;
                continue;
            }
            l.put("nome", n == null || n.isEmpty() ? null : n);
            l.put("bot", bot);
            if (n == null || n.isEmpty()) livres++;
            lugares.add(l);
        }
        m.put("lugares", lugares);
        m.put("livres", livres);
        return m;
    }

    void rotaMesas(HttpExchange ex) throws IOException {
        try {
            if (usarPcLocal && gameId == null && tableId == null && ("lobby".equals(fase) || "fim".equals(fase))) usarPcLocal = false;   // a partida contra bots no PC acabou: as salas são as do servidor do grupo
            conectar();
            List<Map<String, Object>> r = new ArrayList<>();
            for (TableView t : session.getTables(roomId)) {
                if (t.isTournament() || t.getTableState() == TableState.FINISHED) continue;
                r.add(mesaJson(t));
            }
            r.sort((a, b) -> ("WAITING".equals(a.get("estado")) ? 0 : 1) - ("WAITING".equals(b.get("estado")) ? 0 : 1));
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("mesas", r);
            o.put("eu", meuNome);
            o.put("servidor", hostConectado);
            json(ex, 200, o);
        } catch (Throwable t) {
            json(ex, 200, Collections.singletonMap("erro", mensagem(t)));
        }
    }

    boolean donoDaMesa = false;
    // deck do dono que ainda não sentou (escolhe na sala e senta ao começar); null = já sentou ou não pode trocar
    volatile String deckDonoPendente = null;
    // modos da Taverna em que o deck é o do jogador, sem nada especial (os outros sorteiam ou mexem no deck)
    static final Set<String> TAVERNA_DECK_NORMAL = new HashSet<>(Arrays.asList("planar", "pressa", "mana", "volta"));
    static boolean deckTrocavel(String nomeMesa) {
        if (nomeMesa == null || !nomeMesa.startsWith(PREFIXO_TAVERNA)) return true;
        for (String k : TAVERNA_DECK_NORMAL) if (nomeMesa.startsWith(PREFIXO_TAVERNA + NOMES_TAVERNA.get(k))) return true;
        return false;
    }

    /** Trocar de deck na sala de espera. Dono: só guarda (ele senta ao começar). Os outros: saem e entram de novo. */
    void trocarDeckNaSala(String novo) throws Exception {
        if (tableId == null || !"sala".equals(fase) || session == null) throw new IllegalStateException("Você não está numa sala de espera.");
        DeckCardLists d = carregarDeck(novo);
        if (donoDaMesa) {
            if (deckDonoPendente == null) throw new IllegalStateException("Neste modo de jogo o deck do dono é o escolhido ao criar a sala.");
            String problema = problemaComandante(novo);   // avisa já, e não só ao clicar em Começar com todo mundo esperando
            if (!problema.isEmpty()) throw recusa("O deck novo foi recusado; você continua com o anterior.", "", problema);
            deckDonoPendente = novo; deckAtual = novo; mudou();
            return;
        }
        String nm = session.getTable(roomId, tableId).map(TableView::getTableName).orElse("");
        if (!deckTrocavel(nm)) throw new IllegalStateException("Neste modo de jogo o deck não pode ser trocado na sala.");
        String antigo = deckAtual;
        session.leaveTable(roomId, tableId);
        // o servidor leva um instante para soltar o lugar; antes disso ele recusa ("You can join a table only one time")
        for (int i = 0; i < 30 && session.getTable(roomId, tableId).map(t -> t.getSeats().stream().anyMatch(sv -> meuNome.equals(sv.getPlayerName()))).orElse(false); i++) Thread.sleep(100);
        String motivo = sentar(tableId, meuNome, PlayerType.HUMAN, 1, d);
        if (motivo == null) { deckAtual = novo; entrarChatSala(); mudou(); return; }
        // não entrou com o deck novo: volta com o anterior
        if (antigo != null && session.joinTable(roomId, tableId, meuNome, PlayerType.HUMAN, 1, carregarDeck(antigo), "")) {
            mudou();
            throw recusa("O deck novo foi recusado; você continua com o anterior.", "Não consegui trocar o deck; você continua com o anterior.", explicarComandante(novo, motivo));
        }
        tableId = null;
        synchronized (trava) { fase = "lobby"; }
        mudou();
        throw new IllegalStateException("Não consegui voltar para a mesa (alguém pode ter pegado o lugar)." + explicarComandante(novo, motivo));
    }

    /** Chat da sala de espera: entra no chat da mesa (o mesmo para quem criou e quem entrou). */
    void entrarChatSala() {
        if (session == null || tableId == null) return;
        try {
            Optional<UUID> id = session.getTableChatId(tableId);
            if (!id.isPresent()) return;
            if (!id.get().equals(salaChatId)) { sairChatSala(); synchronized (chatSala) { chatSala.clear(); } }
            salaChatId = id.get();
            session.joinChat(salaChatId);
        } catch (Exception ignored) { }
    }
    void sairChatSala() {
        UUID c = salaChatId; salaChatId = null;
        try { if (c != null && session != null) session.leaveChat(c); } catch (Exception ignored) { }
    }

    /** Ao começar: o dono senta com o deck escolhido na sala (só quando todos os outros lugares estão ocupados). */
    void sentarDono() throws Exception {
        Optional<TableView> tv = session.getTable(roomId, tableId);
        if (!tv.isPresent()) throw new IllegalStateException("A mesa não existe mais.");
        boolean sentado = tv.get().getSeats().stream().anyMatch(sv -> meuNome.equals(sv.getPlayerName()));
        if (!sentado) {
            long vazios = tv.get().getSeats().stream().filter(sv -> sv.getPlayerName() == null || sv.getPlayerName().isEmpty()).count();
            if (vazios > 1) throw new IllegalStateException("Não deu para começar: todos os lugares precisam estar ocupados.");
            if (vazios == 0) throw new IllegalStateException("Alguém sentou no seu lugar e a mesa ficou cheia. Cancele a mesa e crie outra.");
            String m = sentar(tableId, meuNome, PlayerType.HUMAN, 1, carregarDeck(deckDonoPendente));
            if (m != null) throw recusa("Seu deck foi recusado. Escolha outro deck na sala.", "Não consegui sentar você na mesa.", explicarComandante(deckDonoPendente, m));
        }
        deckAtual = deckDonoPendente;
        deckDonoPendente = null;
    }

    // =====================================================================
    // Lista de amigos: serviço "mesa-amigos" no servidor do grupo (Zera), porta 17190.
    // Esta Mesa avisa a cada 10 s quem é e o que está fazendo, e recebe amigos, pedidos e convites.
    static final int PORTA_AMIGOS = 17190;
    volatile Object amigosFoto = null;   // última resposta do serviço
    volatile String amigosErro = null;
    final Object travaAmigos = new Object();

    String idMesa() {
        synchronized (this) {
            JsonObject c = config();
            if (!c.has("idMesa")) {
                c.addProperty("idMesa", UUID.randomUUID().toString() + UUID.randomUUID().toString().substring(0, 8));
                try { Files.write(MESA.resolve("config.json"), GSON.toJson(c).getBytes(StandardCharsets.UTF_8)); } catch (IOException ignored) { }
            }
            return c.get("idMesa").getAsString();
        }
    }
    String senhaGrupo() {
        JsonObject c = config();
        return c.has("senhaGrupo") ? c.get("senhaGrupo").getAsString() : "";
    }
    /** O que mostrar para os amigos: "no menu", "na sala X (2/4)", "em partida, turno 7". */
    volatile String telaAberta = ""; volatile long mexeuEm = 0; volatile boolean paginaVisivel = true;
    /** Para o painel do administrador: de onde a pessoa joga, a tela aberta e há quanto tempo não mexe. */
    Map<String, Object> atividade() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("onde", SITE ? "site" : "app"); r.put("conta", nomeServidor()); r.put("versao", versaoLocal());
        r.put("fase", fase); r.put("tela", telaAberta); r.put("visivel", paginaVisivel); r.put("abas", ouvintes.size());
        if (mexeuEm > 0) r.put("parado", Math.max(0, (System.currentTimeMillis() - mexeuEm) / 1000));
        Map<String, Object> j = "jogo".equals(fase) ? jogo : null;
        if (j != null) {
            if (j.get("turno") != null) r.put("turno", j.get("turno"));
            if (assistindo) r.put("assistindo", true);
            List<Object> nomes = new ArrayList<>();
            if (j.get("jogadores") instanceof List) for (Object p : (List<?>) j.get("jogadores")) if (p instanceof Map && nomes.size() < 8) nomes.add(((Map<?, ?>) p).get("nome"));
            r.put("mesa", nomes);
        }
        return r;
    }
    String statusParaAmigos() {
        String f = fase;
        try {
            if ("jogo".equals(f)) {
                Map<String, Object> j = jogo; String turno = j != null && j.get("turno") != null ? ", turno " + j.get("turno") : "";
                int cb = campanhaBatalha;
                if (cb > 0) {   // campanha: "na campanha, batalha 15 (Exército de Krenko), turno 7"
                    String nome = "";
                    List<String> ops = oponentesAtuais;
                    if (ops != null && !ops.isEmpty()) nome = ops.get(0).replaceFirst("^@chefe/", "").replaceFirst("[.]dck$", "") + (ops.size() > 1 ? " e mais " + (ops.size() - 1) : "");
                    return (cb > ABISMO ? "no Abismo, batalha " + (cb - ABISMO) : "na campanha, batalha " + cb) + (nome.isEmpty() ? "" : " (" + nome + ")") + turno;
                }
                if (natalAtivo) return "contra o Papai Noel (evento de Natal)" + turno;
                if (chefeNome != null) return "contra o Chefe do dia (" + chefeNome + ")" + turno;
                return "em partida" + turno;
            }
            if ("sala".equals(f)) { Map<String, Object> sl = salaParaAmigos(); return sl == null ? "numa sala" : "na sala " + sl.get("nome") + " (" + sl.get("ocupados") + "/" + sl.get("lugares") + ")"; }
            if ("conectando".equals(f) || "iniciando".equals(f)) return "entrando numa partida";
        } catch (Exception ignored) { }
        return "no menu";
    }
    /** Sala em que estou (para os amigos entrarem), só se ela estiver num servidor que eles alcançam. */
    Map<String, Object> salaParaAmigos() {
        if (draftMesa != null && "sala".equals(draftFase) && session != null) {   // sala de draft esperando gente: os amigos podem entrar
            try {
                Optional<TableView> t = session.getTable(roomId, draftMesa);
                if (t.isPresent()) {
                    int livres = 0; for (SeatView sv : t.get().getSeats()) if (sv.getPlayerName() == null || sv.getPlayerName().isEmpty()) livres++;
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put("servidor", servidorBruto()); r.put("mesa", draftMesa.toString()); r.put("draft", true);
                    r.put("nome", "Draft de " + t.get().getTableName().replaceFirst("^" + java.util.regex.Pattern.quote(PREFIXO_DRAFT), ""));
                    r.put("lugares", t.get().getSeats().size()); r.put("ocupados", t.get().getSeats().size() - livres); r.put("livres", livres);
                    return r;
                }
            } catch (Exception ignored) { }
        }
        if ("jogo".equals(fase) && usarPcLocal) return null;   // partida no PC (campanha, ou o Zera fora do ar): os amigos não alcançam para assistir
        if ("jogo".equals(fase) && tableId != null && !souAnfitriao()) {   // em partida: os amigos podem assistir
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("servidor", servidorBruto()); r.put("mesa", tableId.toString()); r.put("emJogo", true); r.put("livres", 0);
            return r;
        }
        if (!"sala".equals(fase) || tableId == null || session == null || souAnfitriao()) return null;
        try {
            Optional<TableView> t = session.getTable(roomId, tableId);
            if (!t.isPresent()) return null;
            Map<String, Object> mj = mesaJson(t.get());
            List<?> lug = (List<?>) mj.get("lugares");
            int livres = ((Number) mj.get("livres")).intValue();
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("servidor", servidorBruto()); r.put("mesa", tableId.toString()); r.put("nome", mj.get("nome"));
            r.put("lugares", lug.size()); r.put("ocupados", lug.size() - livres); r.put("livres", livres);
            return r;
        } catch (Exception e) { return null; }
    }
    JsonObject postAmigos(String rota, JsonObject corpo) throws IOException {
        String senha = senhaGrupo();
        HttpURLConnection c = (HttpURLConnection) new URL(enderecoAmigos() + "/" + rota).openConnection();
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setConnectTimeout(4000); c.setReadTimeout(8000);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        if (!senha.isEmpty()) c.setRequestProperty("X-Senha", senha);
        try (OutputStream o = c.getOutputStream()) { o.write(GSON.toJson(corpo).getBytes(StandardCharsets.UTF_8)); }
        int cod = c.getResponseCode();
        InputStream in = cod >= 400 ? c.getErrorStream() : c.getInputStream();
        String txt = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
        JsonObject r = txt.isEmpty() ? new JsonObject() : JsonParser.parseString(txt).getAsJsonObject();
        if (cod >= 400) throw new IllegalStateException(r.has("erro") ? r.get("erro").getAsString() : "Erro " + cod + " na lista de amigos.");
        return r;
    }
    JsonObject corpoAmigos() {
        JsonObject b = new JsonObject();
        b.addProperty("id", idMesa());
        String nome;
        synchronized (travaPerfil) { nome = perfil().has("nome") ? perfil().get("nome").getAsString() : nomeServidor(); }
        b.addProperty("nome", nome);
        String av = avatarMini(); if (av != null) b.addProperty("avatar", av);
        b.addProperty("status", statusParaAmigos());
        try { b.add("atividade", GSON.toJsonTree(atividade())); } catch (RuntimeException ignored) { }
        if (meuNome != null) b.addProperty("xmage", meuNome);
        Map<String, Object> sl = salaParaAmigos(); if (sl != null) b.add("sala", GSON.toJsonTree(sl));
        return b;
    }
    String perfilEnviado = null; long perfilEnviadoEm = 0;
    /** O que os amigos veem no perfil: foto, banner, frase, estatísticas, decks mais jogados e últimas partidas. */
    Map<String, Object> perfilPublico() {
        JsonObject p;
        synchronized (travaPerfil) { p = perfil().deepCopy(); }
        Map<String, Object> r = new LinkedHashMap<>();
        for (String k : new String[]{"nome", "cor", "banner", "frase"}) if (p.has(k) && !p.get(k).isJsonNull()) r.put(k, p.get(k).getAsString());
        if (p.has("avatar")) r.put("avatar", p.get("avatar").getAsString());
        List<Map<String, Object>> partidas = new ArrayList<>();
        Map<String, int[]> porDeck = new LinkedHashMap<>();
        int vit = 0, total = 0;
        if (p.has("partidas")) for (com.google.gson.JsonElement e : p.getAsJsonArray("partidas")) {
            JsonObject x = e.getAsJsonObject();
            boolean v = x.has("venceu") && x.get("venceu").getAsBoolean();
            String dk = x.has("deck") ? x.get("deck").getAsString() : "?";
            total++; if (v) vit++;
            int[] c = porDeck.computeIfAbsent(dk, k -> new int[2]); c[0]++; if (v) c[1]++;
            partidas.add(GSON.fromJson(x, Map.class));
        }
        r.put("partidas", total); r.put("vitorias", vit);
        List<Map<String, Object>> decks = new ArrayList<>();
        porDeck.entrySet().stream().sorted((a, b2) -> b2.getValue()[0] != a.getValue()[0] ? b2.getValue()[0] - a.getValue()[0] : b2.getValue()[1] - a.getValue()[1]).limit(6).forEach(en -> {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("nome", en.getKey()); d.put("jogos", en.getValue()[0]); d.put("vitorias", en.getValue()[1]);
            try {   // comandante do deck (para a arte)
                Path arq = DECKS.resolve(en.getKey() + ".dck");
                if (!Files.exists(arq)) arq = DECKS.resolve(en.getKey() + ".txt");
                if (Files.exists(arq)) {
                    List<Map<String, Object>> cmds = new ArrayList<>();
                    for (Object[] x : lerCartas(arq)) if ((Boolean) x[4]) { Map<String, Object> c = new LinkedHashMap<>(); c.put("nome", x[1]); c.put("set", x[2]); c.put("num", x[3]); cmds.add(c); }
                    d.put("cmds", cmds);
                }
            } catch (Exception ignored) { }
            decks.add(d);
        });
        r.put("decks", decks);
        List<Map<String, Object>> todos = new ArrayList<>();
        try {
            for (String a : listarDecks()) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("nome", nomeDoArquivo(a));
                List<Map<String, Object>> cs = new ArrayList<>(), cmds = new ArrayList<>(); int qtdCartas = 0;
                for (Object[] x : lerCartas(DECKS.resolve(a))) {
                    Map<String, Object> c = new LinkedHashMap<>(); c.put("qtd", x[0]); c.put("nome", x[1]); c.put("set", x[2]); c.put("num", x[3]);
                    if ((Boolean) x[4]) { c.put("comandante", true); cmds.add(c); }
                    cs.add(c); qtdCartas += (Integer) x[0];
                }
                int[] jv = porDeck.get(nomeDoArquivo(a));
                d.put("cmds", cmds); d.put("cartas", qtdCartas); d.put("jogos", jv == null ? 0 : jv[0]); d.put("vitorias", jv == null ? 0 : jv[1]);
                d.put("lista", cs);
                todos.add(d);
            }
        } catch (Exception ignored) { }
        r.put("todosDecks", todos);
        Collections.reverse(partidas);
        r.put("ultimas", partidas.size() > 10 ? partidas.subList(0, 10) : partidas);
        return r;
    }
    void pingAmigos() {
        synchronized (travaAmigos) {
            JsonObject corpo = corpoAmigos();
            String pf = null;
            try {
                pf = GSON.toJson(perfilPublico());
                if (!pf.equals(perfilEnviado) || System.currentTimeMillis() - perfilEnviadoEm > 300_000) corpo.add("perfil", JsonParser.parseString(pf));
                else pf = null;
            } catch (Exception ignored) { pf = null; }
            try {
                amigosFoto = GSON.fromJson(postAmigos("ping", corpo), Map.class); amigosErro = null;
                if (pf != null) { perfilEnviado = pf; perfilEnviadoEm = System.currentTimeMillis(); }
            }
            catch (Exception e) { amigosErro = (e instanceof IOException) ? "Sem conexão com o servidor da Mesa. Confira a internet." : (e.getMessage() == null ? "Sem conexão com a lista de amigos." : e.getMessage()); }
        }
    }
    volatile boolean decksChefeSincronizados = false;
    /** Baixa os decks de chefe que a pessoa já ganhou e ainda não tem (ex.: venceu numa versão antiga da Mesa). */
    void sincronizarDecksChefe() {
        try {
            JsonObject c = new JsonObject(); c.addProperty("id", idMesa());
            JsonObject r = postAmigos("decksChefe", c);
            Path pasta = DECKS.resolve("chefes");
            for (com.google.gson.JsonElement e : r.getAsJsonArray("decks")) {
                JsonObject d = e.getAsJsonObject();
                Path arq = pasta.resolve(arquivoSeguro(d.get("nome").getAsString()) + ".dck");
                if (!Files.exists(arq)) { Files.createDirectories(pasta); Files.write(arq, d.get("deck").getAsString().getBytes(StandardCharsets.UTF_8)); }
            }
            decksChefeSincronizados = true;
        } catch (Exception ignored) { }
    }
    void lacoAmigos() {
        while (true) {
            try { pingAmigos(); } catch (Throwable ignored) { }
            if (!decksChefeSincronizados && amigosErro == null) sincronizarDecksChefe();
            try { Thread.sleep(10_000); } catch (InterruptedException e) { return; }
        }
    }
    void rotaAmigos(HttpExchange ex) throws IOException {
        try {
            if ("POST".equals(ex.getRequestMethod())) {
                JsonObject b = corpo(ex);
                String acao = b.get("acao").getAsString();
                if (acao.equals("perfil")) {
                    JsonObject c = new JsonObject();
                    c.addProperty("id", idMesa()); c.add("codigo", b.get("codigo"));
                    json(ex, 200, GSON.fromJson(postAmigos("perfil", c), Map.class));
                    return;
                }
                if (acao.equals("senha")) {
                    synchronized (this) {
                        config().addProperty("senhaGrupo", b.get("senha").getAsString().trim());
                        Files.write(MESA.resolve("config.json"), GSON.toJson(config()).getBytes(StandardCharsets.UTF_8));
                    }
                    pingAmigos();
                } else {
                    JsonObject c = corpoAmigos();   // id + o que faço agora
                    c.addProperty("acao", acao);
                    for (String k : new String[]{"codigo", "convite"}) if (b.has(k)) c.add(k, b.get(k));
                    if (acao.equals("convidar")) {
                        Map<String, Object> sl = salaParaAmigos();
                        if (sl == null) throw new IllegalStateException("Entre numa sala do servidor do grupo antes de convidar.");
                        c.add("sala", GSON.toJsonTree(sl));
                    }
                    synchronized (travaAmigos) { amigosFoto = GSON.fromJson(postAmigos("acao", c), Map.class); amigosErro = null; }
                }
            }
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("configurado", true);
            r.put("erro", amigosErro);
            r.put("foto", amigosFoto);
            r.put("possoConvidar", salaParaAmigos() != null);
            r.put("minhaMesa", draftMesa != null && "sala".equals(draftFase) ? draftMesa.toString() : "sala".equals(fase) && tableId != null ? tableId.toString() : null);
            json(ex, 200, r);
        } catch (Exception e) {
            json(ex, 200, Collections.singletonMap("erro", mensagem(e)));
        }
    }

    // =====================================================================
    // Reconectar: a Mesa anota a partida em andamento (partida-atual.json). Se a conexão cair, ou se a Mesa
    // for reaberta, ela entra de novo no servidor com o MESMO nome: o XMage devolve o lugar (reenvia START_GAME)
    // enquanto o jogador não expirar (uns 3 minutos).
    volatile Map<String, Object> reconexao = null;   // {segundos, tentativa} enquanto tenta voltar
    volatile boolean reconectando = false;
    volatile int fotos = 0;   // quantas vezes o servidor mandou a mesa inteira (GAME_INIT)
    volatile String usuarioForcado = null;
    Path arqPartida() { return MESA.resolve("partida-atual.json"); }
    void salvarPartida() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("servidor", servidorBruto());
            o.addProperty("usuario", meuNome);
            o.addProperty("tableId", tableId == null ? "" : tableId.toString());
            o.addProperty("gameId", gameId == null ? "" : gameId.toString());
            o.addProperty("quando", System.currentTimeMillis());
            o.addProperty("dupla", modo2v2);   // 2v2: ao voltar, a Mesa precisa saber (vitória do time, barras, mão do parceiro)
            o.addProperty("cabecas", modo2v2 && cabecas2v2);
            if (campanhaBatalha > 0) o.addProperty("campanha", campanhaBatalha);   // campanha: a vitória depois de voltar ainda conta para o progresso
            Files.write(arqPartida(), GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }
    void apagarPartida() { try { Files.deleteIfExists(arqPartida()); } catch (Exception ignored) { } }
    JsonObject lerPartida() {
        try {
            if (!Files.exists(arqPartida())) return null;
            JsonObject o = JsonParser.parseString(new String(Files.readAllBytes(arqPartida()), StandardCharsets.UTF_8)).getAsJsonObject();
            if (System.currentTimeMillis() - o.get("quando").getAsLong() > 6 * 3600_000L) { apagarPartida(); return null; }   // velha demais
            return o;
        } catch (Exception e) { return null; }
    }
    Map<String, Object> partidaSalvaInfo() {
        JsonObject o = lerPartida();
        if (o == null) return null;
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("servidor", o.get("servidor").getAsString());
        r.put("minutos", (System.currentTimeMillis() - o.get("quando").getAsLong()) / 60000);
        return r;
    }
    /** automatico=true: a conexão caiu com a Mesa aberta (tenta por ~3 min); false: a pessoa clicou em "Voltar". */
    final Object travaReconexao = new Object(), travaPrefs = new Object();
    /** Não segura a trava geral (this): enquanto tenta voltar, o resto da Mesa (tela, configurações) continua respondendo. */
    void reconectar(boolean automatico) {
        synchronized (travaReconexao) { reconectarDeVerdade(automatico); }
    }
    void reconectarDeVerdade(boolean automatico) {
        JsonObject o = lerPartida();
        if (o == null || reconectando || (gameId != null && "jogo".equals(fase) && jogo != null && !automatico)) return;
        reconectando = true;
        try {
            UUID mesa = UUID.fromString(o.get("tableId").getAsString());
            long fim = System.currentTimeMillis() + (automatico ? 180_000 : 60_000);
            int tentativa = 0;
            while (System.currentTimeMillis() < fim) {
                tentativa++;
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("segundos", Math.max(0, (fim - System.currentTimeMillis()) / 1000)); r.put("tentativa", tentativa); r.put("fim", fim);
                reconexao = r; mudou();
                try {
                    if (session != null) { try { session.connectStop(false, false); } catch (Exception ignored) { } session = null; }
                    usarPcLocal = "localhost".equals(o.get("servidor").getAsString());   // partida contra bot que caiu para o PC
                    usuarioForcado = o.get("usuario").getAsString();
                    modo2v2 = o.has("dupla") && o.get("dupla").getAsBoolean(); cabecas2v2 = modo2v2 && o.has("cabecas") && o.get("cabecas").getAsBoolean(); if (cabecas2v2) gigante2v2 = true; vitoriaTime = false; maoEnviada = ""; timesJogo = null;
                    if (o.has("campanha")){ campanhaBatalha = o.get("campanha").getAsInt(); ultimaCriacao = new LinkedHashMap<>(); ultimaCriacao.put("tipo", "campanha"); ultimaCriacao.put("n", campanhaBatalha); }
                    tableId = mesa; gameId = null; int fotosAntes = fotos;
                    synchronized (trava) { if (!"jogo".equals(fase)) fase = "iniciando"; }
                    status("Voltando para a partida...");
                    conectar();
                    // o servidor reenvia START_GAME se o lugar ainda existe
                    for (int i = 0; i < 70 && gameId == null; i++) Thread.sleep(500);   // servidor ocupado com o bot: o START_GAME pode demorar
                    if (gameId != null) {
                        for (int i = 0; i < 20 && fotos == fotosAntes; i++) Thread.sleep(500);
                        reconexao = null; status("De volta à partida!"); aviso("Você voltou para a partida."); mudou(); return;
                    }
                } catch (Exception e) { /* servidor fora do ar ainda: tenta de novo */ }
                Thread.sleep(4000);
            }
            reconexao = null; tableId = null;
            apagarPartida();
            synchronized (trava) { fase = "lobby"; jogo = null; prompt = null; erro = "Não deu para voltar: a partida terminou ou o seu lugar expirou."; }
            mudou();
        } catch (Exception e) {
            reconexao = null;
        } finally {
            reconectando = false; usuarioForcado = null;
        }
    }

    // Baixa o instalador da versão nova (só do GitHub da Mesa), abre ele e fecha a Mesa
    // =====================================================================
    // Atualização automática: ao abrir, a Mesa procura a versão nova no GitHub e baixa SÓ os arquivos que mudaram
    // (a lista "atualizacao.json" do release traz o caminho, o SHA-256 e o endereço de cada arquivo). Tudo é baixado
    // numa pasta à parte e conferido; só depois os arquivos são trocados — e nunca durante uma partida.
    // Mudou só a tela (web, versao.txt): troca na hora e a página recarrega. Mudou a ponte ou um plugin: a Mesa
    // fecha, um script troca os arquivos e liga a ponte de novo (a janela continua aberta e recarrega sozinha).
    static final String URL_RELEASES = "https://github.com/PedroSeraggi/Mesa/releases/download/";
    volatile Map<String, Object> att = Collections.singletonMap("fase", "nada");
    final Object travaAtt = new Object();
    Path raizInstalacao() { return MESA.toAbsolutePath().getParent(); }
    Path pastaAtt() { return MESA.resolve("atualizacao-baixando"); }
    String versaoLocal() {
        try { Path f = MESA.resolve("versao.txt"); if (Files.exists(f)) return new String(Files.readAllBytes(f), StandardCharsets.UTF_8).trim(); } catch (Exception ignored) { }
        return "dev";
    }
    static boolean versaoMaior(String a, String b) {
        String[] x = a.replaceFirst("^[vV]", "").split("\\."), y = b.replaceFirst("^[vV]", "").split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? numOu0(x[i]) : 0, q = i < y.length ? numOu0(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }
    static int numOu0(String s) { try { return Integer.parseInt(s.replaceAll("\\D.*$", "")); } catch (Exception e) { return 0; } }
    static String sha256(Path f) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(f)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) md.update(b, 0, n); }
        StringBuilder sb = new StringBuilder(); for (byte x : md.digest()) sb.append(String.format("%02x", x)); return sb.toString();
    }
    static HttpURLConnection abrirGet(String url, int leitura) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true); c.setConnectTimeout(15000); c.setReadTimeout(leitura);
        c.setRequestProperty("User-Agent", "Mesa");
        for (int i = 0; i < 5; i++) {   // o GitHub manda para outro servidor (objects.githubusercontent.com)
            int cod = c.getResponseCode();
            if (cod < 300 || cod >= 400) break;
            String loc = c.getHeaderField("Location"); c.disconnect();
            c = (HttpURLConnection) new URL(loc).openConnection(); c.setConnectTimeout(15000); c.setReadTimeout(leitura); c.setRequestProperty("User-Agent", "Mesa");
        }
        return c;
    }
    // teste local: -Dmesa.attTeste=<pasta> faz de conta que essa pasta é a release (release.json, atualizacao.json, f-<sha>)
    static final String ATT_TESTE = System.getProperty("mesa.attTeste");
    static boolean urlAttValida(String u) { return u.startsWith(URL_RELEASES) || (ATT_TESTE != null && u.startsWith("teste:") && !u.contains("..") && !u.contains("/")); }
    static InputStream abrirAtt(String url, int leitura) throws IOException {
        if (ATT_TESTE != null && url.startsWith("teste:")) return Files.newInputStream(Paths.get(ATT_TESTE, url.substring(6)));
        HttpURLConnection c = abrirGet(url, leitura);
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        return c.getInputStream();
    }
    void estadoAtt(String fase, Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>(); m.put("fase", fase);
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        att = m; mudou();
    }
    /** só arquivos da Mesa: a pasta mesa-xmage (sem dados do jogador) e os plugins da Mesa no XMage */
    static boolean caminhoPermitido(String c) {
        if (c.contains("..") || c.contains("\\") || c.startsWith("/") || c.contains(":")) return false;
        if (c.matches("mesa-xmage/(config|prefs|perfil|partida-atual)[^/]*\\.json") || c.startsWith("mesa-xmage/decks/") || c.startsWith("mesa-xmage/cache/")) return false;
        return c.startsWith("mesa-xmage/") || c.matches("XMage/xmage/mage-server/plugins/mage-[a-z-]*mesa[a-z-]*-[0-9.]+\\.jar");
    }
    void procurarAtualizacao() {
        synchronized (travaAtt) {
            String local = versaoLocal();
            if ("dev".equals(local)) { estadoAtt("nada"); return; }   // cópia de desenvolvimento: não se atualiza
            try {
                estadoAtt("procurando");
                JsonObject rel;
                try (InputStream in = abrirAtt(ATT_TESTE != null ? "teste:release.json" : "https://api.github.com/repos/PedroSeraggi/Mesa/releases/latest", 20000)) { rel = JsonParser.parseString(new String(lerTudo(in), StandardCharsets.UTF_8)).getAsJsonObject(); }
                String tag = rel.get("tag_name").getAsString(), versao = tag.replaceFirst("^[vV]", "");
                if (!versaoMaior(versao, local)) { estadoAtt("nada"); return; }
                String urlLista = null;
                for (JsonElement a : rel.getAsJsonArray("assets")) if ("atualizacao.json".equals(a.getAsJsonObject().get("name").getAsString())) urlLista = a.getAsJsonObject().get("browser_download_url").getAsString();
                if (urlLista == null || !urlAttValida(urlLista)) {
                    // versão recém-publicada: a lista pode ainda estar subindo. Espera (procura de novo em 5 min) e só
                    // oferece o instalador se ela não aparecer em 1 hora
                    long idade = Long.MAX_VALUE;
                    try { idade = System.currentTimeMillis() - java.time.Instant.parse(rel.get("published_at").getAsString()).toEpochMilli(); } catch (Exception ignored) { }
                    if (idade < 3600_000L) { estadoAtt("aguardando", "versao", versao); return; }
                    estadoAtt("instalador", "versao", versao); return;   // versão sem lista: só pelo instalador
                }
                JsonObject lista;
                try (InputStream in = abrirAtt(urlLista, 30000)) { lista = JsonParser.parseString(new String(lerTudo(in), StandardCharsets.UTF_8)).getAsJsonObject(); }
                if (lista.has("minimo") && versaoMaior(lista.get("minimo").getAsString(), local)) { estadoAtt("instalador", "versao", versao); return; }   // velha demais (Java/XMage mudaram)
                Path raiz = raizInstalacao(), tmp = pastaAtt();
                Files.createDirectories(tmp);
                // o que precisa baixar: o que está diferente aqui
                List<JsonObject> faltam = new ArrayList<>(); long total = 0;
                for (JsonElement e : lista.getAsJsonArray("arquivos")) {
                    JsonObject f = e.getAsJsonObject();
                    String cam = f.get("caminho").getAsString(), sha = f.get("sha").getAsString().toLowerCase(), url = f.get("url").getAsString();
                    if (!caminhoPermitido(cam) || !urlAttValida(url) || !sha.matches("[0-9a-f]{64}")) throw new IllegalStateException("Lista de atualização inválida: " + cam);
                    Path destino = raiz.resolve(cam);
                    if (Files.exists(destino) && sha.equals(sha256(destino))) continue;
                    faltam.add(f); total += f.get("tam").getAsLong();
                }
                boolean reiniciar = false;
                for (JsonObject f : faltam) { String cam = f.get("caminho").getAsString(); if (!cam.startsWith("mesa-xmage/web/") && !cam.equals("mesa-xmage/versao.txt")) reiniciar = true; }
                long feito = 0;
                estadoAtt("baixando", "versao", versao, "total", total, "feito", 0L, "arquivos", faltam.size());
                for (JsonObject f : faltam) {
                    String sha = f.get("sha").getAsString().toLowerCase();
                    Path p = tmp.resolve(sha);
                    if (!(Files.exists(p) && sha.equals(sha256(p)))) {   // já baixado numa tentativa anterior? aproveita
                        Path parcial = tmp.resolve(sha + ".parte");
                        try (InputStream in = abrirAtt(f.get("url").getAsString(), 60000); OutputStream out = Files.newOutputStream(parcial)) {
                            byte[] b = new byte[65536]; int n; long ult = 0;
                            while ((n = in.read(b)) > 0) {
                                out.write(b, 0, n); feito += n;
                                if (System.currentTimeMillis() - ult > 300) { ult = System.currentTimeMillis(); estadoAtt("baixando", "versao", versao, "total", total, "feito", feito, "arquivos", faltam.size()); }
                            }
                        }
                        if (!sha.equals(sha256(parcial))) { Files.deleteIfExists(parcial); throw new IllegalStateException("Arquivo corrompido no download: " + f.get("caminho").getAsString()); }
                        Files.move(parcial, p, StandardCopyOption.REPLACE_EXISTING);
                    } else feito += f.get("tam").getAsLong();
                }
                JsonObject pronta = new JsonObject(); pronta.addProperty("versao", versao); pronta.addProperty("reiniciar", reiniciar);
                JsonArray arr = new JsonArray();
                for (JsonObject f : faltam) { JsonObject x = new JsonObject(); x.addProperty("caminho", f.get("caminho").getAsString()); x.addProperty("sha", f.get("sha").getAsString().toLowerCase()); arr.add(x); }
                pronta.add("arquivos", arr);
                Files.write(tmp.resolve("pronta.json"), GSON.toJson(pronta).getBytes(StandardCharsets.UTF_8));
                estadoAtt("pronta", "versao", versao, "reiniciar", reiniciar, "arquivos", faltam.size(), "total", total);
            } catch (Throwable t) {
                estadoAtt("erro", "erro", mensagem(t));
            }
        }
    }
    /** troca os arquivos (a página chama quando não há partida). Retorna "recarregar" ou "reiniciando". */
    String aplicarAtualizacao() throws Exception {
        synchronized (travaAtt) {
            if ("jogo".equals(fase)) throw new IllegalStateException("A atualização espera a partida acabar.");
            Path tmp = pastaAtt(), raiz = raizInstalacao();
            JsonObject p = JsonParser.parseString(new String(Files.readAllBytes(tmp.resolve("pronta.json")), StandardCharsets.UTF_8)).getAsJsonObject();
            List<String[]> troca = new ArrayList<>();
            for (JsonElement e : p.getAsJsonArray("arquivos")) {
                String cam = e.getAsJsonObject().get("caminho").getAsString(), sha = e.getAsJsonObject().get("sha").getAsString();
                if (!caminhoPermitido(cam)) throw new IllegalStateException("Caminho inválido: " + cam);
                Path origem = tmp.resolve(sha);
                if (!sha.equals(sha256(origem))) throw new IllegalStateException("Arquivo baixado mudou: " + cam);
                troca.add(new String[]{origem.toString(), raiz.resolve(cam).toString()});
            }
            String versao = p.get("versao").getAsString();
            if (!p.get("reiniciar").getAsBoolean()) {
                for (String[] t : troca) { Path d = Paths.get(t[1]); Files.createDirectories(d.getParent()); Files.copy(Paths.get(t[0]), d, StandardCopyOption.REPLACE_EXISTING); }
                apagarPasta(tmp);
                estadoAtt("aplicada", "versao", versao);
                return "recarregar";
            }
            // ponte/plugins: um script espera a Mesa fechar, troca os arquivos e liga a ponte de novo
            // espera ESTA ponte terminar de fechar (senão a nova não consegue a porta), depois troca e liga
            String pid = java.lang.management.ManagementFactory.getRuntimeMXBean().getName().split("@")[0];
            Path log = MESA.resolve("atualizacao.log");
            StringBuilder s = new StringBuilder("@echo off\r\nchcp 65001 >nul\r\n")
                .append("set LOG=\"").append(log).append("\"\r\n")
                .append("echo %date% %time% atualizando para ").append(versao).append(" > %LOG%\r\n")
                .append("set E=0\r\n:espera\r\nset /a E+=1\r\nif %E% gtr 60 goto troca\r\n")
                .append("tasklist /FI \"PID eq ").append(pid).append("\" 2>nul | find \"").append(pid).append("\" >nul && (timeout /t 1 /nobreak >nul & goto espera)\r\n")
                .append(":troca\r\nset N=0\r\n:tenta\r\nset /a N+=1\r\nif %N% gtr 40 (echo nao consegui trocar os arquivos >> %LOG% & goto liga)\r\nif %N% gtr 1 timeout /t 2 /nobreak >nul\r\n");
            for (String[] t : troca) {
                s.append("if not exist \"").append(Paths.get(t[1]).getParent()).append("\" mkdir \"").append(Paths.get(t[1]).getParent()).append("\"\r\n");
                s.append("copy /y \"").append(t[0]).append("\" \"").append(t[1]).append("\" >nul 2>&1 || goto tenta\r\n");
            }
            s.append("echo arquivos trocados >> %LOG%\r\nrmdir /s /q \"").append(tmp).append("\" >nul 2>&1\r\n:liga\r\necho ligando a ponte >> %LOG%\r\n");
            String javaw = Paths.get(System.getProperty("java.home"), "bin", "javaw.exe").toString();
            StringBuilder cmd = new StringBuilder("start \"\" /D \"").append(System.getProperty("user.dir")).append("\" \"").append(javaw).append("\"");
            for (String a : java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments()) cmd.append(" \"").append(a).append("\"");
            // o Java devolve o "lib\*" já expandido (centenas de jars): junta de volta, senão a linha passa do limite do Windows
            LinkedHashSet<String> cp = new LinkedHashSet<>();
            for (String e : System.getProperty("java.class.path").split(File.pathSeparator)) {
                if (e.toLowerCase().endsWith(".jar") && Paths.get(e).getParent() != null) cp.add(Paths.get(e).getParent().toString() + File.separator + "*"); else cp.add(e);
            }
            cmd.append(" -cp \"").append(String.join(";", cp)).append("\" Ponte\r\n");
            s.append(cmd).append("echo ok >> %LOG%\r\n(goto) 2>nul & del \"%~f0\"\r\n");
            Files.write(MESA.resolve("atualizacao-comando.txt"), cmd.toString().getBytes(StandardCharsets.UTF_8));   // para conferir se algo der errado
            Path script = Paths.get(System.getProperty("java.io.tmpdir"), "mesa-atualizar.cmd");
            Files.write(script, s.toString().getBytes(StandardCharsets.UTF_8));
            new ProcessBuilder("cmd", "/c", "start", "\"Mesa atualizando\"", "/min", "cmd", "/c", script.toString()).start();
            estadoAtt("reiniciando", "versao", versao);
            new Thread(() -> { try { Thread.sleep(800); } catch (InterruptedException ignored) { } desligar(); }).start();
            return "reiniciando";
        }
    }
    static void apagarPasta(Path d) {
        try { if (Files.exists(d)) Files.walk(d).sorted(Comparator.reverseOrder()).forEach(x -> { try { Files.delete(x); } catch (IOException ignored) { } }); } catch (IOException ignored) { }
    }

    // andamento do download da atualização (a tela pergunta por GET /api/atualizar e mostra a barra)
    final java.util.concurrent.atomic.AtomicBoolean baixandoAtt = new java.util.concurrent.atomic.AtomicBoolean();
    volatile long attBaixado = 0, attTotal = 0;
    void rotaAtualizar(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("baixando", baixandoAtt.get()); r.put("baixado", attBaixado); r.put("total", attTotal);
            json(ex, 200, r);
            return;
        }
        if (!baixandoAtt.compareAndSet(false, true)) { json(ex, 200, Collections.singletonMap("erro", "A atualização já está sendo baixada.")); return; }
        attBaixado = 0; attTotal = 0;
        try {
            JsonObject b = corpo(ex);
            String url = b.get("url").getAsString();
            if (!url.startsWith("https://github.com/PedroSeraggi/Mesa/releases/download/")) throw new IllegalStateException("Endereço de atualização inválido.");
            String nome = url.substring(url.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
            if (!nome.toLowerCase().endsWith(".exe")) throw new IllegalStateException("Arquivo de atualização inválido.");
            Path destino = Paths.get(System.getProperty("java.io.tmpdir"), nome);
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true); c.setConnectTimeout(15000); c.setReadTimeout(120000);
            int cod = c.getResponseCode();
            if (cod >= 300 && cod < 400) { c = (HttpURLConnection) new URL(c.getHeaderField("Location")).openConnection(); cod = c.getResponseCode(); }
            if (cod != 200) throw new IllegalStateException("Não consegui baixar a atualização (HTTP " + cod + ").");
            attTotal = Math.max(0, c.getContentLengthLong());
            try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(destino)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) { out.write(buf, 0, n); attBaixado += n; }
            }
            if (attTotal > 0 && attBaixado != attTotal) throw new IllegalStateException("O download da atualização parou no meio. Tente de novo.");
            new ProcessBuilder(destino.toString()).start();
            json(ex, 200, Collections.singletonMap("ok", true));
            new Thread(() -> { try { Thread.sleep(1500); } catch (InterruptedException ignored) { } desligar(); }).start();
        } catch (Throwable t) {
            baixandoAtt.set(false);
            json(ex, 200, Collections.singletonMap("erro", mensagem(t)));
        }
    }

    // =====================================================================
    // Rogerinho: assistente de regras (Google Gemini). A chave fica só neste PC (config.json) e nunca volta para a tela.
    // o "lite" responde em ~1 s; o flash completo chega a levar 50 s no plano grátis, então fica de reserva
    static final String[] MODELOS_IA = {"gemini-3.5-flash-lite", "gemini-flash-lite-latest", "gemini-3.1-flash-lite", "gemini-3.5-flash"};
    static final String INSTRUCAO_IA =
        "Você é o Oráculo, um sábio juiz de Magic: The Gathering e parceiro de mesa de um grupo de amigos que joga Commander (EDH) multiplayer pela Mesa, uma interface em cima do XMage. "
      + "Responda SEMPRE em português do Brasil, de forma curta e direta (de 2 a 6 frases; use tópicos só se ajudar), com tom amigável, levemente solene como um sábio de taverna, mas sem enrolar. "
      + "Baseie-se nas Regras Abrangentes de Magic e nas regras oficiais de Commander (40 de vida, identidade de cor, singleton, dano de comandante 21, imposto de comandante, zona de comando). "
      + "Quando a pergunta envolver cartas, use o TEXTO OFICIAL que vem no contexto (não invente texto de carta). Se uma carta citada não estiver no contexto e você não tiver certeza do texto dela, diga isso. "
      + "Cite o número da regra quando for útil (ex.: 702.19 Atropelar). Se a situação for ambígua ou depender de algo que você não sabe, diga o que falta e qual seria a resposta em cada caso. "
      + "Se houver uma imagem, ela é uma print da carta ou da mesa: leia o que for possível dela. "
      + "Use os nomes das cartas como aparecem no contexto. Não invente o estado do jogo além do que foi informado.";

    void rotaIa(HttpExchange ex) throws IOException {
        String acao = ex.getRequestURI().getPath().replaceFirst("^/api/ia/?", "");
        try {
            JsonObject b = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
            if ("chave".equals(acao)) {                    // salvar ou apagar a chave
                synchronized (this) {
                    String k = b.has("chave") && !b.get("chave").isJsonNull() ? b.get("chave").getAsString().trim() : "";
                    if (k.isEmpty()) config().remove("geminiKey"); else config().addProperty("geminiKey", k);
                    Files.write(MESA.resolve("config.json"), GSON.toJson(config()).getBytes(StandardCharsets.UTF_8));
                }
            }
            if ("perguntar".equals(acao)) {
                json(ex, 200, perguntarIa(b));
                return;
            }
            Map<String, Object> r = new LinkedHashMap<>();
            String k = chaveIa();
            r.put("temChave", k != null);
            boolean doConfig; synchronized (this) { doConfig = config().has("geminiKey"); }
            r.put("origem", k == null ? null : doConfig ? "config" : "env");
            r.put("final", k == null ? null : k.substring(Math.max(0, k.length() - 4)));   // só os 4 últimos, para reconhecer
            json(ex, 200, r);
        } catch (Throwable t) {
            json(ex, 200, Collections.singletonMap("erro", mensagem(t)));
        }
    }

    /** Chave do Gemini: a salva nas Configurações (se houver) ou a do arquivo .env que vai junto com a Mesa. */
    String chaveIa() {
        synchronized (this) { if (config().has("geminiKey")) return config().get("geminiKey").getAsString(); }
        return chaveEnv();
    }
    static String chaveEnv() {
        try {
            Path f = MESA.resolve(".env");
            if (!Files.exists(f)) return null;
            for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                l = l.trim();
                if (l.startsWith("GEMINI_API_KEY=")) {
                    String v = l.substring("GEMINI_API_KEY=".length()).trim().replaceAll("^[\"']|[\"']$", "");
                    return v.isEmpty() ? null : v;
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    /** b = {pergunta, contexto, historico:[{quem:'eu'|'ia', texto}], imagem:'data:image/...;base64,...'} */
    Map<String, Object> perguntarIa(JsonObject b) throws Exception {
        String chave = chaveIa();
        if (chave == null) throw new IllegalStateException("O Oráculo ainda não tem chave. Cole a chave do Gemini em Configurações → Oráculo.");
        com.google.gson.JsonArray contents = new com.google.gson.JsonArray();
        if (b.has("historico")) for (com.google.gson.JsonElement e : b.getAsJsonArray("historico")) {
            JsonObject h = e.getAsJsonObject();
            JsonObject c = new JsonObject();
            c.addProperty("role", "ia".equals(h.get("quem").getAsString()) ? "model" : "user");
            com.google.gson.JsonArray ps = new com.google.gson.JsonArray();
            JsonObject t = new JsonObject(); t.addProperty("text", h.get("texto").getAsString()); ps.add(t);
            c.add("parts", ps); contents.add(c);
        }
        JsonObject atual = new JsonObject();
        atual.addProperty("role", "user");
        com.google.gson.JsonArray partes = new com.google.gson.JsonArray();
        String ctx = b.has("contexto") ? b.get("contexto").getAsString() : "";
        JsonObject txt = new JsonObject();
        txt.addProperty("text", (ctx.isEmpty() ? "" : "CONTEXTO (gerado pela Mesa):\n" + ctx + "\n\n") + "PERGUNTA: " + b.get("pergunta").getAsString());
        partes.add(txt);
        if (b.has("imagem") && !b.get("imagem").isJsonNull()) {
            String im = b.get("imagem").getAsString();
            int v = im.indexOf(',');
            if (im.startsWith("data:image/") && v > 0) {
                JsonObject inl = new JsonObject();
                inl.addProperty("mime_type", im.substring(5, im.indexOf(';')));
                inl.addProperty("data", im.substring(v + 1));
                JsonObject pi = new JsonObject(); pi.add("inline_data", inl);
                partes.add(pi);
            }
        }
        atual.add("parts", partes);
        contents.add(atual);
        JsonObject req = new JsonObject();
        JsonObject sys = new JsonObject();
        // o montador de deck manda as próprias instruções e pede resposta em JSON
        String instr = b.has("sistema") && !b.get("sistema").isJsonNull() ? b.get("sistema").getAsString() : INSTRUCAO_IA;
        boolean modoJson = b.has("json") && b.get("json").getAsBoolean();
        com.google.gson.JsonArray sp = new com.google.gson.JsonArray(); JsonObject st = new JsonObject(); st.addProperty("text", instr); sp.add(st);
        sys.add("parts", sp);
        req.add("system_instruction", sys);
        req.add("contents", contents);
        JsonObject gc = new JsonObject(); gc.addProperty("temperature", modoJson ? 0.6 : 0.3); gc.addProperty("maxOutputTokens", modoJson ? 16384 : 4096);
        if (modoJson) gc.addProperty("responseMimeType", "application/json");
        req.add("generationConfig", gc);
        byte[] corpo = GSON.toJson(req).getBytes(StandardCharsets.UTF_8);

        String ultimoErro = "";
        List<String> tentativas = new ArrayList<>();
        for (String m : MODELOS_IA) { tentativas.add(m); if (m.contains("lite")) tentativas.add(m); }   // os rápidos ganham uma 2ª chance
        String anterior = null;
        for (String modelo : tentativas) {
            if (modelo.equals(anterior)) Thread.sleep(1500);   // "muita demanda" costuma passar em segundos
            anterior = modelo;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/" + modelo + ":generateContent").openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(8000); c.setReadTimeout(modoJson ? (modelo.contains("lite") ? 60000 : 75000) : modelo.contains("lite") ? 20000 : 40000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setRequestProperty("x-goog-api-key", chave);
                try (OutputStream o = c.getOutputStream()) { o.write(corpo); }
                int cod = c.getResponseCode();
                InputStream in = cod >= 400 ? c.getErrorStream() : c.getInputStream();
                String resp = in == null ? "" : new String(lerTudo(in), StandardCharsets.UTF_8);
                if (cod == 429 || cod >= 500) { ultimoErro = modelo + (cod == 503 ? ": Google com muita demanda" : cod == 429 ? ": limite grátis por minuto" : ": HTTP " + cod); continue; }   // sem cota ou sobrecarregado: próximo modelo
                if (cod == 400 || cod == 403) {
                    String msg = resp.contains("API_KEY") || resp.contains("API key") ? "A chave do Gemini foi recusada. Confira se colou ela inteira." : "O Gemini recusou o pedido (HTTP " + cod + ").";
                    if (cod == 404 || resp.contains("not found")) { ultimoErro = modelo + ": não encontrado"; continue; }
                    throw new IllegalStateException(msg);
                }
                if (cod == 404) { ultimoErro = modelo + ": não encontrado"; anterior = null; continue; }
                JsonObject j = JsonParser.parseString(resp).getAsJsonObject();
                StringBuilder sb = new StringBuilder();
                if (j.has("candidates") && j.getAsJsonArray("candidates").size() > 0) {
                    JsonObject cand = j.getAsJsonArray("candidates").get(0).getAsJsonObject();
                    if (cand.has("content") && cand.getAsJsonObject("content").has("parts"))
                        for (com.google.gson.JsonElement pe : cand.getAsJsonObject("content").getAsJsonArray("parts")) {
                            JsonObject po = pe.getAsJsonObject();
                            if (po.has("thought") && po.get("thought").getAsBoolean()) continue;   // raciocínio interno não vai para a tela
                            if (po.has("text")) sb.append(po.get("text").getAsString());
                        }
                }
                if (sb.length() == 0) { ultimoErro = modelo + ": resposta vazia"; continue; }
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("resposta", sb.toString().trim());
                r.put("modelo", modelo);
                return r;
            } catch (java.net.SocketTimeoutException e) {
                ultimoErro = modelo + ": demorou demais";
            } finally {
                if (c != null) c.disconnect();
            }
        }
        throw new IllegalStateException("O Oráculo não conseguiu responder agora (" + ultimoErro + "). O limite grátis do Gemini pode ter acabado por agora; tente de novo daqui a pouco.");
    }

    static byte[] lerTudo(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        return o.toByteArray();
    }

    // =====================================================================
    // Descoberta de salas: o dono de uma sala anuncia por broadcast UDP na rede (Radmin repassa broadcast);
    // as outras Mesas escutam e mostram a sala sozinhas, sem ninguém digitar IP.
    static final int PORTA_DESCOBERTA = 17180;
    final String instancia = UUID.randomUUID().toString();
    final Map<String, Map<String, Object>> salasRede = new LinkedHashMap<>();

    final Map<String, Map<String, Object>> cartoesRede = new LinkedHashMap<>();
    volatile List<Map<String, Object>> cartoesPartida = new ArrayList<>();   // fotos/decks guardados quando a partida começa
    String avatarMiniDe = null, avatarMini = null;

    /** Foto do perfil reduzida a 72x72 (cabe num pacote da rede). */
    String avatarMini() {
        String a;
        synchronized (travaPerfil) { a = perfil().has("avatar") ? perfil().get("avatar").getAsString() : null; }
        if (a == null) return null;
        if (a.equals(avatarMiniDe)) return avatarMini;
        try {
            byte[] bytes = Base64.getDecoder().decode(a.substring(a.indexOf(',') + 1));
            java.awt.image.BufferedImage im = javax.imageio.ImageIO.read(new ByteArrayInputStream(bytes));
            java.awt.image.BufferedImage p = new java.awt.image.BufferedImage(72, 72, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = p.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(im, 0, 0, 72, 72, null); g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(p, "jpg", out);
            avatarMini = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) { avatarMini = null; }
        avatarMiniDe = a;
        return avatarMini;
    }

    Map<String, Object> cartaoDeck(String jogador, String deckArq) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("jogador", jogador);
        c.put("deck", deckArq == null ? "" : nomeDoArquivo(deckArq));
        List<Map<String, Object>> cmd = new ArrayList<>();
        try {
            for (Object[] x : lerCartas(DECKS.resolve(deckArq))) if ((Boolean) x[4]) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("nome", x[1]); m.put("set", x[2]); m.put("num", x[3]);
                cmd.add(m);
            }
        } catch (Exception ignored) { }
        c.put("cmds", cmd);
        try {
            Map<String, Object> artes = new LinkedHashMap<>();
            for (Object[] x : lerCartas(DECKS.resolve(deckArq))) {
                String st = (String) x[2], nm = (String) x[3];
                if (st.isEmpty() || nm.isEmpty()) continue;
                if (mage.cards.repository.CardRepository.instance.findCard(st, nm) == null) {
                    Map<String, Object> a = new LinkedHashMap<>(); a.put("set", st); a.put("num", nm);
                    artes.put((String) x[1], a);
                }
            }
            if (!artes.isEmpty()) c.put("artes", artes);
        } catch (Exception ignored) { }
        try {   // tokens com arte escolhida para este deck (os outros jogadores veem a mesma arte)
            Path f = MESA.resolve("tokens-decks.json");
            if (deckArq != null && Files.exists(f)) {
                JsonObject t = JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject();
                if (t.has(deckArq)) c.put("tokens", GSON.fromJson(t.get(deckArq), Map.class));
            }
        } catch (Exception ignored) { }
        return c;
    }

    /** Cartões que eu sei (o meu e, se sou o dono, os dos bots). */
    List<Map<String, Object>> meusCartoes() {
        List<Map<String, Object>> l = new ArrayList<>();
        if (deckAtual == null) return l;
        Map<String, Object> eu = cartaoDeck(meuNome, deckAtual);
        synchronized (travaPerfil) {
            eu.put("nome", perfil().get("nome").getAsString());
            eu.put("cor", perfil().has("cor") ? perfil().get("cor").getAsString() : "#C0982F");
        }
        eu.put("avatar", avatarMini());
        l.add(eu);
        if (donoDaMesa && oponentesAtuais != null) for (int i = 0; i < oponentesAtuais.size(); i++) {
            Map<String, Object> b = cartaoDeck("Bot " + (i + 1) + " · " + nomeDeck(oponentesAtuais.get(i)), oponentesAtuais.get(i));
            b.put("bot", true);
            l.add(b);
        }
        return l;
    }

    List<Map<String, Object>> cartoesDaMesa() {
        List<Map<String, Object>> l = new ArrayList<>(meusCartoes());
        if (tableId == null) return l;
        String id = tableId.toString();
        long agora = System.currentTimeMillis();
        synchronized (cartoesRede) {
            cartoesRede.values().removeIf(x -> agora - (Long) x.get("_t") > 9000);
            for (Map<String, Object> x : cartoesRede.values()) if (id.equals(x.get("_mesa"))) {
                Map<String, Object> c = new LinkedHashMap<>(x); c.remove("_t"); c.remove("_mesa"); l.add(c);
            }
        }
        return l;
    }

    // ---- "mundo compartilhado": cursores, desenhos e pings dos outros jogadores da mesma partida ----
    final LinkedList<Map<String, Object>> eventosMundo = new LinkedList<>();
    final LinkedHashSet<String> midsVistos = new LinkedHashSet<>();
    long seqMundo = 0;
    // ---------------- Draft de Commander (cubo): o XMage conduz o draft; a Mesa mostra os pacotes e monta o deck ----------------
    volatile UUID draftMesa = null, draftId = null;
    volatile String draftFase = "";   // "" | sala | escolhendo | montando
    volatile List<Map<String, Object>> draftPacote = new ArrayList<>(), draftEscolhas = new ArrayList<>();
    volatile boolean draftMinhaVez = false;
    volatile int draftTempo = 0, draftPacoteN = 0, draftCartaN = 0;
    volatile long draftQuando = 0;
    volatile List<String> draftJogadores = new ArrayList<>();
    volatile String draftCubo = "", draftErro = null;
    volatile boolean draftDono = false;
    volatile String draftDeckArq = null;   // deck de 60 do draft: apagado quando a partida final acaba
    void apagarDeckDraft() {
        String a = draftDeckArq; draftDeckArq = null;
        if (a != null) try { Files.deleteIfExists(DECKS.resolve(a)); System.out.println("Deck do draft apagado: " + a); } catch (Exception ignored) { }
    }
    volatile int draftHumanos = 2;
    static final String PREFIXO_DRAFT = "Draft · ", PREFIXO_PARTIDA_DRAFT = "Partida do draft · ";

    /** Uma impressão qualquer de um terreno básico (para o .dck do draft). */
    static String linhaBasico(int q, String nome) {
        try {
            for (mage.cards.repository.CardInfo ci : mage.cards.repository.CardRepository.instance.findCards(nome))
                if (ci.getSetCode() != null && !ci.getSetCode().isEmpty()) return q + " [" + ci.getSetCode() + ":" + ci.getCardNumber() + "] " + nome;
        } catch (Throwable ignored) { }
        return q + " " + nome;
    }
    /** Grava o deck de 60 do draft (comandante no SB:) e devolve o nome do arquivo. */
    String salvarDeckDraft(JsonObject b) throws IOException {
        JsonObject cmd = b.getAsJsonObject("comandante");
        StringBuilder sb = new StringBuilder();
        for (com.google.gson.JsonElement e : b.getAsJsonArray("cartas")) {
            JsonObject c = e.getAsJsonObject();
            sb.append("1 [").append(c.get("set").getAsString()).append(":").append(c.get("num").getAsString()).append("] ").append(c.get("nome").getAsString()).append('\n');
        }
        JsonObject bas = b.has("basicos") ? b.getAsJsonObject("basicos") : new JsonObject();
        String[][] BAS = {{"W", "Plains"}, {"U", "Island"}, {"B", "Swamp"}, {"R", "Mountain"}, {"G", "Forest"}};
        for (String[] x : BAS) if (bas.has(x[0]) && bas.get(x[0]).getAsInt() > 0) sb.append(linhaBasico(bas.get(x[0]).getAsInt(), x[1])).append('\n');
        sb.append("SB: 1 [").append(cmd.get("set").getAsString()).append(":").append(cmd.get("num").getAsString()).append("] ").append(cmd.get("nome").getAsString()).append('\n');
        String arq = arquivoSeguro("Draft - " + cmd.get("nome").getAsString().split(",")[0] + " " + new java.text.SimpleDateFormat("dd-MM HH'h'mm").format(new Date())) + ".dck";
        Files.write(DECKS.resolve(arq), sb.toString().getBytes(StandardCharsets.UTF_8));
        return arq;
    }
    /** Partida final do draft: Commander com todos que draftaram, cada um com o seu deck de 60 (validação livre). */
    void criarPartidaDraft(String meuDeck, int humanos) throws Exception {
        usarPcLocal = false;
        sairDoJogoAtual(); sairDaSala(); conectar();
        DeckCardLists meu = carregarDeck(meuDeck);
        MatchOptions op = opcoesCommander(PREFIXO_PARTIDA_DRAFT + perfil().get("nome").getAsString() + " #" + draftMesa.toString().substring(0, 6), Math.max(2, humanos), 0);
        op.setDeckType("Constructed - Freeform Unlimited");   // deck de 60 com comandante: o Commander normal exige 100
        modo2v2 = false; vitoriaTime = false; timesJogo = null;
        TableView t = session.createTable(roomId, op);
        if (t == null) throw new IllegalStateException("O servidor recusou criar a partida do draft");
        tableId = t.getTableId(); donoDaMesa = true;
        String m = sentar(tableId, meuNome, PlayerType.HUMAN, 1, meu);
        if (m != null) { desfazerMesa(); throw recusaMeu(meuDeck, m); }
        deckAtual = meuDeck; oponentesAtuais = new ArrayList<>();
        synchronized (trava) { fase = "sala"; erro = null; jogo = null; prompt = null; resultado = null; log.clear(); avisos.clear(); }
        status("Esperando os outros terminarem o deck...");
        mudou();
    }

    // ---------- dados de cada carta para o client novo (do banco do XMage: não depende do Scryfall) ----------
    final Map<String, Map<String, Object>> cacheCartasInfo = new ConcurrentHashMap<>();
    /** POST {cartas:[{set,num,nome}]} -> [{k,n,t,mv,mc,ci,r,pm,pt}] na mesma ordem; carta que o XMage não conhece volta só com k e n. */
    void rotaCartasInfo(HttpExchange ex) throws IOException {
        List<Map<String, Object>> r = new ArrayList<>();
        JsonObject b = corpo(ex);
        if (b.has("cartas")) for (JsonElement e : b.getAsJsonArray("cartas")) {
            JsonObject c = e.getAsJsonObject();
            String set = c.has("set") && !c.get("set").isJsonNull() ? c.get("set").getAsString() : "", num = c.has("num") && !c.get("num").isJsonNull() ? c.get("num").getAsString() : "";
            String nome = c.has("nome") && !c.get("nome").isJsonNull() ? c.get("nome").getAsString() : "";
            r.add(cacheCartasInfo.computeIfAbsent(set + ":" + num + ":" + nome, k -> infoCarta(set, num, nome)));
            if (r.size() >= 3000) break;
        }
        json(ex, 200, r);
    }
    static final java.util.regex.Pattern MANA_FEITA = java.util.regex.Pattern.compile("\\badds? ([^.]*)", java.util.regex.Pattern.CASE_INSENSITIVE);
    static Map<String, Object> infoCarta(String set, String num, String nome) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("k", set + ":" + num); c.put("n", nome); c.put("t", "");
        try {
            mage.cards.repository.CardRepository rep = mage.cards.repository.CardRepository.instance;
            mage.cards.repository.CardInfo ci = set.isEmpty() || num.isEmpty() ? null : rep.findCard(set, num);
            if (ci == null && !nome.isEmpty()) ci = rep.findPreferredCoreExpansionCard(nome.split(" // ")[0]);
            if (ci == null) return c;
            c.put("n", ci.getName());
            StringBuilder t = new StringBuilder();
            for (SuperType x : ci.getSupertypes()) t.append(x).append(' ');
            for (CardType x : ci.getTypes()) t.append(x).append(' ');
            String subs = ci.getSubTypes() == null ? "" : ci.getSubTypes().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(" "));
            c.put("t", t.toString().trim() + (subs.isEmpty() ? "" : " \u2014 " + subs));
            c.put("mv", ci.getManaValue());
            c.put("mc", String.join("", ci.getManaCosts(mage.cards.repository.CardInfo.ManaCostSide.ALL)).replace(" ", ""));
            Rarity rr = ci.getRarity();
            c.put("r", rr == Rarity.MYTHIC ? "m" : rr == Rarity.RARE || rr == Rarity.SPECIAL ? "r" : rr == Rarity.UNCOMMON ? "u" : "c");
            if (ci.getTypes().contains(CardType.CREATURE)) c.put("pt", ci.getPower() + "/" + ci.getToughness());
            String id = "";
            try {
                mage.filter.FilterMana fm = mage.util.ManaUtil.getColorIdentity(ci.createCard());
                id = (fm.isWhite() ? "W" : "") + (fm.isBlue() ? "U" : "") + (fm.isBlack() ? "B" : "") + (fm.isRed() ? "R" : "") + (fm.isGreen() ? "G" : "");
            } catch (Throwable ignored) { }
            c.put("ci", id);
            StringBuilder pm = new StringBuilder();   // as cores de mana que a carta faz
            if (ci.getSupertypes().contains(SuperType.BASIC)) pm.append(id.isEmpty() ? "C" : id);
            else for (String regra : ci.getRules()) {
                java.util.regex.Matcher m = MANA_FEITA.matcher(regra.replaceAll("<[^>]+>", ""));
                while (m.find()) {
                    String x = m.group(1);
                    if (x.contains("mana") && x.contains("color")) pm.append(x.contains("identity") ? "I" : "WUBRG");
                    for (char k : "WUBRGC".toCharArray()) if (x.indexOf("{" + k + "}") >= 0) pm.append(k);
                }
            }
            StringBuilder um = new StringBuilder();
            for (char k : "WUBRGCI".toCharArray()) if (pm.indexOf(String.valueOf(k)) >= 0) um.append(k);
            if (um.length() > 0) c.put("pm", um.toString());
        } catch (Throwable ignored) { }
        return c;
    }

    final Map<String, Map<String, Object>> cacheCartaDraft = new ConcurrentHashMap<>();
    Map<String, Object> cartaDraft(SimpleCardView s) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", s.getId().toString());
        Map<String, Object> info = cacheCartaDraft.computeIfAbsent(s.getExpansionSetCode() + ":" + s.getCardNumber(), k -> infoCartaDraft(s));
        c.putAll(info);
        return c;
    }
    Map<String, Object> infoCartaDraft(SimpleCardView s) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("set", s.getExpansionSetCode()); c.put("num", s.getCardNumber());
        try {
            mage.cards.repository.CardInfo ci = mage.cards.repository.CardRepository.instance.findCard(s.getExpansionSetCode(), s.getCardNumber());
            if (ci != null) {
                c.put("nome", ci.getName()); c.put("mv", ci.getManaValue());
                c.put("tipo", ci.getTypes() == null ? "" : String.valueOf(ci.getTypes()));
                c.put("lenda", ci.getSupertypes() != null && ci.getSupertypes().contains(SuperType.LEGENDARY) && ci.getTypes() != null && ci.getTypes().contains(CardType.CREATURE));
                try {   // identidade de cor (para montar o deck de Commander)
                    mage.filter.FilterMana fm = mage.util.ManaUtil.getColorIdentity(ci.createCard());
                    c.put("cor", (fm.isWhite() ? "W" : "") + (fm.isBlue() ? "U" : "") + (fm.isBlack() ? "B" : "") + (fm.isRed() ? "R" : "") + (fm.isGreen() ? "G" : ""));
                } catch (Throwable ignored) { c.put("cor", ""); }
            }
        } catch (Throwable ignored) { }
        return c;
    }
    void lerPickView(DraftPickView pv) {
        if (pv == null) return;
        List<Map<String, Object>> p = new ArrayList<>(), e = new ArrayList<>();
        if (pv.getBooster() != null) for (SimpleCardView s : pv.getBooster().values()) p.add(cartaDraft(s));
        if (pv.getPicks() != null) for (SimpleCardView s : pv.getPicks().values()) e.add(cartaDraft(s));
        draftPacote = p; draftEscolhas = e; draftMinhaVez = pv.isPicking(); draftTempo = pv.getTimeout(); draftQuando = System.currentTimeMillis();
        if (!p.isEmpty() && draftId != null) { final UUID did = draftId; new Thread(() -> { try { session.setBoosterLoaded(did); } catch (Exception ignored) { } }).start(); }   // como o cliente oficial: avisa que o pacote apareceu
        mudou();
    }
    Map<String, Object> estadoDraft() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("fase", draftFase); r.put("mesa", draftMesa == null ? null : draftMesa.toString()); r.put("cubo", draftCubo);
        r.put("pacote", draftPacote); r.put("escolhas", draftEscolhas); r.put("minhaVez", draftMinhaVez);
        r.put("tempo", Math.max(0, draftTempo - (int) ((System.currentTimeMillis() - draftQuando) / 1000)));
        r.put("pacoteN", draftPacoteN); r.put("cartaN", draftCartaN); r.put("jogadores", draftJogadores); r.put("erro", draftErro);
        return r;
    }

    // ---------- cubos: abre as listas de cartas que vêm no XMage (plugin de draft) para mostrar o que tem em cada um ----------
    volatile List<Map<String, Object>> infoCubosCache = null;
    final Map<String, Date> datasSets = new ConcurrentHashMap<>();
    final Map<String, Boolean> setPromo = new ConcurrentHashMap<>();
    synchronized List<Map<String, Object>> infoCubos() throws Exception {
        if (infoCubosCache != null) return infoCubosCache;
        Path cacheArq = CACHE.resolve("cubos-v4.json");
        if (Files.exists(cacheArq)) {
            try { infoCubosCache = GSON.fromJson(new String(Files.readAllBytes(cacheArq), StandardCharsets.UTF_8), List.class); return infoCubosCache; } catch (Exception ignored) { }
        }
        Path srv = XMAGE.resolve("xmage").resolve("mage-server");
        String cfg = new String(Files.readAllBytes(srv.resolve("config").resolve("config.xml")), StandardCharsets.UTF_8);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<draftCube name=\"([^\"]+)\" jar=\"([^\"]+)\" className=\"([^\"]+)\"").matcher(cfg);
        List<Map<String, Object>> l = new ArrayList<>();
        Map<String, ClassLoader> loaders = new HashMap<>();
        while (m.find()) {
            try {
                String jar = m.group(2);
                ClassLoader cl = loaders.computeIfAbsent(jar, j -> { try { return new URLClassLoader(new URL[]{srv.resolve("plugins").resolve(j).toUri().toURL()}, Ponte.class.getClassLoader()); } catch (Exception e) { return null; } });
                mage.game.draft.DraftCube cubo = (mage.game.draft.DraftCube) cl.loadClass(m.group(3)).getConstructor().newInstance();
                List<mage.game.draft.DraftCube.CardIdentity> cartas = cubo.getCubeCards();
                if (cartas == null || cartas.isEmpty()) continue;   // "Cube From Deck": a lista vem de um arquivo
                int lendas = 0, anoMin = 9999, anoMax = 0; Map<String, Integer> cores = new LinkedHashMap<>(), sets = new HashMap<>();
                for (String k : new String[]{"W", "U", "B", "R", "G", "M", "C"}) cores.put(k, 0);
                List<Map<String, Object>> amostra = new ArrayList<>();
                for (mage.game.draft.DraftCube.CardIdentity ci : cartas) {
                    List<mage.cards.repository.CardInfo> achadas = mage.cards.repository.CardRepository.instance.findCards(ci.getName());
                    if (achadas.isEmpty()) continue;
                    mage.cards.repository.CardInfo info = achadas.get(0);
                    // coleção onde a carta saiu primeiro (mostra de que época é o cubo)
                    String origem = null; Date quando = null;
                    for (mage.cards.repository.CardInfo a2 : achadas) {
                        if (setPromo.computeIfAbsent(a2.getSetCode(), k -> { try { mage.cards.repository.ExpansionInfo ei = mage.cards.repository.ExpansionRepository.instance.getSetByCode(k);
                            String n = ei == null ? "" : ei.getName(); return n.contains("Promo") || n.contains("Online") || n.contains("Secret Lair") || n.contains("Judge") || n.contains("Friday Night"); } catch (Throwable t) { return false; } })) continue;
                        Date dt = datasSets.computeIfAbsent(a2.getSetCode(), k -> { try { mage.cards.repository.ExpansionInfo ei = mage.cards.repository.ExpansionRepository.instance.getSetByCode(k); return ei != null && ei.getReleaseDate() != null ? ei.getReleaseDate() : new Date(); } catch (Throwable t) { return new Date(); } });
                        if (quando == null || dt.before(quando)) { quando = dt; origem = a2.getSetCode(); }
                    }
                    if (origem != null) { sets.merge(origem, 1, Integer::sum); int ano = 1900 + quando.getYear(); anoMin = Math.min(anoMin, ano); anoMax = Math.max(anoMax, ano); }
                    boolean lenda = info.getSupertypes() != null && info.getSupertypes().contains(SuperType.LEGENDARY) && info.getTypes() != null && info.getTypes().contains(CardType.CREATURE);
                    if (lenda) { lendas++; if (amostra.size() < 6 && Math.random() < .5) { Map<String, Object> am = new LinkedHashMap<>(); am.put("nome", info.getName()); am.put("set", info.getSetCode()); am.put("num", info.getCardNumber()); amostra.add(am); } }
                    mage.ObjectColor c = info.getColor();
                    String k = c == null || c.getColorCount() == 0 ? "C" : c.getColorCount() > 1 ? "M" : c.isWhite() ? "W" : c.isBlue() ? "U" : c.isBlack() ? "B" : c.isRed() ? "R" : "G";
                    cores.merge(k, 1, Integer::sum);
                }
                List<Map<String, Object>> topo = new ArrayList<>();
                sets.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6).forEach(e -> {
                    Map<String, Object> x = new LinkedHashMap<>(); x.put("codigo", e.getKey()); x.put("qtd", e.getValue());
                    try { mage.cards.repository.ExpansionInfo ei = mage.cards.repository.ExpansionRepository.instance.getSetByCode(e.getKey()); if (ei != null) x.put("nome", ei.getName()); } catch (Throwable ignored) { }
                    topo.add(x);
                });
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("nome", cubo.getName()); r.put("cartas", cartas.size()); r.put("lendas", lendas); r.put("cores", cores);
                r.put("colecoes", topo); r.put("nColecoes", sets.size()); r.put("amostra", amostra);
                r.put("atualizado", cubo.getUpdateInfo()); r.put("anoMin", anoMin); r.put("anoMax", anoMax);
                l.add(r);
            } catch (Throwable t) { System.out.println("Cubo " + m.group(1) + ": " + t); }
        }
        infoCubosCache = l;
        try { Files.write(cacheArq, GSON.toJson(l).getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { }
        return l;
    }
    void rotaDraft(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equals(ex.getRequestMethod())) { json(ex, 200, estadoDraft()); return; }
            JsonObject b = corpo(ex); String acao = b.has("acao") ? b.get("acao").getAsString() : "estado";
            draftErro = null;
            if (Arrays.asList("cubos", "infoCubos", "lista", "criar", "entrar").contains(acao) && draftMesa == null) {
                if ("jogo".equals(fase) && usarPcLocal) throw new IllegalStateException("Termine a partida que está rodando no seu PC antes de entrar num draft.");
                usarPcLocal = false;   // o draft é no servidor do grupo (todo mundo precisa estar no mesmo)
            }
            if (acao.equals("cubos")) { conectar(); json(ex, 200, Arrays.asList(session.getDraftCubes())); return; }
            if (acao.equals("infoCubos")) {   // detalhes de cada cubo (só os que o servidor também tem)
                conectar(); Set<String> doServidor = new HashSet<>(Arrays.asList(session.getDraftCubes()));
                List<Map<String, Object>> l = new ArrayList<>();
                for (Map<String, Object> c : infoCubos()) if (doServidor.contains(String.valueOf(c.get("nome")))) l.add(c);
                json(ex, 200, l); return;
            }
            if (acao.equals("criar")) {
                conectar();
                if (draftMesa != null) { try { session.leaveTable(roomId, draftMesa); } catch (Exception ignored) { } draftMesa = null; draftId = null; }   // draft antigo desta Mesa
                String cubo = b.has("cubo") ? b.get("cubo").getAsString() : "Legendary Cube";
                int lugares = Math.max(2, Math.min(8, b.has("lugares") ? b.get("lugares").getAsInt() : 2)), bots = 0;   // só gente: os bots de draft não jogam a partida final
                TournamentTypeView tipo = null;
                for (TournamentTypeView t : session.getTournamentTypes()) if (t.getName().equals("Booster Draft Elimination (Cube)")) tipo = t;
                if (tipo == null) throw new IllegalStateException("O servidor não tem o draft de cubo.");
                mage.game.tournament.TournamentOptions op = new mage.game.tournament.TournamentOptions(PREFIXO_DRAFT + perfil().get("nome").getAsString(), "", false);
                op.setTournamentType(tipo.getName());
                for (int i = 0; i < lugares; i++) op.getPlayerTypes().add(i < lugares - bots ? PlayerType.HUMAN : PlayerType.COMPUTER_DRAFT_BOT);
                op.setWatchingAllowed(false); op.setPassword("");   // sem senha o XMage quebra a lista de mesas (TableView lê a senha)
                mage.game.draft.DraftOptions lo = new mage.game.draft.DraftOptions();
                lo.setTiming(mage.game.draft.DraftOptions.TimingOption.REGULAR);
                lo.setDraftCubeName(cubo); lo.setNumberBoosters(3); lo.setConstructionTime(20);
                op.setLimitedOptions(lo);
                op.getMatchOptions().setDeckType("Limited"); op.getMatchOptions().setGameType("Two Player Duel"); op.getMatchOptions().setLimited(true);
                op.setNumberRounds(1);
                TableView t = session.createTournamentTable(roomId, op);
                if (t == null) throw new IllegalStateException("O servidor recusou criar o draft.");
                draftMesa = t.getTableId(); draftCubo = cubo; draftDono = true; draftHumanos = lugares - bots;
                if (!session.joinTournamentTable(roomId, draftMesa, meuNome, PlayerType.HUMAN, 1, new DeckCardLists(), "")) throw new IllegalStateException("Não consegui entrar no draft.");
                for (int i = 0; i < bots; i++) session.joinTournamentTable(roomId, draftMesa, "Bot " + (i + 1), PlayerType.COMPUTER_DRAFT_BOT, 5, new DeckCardLists(), "");
                draftFase = "sala"; draftEscolhas = new ArrayList<>(); draftPacote = new ArrayList<>();
                json(ex, 200, estadoDraft()); return;
            }
            if (acao.equals("entrar")) {
                conectar();
                draftMesa = UUID.fromString(b.get("mesa").getAsString()); draftDono = false;
                if (!session.joinTournamentTable(roomId, draftMesa, meuNome, PlayerType.HUMAN, 1, new DeckCardLists(), "")) throw new IllegalStateException("Não consegui entrar no draft (cheio ou já começou).");
                draftFase = "sala"; draftEscolhas = new ArrayList<>(); draftPacote = new ArrayList<>();
                json(ex, 200, estadoDraft()); return;
            }
            if (acao.equals("lista")) {   // drafts esperando gente, e a sala do meu draft (quem já entrou)
                conectar();
                List<Map<String, Object>> l = new ArrayList<>(); Map<String, Object> meu = null;
                for (TableView t : session.getTables(roomId)) {
                    if (!t.isTournament() || t.getTableName() == null || !t.getTableName().startsWith(PREFIXO_DRAFT)) continue;
                    Map<String, Object> m = new LinkedHashMap<>();
                    List<String> nomes = new ArrayList<>(); int livres = 0;
                    for (SeatView sv : t.getSeats()) { if (sv.getPlayerName() == null || sv.getPlayerName().isEmpty()) livres++; else nomes.add(sv.getPlayerName()); }
                    m.put("mesa", t.getTableId().toString()); m.put("nome", t.getTableName().substring(PREFIXO_DRAFT.length())); m.put("jogadores", nomes);
                    m.put("lugares", t.getSeats().size()); m.put("livres", livres); m.put("estado", String.valueOf(t.getTableState()));
                    if (t.getTableId().equals(draftMesa)) meu = m;
                    else if (t.getTableState() == TableState.WAITING || t.getTableState() == TableState.READY_TO_START) l.add(m);
                }
                Map<String, Object> r = new LinkedHashMap<>(); r.put("abertos", l); r.put("meu", meu); r.put("dono", draftDono);
                json(ex, 200, r); return;
            }
            if (acao.equals("pronto")) {   // deck de 60 pronto: o dono cria a partida final, os outros entram nela
                String arq = salvarDeckDraft(b); draftDeckArq = arq;
                if (draftDono && draftHumanos <= 1) {   // draft só com bots: guarda o deck, sem partida final
                    draftFase = ""; draftMesa = null; draftId = null;
                    Map<String, Object> r = new LinkedHashMap<>(); r.put("ok", true); r.put("deck", arq); r.put("sozinho", true);
                    json(ex, 200, r); return;
                }
                if (draftDono) criarPartidaDraft(arq, draftHumanos);
                else {
                    UUID achou = null; String alvo = " #" + draftMesa.toString().substring(0, 6);
                    for (int i = 0; i < 240 && achou == null; i++) {   // espera o dono terminar o deck dele (até 4 min)
                        for (TableView t : session.getTables(roomId)) if (t.getTableName() != null && t.getTableName().startsWith(PREFIXO_PARTIDA_DRAFT) && t.getTableName().endsWith(alvo) && t.getTableState() != TableState.FINISHED) achou = t.getTableId();
                        if (achou == null) Thread.sleep(1000);
                    }
                    if (achou == null) throw new IllegalStateException("O dono do draft ainda não terminou o deck. Tente de novo em instantes.");
                    entrarMesa(achou, arq);
                }
                draftFase = "jogando";
                Map<String, Object> r = new LinkedHashMap<>(); r.put("ok", true); r.put("deck", arq);
                json(ex, 200, r); return;
            }
            if (acao.equals("comecar")) {
                if (draftMesa == null || !session.startTournament(roomId, draftMesa)) throw new IllegalStateException("Não deu para começar: todos os lugares precisam estar ocupados.");
                json(ex, 200, estadoDraft()); return;
            }
            if (acao.equals("escolher")) {
                if (draftId == null) throw new IllegalStateException("O draft ainda não começou.");
                DraftPickView pv = session.sendCardPick(draftId, UUID.fromString(b.get("carta").getAsString()), new HashSet<>());
                lerPickView(pv);
                json(ex, 200, estadoDraft()); return;
            }
            if (acao.equals("sair")) {
                try { if (draftId != null) session.quitDraft(draftId); } catch (Exception ignored) { }
                UUID m = b.has("mesa") ? UUID.fromString(b.get("mesa").getAsString()) : draftMesa;
                try { if (m != null) session.leaveTable(roomId, m); } catch (Exception ignored) { }
                try { if (m != null) session.removeTable(roomId, m); } catch (Exception ignored) { }
                draftMesa = null; draftId = null; draftFase = "";
                json(ex, 200, estadoDraft()); return;
            }
            json(ex, 200, estadoDraft());
        } catch (Throwable t) {
            draftErro = mensagem(t);
            json(ex, 200, Collections.singletonMap("erro", draftErro));
        }
    }

    DatagramSocket socketMundo;
    void rotaMundo(HttpExchange ex) throws IOException {
        try {
            if ("POST".equals(ex.getRequestMethod())) {
                JsonObject b = corpo(ex);
                if (gameId != null) {
                    b.addProperty("mesamundo", 1);
                    b.addProperty("mid", UUID.randomUUID().toString().substring(0, 12));   // a mesma mensagem chega por várias redes: só vale a 1ª
                    b.addProperty("inst", instancia);
                    b.addProperty("jogo", gameId.toString());
                    synchronized (travaPerfil) {
                        b.addProperty("quem", perfil().get("nome").getAsString());
                        b.addProperty("cor", perfil().has("cor") ? perfil().get("cor").getAsString() : "#C0982F");
                    }
                    byte[] d = GSON.toJson(b).getBytes(StandardCharsets.UTF_8);
                    if (socketMundo == null) { socketMundo = new DatagramSocket(); socketMundo.setBroadcast(true); }
                    for (InetAddress a : destinosBroadcast()) {
                        try { socketMundo.send(new DatagramPacket(d, d.length, a, PORTA_DESCOBERTA)); } catch (Exception ignored) { }
                    }
                }
                json(ex, 200, Collections.singletonMap("ok", true));
                return;
            }
            long desde = 0;
            try { desde = Long.parseLong(query(ex.getRequestURI().getRawQuery()).getOrDefault("desde", "0")); } catch (Exception ignored) { }
            List<Map<String, Object>> l = new ArrayList<>();
            long seq;
            synchronized (eventosMundo) { seq = seqMundo; for (Map<String, Object> e : eventosMundo) if ((Long) e.get("seq") > desde) l.add(e); }
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("seq", seq); r.put("eventos", l);
            json(ex, 200, r);
        } catch (Throwable t) {
            json(ex, 200, Collections.singletonMap("erro", mensagem(t)));
        }
    }
    // listar as placas de rede no Windows demora (até segundos): guarda a lista por 1 minuto
    static volatile Set<InetAddress> destinosCache; static volatile long destinosQuando;
    static Set<InetAddress> destinosBroadcast() throws Exception {
        Set<InetAddress> c = destinosCache;
        if (c != null && System.currentTimeMillis() - destinosQuando < 60000) return c;
        destinosCache = c = destinosBroadcastAgora(); destinosQuando = System.currentTimeMillis();
        return c;
    }
    static Set<InetAddress> destinosBroadcastAgora() throws Exception {
        Set<InetAddress> destinos = new LinkedHashSet<>();
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp() || ni.isLoopback()) continue;
            for (InterfaceAddress ia : ni.getInterfaceAddresses()) if (ia.getBroadcast() != null) destinos.add(ia.getBroadcast());
        }
        destinos.add(InetAddress.getByName("255.255.255.255"));
        return destinos;
    }

    void iniciarDescoberta() {
        Thread escuta = new Thread(() -> {
            try (DatagramSocket ds = new DatagramSocket(null)) {
                ds.setReuseAddress(true);
                ds.bind(new InetSocketAddress(PORTA_DESCOBERTA));
                byte[] buf = new byte[65535];
                while (true) {
                    DatagramPacket pk = new DatagramPacket(buf, buf.length);
                    ds.receive(pk);
                    try {
                        JsonObject o = GSON.fromJson(new String(pk.getData(), 0, pk.getLength(), StandardCharsets.UTF_8), JsonObject.class);
                        if (o.has("inst") && instancia.equals(o.get("inst").getAsString())) continue;
                        if (o.has("mesamundo")) {
                            if (gameId == null || !gameId.toString().equals(o.get("jogo").getAsString())) continue;
                            String mid = o.has("mid") ? o.get("mid").getAsString() : null;
                            if (mid != null) synchronized (midsVistos) { if (!midsVistos.add(mid)) continue; if (midsVistos.size() > 800) { java.util.Iterator<String> it = midsVistos.iterator(); it.next(); it.remove(); } }
                            @SuppressWarnings("unchecked") Map<String, Object> e = GSON.fromJson(o, Map.class);
                            synchronized (eventosMundo) {
                                e.put("seq", ++seqMundo);
                                eventosMundo.add(e);
                                while (eventosMundo.size() > 400) eventosMundo.removeFirst();
                            }
                            continue;
                        }
                        if (o.has("mesacartoes")) {
                            String mesa = o.get("mesaId").getAsString();
                            for (com.google.gson.JsonElement e : o.getAsJsonArray("cartoes")) {
                                @SuppressWarnings("unchecked") Map<String, Object> c = GSON.fromJson(e, Map.class);
                                c.put("_t", System.currentTimeMillis()); c.put("_mesa", mesa);
                                synchronized (cartoesRede) { cartoesRede.put(mesa + "|" + c.get("jogador"), c); }
                            }
                            continue;
                        }
                        if (!o.has("mesaxmage")) continue;
                        Map<String, Object> x = new LinkedHashMap<>();
                        x.put("ip", pk.getAddress().getHostAddress());   // o IP de onde veio é o que funciona para conectar
                        x.put("anfitriao", o.get("anfitriao").getAsString());
                        x.put("mesaId", o.get("mesaId").getAsString());
                        x.put("nome", o.get("nome").getAsString());
                        x.put("livres", o.get("livres").getAsInt());
                        x.put("total", o.get("total").getAsInt());
                        x.put("jogadores", GSON.fromJson(o.get("jogadores"), List.class));
                        x.put("_t", System.currentTimeMillis());
                        synchronized (salasRede) { salasRede.put(o.get("mesaId").getAsString(), x); }
                    } catch (Exception ignored) { }
                }
            } catch (Exception e) { System.err.println("Descoberta (escuta) desligada: " + e); }
        }, "descoberta-escuta");
        escuta.setDaemon(true);
        escuta.start();

        Thread anuncia = new Thread(() -> {
            try (DatagramSocket ds = new DatagramSocket()) {
                ds.setBroadcast(true);
                while (true) {
                    try {
                        Thread.sleep(2000);
                        if (tableId == null || session == null || !"sala".equals(fase)) continue;
                        Set<InetAddress> destinos = new LinkedHashSet<>();
                        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                            if (!ni.isUp() || ni.isLoopback()) continue;
                            for (InterfaceAddress ia : ni.getInterfaceAddresses()) if (ia.getBroadcast() != null) destinos.add(ia.getBroadcast());
                        }
                        destinos.add(InetAddress.getByName("255.255.255.255"));
                        JsonObject pc = new JsonObject();
                        pc.addProperty("mesacartoes", 1);
                        pc.addProperty("inst", instancia);
                        pc.addProperty("mesaId", tableId.toString());
                        pc.add("cartoes", GSON.toJsonTree(meusCartoes()));
                        byte[] dc = GSON.toJson(pc).getBytes(StandardCharsets.UTF_8);
                        for (InetAddress d : destinos) {
                            try { ds.send(new DatagramPacket(dc, dc.length, d, PORTA_DESCOBERTA)); } catch (Exception ignored) { }
                        }
                        if (!donoDaMesa || !souAnfitriao()) continue;
                        Optional<TableView> t = session.getTable(roomId, tableId);
                        if (!t.isPresent()) continue;
                        Map<String, Object> m = mesaJson(t.get());
                        JsonObject o = new JsonObject();
                        o.addProperty("mesaxmage", 1);
                        o.addProperty("inst", instancia);
                        o.addProperty("anfitriao", perfil().get("nome").getAsString());
                        o.addProperty("mesaId", tableId.toString());
                        o.addProperty("nome", String.valueOf(m.get("nome")));
                        o.addProperty("livres", (Integer) m.get("livres"));
                        @SuppressWarnings("unchecked") List<Map<String, Object>> lug = (List<Map<String, Object>>) m.get("lugares");
                        o.addProperty("total", lug.size());
                        com.google.gson.JsonArray js = new com.google.gson.JsonArray();
                        for (Map<String, Object> l : lug) if (l.get("nome") != null) js.add(String.valueOf(l.get("nome")));
                        o.add("jogadores", js);
                        byte[] dados = GSON.toJson(o).getBytes(StandardCharsets.UTF_8);
                        for (InetAddress d : destinos) {
                            try { ds.send(new DatagramPacket(dados, dados.length, d, PORTA_DESCOBERTA)); } catch (Exception ignored) { }
                        }
                    } catch (InterruptedException e) { return; } catch (Exception ignored) { }
                }
            } catch (Exception e) { System.err.println("Descoberta (anúncio) desligada: " + e); }
        }, "descoberta-anuncio");
        anuncia.setDaemon(true);
        anuncia.start();

        // o mesmo cartão pelo servidor da Mesa: jogadores em redes diferentes (o broadcast acima só chega na rede local)
        Thread cartoesServidor = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(3000);
                    UUID mesa = tableId;
                    if (mesa == null || session == null || !"sala".equals(fase)) continue;
                    JsonObject c = new JsonObject();
                    c.addProperty("id", idMesa()); c.addProperty("mesa", mesa.toString());
                    c.add("cartoes", GSON.toJsonTree(meusCartoes()));
                    JsonObject r = postAmigos("cartoesMesa", c);
                    if (r == null || !r.has("cartoes")) continue;
                    for (com.google.gson.JsonElement e : r.getAsJsonArray("cartoes")) {
                        @SuppressWarnings("unchecked") Map<String, Object> x = GSON.fromJson(e, Map.class);
                        x.put("_t", System.currentTimeMillis()); x.put("_mesa", mesa.toString());
                        synchronized (cartoesRede) { cartoesRede.put(mesa + "|" + x.get("jogador"), x); }
                    }
                } catch (InterruptedException e) { return; } catch (Throwable ignored) { }
            }
        }, "cartoes-servidor");
        cartoesServidor.setDaemon(true);
        cartoesServidor.start();
    }

    void rotaMesa(HttpExchange ex) throws IOException {
        String acao = ex.getRequestURI().getPath().replaceFirst("^/api/mesa/?", "");
        try {
            JsonObject b = "POST".equals(ex.getRequestMethod()) ? corpo(ex) : new JsonObject();
            switch (acao) {
                case "criar": {
                    opcoesSala = b.has("opcoes") && b.get("opcoes").isJsonObject() ? b.getAsJsonObject("opcoes") : new JsonObject();
                    List<String> bots = new ArrayList<>();
                    if (b.has("bots")) b.getAsJsonArray("bots").forEach(e -> bots.add(e.getAsString()));
                    for (int i = 0; i < bots.size(); i++) bots.set(i, deckDeChefePassado(bots.get(i)));
                    criarMesaAmigos(b.get("deck").getAsString(), b.get("lugares").getAsInt(), bots,
                            b.has("nivel") ? b.get("nivel").getAsInt() : 7, b.has("nome") ? b.get("nome").getAsString() : "");
                    break;
                }
                case "entrar":
                    coresEntrar = b.has("cores") && !b.get("cores").isJsonNull() ? b.get("cores").getAsString() : null;
                    entrarMesa(UUID.fromString(b.get("mesa").getAsString()), b.get("deck").getAsString());
                    break;
                case "times": {   // dono arruma os times na sala de espera (2v2 online)
                    if (tableId == null || !donoDaMesa) throw new IllegalStateException("Só o dono da mesa arruma os times.");
                    List<String> a = new ArrayList<>(), bb = new ArrayList<>();
                    for (com.google.gson.JsonElement e : b.getAsJsonArray("timeA")) a.add(e.getAsString());
                    for (com.google.gson.JsonElement e : b.getAsJsonArray("timeB")) bb.add(e.getAsString());
                    salvarTimes(tableId, a, bb);
                    break;
                }
                case "comecar":
                    if (tableId != null && donoDaMesa && deckDonoPendente != null) sentarDono();
                    if (tableId != null && botPendente2v2 != null) {   // 2v2: o 2º bot entra por último, para a ordem dos turnos alternar
                        long humanosSentados = session.getTable(roomId, tableId).map(t -> t.getSeats().stream()
                                .filter(sv -> sv.getPlayerName() != null && !sv.getPlayerName().isEmpty() && sv.getPlayerType() == PlayerType.HUMAN).count()).orElse(0L);
                        if (humanosSentados < 2) throw new IllegalStateException("Esperando o seu parceiro entrar na mesa.");
                        String bp = botPendente2v2;
                        String m = sentar(tableId, "Bot 2 · " + nomeDeck(bp), tipoDoBot(), nivelBot2v2, carregarDeck(bp));
                        if (m != null) throw recusaBot(bp, m);
                        botPendente2v2 = null;
                    }
                    if (tableId != null && botPendente2v2 == null && modo2v2) {
                        Optional<TableView> tv = session.getTable(roomId, tableId);
                        List<String> sentados = new ArrayList<>(); boolean temBot = false;
                        if (tv.isPresent()) for (SeatView sv : tv.get().getSeats()) {
                            if (sv.getPlayerType() != null && sv.getPlayerType() != PlayerType.HUMAN) temBot = true;
                            if (sv.getPlayerName() != null && !sv.getPlayerName().isEmpty()) sentados.add(sv.getPlayerName());
                        }
                        if (!temBot) {
                            if (sentados.size() < 4) throw new IllegalStateException("Esperando os 4 jogadores entrarem.");
                            List<String>[] ts = timesDaMesa(tableId, sentados);
                            if (ts[0].size() != 2 || ts[1].size() != 2) throw new IllegalStateException("Cada time precisa ter 2 jogadores.");
                            salvarTimes(tableId, ts[0], ts[1]);
                        }
                    }
                    if (tableId == null || !session.startMatch(roomId, tableId)) throw new IllegalStateException("Não deu para começar: todos os lugares precisam estar ocupados.");
                    synchronized (trava) { fase = "iniciando"; }
                    status("Embaralhando...");
                    mudou();
                    break;
                case "sair":
                    sairDaSala();
                    break;
                case "chat": {   // mensagem no chat da sala de espera
                    String txt = b.has("texto") && !b.get("texto").isJsonNull() ? b.get("texto").getAsString().trim() : "";
                    if (txt.length() > 300) txt = txt.substring(0, 300);
                    if (txt.isEmpty()) break;
                    if (salaChatId == null) entrarChatSala();
                    if (salaChatId == null || !session.sendChatMessage(salaChatId, txt)) throw new IllegalStateException("Não consegui mandar a mensagem.");
                    break;
                }
                case "deck":   // trocar de deck na sala de espera
                    trocarDeckNaSala(b.get("deck").getAsString());
                    break;
                case "assistir":
                    assistir(UUID.fromString(b.get("mesa").getAsString()));
                    break;
                case "revanche": {
                    Map<String, Object> u = ultimaCriacao;
                    if (u == null) throw new IllegalStateException("A revanche é com quem criou a sala.");
                    sairDoJogoAtual();
                    synchronized (trava) { fase = "lobby"; resultado = null; }
                    if ("campanha".equals(u.get("tipo"))) {
                        int n = ((Number) u.get("n")).intValue();
                        new Thread(() -> { try { jogarCampanha(n); }
                            catch (Throwable t) { synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    } else if ("deckDia".equals(u.get("tipo"))) {
                        new Thread(() -> { try { jogarDeckDia(); }
                            catch (Throwable t) { synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    } else if ("natal".equals(u.get("tipo"))) {
                        new Thread(() -> { try { enfrentarNatal((String) u.get("deck")); }
                            catch (Throwable t) { synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    } else if ("chefe".equals(u.get("tipo"))) {
                        new Thread(() -> { try { enfrentarChefe((String) u.get("deck")); }
                            catch (Throwable t) { synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    } else if ("bots".equals(u.get("tipo"))) {
                        @SuppressWarnings("unchecked") List<String> ops = (List<String>) u.get("oponentes");
                        new Thread(() -> { try { criarPartida((String) u.get("deck"), ops, ((Number) u.get("nivel")).intValue()); }
                            catch (Throwable t) { synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                    } else {
                        @SuppressWarnings("unchecked") List<String> bots = (List<String>) u.get("bots");
                        criarMesaAmigos((String) u.get("deck"), ((Number) u.get("lugares")).intValue(), bots, ((Number) u.get("nivel")).intValue(), (String) u.get("nome"));
                    }
                    break;
                }
                default:
                    break;
            }
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("ok", true);
            if (tableId != null && session != null) {
                Optional<TableView> t = session.getTable(roomId, tableId);
                if (t.isPresent()) { r.put("mesa", mesaJson(t.get())); r.put("dono", donoDaMesa); r.put("cartoes", cartoesDaMesa()); r.put("eu", meuNome);
                    String nm = t.get().getTableName();
                    r.put("meuDeck", deckAtual);
                    r.put("podeTrocarDeck", "sala".equals(fase) && (donoDaMesa ? deckDonoPendente != null : deckTrocavel(nm)));
                    r.put("donoSentaAoComecar", donoDaMesa && deckDonoPendente != null);
                    boolean soGente = t.get().getSeats().stream().allMatch(sv -> sv.getPlayerType() == null || sv.getPlayerType() == PlayerType.HUMAN);
                    if (nm != null && nm.startsWith(PREFIXO_2V2) && soGente) {
                        List<String> sentados = new ArrayList<>();
                        for (SeatView sv : t.get().getSeats()) if (sv.getPlayerName() != null && !sv.getPlayerName().isEmpty()) sentados.add(sv.getPlayerName());
                        try { List<String>[] ts = timesDaMesa(tableId, sentados); Map<String, Object> tm = new LinkedHashMap<>(); tm.put("timeA", ts[0]); tm.put("timeB", ts[1]); r.put("times", tm); } catch (Exception ignored) { }
                    }
                }
                else if ("sala".equals(fase)) {   // o dono cancelou a mesa
                    tableId = null;
                    synchronized (trava) { fase = "lobby"; }
                    aviso("A mesa foi fechada pelo dono.");
                }
            }
            json(ex, 200, r);
        } catch (Throwable t) {
            t.printStackTrace();
            json(ex, 200, Collections.singletonMap("erro", mensagem(t)));
        }
    }

    // opções extras da sala (Criar sala → Mais opções); valem também para a revanche
    volatile JsonObject opcoesSala = new JsonObject();
    static int opc(JsonObject o, String k, int padrao) { try { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsInt() : padrao; } catch (Exception e) { return padrao; } }
    /** O bot que sabe jogar em dupla é só do Two-Headed Giant novo; nos outros modos, e em servidor sem ele, é o de sempre. Vai na vaga
     *  "monte carlo" do XMage, que só aceita os nomes de bot que já conhece e que a Mesa não usa para mais nada. */
    PlayerType tipoDoBot() { return cabecas2v2 && Arrays.asList(session.getPlayerTypes()).contains(PlayerType.COMPUTER_MONTE_CARLO) ? PlayerType.COMPUTER_MONTE_CARLO : PlayerType.COMPUTER_MAD; }
    MatchOptions opcoesCommander(String nomeMesa, int humanos, int bots) { return opcoesCommander(nomeMesa, humanos, bots, false); }
    MatchOptions opcoesCommander(String nomeMesa, int humanos, int bots, boolean dupla) {
        GameTypeView tipo = null;
        String tav = dupla ? "" : tavernaCriando;
        boolean momir = "momir".equals(tav);
        boolean planar = "planar".equals(tav);   // Caos Planar: Commander normal com o Planechase do próprio XMage
        String nomeTipo = dupla ? (cabecas2v2 ? "Commander Two-Headed Mesa" : salaGigante ? "Commander Gigante Mesa" : "Commander 2v2 Mesa") : momir ? "Momir Basic Free For All" : !tav.isEmpty() && !planar ? "Commander Taverna Mesa" : "Commander Free For All";   // o 2v2 é um tipo próprio (plugin da Mesa no servidor): alterna jogador e bot
        for (GameTypeView g : session.getGameTypes()) if (g.getName().equals(nomeTipo)) tipo = g;
        if (tipo == null && dupla) throw new IllegalStateException(cabecas2v2 ? "O servidor ainda não tem o Two-Headed Giant de teste instalado." : salaGigante ? "O servidor ainda não tem o Inimigo do Meu Inimigo instalado." : "O servidor do grupo ainda não tem o modo 2 contra 2 instalado.");
        if (tipo == null && !tav.isEmpty()) throw new IllegalStateException("O servidor do grupo ainda não tem os modos da Taverna instalados.");
        if (tipo == null) throw new IllegalStateException("Tipo de jogo Commander não encontrado no servidor");
        String deckType = momir ? "Variant Magic - Momir Basic" : Arrays.asList(session.getDeckTypes()).contains("Variant Magic - Commander") ? "Variant Magic - Commander" : "Variant Magic - Freeform Commander";
        MatchOptions op = new MatchOptions(nomeMesa, tipo.getName(), true);
        if (dupla && bots == 0) {   // 2v2 online: 4 pessoas; os times vêm do servidor de amigos ao começar
            for (int i = 0; i < 4; i++) op.getPlayerTypes().add(PlayerType.HUMAN);
        } else if (dupla) {   // 2v2: jogador, bot, jogador, bot. Com alcance 1 cada um só alcança os vizinhos (os bots)
            for (int i = 0; i < 2; i++) { op.getPlayerTypes().add(PlayerType.HUMAN); op.getPlayerTypes().add(tipoDoBot()); }
        } else {
            for (int i = 0; i < humanos; i++) op.getPlayerTypes().add(PlayerType.HUMAN);
            for (int i = 0; i < bots; i++) op.getPlayerTypes().add(PlayerType.COMPUTER_MAD);
        }
        op.setDeckType(deckType);
        op.setLimited(false);
        op.setAttackOption(MultiplayerAttackOption.MULTIPLE);
        op.setRange(dupla && !salaGigante ? RangeOfInfluence.ONE : RangeOfInfluence.ALL);   // Gigante: alcance total (o plugin tira o parceiro dos oponentes)
        op.setWinsNeeded(1);
        if (planar) op.setPlaneChase(true);
        JsonObject o = opcoesSala == null ? new JsonObject() : opcoesSala;
        op.setFreeMulligans(Math.max(0, Math.min(2, opc(o, "mulligans", 0))));
        int vida = dupla ? 60 : momir ? 24 : opc(o, "vida", 40);   // 2v2: cada um começa com 60
        if (vida != 40 && vida > 0) { op.setCustomStartLifeEnabled(true); op.setCustomStartLife(vida); }
        int min = opc(o, "tempo", 0);
        MatchTimeLimit lim = MatchTimeLimit.NONE;
        for (MatchTimeLimit t : MatchTimeLimit.values()) if (t.name().matches("MIN_+" + min)) lim = t;
        op.setMatchTimeLimit(lim);
        op.setSkillLevel(SkillLevel.CASUAL);
        op.setRollbackTurnsAllowed(opc(o, "voltarTurnos", 1) == 1);
        op.setSpectatorsAllowed(true);   // assistir é sempre permitido
        op.setQuitRatio(100);
        op.setMinimumRating(0);
        return op;
    }

    // O servidor explica por que recusou um deck numa mensagem separada (SHOW_USERMESSAGE), que pode chegar logo depois.
    volatile String ultimaMsgServidor = null; volatile long ultimaMsgQuando = 0;
    String motivoRecusa(long desde) {
        for (int i = 0; i < 25 && ultimaMsgQuando < desde; i++) { try { Thread.sleep(100); } catch (InterruptedException e) { break; } }
        if (ultimaMsgQuando < desde || ultimaMsgServidor == null) return "";
        String t = ultimaMsgServidor.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]+>", "").trim();
        return "\n\nO servidor disse:\n" + t;
    }

    // Quando o servidor falha ao abrir o deck (carta que ele não carrega, falta de memória...), a explicação não vem na
    // mensagem de cima: vem como erro da chamada (showError), antes de o joinTable voltar.
    volatile boolean sentando = false;
    volatile String erroAoSentar = null;
    static final String SEM_MOTIVO = "\n\nO servidor não explicou o motivo. Costuma ser passageiro: espere um pouco e tente de novo, ou escolha outro deck.";
    static final java.util.regex.Pattern CARTA_NAO_ACHADA = java.util.regex.Pattern.compile("Card not found - (.+) - (\\S+) - (\\S+) in deck");

    /** Senta alguém na mesa. Devolve null se sentou, ou o motivo para mostrar. Falha do servidor (não do deck): tenta mais uma vez. */
    String sentar(UUID mesa, String nome, PlayerType tipo, int nivel, DeckCardLists deck) {
        for (int tentativa = 1; ; tentativa++) {
            long antes = System.currentTimeMillis();
            erroAoSentar = null; sentando = true;
            boolean ok;
            try { ok = session.joinTable(roomId, mesa, nome, tipo, nivel, deck, ""); } finally { sentando = false; }
            if (ok) return null;
            String motivo;
            boolean doDeck = false;   // o problema é do deck: tentar de novo não adianta
            if (erroAoSentar != null) {
                java.util.regex.Matcher m = CARTA_NAO_ACHADA.matcher(erroAoSentar);
                if (m.find()) {
                    List<mage.cards.repository.CardInfo> ci = mage.cards.repository.CardRepository.instance.findCards(m.group(1));
                    boolean verso = !ci.isEmpty() && ci.stream().allMatch(mage.cards.repository.CardInfo::isNightCard);
                    doDeck = verso || ci.isEmpty();
                    motivo = verso ? "\n\nA carta " + m.group(1) + " é o verso de outra carta e não pode ir na lista do deck. Tire ela no editor de decks."
                            : "\n\nO servidor não conseguiu carregar a carta " + m.group(1) + " (" + m.group(2) + " " + m.group(3) + "). Tente de novo; se continuar, troque a edição dela no editor de decks.";
                } else motivo = SEM_MOTIVO;
            } else {
                motivo = session.isConnected() ? motivoRecusa(antes) : "";
                doDeck = !motivo.isEmpty();
                if (motivo.isEmpty()) motivo = SEM_MOTIVO;
            }
            if (!session.isConnected()) return "\n\nA conexão com o servidor caiu. Tente de novo.";
            if (doDeck) return motivo;
            System.out.println("Não sentou " + nome + " (tentativa " + tentativa + "): " + (erroAoSentar == null ? "sem explicação" : erroAoSentar));
            // a resposta pode ter se perdido com o jogador já sentado: aí não senta de novo (o bot ocuparia outro lugar)
            Optional<TableView> tv = session.getTable(roomId, mesa);
            if (!tv.isPresent()) return "\n\nA mesa não existe mais no servidor.";   // some com a mesa e o servidor só responde "não", sem motivo
            if (tv.get().getSeats().stream().anyMatch(sv -> nome.equals(sv.getPlayerName()))) return null;
            if (tentativa == 2) return motivo;
            try { Thread.sleep(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return motivo; }
        }
    }
    /** O servidor ou a conexão falhou; o deck não tem culpa e vale tentar de novo. */
    static class FalhaServidor extends IllegalStateException { FalhaServidor(String m) { super(m); } }
    /** "Recusado" só quando o problema é mesmo do deck; falha do servidor tem outro título. */
    static IllegalStateException recusa(String recusado, String falhou, String motivo) {
        boolean doDeck = motivo.contains("O servidor disse:") || motivo.contains("é o verso de outra carta") || motivo.contains(CMD_ERRADO) || motivo.contains(SEM_CMD);
        return doDeck ? new IllegalStateException(recusado + motivo) : new FalhaServidor(falhou + motivo);
    }
    static final String CMD_ERRADO = "\n\nO jogo não reconheceu o comandante deste deck:\n", SEM_CMD = "\n\nEste deck está sem comandante.\n\n";
    /** O que há de errado com o comandante deste deck e como arrumar; vazio se está tudo certo. Com isto o servidor sempre recusa. */
    String problemaComandante(String deck) {
        try {
            List<Object[]> cartas = lerCartas(arquivoDeck(deck));
            String errado = cmdDesconhecido(cartas);
            if (!errado.isEmpty()) return CMD_ERRADO + errado + "\n\nO nome está escrito errado ou essa carta ainda não existe no XMage.\n\n"
                    + "Para arrumar: em Decks, abra este deck e clique em Editar deck. Tire essa linha, deixe o comandante certo na lista e marque ele com a ★.";
            if (cartas.stream().noneMatch(c -> (Boolean) c[4])) return SEM_CMD + "Para arrumar: em Decks, abra este deck e clique em Editar deck. Marque o comandante com a ★.";
        } catch (Exception ignored) { }   // na dúvida não acusa: o servidor decide
        return "";
    }
    /**
     * O servidor só diz "Sideboard must contain only the commander(s)", que não ajuda ninguém: troca pela explicação
     * daqui. Os outros problemas que ele apontou continuam embaixo.
     */
    String explicarComandante(String deck, String motivo) {
        if (!motivo.contains("Sideboard must contain")) return motivo;
        String txt = problemaComandante(deck);
        if (txt.isEmpty()) return motivo;
        StringBuilder resto = new StringBuilder();
        for (String l : motivo.split("\n")) {
            if (l.trim().isEmpty() || l.contains("Sideboard must contain") || l.contains("O servidor disse:") || l.contains("have an invalid deck")
                    || l.contains("Select a deck that is appropriate") || l.trim().equals("Join Table")) continue;
            resto.append('\n').append(l.trim());
        }
        return txt + (resto.length() > 0 ? "\n\nO servidor disse:" + resto : "");
    }
    IllegalStateException recusaBot(String deck, String motivo) {
        motivo = explicarComandante(deck, motivo);
        String nome = nomeDeckInteiro(deck);
        return recusa("Deck do bot recusado: " + nome, "Não consegui colocar o bot na mesa: " + nome, motivo);
    }
    IllegalStateException recusaMeu(String deck, String motivo) { return recusa("Seu deck foi recusado: " + nomeDeckInteiro(deck), "Não consegui sentar você na mesa.", explicarComandante(deck, motivo)); }

    /** A criação falhou no meio: tira a mesa do servidor, senão ela fica vazia na lista de salas de todo mundo. */
    void desfazerMesa() {
        try { if (session != null && tableId != null) session.removeTable(roomId, tableId); } catch (Exception ignored) { }
        tableId = null; donoDaMesa = false; deckDonoPendente = null; botPendente2v2 = null;
    }

    /** Cria a sala. Se o servidor falhar no meio (mesa que sumiu, conexão que caiu...), refaz a sala do zero uma vez antes de mostrar o erro. */
    void criarMesaAmigos(String meuDeck, int lugares, List<String> decksBots, int skill, String nomeMesa) throws Exception {
        try { criarMesaUmaVez(meuDeck, lugares, decksBots, skill, nomeMesa); }
        catch (FalhaServidor e) {
            System.out.println("Sala não criada, tentando de novo: " + e.getMessage().replaceAll("\\s+", " "));
            Thread.sleep(1000);
            criarMesaUmaVez(meuDeck, lugares, decksBots, skill, nomeMesa);
        }
    }
    private void criarMesaUmaVez(String meuDeck, int lugares, List<String> decksBots, int skill, String nomeMesa) throws Exception {
        usarPcLocal = false;   // sala com amigos: sempre no servidor do grupo
        sairDoJogoAtual();
        sairDaSala();
        conectar();
        String modoSala = opcoesSala != null && opcoesSala.has("modo") ? opcoesSala.get("modo").getAsString() : "";
        boolean gigante = modoSala.startsWith("gigante");   // 2v2 Gigante (estilo Two-Headed Giant): plugin próprio
        boolean online2v2 = "2v2online".equals(modoSala) || "giganteonline".equals(modoSala);
        boolean dupla = "2v2".equals(modoSala) || online2v2 || gigante;
        salaGigante = gigante;
        boolean cabecas = gigante && opc(opcoesSala == null ? new JsonObject() : opcoesSala, "cabecas", 0) == 1;
        if (online2v2) decksBots = new ArrayList<>();   // 2 contra 2 online: só gente
        else if (dupla && decksBots.size() != 2) throw new IllegalStateException("O 2 contra 2 (beta) precisa de 2 bots.");
        if (dupla) lugares = 4;
        int bots = decksBots.size();
        int humanos = Math.max(2, Math.min(6, lugares)) - bots;
        if (humanos < 1) throw new IllegalStateException("Precisa sobrar pelo menos o seu lugar.");
        DeckCardLists meu = carregarDeck(meuDeck);
        String nome = nomeMesa.trim().isEmpty() ? "Mesa de " + perfil().get("nome").getAsString() : nomeMesa.trim();
        if (dupla) nome = (cabecas ? PREFIXO_CABECAS : PREFIXO_2V2 + (gigante ? "Gigante · " : "")) + nome;
        String tav = !dupla && modoSala.startsWith("taverna:") ? modoSala.substring(8) : "";
        if (!NOMES_TAVERNA.containsKey(tav)) tav = "";
        if (!tav.isEmpty()) nome = PREFIXO_TAVERNA + NOMES_TAVERNA.get(tav) + " · " + nome;
        if ("evolucao".equals(tav) || "selecao".equals(tav)) {
            List<String> ev = decksEvolucao();
            if (!meuDeck.startsWith("@evolucao/")) meuDeck = ev.get(0);
            ev.remove(meuDeck);
            meu = carregarDeck(meuDeck);
            List<String> nb = new ArrayList<>();
            for (int i = 0; i < decksBots.size(); i++) nb.add(ev.get(i % ev.size()));
            decksBots = nb;
        }
        if ("bolsa".equals(tav)) meu.setName("bolsa:" + coresBolsa(meu, opcoesSala != null && opcoesSala.has("cores") ? opcoesSala.get("cores").getAsString() : null));
        String vilaoOp = opcoesSala != null && opcoesSala.has("vilao") ? opcoesSala.get("vilao").getAsString() : "eu";
        if ("arqui".equals(tav) && "eu".equals(vilaoOp)) meu.setName("vilao");
        if ("momir".equals(tav)) { meu = deckMomir(); List<String> nb = new ArrayList<>(); for (String b : decksBots) nb.add(b); decksBots = nb; }
        tavernaCriando = tav;
        modo2v2 = dupla; gigante2v2 = gigante; cabecas2v2 = cabecas; vitoriaTime = false; timesJogo = null;
        TableView t;
        try { t = session.createTable(roomId, opcoesCommander(nome, humanos, bots, dupla)); } finally { tavernaCriando = ""; }
        if (t == null) throw new IllegalStateException("O servidor recusou criar a mesa");
        tableId = t.getTableId();
        donoDaMesa = true;
        // mesa com deck normal: o dono escolhe o deck na sala e só senta ao começar. No XMage o dono sair da mesa
        // apaga a mesa, então ele não pode trocar de deck saindo e entrando de novo como os outros. O lugar dele fica
        // reservado (mesaJson). 2v2 e Taverna com deck especial: senta já, como antes.
        deckDonoPendente = !dupla && (tav.isEmpty() || TAVERNA_DECK_NORMAL.contains(tav)) ? meuDeck : null;
        if (deckDonoPendente != null) {   // ele só senta ao começar: avisa já, e não com todo mundo esperando
            String problema = problemaComandante(meuDeck);
            if (!problema.isEmpty()) { deckDonoPendente = null; desfazerMesa(); throw recusaMeu(meuDeck, problema); }
        } else {
            String m = sentar(tableId, meuNome, PlayerType.HUMAN, 1, meu);
            if (m != null) { desfazerMesa(); throw recusaMeu(meuDeck, m); }
        }
        botPendente2v2 = dupla && bots == 2 ? decksBots.get(1) : null; nivelBot2v2 = skill;
        for (int i = 0; i < (dupla && bots == 2 ? 1 : bots); i++) {
            DeckCardLists dBot = "momir".equals(tav) ? deckMomir() : carregarDeck(decksBots.get(i));
            if ("arqui".equals(tav) && "bot".equals(vilaoOp) && i == 0) dBot.setName("vilao");
            String m = sentar(tableId, "Bot " + (i + 1) + " · " + nomeDeck(decksBots.get(i)), tipoDoBot(), skill, dBot);
            if (m != null) { desfazerMesa(); throw recusaBot(decksBots.get(i), m); }
        }
        deckAtual = meuDeck;
        oponentesAtuais = new ArrayList<>(decksBots);
        ultimaCriacao = new LinkedHashMap<>();
        ultimaCriacao.put("tipo", "sala"); ultimaCriacao.put("deck", meuDeck); ultimaCriacao.put("lugares", lugares);
        ultimaCriacao.put("bots", new ArrayList<>(decksBots)); ultimaCriacao.put("nivel", skill); ultimaCriacao.put("nome", nomeMesa);
        synchronized (trava) { fase = "sala"; erro = null; jogo = null; prompt = null; resultado = null; log.clear(); avisos.clear(); }
        entrarChatSala();
        status("Esperando os amigos entrarem...");
        mudou();
    }

    void entrarMesa(UUID mesa, String meuDeck) throws Exception {
        usarPcLocal = false;
        sairDoJogoAtual();
        sairDaSala();
        conectar();
        DeckCardLists meu = carregarDeck(meuDeck);
        tableId = mesa;
        donoDaMesa = false;
        try { String nmM = session.getTable(roomId, mesa).map(TableView::getTableName).orElse(""); if (nmM != null && nmM.startsWith(PREFIXO_TAVERNA + "Momir")) meu = deckMomir();
            if (nmM != null && nmM.startsWith(PREFIXO_TAVERNA + "Bolsa")) meu.setName("bolsa:" + coresBolsa(meu, coresEntrar));
            if (nmM != null && (nmM.startsWith(PREFIXO_TAVERNA + "Teoria") || nmM.startsWith(PREFIXO_TAVERNA + "Seleção")) && !meuDeck.startsWith("@evolucao/")) {   // sorteio: uma tribo que ninguém da mesa está usando
                Set<String> sentados = new HashSet<>();
                try { for (mage.view.SeatView sv : session.getTable(roomId, mesa).get().getSeats()) if (sv.getPlayerName() != null) sentados.add(sv.getPlayerName().toLowerCase()); } catch (Exception ignored) { }
                List<String> ev = decksEvolucao(); meuDeck = ev.get(0);
                for (String d : ev) { String t = nomeDeck(d).toLowerCase(); if (sentados.stream().noneMatch(n -> n.endsWith("· " + t))) { meuDeck = d; break; } }
                meu = carregarDeck(meuDeck);
            } } catch (Exception ignored) { }
        try { String nmT = session.getTable(roomId, mesa).map(TableView::getTableName).orElse(""); modo2v2 = nmT != null && nmT.startsWith(PREFIXO_2V2); gigante2v2 = modo2v2 && nmT.startsWith(PREFIXO_2V2 + "Gigante"); cabecas2v2 = modo2v2 && nmT.startsWith(PREFIXO_CABECAS); } catch (Exception e) { modo2v2 = false; gigante2v2 = false; cabecas2v2 = false; }
        vitoriaTime = false; timesJogo = null;
        try {
            Optional<TableView> tvE = session.getTable(roomId, mesa);
            if (tvE.isPresent() && ((Number) mesaJson(tvE.get()).get("livres")).intValue() == 0)
                throw new IllegalStateException("A mesa está cheia: o último lugar é do dono, que senta quando começar a partida.");
        } catch (IllegalStateException e) { tableId = null; throw e; } catch (Exception ignored) { }
        String motivo = sentar(mesa, meuNome, PlayerType.HUMAN, 1, meu);
        if (motivo != null) {
            tableId = null;
            throw recusa("Seu deck foi recusado ao entrar na mesa.", "Não consegui entrar na mesa.", explicarComandante(meuDeck, motivo));
        }
        deckAtual = meuDeck;
        oponentesAtuais = new ArrayList<>();
        ultimaCriacao = null;   // entrou na sala de outra pessoa: a revanche é com o dono
        synchronized (trava) { fase = "sala"; erro = null; jogo = null; prompt = null; resultado = null; log.clear(); avisos.clear(); }
        entrarChatSala();
        status("Você entrou na mesa. Esperando o dono começar...");
        mudou();
    }

    void sairDaSala() {
        if (!"sala".equals(fase) || tableId == null || session == null) return;
        UUID t = tableId;
        try {
            if (donoDaMesa) session.removeTable(roomId, t); else session.leaveTable(roomId, t);
        } catch (Exception ignored) { }
        tableId = null;
        donoDaMesa = false;
        deckDonoPendente = null;
        sairChatSala();
        synchronized (trava) { fase = "lobby"; }
        mudou();
    }

    // =====================================================================
    // Nova partida
    void novo(HttpExchange ex) throws IOException {
        JsonObject b = corpo(ex);
        String meu = b.get("deck").getAsString();
        List<String> ops = new ArrayList<>();
        b.getAsJsonArray("oponentes").forEach(e -> ops.add(e.getAsString()));
        int skill = b.has("nivel") ? b.get("nivel").getAsInt() : 7;
        json(ex, 200, Collections.singletonMap("ok", true));
        new Thread(() -> {
            try {
                for (int i = 0; i < ops.size(); i++) ops.set(i, deckDeChefePassado(ops.get(i)));
                criarPartida(meu, ops, skill);
            } catch (Throwable t) {
                t.printStackTrace();
                synchronized (trava) {
                    fase = "lobby";
                    erro = mensagem(t);
                }
                mudou();
            }
        }).start();
    }

    void criarPartida(String meuDeck, List<String> oponentes, int skill) throws Exception { criarPartida(meuDeck, oponentes, skill, false); }
    /** noPc: a partida tem que rodar no XMage deste PC (campanha: o plugin dos chefes está aqui). O resultado continua indo para o Zera. */
    void criarPartida(String meuDeck, List<String> oponentes, int skill, boolean noPc) throws Exception {
        // bots e chefe: no próprio PC (cada um roda o seu bot e o Zera não fica sobrecarregado com várias partidas
        // ao mesmo tempo). Sem o XMage local, ou com "botsNoServidor": true no config.json, vão para o Zera.
        boolean noServidor = !noPc && config().has("botsNoServidor") && config().get("botsNoServidor").getAsBoolean();
        if (SITE) noPc = false;   // no site não há XMage local: o da Oracle já tem o plugin dos chefes
        usarPcLocal = noPc || (temXmageLocal() && !noServidor);
        if (!usarPcLocal && !portaAberta(enderecoZera(), PORTA_XMAGE)) {
            if (!temXmageLocal()) throw new IllegalStateException("Não consegui alcançar o servidor da Mesa e este PC não tem o XMage da Mesa.");
            usarPcLocal = true; aviso("O servidor do grupo não respondeu: esta partida contra bots vai rodar no seu PC.");
        }
        synchronized (trava) {
            fase = "conectando";
            erro = null;
            jogo = null;
            prompt = null;
            resultado = null;
            log.clear();
            avisos.clear();
        }
        mudou();
        sairDoJogoAtual();
        // mudou o nome no perfil: reconecta com o nome novo
        if (session != null && session.isConnected() && !meuNome.startsWith(nomeServidor())) {
            try { session.connectStop(false, false); } catch (Exception ignored) { }
            session = null;
        }
        conectar();
        deckAtual = meuDeck;
        oponentesAtuais = new ArrayList<>(oponentes);
        // só continua "chefe da semana" se o oponente é o deck dele; a campanha (@chefe/krenko.dck...) não herda o nome
        if (!(oponentes.size() == 1 && chefeCiclo != null && oponentes.get(0).equals("@chefe/chefe-" + chefeCiclo + ".dck"))) { chefeCiclo = null; chefeNome = null; }
        if (!(oponentes.size() == 1 && oponentes.get(0).equals("@chefe/" + DECK_NATAL))) natalAtivo = false;
        deckDiaCiclo = null;   // jogarDeckDia marca de novo depois de criar
        campanhaBatalha = 0;   // jogarCampanha marca de novo depois de criar
        naJornada = false;
        modo2v2 = false; vitoriaTime = false; timesJogo = null;
        ultimaCriacao = new LinkedHashMap<>();
        ultimaCriacao.put("tipo", "bots"); ultimaCriacao.put("deck", meuDeck); ultimaCriacao.put("oponentes", new ArrayList<>(oponentes)); ultimaCriacao.put("nivel", skill);
        synchronized (trava) { fase = "iniciando"; }
        status("Carregando os decks...");

        GameTypeView tipo = null;
        for (GameTypeView g : session.getGameTypes()) {
            if (g.getName().equals("Commander Free For All") && tipo == null) tipo = g;
            if (g.getName().equals("Commander Chefe Mesa")) tipo = g;   // igual ao Free For All, mais as regras dos chefes da campanha (plugin da Mesa)
        }
        if (tipo == null) throw new IllegalStateException("Tipo de jogo Commander não encontrado no servidor");
        String deckType = "Variant Magic - Commander";
        if (!Arrays.asList(session.getDeckTypes()).contains(deckType)) {
            deckType = "Variant Magic - Freeform Commander";
        }

        DeckCardLists meu = carregarDeck(meuDeck);
        List<DeckCardLists> decks = new ArrayList<>();
        for (String o : oponentes) decks.add(carregarDeck(o));

        MatchOptions op = new MatchOptions("Mesa", tipo.getName(), true);
        op.getPlayerTypes().add(PlayerType.HUMAN);
        for (int i = 0; i < decks.size(); i++) op.getPlayerTypes().add(PlayerType.COMPUTER_MAD);
        op.setDeckType(deckType);
        op.setLimited(false);
        op.setAttackOption(MultiplayerAttackOption.MULTIPLE);
        op.setRange(RangeOfInfluence.ALL);
        op.setWinsNeeded(1);
        op.setMatchTimeLimit(MatchTimeLimit.NONE);
        op.setFreeMulligans(trocasGratis);
        op.setSkillLevel(SkillLevel.CASUAL);
        op.setRollbackTurnsAllowed(true);
        op.setSpectatorsAllowed(true);   // amigos podem assistir também às partidas contra bots e o chefe
        op.setQuitRatio(100);       // mesa local: aceita qualquer taxa de desistência (sair no meio conta como desistência)
        op.setMinimumRating(0);

        status("Criando a mesa...");
        TableView t = session.createTable(roomId, op);
        if (t == null) throw new IllegalStateException("O servidor recusou criar a mesa");
        tableId = t.getTableId();
        String motivo = sentar(tableId, meuNome, PlayerType.HUMAN, 1, meu);
        if (motivo != null) { desfazerMesa(); throw recusaMeu(meuDeck, motivo); }
        for (int i = 0; i < decks.size(); i++) {
            String nome = nomeDeck(oponentes.get(i));
            boolean daCampanha = oponentes.get(i).startsWith("@chefe/") && chefeCiclo == null && !natalAtivo;   // campanha: o nome do deck do bot, sem "IA n"
            String nomeBot = natalAtivo && i == 0 ? "Chefe · Papai Noel" : chefeCiclo != null && i == 0 ? "Chefe · " + chefeNome : daCampanha ? oponentes.get(i).substring(7).replace(".dck", "") : "IA " + (i + 1) + " · " + nome;
            motivo = sentar(tableId, nomeBot, PlayerType.COMPUTER_MAD, skill, decks.get(i));
            if (motivo != null) { desfazerMesa(); throw recusaBot(oponentes.get(i), motivo); }
        }
        status("Embaralhando...");
        if (!session.startMatch(roomId, tableId)) throw new IllegalStateException("Não consegui iniciar a partida");
    }

    // ---------- A Jornada (em teste: só existe com -Dmesa.jornada=true) ----------
    static final boolean JORNADA = Boolean.getBoolean("mesa.jornada");
    volatile boolean naJornada = false;
    volatile int lutaJornada = 0;   // conta as lutas: a tela sabe se o jogo que chegou já é o da luta nova
    static Map<String, Object> cartaJornada(mage.cards.repository.CardInfo c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("k", Jornada.chave(c)); m.put("set", c.getSetCode()); m.put("num", c.getCardNumber()); m.put("nome", c.getName()); m.put("mv", c.getManaValue());
        m.put("p", c.getPower()); m.put("r", c.getToughness());
        m.put("tipos", c.getSubTypes().stream().map(String::valueOf).collect(java.util.stream.Collectors.toList()));
        m.put("regras", c.getRules().stream().map(r -> r.replace("{this}", c.getName())).collect(java.util.stream.Collectors.toList()));
        return m;
    }
    static List<Map<String, Object>> cartasJornada(List<mage.cards.repository.CardInfo> l) { List<Map<String, Object>> r = new ArrayList<>(); for (mage.cards.repository.CardInfo c : l) r.add(cartaJornada(c)); return r; }
    /** {acao: comecos | bando | evoluir | lutar}; a semente faz o mesmo sorteio sair igual para todos */
    void rotaJornada(HttpExchange ex) throws IOException {
        try {
            JsonObject b = corpo(ex); String acao = b.get("acao").getAsString(); Random r = new Random(b.has("semente") ? b.get("semente").getAsLong() : System.nanoTime());
            r.nextInt(); Map<String, Object> m = new LinkedHashMap<>();
            if (acao.equals("comecos")) {
                List<Object> l = new ArrayList<>();
                for (Jornada.Time x : Jornada.comecos(r)) { Map<String, Object> q = new LinkedHashMap<>(); q.put("tribo", x.tribo); q.put("cartas", cartasJornada(x.cartas)); l.add(q); }
                m.put("times", l);
            } else if (acao.equals("bando")) {
                Jornada.Bando x = Jornada.bando(b.get("n").getAsInt(), r, b.has("evitar") ? b.get("evitar").getAsString() : "");
                m.put("nome", x.nome); m.put("vida", x.vida); m.put("mesa", cartasJornada(x.mesa)); m.put("fila", cartasJornada(x.fila));
            } else if (acao.equals("evoluir")) {
                String[] k = b.get("k").getAsString().split(":", 2); mage.cards.repository.CardInfo de = mage.cards.repository.CardRepository.instance.findCard(k[0], k[1]);
                m.put("opcoes", de == null ? new ArrayList<>() : cartasJornada(Jornada.evoluir(de, r)));
            } else if (acao.equals("lutar")) {
                synchronized (trava) { fase = "conectando"; erro = null; } mudou();
                new Thread(() -> { try { criarJornada(b); } catch (Throwable t) { t.printStackTrace(); synchronized (trava) { fase = "lobby"; erro = mensagem(t); } mudou(); } }).start();
                m.put("ok", true);
            } else throw new IllegalArgumentException("ação desconhecida: " + acao);
            json(ex, 200, m);
        } catch (Throwable t) { t.printStackTrace(); json(ex, 200, Collections.singletonMap("erro", mensagem(t))); }
    }
    static DeckCardLists deckJornada(JsonObject b, String... listas) {
        List<mage.cards.decks.DeckCardInfo> l = new ArrayList<>();
        for (String n : listas) if (b.has(n)) for (JsonElement e : b.getAsJsonArray(n)) { JsonObject c = e.getAsJsonObject(); l.add(new mage.cards.decks.DeckCardInfo(c.get("nome").getAsString(), c.get("num").getAsString(), c.get("set").getAsString())); }
        DeckCardLists d = new DeckCardLists(); d.setCards(l); return d;
    }
    static String chavesJornada(JsonObject b, String lista) { StringJoiner j = new StringJoiner(","); if (b.has(lista)) for (JsonElement e : b.getAsJsonArray(lista)) { JsonObject c = e.getAsJsonObject(); j.add(c.get("set").getAsString() + ":" + c.get("num").getAsString()); } return j.toString(); }
    /** {vida, vidaInimigo, nome, time:[{set,num,nome,xp,caiu}], mesa:[...], fila:[...], joias:["rubi"...]}: a luta inteira vai descrita no nome da mesa (ver MesaJornadaJogo) */
    void criarJornada(JsonObject b) throws Exception {
        usarPcLocal = true;
        synchronized (trava) { jogo = null; prompt = null; resultado = null; log.clear(); avisos.clear(); } mudou();
        naJornada = true; sairDoJogoAtual(); conectar();
        synchronized (trava) { jogo = null; prompt = null; resultado = null; log.clear(); lutaJornada++; } mudou();
        chefeCiclo = null; chefeNome = null; natalAtivo = false; deckDiaCiclo = null; campanhaBatalha = 0; modo2v2 = false; vitoriaTime = false; timesJogo = null;
        String nome = b.get("nome").getAsString(); deckAtual = "A Jornada"; oponentesAtuais = new ArrayList<>(Collections.singletonList(nome));
        ultimaCriacao = new LinkedHashMap<>(); ultimaCriacao.put("tipo", "jornada");
        synchronized (trava) { fase = "iniciando"; }
        GameTypeView tipo = null; for (GameTypeView g : session.getGameTypes()) if (g.getName().equals("Commander Chefe Mesa")) tipo = g;
        if (tipo == null) throw new IllegalStateException("O XMage deste PC não tem as regras da Mesa");
        StringJoiner time = new StringJoiner(","); for (JsonElement e : b.getAsJsonArray("time")) { JsonObject c = e.getAsJsonObject(); time.add(c.get("set").getAsString() + ":" + c.get("num").getAsString() + "/" + c.get("xp").getAsInt() + "/" + (c.has("caiu") && c.get("caiu").getAsBoolean() ? 1 : 0)); }
        StringJoiner joias = new StringJoiner(","); if (b.has("joias")) for (JsonElement e : b.getAsJsonArray("joias")) joias.add(e.getAsString());
        MatchOptions op = new MatchOptions("Jornada|v=" + b.get("vida").getAsInt() + "|i=" + b.get("vidaInimigo").getAsInt() + "|t=" + time + "|e=" + chavesJornada(b, "mesa") + "|f=" + chavesJornada(b, "fila") + "|j=" + joias, tipo.getName(), true);
        op.getPlayerTypes().add(PlayerType.HUMAN); op.getPlayerTypes().add(PlayerType.COMPUTER_MAD);
        op.setDeckType("Constructed - Freeform Unlimited"); op.setLimited(false); op.setAttackOption(MultiplayerAttackOption.MULTIPLE); op.setRange(RangeOfInfluence.ALL);
        op.setWinsNeeded(1); op.setMatchTimeLimit(MatchTimeLimit.NONE); op.setSkillLevel(SkillLevel.CASUAL); op.setRollbackTurnsAllowed(false); op.setSpectatorsAllowed(false); op.setQuitRatio(100); op.setMinimumRating(0);
        TableView t = session.createTable(roomId, op); if (t == null) throw new IllegalStateException("O servidor recusou criar a mesa");
        tableId = t.getTableId();
        String m = sentar(tableId, meuNome, PlayerType.HUMAN, 1, deckJornada(b, "time")); if (m == null) m = sentar(tableId, nome, PlayerType.COMPUTER_MAD, 2, deckJornada(b, "mesa", "fila"));
        if (m != null) { desfazerMesa(); throw new IllegalStateException(m); }
        if (!session.startMatch(roomId, tableId)) throw new IllegalStateException("Não consegui iniciar a luta");
    }

    /** Nome inteiro do deck, para mensagens (o nomeDeck é a versão curta, que cabe no lugar do bot na mesa). */
    static String nomeDeckInteiro(String arquivo) {
        return arquivo.startsWith("@evolucao/") ? nomeDeck(arquivo) : nomeDoArquivo(arquivo.replaceFirst("^@chefe/", ""));
    }
    static String nomeDeck(String arquivo) {
        if (arquivo.startsWith("@evolucao/evo-")) { String t = arquivo.substring(14).replace(".dck", ""); return t.isEmpty() ? "Evolução" : Character.toUpperCase(t.charAt(0)) + t.substring(1); }
        String n = arquivo.replaceAll("\\.(dck|txt)$", "").replaceFirst("^@chefe/", "").replaceFirst("^chefes/", "");
        int a = n.indexOf('('), b = n.indexOf(')');
        if (a >= 0 && b > a) return n.substring(a + 1, b);
        return n.length() > 18 ? n.substring(0, 18).trim() : n;
    }

    /**
     * Prepara o texto do deck para o XMage: comandante sempre em "SB: ", cartas de fora do deck saem.
     * A Mesa grava "Sideboard" + comandante nos .txt (Colar lista e editor); outros sites usam "Sideboard" para as
     * cartas de fora. É o comandante quando não há outro marcado e são só 1 ou 2 cartas (dupla de parceiros).
     */
    static String deckParaXMage(String txt) {
        StringBuilder limpo = new StringBuilder(), side = new StringBuilder();
        String secao = "deck";
        boolean temCmd = false;
        int qtdSide = 0, nCmd = 0;
        for (String bruta : txt.split("\r?\n")) {
            String linha = bruta.trim();
            if (linha.startsWith("NAME:") || linha.startsWith(PREFIXO_SIDE)) continue;   // sideboard da Mesa não entra na partida
            String cab = linha.replaceAll("^/+\\s*", "").replaceAll("\\s*:?\\s*(\\(\\d+\\))?$", "").toLowerCase();
            if (cab.equals("sideboard")) { secao = "side"; continue; }
            if (cab.matches("maybeboard|maybe|considering|tokens?")) { secao = "fora"; continue; }
            if (cab.matches("commanders?|comandantes?")) { secao = "cmd"; continue; }
            if (cab.matches("deck|main|mainboard|companion")) { secao = "deck"; continue; }
            boolean carta = !linha.isEmpty() && !linha.startsWith("#") && !linha.startsWith("//");
            if (linha.startsWith("SB:")) { temCmd = true; limpo.append(linha).append('\n'); }
            else if (secao.equals("deck")) limpo.append(linha).append('\n');
            else if (secao.equals("cmd")) {
                if (carta) { temCmd = true; limpo.append("SB: ").append(linha).append('\n'); if (++nCmd == 2) secao = "deck"; }   // no máximo 2 (parceiros)
                else if (linha.isEmpty() && temCmd) secao = "deck";   // "Commander", a carta, linha vazia e o resto do deck
            } else if (secao.equals("side") && carta) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)x?\\s.*").matcher(linha);
                qtdSide += m.matches() ? Integer.parseInt(m.group(1)) : 1;
                side.append("SB: ").append(linha).append('\n');
            }
        }
        if (!temCmd && qtdSide > 0 && qtdSide <= 2) { limpo.append(side); temCmd = true; }
        // com o comandante marcado, linha vazia não separa mais nada (e o XMage reclamaria dela)
        return temCmd ? limpo.toString().replaceAll("(?m)^\n", "") : limpo.toString();
    }

    DeckCardLists carregarDeck(String arquivo) {
        Path p = arquivoDeck(arquivo);
        // o Java 8 do XMage não abre nomes com acento: copia para um nome simples
        Path tmp;
        try {
            tmp = CACHE.resolve("deck_" + Math.abs(arquivo.hashCode()) + (arquivo.endsWith(".txt") ? ".txt" : ".dck"));
            // decks salvos pelo editor do XMage podem ter bytes inválidos na linha NAME
            String txt = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
            String limpo = deckParaXMage(txt);
            Files.write(tmp, limpo.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Não consegui ler o deck " + arquivo + ": " + e.getMessage());
        }
        StringBuilder erros = new StringBuilder();
        DeckCardLists d = DeckImporter.importDeckFromFile(tmp.toString(), erros, false);
        if (erros.length() > 0) System.out.println("Avisos do deck " + arquivo + ": " + erros);
        return d;
    }

    /** Jogos que você abandonou: as IAs podem continuar jogando, mas a tela ignora. */
    final Set<UUID> abandonados = ConcurrentHashMap.newKeySet();

    void sairDoJogoAtual() {
        if (assistindo) {
            UUID g = gameId;
            if (g != null) abandonados.add(g);   // atualizações atrasadas da partida assistida não trazem a tela de volta
            UUID chat = gameChatId;
            assistindo = false; gameId = null; tableId = null; gameChatId = null;
            synchronized (trava) { if (!"fim".equals(fase)) fase = "lobby"; jogo = null; prompt = null; }
            mudou();
            try { if (g != null && session != null) session.stopWatching(g); } catch (Exception ignored) { }
            try { if (chat != null && session != null) session.leaveChat(chat); } catch (Exception ignored) { }
            return;
        }
        apagarPartida();
        UUID g = gameId, t = tableId;
        if (g != null) abandonados.add(g);
        if (g != null && "jogo".equals(fase)) {   // saiu no meio: conta como derrota (no XMage, sair é desistir)
            int turnos = 0;
            try { turnos = ((Number) jogo.get("turno")).intValue(); } catch (Exception ignored) { }
            registrarPartida(false, turnos);
        }
        if (g != null && draftDeckArq != null && draftDeckArq.equals(deckAtual)) { apagarDeckDraft(); draftFase = ""; draftMesa = null; draftId = null; }   // saiu da partida do draft
        gameId = null;
        tableId = null;
        gameChatId = null;
        if (session == null) return;
        try { if (g != null) session.sendPlayerAction(PlayerAction.CONCEDE, g, null); } catch (Exception ignored) { }
        if (g != null && modo2v2 && cabecas2v2) try { Thread.sleep(400); } catch (InterruptedException ignored) { }   // desistir derruba o time e sair não: o pedido tem de chegar primeiro
        try { if (g != null) session.quitMatch(g); } catch (Exception ignored) { }
        if (g != null && t != null && modo2v2 && cabecas2v2) try { Thread.sleep(2000); } catch (InterruptedException ignored) { }   // quem encerra é o servidor: apagar a mesa antes tira o resultado dos outros
        try { if (t != null) session.removeTable(roomId, t); } catch (Exception ignored) { }
    }

    /** Servidor do XMage que esta ponte ligou (só esse ela desliga ao sair). */
    volatile Process servidorLigadoPorMim = null;

    /** Botão "Sair" do menu: desiste da partida, sai da sala, desliga o servidor (se fomos nós que ligamos) e fecha a ponte. */
    void desligar() {
        // trava de segurança: aconteça o que acontecer, a ponte fecha em até 20 segundos
        Thread guarda = new Thread(() -> {
            try { Thread.sleep(20000); } catch (InterruptedException ignored) { }
            Runtime.getRuntime().halt(0);
        });
        guarda.setDaemon(true);
        guarda.start();
        System.out.println("Sair: fechando a Mesa...");
        // desiste da partida em segundo plano (não pode travar o resto)
        Thread t = new Thread(() -> { try { abandonar(); } catch (Throwable ignored) { } });
        t.setDaemon(true);
        t.start();
        try { t.join(3000); } catch (InterruptedException ignored) { }
        try {
            if (servidorLigadoPorMim != null) servidorLigadoPorMim.destroy();
            if (souAnfitriao() && !SITE) {
                // garante que o servidor desta Mesa não fique esquecido rodando (só o desta pasta: outra Mesa aberta no PC continua)
                System.out.println("Sair: desligando o servidor do XMage...");
                String script = "Get-CimInstance Win32_Process | Where-Object { ($_.Name -eq 'java.exe' -or $_.Name -eq 'javaw.exe') -and $_.CommandLine -like '*mage-server*' -and $_.CommandLine.ToLower().Contains('" + XMAGE.toAbsolutePath().normalize().toString().toLowerCase().replace("'", "''") + "') } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }";
                // comando codificado (UTF-16LE em base64): evita problemas de aspas entre Java e PowerShell
                String cod = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
                new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand", cod)
                        .redirectErrorStream(true).redirectOutput(MESA.resolve("sair.log").toFile()).start().waitFor(15, TimeUnit.SECONDS);
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
        System.out.println("Sair: pronto.");
        Runtime.getRuntime().halt(0);   // fecha na hora, sem esperar a conexão com o servidor
    }

    void abandonar() {
        sairDaSala();
        sairDoJogoAtual();
        synchronized (trava) {
            fase = "lobby";
            jogo = null;
            prompt = null;
        }
        mudou();
    }

    // =====================================================================
    // Respostas do jogador
    void acao(HttpExchange ex) throws IOException {
        JsonObject b = corpo(ex);
        String t = b.get("t").getAsString();
        boolean ok = false;
        try {
            if ("pedido".equals(t)) {   // resposta a um pedido de outro jogador
                UserRequestMessage r; synchronized (trava) { r = pedidoMsg; pedido = null; pedidoMsg = null; }
                if (r != null && session != null && b.has("v") && !b.get("v").isJsonNull()) {
                    UUID g = r.getGameId() != null ? r.getGameId() : gameId;
                    ok = session.sendPlayerAction(PlayerAction.valueOf(b.get("v").getAsString()), g, r.getRelatedUserId());
                } else ok = true;
                mudou();
            } else
            if (gameId != null && session != null) {
                switch (t) {
                    case "uuid":
                        ok = session.sendPlayerUUID(gameId, b.get("v").isJsonNull() ? null : UUID.fromString(b.get("v").getAsString()));
                        break;
                    case "bool":
                        ok = session.sendPlayerBoolean(gameId, b.get("v").getAsBoolean());
                        break;
                    case "int":
                        ok = session.sendPlayerInteger(gameId, b.get("v").getAsInt());
                        break;
                    case "str":
                        ok = session.sendPlayerString(gameId, b.get("v").isJsonNull() ? null : b.get("v").getAsString());
                        break;
                    case "mana":
                        ok = session.sendPlayerManaType(gameId, playerId, ManaType.valueOf(b.get("v").getAsString()));
                        break;
                    case "acao": {
                        PlayerAction pa = PlayerAction.valueOf(b.get("v").getAsString());
                        Object dado = null;
                        if (b.has("d") && !b.get("d").isJsonNull()) dado = b.get("d").getAsInt();
                        ok = session.sendPlayerAction(pa, gameId, dado);
                        break;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        // respostas de diálogo encerram a pergunta atual; ações de passar não
        if (ok && !t.equals("acao") && !t.equals("mana")) {
            synchronized (trava) {
                if (prompt != null) prompt.put("respondido", true);
            }
            mudou();
        }
        json(ex, 200, Collections.singletonMap("ok", ok));
    }

    // =====================================================================
    // MageClient
    @Override public MageVersion getVersion() { return version; }
    @Override public void connected(String message) { }
    @Override public void disconnected(boolean askToReconnect, boolean keepMySessionActive) {
        status("Desconectado do servidor");
        if (!reconectando && gameId != null && "jogo".equals(fase) && lerPartida() != null) new Thread(() -> reconectar(true)).start();
    }
    // durante a conexão, as mensagens cruas do XMage ("Network error...", "User X already connected...") não viram aviso:
    // ficam guardadas e, se todas as tentativas falharem, conectar() explica numa mensagem só, em português
    volatile boolean conectandoAgora = false;
    volatile String ultimoErroConexao = null;
    @Override public void showMessage(String message) { if (conectandoAgora) { ultimoErroConexao = message; return; } aviso(message); }
    @Override public void showError(String message) { if (sentando) { erroAoSentar = message == null ? "" : message; return; } if (conectandoAgora) { ultimoErroConexao = message; return; } aviso("Erro: " + message); }

    /** Texto de um erro para a tela: erro sem mensagem (ex.: NullPointerException) não aparece como "null". */
    static String mensagem(Throwable t) {
        String m = t == null ? null : t.getMessage();
        if (m == null || m.trim().isEmpty() || "null".equals(m.trim()))
            return "Algo deu errado (" + (t == null ? "erro" : t.getClass().getSimpleName()) + "). Tente de novo; se continuar, feche e abra a Mesa.";
        return m;
    }
    @Override public void onNewConnection() { }

    @Override
    public void onCallback(ClientCallback cb) {
        try {
            cb.decompressData();
            tratar(cb);
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    void tratar(ClientCallback cb) {
        Object d = cb.getData();
        if (cb.getObjectId() != null && abandonados.contains(cb.getObjectId())) return;   // jogo que você já largou
        ClientCallbackMethod met = cb.getMethod();
        if (met == ClientCallbackMethod.START_GAME) {
            TableClientMessage m = (TableClientMessage) d;
            // só aceita o início da partida da mesa que esta ponte criou
            if (tableId == null && !abandonados.contains(m.getGameId())) {   // Mesa reaberta: o servidor devolveu a partida anotada
                JsonObject sv = lerPartida();
                if (sv != null && sv.get("tableId").getAsString().equals(String.valueOf(m.getCurrentTableId()))) {
                    tableId = m.getCurrentTableId();
                    modo2v2 = sv.has("dupla") && sv.get("dupla").getAsBoolean(); cabecas2v2 = modo2v2 && sv.has("cabecas") && sv.get("cabecas").getAsBoolean(); if (cabecas2v2) gigante2v2 = true; vitoriaTime = false;
                }
            }
            if (abandonados.contains(m.getGameId()) || tableId == null || !tableId.equals(m.getCurrentTableId())) return;
            if (reconectando && gameId != null) return;   // já voltou
        } else if (met == ClientCallbackMethod.CHATMESSAGE) {
            boolean daPartida = gameChatId != null && gameChatId.equals(cb.getObjectId());
            boolean daSala = salaChatId != null && salaChatId.equals(cb.getObjectId());
            if (!daPartida && !daSala) return;   // chat de outra partida ou mesa
        } else if (met.name().startsWith("GAME_") || met == ClientCallbackMethod.END_GAME_INFO) {
            // atualizações de jogo: só da partida atual (partidas antigas podem continuar rodando no servidor)
            UUID o = cb.getObjectId();
            if (gameId == null || (o != null && !o.equals(gameId) && !o.equals(tableId))) return;
        }
        switch (met) {
            case WATCHGAME: {
                TableClientMessage m = (TableClientMessage) d;
                if (!assistindo || tableId == null || !tableId.equals(m.getCurrentTableId())) break;
                UUID gw = m.getGameId() != null ? m.getGameId() : cb.getObjectId();
                if (gw == null || abandonados.contains(gw)) break;
                gameId = gw; playerId = null;   // no WATCHGAME o jogo vem como id da mensagem
                stats = new Estatisticas(); stats.gameId = String.valueOf(gameId);
                session.watchGame(gameId);
                try { sairChatSala(); session.getGameChatId(gameId).ifPresent(id -> { gameChatId = id; session.joinChat(id); }); } catch (Exception ignored) { }
                synchronized (trava) { fase = "jogo"; erro = null; }
                status("Assistindo");
                mudou();
                break;
            }
            case START_GAME: {
                TableClientMessage m = (TableClientMessage) d;
                gameId = m.getGameId();
                playerId = m.getPlayerId();
                if (stats == null || !String.valueOf(gameId).equals(stats.gameId)) { stats = new Estatisticas(); stats.gameId = String.valueOf(gameId); }
                assistindo = false;
                session.joinGame(gameId);
                final int fotosAntes = fotos; final UUID gId = gameId;
                new Thread(() -> {   // às vezes (reconexão) o estado da partida se perde logo depois do login: pede de novo até chegar
                    try { for (int i = 0; i < 10 && fotos == fotosAntes && gId.equals(gameId); i++) { Thread.sleep(1500); if (fotos == fotosAntes) session.joinGame(gId); } } catch (Exception ignored) { }
                }).start();
                try { cartoesPartida = cartoesDaMesa(); } catch (Exception ignored) { cartoesPartida = new ArrayList<>(); }
                synchronized (trava) { fase = "jogo"; erro = null; }
                salvarPartida();
                status("Partida começou");
                break;
            }
            case GAME_INIT: {
                fotos++;
                try {
                    sairChatSala(); session.getGameChatId(gameId).ifPresent(id -> { gameChatId = id; session.joinChat(id); });
                } catch (Exception ignored) { }
                atualizar((GameView) d);
                break;
            }
            case GAME_UPDATE:
                atualizar((GameView) d);
                break;
            case GAME_UPDATE_AND_INFORM: {
                GameClientMessage m = (GameClientMessage) d;
                atualizar(m.getGameView());
                break;
            }
            case CHATMESSAGE: {
                ChatMessage m = (ChatMessage) d;
                if (salaChatId != null && salaChatId.equals(cb.getObjectId())) {   // chat da sala de espera: lista própria
                    Map<String, Object> c = new LinkedHashMap<>();
                    c.put("quem", m.getUsername()); c.put("msg", m.getMessage()); c.put("tipo", String.valueOf(m.getMessageType()));
                    c.put("quando", m.getTime() == null ? System.currentTimeMillis() : m.getTime().getTime());
                    synchronized (chatSala) { chatSala.add(c); while (chatSala.size() > 100) chatSala.removeFirst(); }
                    mudou();
                    break;
                }
                Map<String, Object> l = new LinkedHashMap<>();
                l.put("turno", m.getTurnInfo());
                l.put("quem", m.getUsername());
                l.put("msg", m.getMessage());
                l.put("tipo", String.valueOf(m.getMessageType()));
                synchronized (trava) {
                    log.add(l);
                    while (log.size() > 250) log.removeFirst();
                }
                Estatisticas st = stats;
                if (st != null) try { st.linha(String.valueOf(m.getMessage())); } catch (Exception ignored) { }
                mudou();
                break;
            }
            case USER_REQUEST_DIALOG: {
                UserRequestMessage r = (UserRequestMessage) d;
                Map<String, Object> pd = new LinkedHashMap<>();
                pd.put("titulo", r.getTitle());
                pd.put("texto", r.getMessage());
                List<Map<String, Object>> bts = new ArrayList<>();
                String[][] b3 = {{r.getButton1Text(), r.getButton1Action()==null?null:r.getButton1Action().name()},
                                 {r.getButton2Text(), r.getButton2Action()==null?null:r.getButton2Action().name()},
                                 {r.getButton3Text(), r.getButton3Action()==null?null:r.getButton3Action().name()}};
                for (String[] bt : b3) if (bt[0] != null && !bt[0].isEmpty()) {
                    Map<String, Object> x = new LinkedHashMap<>(); x.put("texto", bt[0]); x.put("acao", bt[1]); bts.add(x); }
                pd.put("botoes", bts);
                synchronized (trava) { pedido = pd; pedidoMsg = r; }
                mudou();
                break;
            }
            case SHOW_USERMESSAGE: {
                @SuppressWarnings("unchecked") List<String> m = (List<String>) d;
                ultimaMsgServidor = String.join("\n", m); ultimaMsgQuando = System.currentTimeMillis();
                if (!m.isEmpty() && "Join Table".equals(m.get(0))) break;   // recusa ao sentar: já vai explicada na janela do erro (sentar)
                aviso(String.join(": ", m));
                break;
            }
            case GAME_INFORM_PERSONAL:
                aviso(((GameClientMessage) d).getMessage());
                break;
            case GAME_ERROR:
                aviso("Erro do jogo: " + d);
                break;
            case SERVER_MESSAGE:
                break;
            case GAME_ASK: {
                GameClientMessage m = (GameClientMessage) d;
                Map<String, Object> p = base("ask", m.getMessage(), m.getGameView(), m.getOptions(), false);
                p.put("sim", texto(m.getOptions(), "UI.left.btn.text", "Sim"));
                p.put("nao", texto(m.getOptions(), "UI.right.btn.text", "Não"));
                perguntar(p, m.getGameView());
                break;
            }
            case GAME_TARGET: {
                GameClientMessage m = (GameClientMessage) d;
                Map<String, Object> p = base("target", m.getMessage(), m.getGameView(), m.getOptions(), false);
                p.put("alvos", ids(m.getTargets()));
                p.put("cartas", cartas(m.getCardsView1()));
                p.put("obrigatorio", m.isFlag());
                perguntar(p, m.getGameView());
                break;
            }
            case GAME_SELECT: {
                GameClientMessage m = (GameClientMessage) d;
                Map<String, Object> p = base("select", m.getMessage(), m.getGameView(), m.getOptions(), true);
                p.put("botao", texto(m.getOptions(), "UI.right.btn.text", "Passar"));
                if (m.getOptions() != null && m.getOptions().containsKey("UI.left.btn.text")) {
                    p.put("botaoEsq", m.getOptions().get("UI.left.btn.text").toString());
                }
                perguntar(p, m.getGameView());
                break;
            }
            case GAME_PLAY_MANA: {
                GameClientMessage m = (GameClientMessage) d;
                perguntar(base("mana", m.getMessage(), m.getGameView(), m.getOptions(), true), m.getGameView());
                break;
            }
            case GAME_PLAY_XMANA: {
                GameClientMessage m = (GameClientMessage) d;
                perguntar(base("xmana", m.getMessage(), m.getGameView(), m.getOptions(), true), m.getGameView());
                break;
            }
            case GAME_CHOOSE_ABILITY: {
                AbilityPickerView a = (AbilityPickerView) d;
                Map<String, Object> p = base("ability", a.getMessage(), a.getGameView(), null, false);
                List<Map<String, Object>> ops = new ArrayList<>();
                for (Map.Entry<UUID, String> e : a.getChoices().entrySet()) {
                    Map<String, Object> o = new LinkedHashMap<>();
                    o.put("id", e.getKey().toString());
                    o.put("texto", e.getValue());
                    ops.add(o);
                }
                p.put("opcoes", ops);
                perguntar(p, a.getGameView());
                break;
            }
            case GAME_CHOOSE_CHOICE: {
                GameClientMessage m = (GameClientMessage) d;
                Choice c = m.getChoice();
                Map<String, Object> p = base("choice", c.getMessage(), m.getGameView(), m.getOptions(), false);
                p.put("sub", c.getSubMessage());
                p.put("obrigatorio", c.isRequired());
                List<Map<String, Object>> ops = new ArrayList<>();
                if (c.isKeyChoice()) {
                    for (Map.Entry<String, String> e : c.getKeyChoices().entrySet()) {
                        Map<String, Object> o = new LinkedHashMap<>();
                        o.put("chave", e.getKey());
                        o.put("texto", e.getValue());
                        ops.add(o);
                    }
                } else {
                    List<String> l = new ArrayList<>(c.getChoices());
                    if (c.isSortEnabled() || l.size() > 12) Collections.sort(l);
                    for (String s : l) {
                        Map<String, Object> o = new LinkedHashMap<>();
                        o.put("chave", s);
                        o.put("texto", s);
                        ops.add(o);
                    }
                }
                p.put("opcoes", ops);
                perguntar(p, m.getGameView());
                break;
            }
            case GAME_CHOOSE_PILE: {
                GameClientMessage m = (GameClientMessage) d;
                Map<String, Object> p = base("pile", m.getMessage(), m.getGameView(), m.getOptions(), false);
                p.put("pilha1", cartas(m.getCardsView1()));
                p.put("pilha2", cartas(m.getCardsView2()));
                perguntar(p, m.getGameView());
                break;
            }
            case GAME_GET_AMOUNT: {
                GameClientMessage m = (GameClientMessage) d;
                Map<String, Object> p = base("amount", m.getMessage(), m.getGameView(), m.getOptions(), false);
                p.put("min", m.getMin());
                p.put("max", m.getMax());
                perguntar(p, m.getGameView());
                break;
            }
            case GAME_GET_MULTI_AMOUNT: {
                GameClientMessage m = (GameClientMessage) d;
                Map<String, Object> p = base("multiamount", "Distribua os valores", m.getGameView(), m.getOptions(), false);
                List<Map<String, Object>> itens = new ArrayList<>();
                for (MultiAmountMessage mm : m.getMessages()) {
                    Map<String, Object> o = new LinkedHashMap<>();
                    o.put("texto", mm.message);
                    o.put("min", mm.min);
                    o.put("max", mm.max);
                    o.put("padrao", mm.defaultValue);
                    itens.add(o);
                }
                p.put("itens", itens);
                p.put("min", m.getMin());
                p.put("max", m.getMax());
                perguntar(p, m.getGameView());
                break;
            }
            case GAME_OVER: {
                apagarPartida();
                synchronized (trava) {
                    fase = "fim";
                    prompt = null;
                    if (resultado == null) {
                        resultado = new LinkedHashMap<>();
                        resultado.put("texto", d == null ? "Fim de jogo" : d.toString());
                    }
                    if (!resultado.containsKey("resumo") && stats != null) try { resultado.put("resumo", stats.resumo(jogo, String.valueOf(resultado.get("texto")))); } catch (Exception ignored) { }
                    if (assistindo) resultado.put("assistindo", true);
                }
                mudou();
                break;
            }
            case END_GAME_INFO: {
                GameEndView g = (GameEndView) d;
                synchronized (trava) {
                    fase = "fim";
                    prompt = null;
                    resultado = new LinkedHashMap<>();
                    resultado.put("venceu", g.getWins() > 0);
                    if (modo2v2 && cabecas2v2) resultado.put("time", true);
                    resultado.put("texto", limpar(g.getGameInfo()));
                    if (stats != null) try { resultado.put("resumo", stats.resumo(jogo, limpar(g.getGameInfo()))); } catch (Exception e) { e.printStackTrace(); }
                    if (modo2v2 && cabecas2v2 && timesJogo != null && resultado.get("resumo") instanceof Map) {   // os dois do time ganharam
                        String meu = timesJogo.get(meuNome); List<String> ganharam = new ArrayList<>();
                        for (Map.Entry<String, String> e : timesJogo.entrySet()) if (meu != null && meu.equals(e.getValue()) == g.getWins() > 0) ganharam.add(e.getKey());
                        @SuppressWarnings("unchecked") Map<String, Object> rs = (Map<String, Object>) resultado.get("resumo");
                        if (meu != null) rs.put("timeVencedor", ganharam);
                    }
                    resultado.put("revanche", ultimaCriacao != null && !assistindo);
                }
                int turnos = 0;
                try { turnos = ((Number) jogo.get("turno")).intValue(); } catch (Exception ignored) { }
                if (!assistindo) registrarPartida(g.getWins() > 0, turnos);
                if (draftDeckArq != null && draftDeckArq.equals(deckAtual)) { apagarDeckDraft(); draftFase = ""; draftMesa = null; draftId = null; }   // o deck do draft só vale para aquela partida
                mudou();
                break;
            }
            case START_TOURNAMENT: {   // o torneio (draft) começou: cada jogador precisa entrar nele para o draft andar
                UUID tid = cb.getObjectId();
                if (d instanceof TableClientMessage && ((TableClientMessage) d).getGameId() != null) tid = ((TableClientMessage) d).getGameId();
                System.out.println("Draft: torneio começou " + tid);
                if (tid != null) session.joinTournament(tid);
                break;
            }
            case START_DRAFT: {   // o draft começou: entra nele (os pacotes chegam em DRAFT_INIT / DRAFT_PICK)
                TableClientMessage m = (TableClientMessage) d;
                draftId = m.getGameId() != null ? m.getGameId() : m.getCurrentTableId() != null && !m.getCurrentTableId().equals(draftMesa) ? m.getCurrentTableId() : cb.getObjectId();
                System.out.println("Draft: começou " + draftId + " (jogo " + m.getGameId() + ", mesa " + m.getCurrentTableId() + ", objeto " + cb.getObjectId() + ")");
                draftFase = "escolhendo";
                session.joinDraft(draftId);
                mudou();
                break;
            }
            case DRAFT_INIT:
            case DRAFT_PICK: {
                DraftClientMessage m = (DraftClientMessage) d;
                lerPickView(m.getDraftPickView());
                if (m.getDraftView() != null) { draftPacoteN = m.getDraftView().getBoosterNum(); draftCartaN = m.getDraftView().getCardNum(); draftJogadores = new ArrayList<>(m.getDraftView().getPlayers()); }
                break;
            }
            case DRAFT_UPDATE: {
                DraftClientMessage m = (DraftClientMessage) d;
                DraftView dv = m.getDraftView();
                if (dv != null) { draftPacoteN = dv.getBoosterNum(); draftCartaN = dv.getCardNum(); draftJogadores = new ArrayList<>(dv.getPlayers()); }
                if (m.getDraftPickView() != null) lerPickView(m.getDraftPickView());
                mudou();
                break;
            }
            case DRAFT_OVER: {   // acabaram os pacotes: as escolhas ficam guardadas para montar o deck de 60
                draftFase = "montando"; draftPacote = new ArrayList<>(); draftMinhaVez = false;
                mudou();
                break;
            }
            case CONSTRUCT: {   // o XMage pede o deck de 40 do torneio: a Mesa monta o próprio deck de 60 (ignora)
                if (draftId != null) draftFase = "montando";
                mudou();
                break;
            }
            default:
                break;
        }
    }

    static String limpar(String html) {
        return html == null ? "" : html.replaceAll("<br\\s*/?>", "\n").replaceAll("<[^>]+>", "").trim();
    }

    static String texto(Map<String, Serializable> o, String k, String padrao) {
        return o != null && o.get(k) != null ? o.get(k).toString() : padrao;
    }

    Map<String, Object> base(String tipo, String msg, GameView g, Map<String, Serializable> opcoes, boolean jogaveis) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("tipo", tipo);
        p.put("msg", msg);
        p.put("jogaveis", jogaveis);
        p.put("especial", g != null && g.getSpecial());
        Map<String, Object> o = new LinkedHashMap<>();
        if (opcoes != null) {
            for (Map.Entry<String, Serializable> e : opcoes.entrySet()) {
                Object v = e.getValue();
                if (v instanceof String || v instanceof Number || v instanceof Boolean) o.put(e.getKey(), v);
                else if (v instanceof UUID) o.put(e.getKey(), v.toString());
                else if (v instanceof Collection) {
                    List<String> l = new ArrayList<>();
                    for (Object x : (Collection<?>) v) l.add(String.valueOf(x));
                    o.put(e.getKey(), l);
                } else if (v != null) o.put(e.getKey(), v.toString());
            }
        }
        p.put("opcoes", o);
        return p;
    }

    void perguntar(Map<String, Object> p, GameView g) {
        if (modo2v2 && g != null) garantirTimes(g);
        synchronized (trava) {
            p.put("seq", ++promptSeq);
            prompt = p;
            fase = "jogo";
            if (g != null) jogo = mapearJogo(g, Boolean.TRUE.equals(p.get("jogaveis")));
        }
        if (modo2v2 && !cabecas2v2 && g != null && !assistindo && !vitoriaTime) verificarVitoriaTime(g);   // a atualização pode chegar junto com uma pergunta
        if (!modo2v2 && g != null && !assistindo && !vitoriaTime) verificarVitoriaArqui(g);
        mudou();
    }

    void atualizar(GameView g) {
        if (g == null) return;
        synchronized (trava) {
            jogo = mapearJogo(g, false);
            if (!"fim".equals(fase)) fase = "jogo";
        }
        Estatisticas st = stats;
        if (st != null) try { st.foto(jogo); } catch (Exception ignored) { }
        if (modo2v2) garantirTimes(g);
        if (modo2v2 && !cabecas2v2 && !assistindo && !vitoriaTime) verificarVitoriaTime(g);
        if (!modo2v2 && !assistindo && !vitoriaTime) verificarVitoriaArqui(g);
        if (modo2v2 && !assistindo) enviarMaoSeMudou();
        mudou();
    }

    /** 2v2: manda a minha mão ao Zera sempre que ela muda (o parceiro vê mesmo com a minha janela minimizada). */
    volatile String maoEnviada = "";
    com.google.gson.JsonArray minhaMaoJson() {
        com.google.gson.JsonArray cs = new com.google.gson.JsonArray();
        Map<String, Object> j = jogo;
        Object mao = j == null ? null : j.get("mao");
        if (mao instanceof List) for (Object o : (List<?>) mao) if (o instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) o; JsonObject x = new JsonObject();
            for (String k : new String[]{"nome", "set", "num"}) if (m.get(k) != null) x.addProperty(k, String.valueOf(m.get(k)));
            cs.add(x);
        }
        return cs;
    }
    void enviarMaoSeMudou() {
        UUID g = gameId; if (g == null) return;
        com.google.gson.JsonArray cs = minhaMaoJson();
        String assin = g + "|" + cs + "|" + (System.currentTimeMillis() / 30000);   // reenvia a cada 30 s (o Zera pode ter reiniciado)
        if (assin.equals(maoEnviada)) return;
        maoEnviada = assin;
        new Thread(() -> {
            try { JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); c.addProperty("jogo", g.toString()); c.addProperty("jogador", meuNome); c.add("cartas", cs); postAmigos("mao", c); }
            catch (Exception e) { maoEnviada = ""; }   // tenta de novo na próxima atualização
        }).start();
    }

    final Map<String, Object[]> playmatsCache = new HashMap<>();
    // ---------------- 2v2 online: times ----------------
    /** Times da mesa: o que está no Zera, mais quem sentou depois (entra no time com vaga), sem quem saiu. */
    @SuppressWarnings("unchecked")
    List<String>[] timesDaMesa(UUID mesa, List<String> sentados) throws IOException {
        JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); c.addProperty("mesa", mesa.toString());
        JsonObject r = postAmigos("times", c);
        List<String> a = new ArrayList<>(), b = new ArrayList<>();
        if (r.has("timeA")) for (com.google.gson.JsonElement e : r.getAsJsonArray("timeA")) if (sentados.contains(e.getAsString())) a.add(e.getAsString());
        if (r.has("timeB")) for (com.google.gson.JsonElement e : r.getAsJsonArray("timeB")) if (sentados.contains(e.getAsString()) && !a.contains(e.getAsString())) b.add(e.getAsString());
        for (String n : sentados) if (!a.contains(n) && !b.contains(n)) (a.size() <= b.size() ? a : b).add(n);
        return new List[]{a, b};
    }
    void salvarTimes(UUID mesa, List<String> a, List<String> b) throws IOException {
        JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); c.addProperty("mesa", mesa.toString());
        c.add("timeA", GSON.toJsonTree(a)); c.add("timeB", GSON.toJsonTree(b));
        postAmigos("times", c);
    }
    /** Time de cada jogador na partida 2v2 (nome do XMage -> "A"/"B"). Contra bots: gente é A, bots são B. */
    volatile Map<String, String> timesJogo = null; volatile boolean buscandoTimes = false;
    void garantirTimes(GameView g) {
        if (timesJogo != null || buscandoTimes) return;
        if (cabecas2v2) {   // o plugin senta o time junto: 1º e 2º contra 3º e 4º
            if (g.getPlayers().size() != 4) return;
            Map<String, String> m = new HashMap<>();
            for (int i = 0; i < 4; i++) m.put(g.getPlayers().get(i).getName(), i < 2 ? "A" : "B");
            timesJogo = m; return;
        }
        boolean temBot = false;
        for (PlayerView p : g.getPlayers()) if (ehBot(p.getName())) temBot = true;
        if (temBot) {
            Map<String, String> m = new HashMap<>();
            for (PlayerView p : g.getPlayers()) m.put(p.getName(), ehBot(p.getName()) ? "B" : "A");
            timesJogo = m; return;
        }
        UUID mesa = tableId; if (mesa == null) return;
        buscandoTimes = true;
        new Thread(() -> {
            try {
                JsonObject c = new JsonObject(); c.addProperty("id", idMesa()); c.addProperty("mesa", mesa.toString());
                JsonObject r = postAmigos("times", c);
                if (r.has("timeA")) {
                    Map<String, String> m = new HashMap<>();
                    for (com.google.gson.JsonElement e : r.getAsJsonArray("timeA")) m.put(e.getAsString(), "A");
                    for (com.google.gson.JsonElement e : r.getAsJsonArray("timeB")) m.put(e.getAsString(), "B");
                    timesJogo = m; mudou();
                }
            } catch (Exception ignored) { }
            finally { buscandoTimes = false; }
        }).start();
    }

    // ---------------- 2 contra 2 (beta): jogadores x bots ----------------
    // o "2v2 Gigante" se chama "Inimigo do Meu Inimigo" na tela; aqui, no nome das salas e no plugin segue "Gigante", que as Mesas antigas e o servidor reconhecem
    static final String PREFIXO_2V2 = "2v2 · ";
    static final String PREFIXO_TAVERNA = "Taverna · ";
    static final Map<String, String> NOMES_TAVERNA = new LinkedHashMap<>();
    static { NOMES_TAVERNA.put("momir", "Momir"); NOMES_TAVERNA.put("pressa", "Pressa geral"); NOMES_TAVERNA.put("mana", "Mana em dobro"); NOMES_TAVERNA.put("volta", "A Volta dos que Não Foram"); NOMES_TAVERNA.put("evolucao", "Teoria da Evolução"); NOMES_TAVERNA.put("bolsa", "Bolsa de ferramentas"); NOMES_TAVERNA.put("planar", "Caos Planar"); NOMES_TAVERNA.put("arqui", "Arquinimigo"); NOMES_TAVERNA.put("selecao", "Seleção Natural"); NOMES_TAVERNA.put("aberracao", "Laboratório de Aberrações"); }
    volatile String coresEntrar = null;
    /** Bolsa de ferramentas: as cores vão no nome do deck ("bolsa:WU"); sem escolha, a identidade de cor do comandante. */
    static String coresBolsa(DeckCardLists d, String escolhidas) {
        if (escolhidas != null) return escolhidas.toUpperCase().replaceAll("[^WUBRG]", "");
        StringBuilder r = new StringBuilder();
        try {
            for (mage.cards.decks.DeckCardInfo ci : d.getSideboard()) {
                List<mage.cards.repository.CardInfo> l = mage.cards.repository.CardRepository.instance.findCards(new mage.cards.repository.CardCriteria().name(ci.getCardName()));
                if (l.isEmpty()) continue;
                mage.cards.Card c = l.get(0).createCard();
                if (c == null) continue;
                mage.filter.FilterMana f = mage.util.ManaUtil.getColorIdentity(c);
                if (f.isWhite() && r.indexOf("W") < 0) r.append('W'); if (f.isBlue() && r.indexOf("U") < 0) r.append('U'); if (f.isBlack() && r.indexOf("B") < 0) r.append('B');
                if (f.isRed() && r.indexOf("R") < 0) r.append('R'); if (f.isGreen() && r.indexOf("G") < 0) r.append('G');
            }
        } catch (Exception e) { }
        return r.toString();
    }
    /** Decks prontos da Teoria da Evolução, embaralhados (o primeiro que não estiver em uso vai para quem não escolheu). */
    List<String> decksEvolucao() {
        List<String> l = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(WEB.resolve("evolucao"), "*.dck")) { for (Path x : ds) l.add("@evolucao/" + x.getFileName()); } catch (IOException e) { }
        if (l.isEmpty()) throw new IllegalStateException("Os decks da Teoria da Evolução não estão instalados.");
        Collections.shuffle(l);
        return l;
    }
    volatile String tavernaCriando = "";
    /** Momir Basic: 60 terrenos básicos (12 de cada); o avatar do Momir vem do próprio modo. */
    DeckCardLists deckMomir() {
        try {
            Path tmp = CACHE.resolve("deck_momir.txt");
            Files.write(tmp, String.join(System.lineSeparator(), "12 Plains", "12 Island", "12 Swamp", "12 Mountain", "12 Forest").getBytes(StandardCharsets.UTF_8));
            return DeckImporter.importDeckFromFile(tmp.toString(), new StringBuilder(), false);
        } catch (IOException e) { throw new IllegalStateException("Não consegui montar o deck do Momir: " + e.getMessage()); }
    }
    volatile boolean modo2v2 = false, vitoriaTime = false, salaGigante = false, gigante2v2 = false;
    // Two-Headed Giant novo (MesaCabecasJogo), em teste: usa as mesas e a tela do 2v2 Gigante, mas o turno é do time e quem encerra é o servidor
    static final String PREFIXO_CABECAS = PREFIXO_2V2 + "Gigante (teste) · ";
    /** A tela só oferece o modo quando o servidor das salas o tem instalado. Fora dele (sem conexão), não.
     *  Depois de uma partida no XMage deste PC vale a última resposta do servidor das salas: a próxima sala volta para lá. */
    volatile boolean cabecasNoGrupo = false;
    boolean servidorTemCabecas() {
        mage.remote.Session s = session;
        if (usarPcLocal) return cabecasNoGrupo;
        if (s == null) return false;
        try {
            if (!s.isConnected()) return false;
            boolean tem = false;
            for (GameTypeView g : s.getGameTypes()) if ("Commander Two-Headed Mesa".equals(g.getName())) tem = true;
            return cabecasNoGrupo = tem;
        } catch (RuntimeException ignored) { }   // caiu no meio da pergunta
        return false;
    }
    volatile boolean cabecas2v2 = false;
    volatile String botPendente2v2 = null; volatile int nivelBot2v2 = 7;
    /** Cada time carrega a vida em duas metades (uma por jogador): se qualquer um do time cair, o time inteiro perde
     *  e a partida acaba. A Mesa declara o resultado e sai (o XMage sozinho só termina com 1 sobrevivente). */
    static boolean ehEmblemaVilao(CommandObjectView co) { return co != null && !(co instanceof CardView) && String.valueOf(co.getName()).contains("Arquinimigo"); }
    /** Arquinimigo: o vilão caiu, os heróis vencem juntos (o XMage sozinho só termina com 1 sobrevivente).
     *  Se os heróis caem, sobra o vilão e o XMage termina a partida do jeito normal. */
    void verificarVitoriaArqui(GameView g) {
        PlayerView vilao = null;
        for (PlayerView p : g.getPlayers()) for (CommandObjectView co : p.getCommandObjectList()) if (ehEmblemaVilao(co)) vilao = p;
        if (vilao == null || !(vilao.hasLeft() || vilao.getLife() <= 0)) return;
        boolean souVilao = meuNome.equals(vilao.getName());
        boolean venceu = !souVilao;
        vitoriaTime = true;
        UUID gid = gameId;
        int turnos = 0;
        try { turnos = ((Number) jogo.get("turno")).intValue(); } catch (Exception ignored) { }
        apagarPartida();
        synchronized (trava) {
            fase = "fim";
            prompt = null;
            resultado = new LinkedHashMap<>();
            resultado.put("venceu", venceu);
            resultado.put("time", true);
            String txt = souVilao ? "Derrota. Os heróis derrubaram o Arquinimigo." : "Vitória dos heróis! O Arquinimigo " + vilao.getName() + " caiu.";
            resultado.put("texto", txt);
            if (stats != null) try {
                Map<String, Object> rs = stats.resumo(jogo, txt);
                List<String> vencedores = new ArrayList<>();
                for (PlayerView pv : g.getPlayers()) if (!pv.getName().equals(vilao.getName())) vencedores.add(pv.getName());
                rs.put("timeVencedor", vencedores);
                resultado.put("resumo", rs);
            } catch (Exception ignored) { }
            resultado.put("revanche", ultimaCriacao != null);
        }
        registrarPartida(venceu, turnos);
        if (gid != null) abandonados.add(gid);
        new Thread(() -> { try { Thread.sleep(1500); if (session != null && gid != null) session.quitMatch(gid); } catch (Exception ignored) { } }).start();
    }
    void verificarVitoriaTime(GameView g) {
        Map<String, String> tm = timesJogo;
        if (tm == null) return;
        String meu = tm.get(meuNome);
        if (meu == null) return;
        int meus = 0, meusMortos = 0, deles = 0, delesMortos = 0;
        for (PlayerView p : g.getPlayers()) {
            boolean morto = p.hasLeft() || p.getLife() <= 0;
            if (meu.equals(tm.get(p.getName()))) { meus++; if (morto) meusMortos++; } else { deles++; if (morto) delesMortos++; }
        }
        if (meus < 2 || deles < 2 || (meusMortos == 0 && delesMortos == 0)) return;
        boolean venceu = meusMortos == 0;   // morreram dos dois lados ao mesmo tempo: conta como derrota
        vitoriaTime = true;
        UUID gid = gameId;
        int turnos = 0;
        try { turnos = ((Number) jogo.get("turno")).intValue(); } catch (Exception ignored) { }
        apagarPartida();
        synchronized (trava) {
            fase = "fim";
            prompt = null;
            resultado = new LinkedHashMap<>();
            resultado.put("venceu", venceu);
            resultado.put("time", true);
            boolean contraBots = tm.keySet().stream().anyMatch(Ponte::ehBot);
            String txt = venceu ? (contraBots ? "Vitória do time! Um dos bots caiu e levou o outro junto." : "Vitória do time! Um dos adversários caiu e levou o parceiro junto.")
                                : "Derrota do time. Um de vocês caiu e levou o parceiro junto.";
            resultado.put("texto", txt);
            if (stats != null) try {
                Map<String, Object> rs = stats.resumo(jogo, txt);
                List<String> vencedores = new ArrayList<>();
                for (PlayerView pv : g.getPlayers()) if (meu.equals(tm.get(pv.getName())) == venceu) vencedores.add(pv.getName());
                rs.put("timeVencedor", vencedores);
                resultado.put("resumo", rs);
            } catch (Exception ignored) { }
            resultado.put("revanche", ultimaCriacao != null);
        }
        registrarPartida(venceu, turnos);
        if (gid != null) abandonados.add(gid);   // o resto da partida é ignorado
        new Thread(() -> { try { Thread.sleep(1500); if (session != null && gid != null) session.quitMatch(gid); } catch (Exception ignored) { } }).start();
    }

    // =====================================================================
    // GameView -> JSON
    static List<String> ids(Collection<UUID> c) {
        List<String> l = new ArrayList<>();
        if (c != null) for (UUID u : c) l.add(u.toString());
        return l;
    }

    /** Two-Headed Giant novo: o XMage só aponta um jogador ativo; o parceiro dele (lugares 1-2 e 3-4) também está no turno, se ainda joga. */
    static PlayerView parceiroDoAtivo(GameView g) {
        List<PlayerView> l = g.getPlayers();
        if (l.size() != 4) return null;
        for (int i = 0; i < 4; i++) if (l.get(i).getPlayerId().equals(g.getActivePlayerId())) { PlayerView p = l.get(i ^ 1); return p.hasLeft() ? null : p; }
        return null;
    }

    /**
     * Qual permanente está segurando cada carta exilada (Banisher Priest, Oblivion Ring, Grenzo...). O XMage guarda essas
     * cartas numa zona de exílio com o nome de quem exilou, "Banisher Priest [1a2]", onde 1a2 é o começo do id dele.
     */
    static class LigaExilio {
        String jogoId;
        final Map<UUID, UUID> dono = new HashMap<>();          // zona de exílio -> permanente
        final Map<UUID, Integer> semDono = new HashMap<>();    // zona sem ninguém no campo -> turno em que apareceu
        final Set<UUID> soltas = new HashSet<>();              // quem exilou já saiu do campo: não liga mais, nem se a carta voltar

        /** nome da zona = nome da permanente, com o código opcional e um complemento opcional (" - ..."); devolve o código, "" ou null */
        static String codigo(String zona, String nome) {
            if (nome == null || nome.isEmpty() || !zona.startsWith(nome)) return null;
            java.util.regex.Matcher r = java.util.regex.Pattern.compile("^\\s*(?:\\[([0-9a-f]{3})\\])?\\s*(?:[-–—:(].*)?$").matcher(zona.substring(nome.length()));
            return r.find() ? (r.group(1) == null ? "" : r.group(1)) : null;
        }

        /** põe "exilou" (as cartas) em cada permanente de campo que está segurando alguma */
        void ligar(String jogo, int turno, Collection<ExileView> zonas, Map<UUID, Map<String, Object>> campo) {
            if (!Objects.equals(jogo, jogoId)) { jogoId = jogo; dono.clear(); semDono.clear(); soltas.clear(); }
            if (zonas == null) return;
            for (ExileView z : zonas) {
                if (z == null || z.isEmpty() || z.getId() == null || z.getName() == null || soltas.contains(z.getId())) continue;
                UUID quem = dono.get(z.getId());
                if (quem != null && !campo.containsKey(quem)) { dono.remove(z.getId()); soltas.add(z.getId()); continue; }
                if (quem == null) {
                    quem = achar(z, campo);
                    if (quem == null) {
                        Integer desde = semDono.putIfAbsent(z.getId(), turno);
                        if (desde != null && desde != turno) soltas.add(z.getId());
                        continue;
                    }
                    dono.put(z.getId(), quem);
                }
                @SuppressWarnings("unchecked") List<Map<String, Object>> l = (List<Map<String, Object>>) campo.get(quem).computeIfAbsent("exilou", k -> new ArrayList<Map<String, Object>>());
                for (CardView c : z.values()) l.add(carta(c));
            }
        }

        UUID achar(ExileView z, Map<UUID, Map<String, Object>> campo) {
            String zona = z.getName().replaceAll("<[^>]+>", "").trim();
            UUID melhor = null; int tam = -1; boolean livre = false;
            for (Map.Entry<UUID, Map<String, Object>> e : campo.entrySet()) {
                String nome = String.valueOf(e.getValue().get("nome")), cod = codigo(zona, nome);
                if (cod == null || (!cod.isEmpty() && !e.getKey().toString().startsWith(cod))) continue;
                boolean l = !dono.containsValue(e.getKey());   // sem código e com cópias iguais: prefere a que ainda não segura nada
                if (nome.length() > tam || (nome.length() == tam && l && !livre)) { melhor = e.getKey(); tam = nome.length(); livre = l; }
            }
            return melhor;
        }
    }
    final LigaExilio ligaExilio = new LigaExilio();

    /**
     * A carta do topo do meu grimório, com "você pode olhar a qualquer momento" (Bolas's Citadel, Radha...). O XMage a manda só em algumas
     * atualizações e limpa logo depois: na hora de jogar ela já não vem. Fica lembrada enquanto quem deixa olhar estiver no meu campo e o
     * grimório tiver o mesmo tanto de cartas; quando o topo muda, o XMage manda o novo.
     */
    static class TopoVisto {
        private static final java.util.regex.Pattern OLHAR = java.util.regex.Pattern.compile("look at the top card of your library (at )?any time", java.util.regex.Pattern.CASE_INSENSITIVE);
        private String jogo = "";
        private int restam;
        private Map<String, Object> carta;

        /** agora: a que veio nesta atualização, ou null. naoLa: ids que já saíram do grimório (mão, campo, pilha...). Devolve a que a tela mostra, ou null */
        Map<String, Object> ver(String jogo, Map<String, Object> agora, int grimorio, List<List<String>> regrasDoCampo, Set<String> naoLa) {
            boolean pode = false;
            for (List<String> rs : regrasDoCampo) if (rs != null) for (String r : rs) if (r != null && OLHAR.matcher(r).find()) pode = true;
            if (!pode || !jogo.equals(this.jogo)) carta = null;
            this.jogo = jogo;
            if (!pode) return null;
            if (agora != null) { carta = agora; restam = grimorio; }
            else if (carta != null && (restam != grimorio || naoLa.contains(String.valueOf(carta.get("id"))))) carta = null;
            return carta;
        }
    }
    final TopoVisto topoVisto = new TopoVisto();

    Map<String, Object> mapearJogo(GameView g, boolean comJogaveis) {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<UUID, Map<String, Object>> campoTodo = new LinkedHashMap<>();   // permanentes de todos, para ligar às cartas que exilaram
        m.put("turno", g.getTurn());
        m.put("fase", g.getPhase() == null ? null : g.getPhase().toString());
        m.put("passo", g.getStep() == null ? null : g.getStep().toString());
        m.put("ativo", g.getActivePlayerName());
        m.put("ativoId", g.getActivePlayerId() == null ? null : g.getActivePlayerId().toString());
        PlayerView parceiroAtivo = modo2v2 && cabecas2v2 ? parceiroDoAtivo(g) : null;
        if (parceiroAtivo != null) {   // o turno é do time: os dois estão na vez
            m.put("ativo", g.getActivePlayerName() + " & " + parceiroAtivo.getName());
            if (parceiroAtivo.getPlayerId().equals(playerId)) m.put("ativoId", playerId.toString());
        }
        m.put("prioridade", g.getPriorityPlayerName());
        m.put("pilha", cartas(g.getStack()));
        List<Map<String, Object>> combate = new ArrayList<>();
        if (g.getCombat() != null) {
            for (CombatGroupView c : g.getCombat()) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("defensor", c.getDefenderName());
                x.put("defensorId", c.getDefenderId() == null ? null : c.getDefenderId().toString());
                x.put("atacantes", ids(c.getAttackers().keySet()));
                x.put("bloqueadores", ids(c.getBlockers().keySet()));
                x.put("bloqueado", c.isBlocked());
                combate.add(x);
            }
        }
        m.put("combate", combate);
        Estatisticas stFx = stats;   // efeitos da tela (golpe grande, eliminação, varredura)
        if (stFx != null) {
            synchronized (stFx.golpes) { m.put("golpes", new ArrayList<>(stFx.golpes)); }
            m.put("eliminacoes", new ArrayList<>(stFx.eliminacoes));
            if (stFx.ultimaMagia != null) m.put("ultimaMagia", stFx.ultimaMagia);
        }
        List<Map<String, Object>> jogadores = new ArrayList<>();
        for (PlayerView p : g.getPlayers()) {
            Map<String, Object> j = new LinkedHashMap<>();
            j.put("id", p.getPlayerId().toString());
            j.put("nome", p.getName());
            j.put("vida", p.getLife());
            j.put("mao", p.getHandCount());
            j.put("grimorio", p.getLibraryCount());
            j.put("ativo", p.isActive() || parceiroAtivo != null && p.getPlayerId().equals(parceiroAtivo.getPlayerId()));
            j.put("prioridade", p.hasPriority());
            j.put("saiu", p.hasLeft());
            j.put("eu", p.getPlayerId().equals(playerId));
            j.put("monarca", p.isMonarch());
            if (p.getTopCard() != null) j.put("topo", carta(p.getTopCard()));
            j.put("iniciativa", p.isInitiative());
            List<Object> cont = new ArrayList<>();
            for (CounterView c : p.getCounters()) cont.add(Arrays.asList(c.getName(), c.getCount()));
            j.put("marcadores", cont);
            ManaPoolView mp = p.getManaPool();
            Map<String, Integer> mana = new LinkedHashMap<>();
            mana.put("WHITE", mp.getWhite());
            mana.put("BLUE", mp.getBlue());
            mana.put("BLACK", mp.getBlack());
            mana.put("RED", mp.getRed());
            mana.put("GREEN", mp.getGreen());
            mana.put("COLORLESS", mp.getColorless());
            j.put("mana", mana);
            j.put("cemiterio", cartas(p.getGraveyard()));
            j.put("exilio", cartas(p.getExile()));
            List<Map<String, Object>> campo = new ArrayList<>();
            for (PermanentView pv : p.getBattlefield().values()) { Map<String, Object> c = carta(pv); campo.add(c); campoTodo.put(pv.getId(), c); }
            j.put("campo", campo);
            List<Map<String, Object>> cmd = new ArrayList<>();
            for (CommandObjectView co : p.getCommandObjectList()) {
                if (co instanceof CardView) cmd.add(carta((CardView) co));
                else {
                    Map<String, Object> c = new LinkedHashMap<>();
                    c.put("id", co.getId().toString());
                    c.put("nome", co.getName());
                    c.put("set", co.getExpansionSetCode());
                    c.put("regras", co.getRules());
                    c.put("emblema", true);   // emblema, Anel, masmorra...: vai embaixo do comandante, com arte
                    if (co instanceof mage.view.PlaneView) { c.put("plano", true); c.put("jogavel", ((mage.view.PlaneView) co).isPlayable()); }
                    if (ehEmblemaVilao(co)) j.put("vilao", true);
                    cmd.add(c);
                }
            }
            j.put("comando", cmd);
            Estatisticas stTaxa = stats;   // taxa de comandante: vezes que conjurou cada comandante (cada vez = +2)
            if (stTaxa != null) {
                Map<String, Integer> tx = new LinkedHashMap<>();
                for (Map.Entry<String, Integer> e : stTaxa.taxa.entrySet()) if (e.getKey().startsWith(p.getName() + "|")) tx.put(e.getKey().substring(p.getName().length() + 1), e.getValue());
                j.put("taxaCmd", tx);
            }
            jogadores.add(j);
        }
        try { ligaExilio.ligar(String.valueOf(gameId), g.getTurn(), g.getExile(), campoTodo); } catch (Exception e) { e.printStackTrace(); }
        m.put("jogadores", jogadores);
        m.put("mao", cartas(g.getMyHand()));
        List<Map<String, Object>> zonas = new ArrayList<>();
        if (g.getRevealed() != null) {
            for (RevealedView r : g.getRevealed()) {
                Map<String, Object> z = new LinkedHashMap<>();
                z.put("nome", "Revelado: " + r.getName());
                z.put("cartas", cartas(r.getCards()));
                zonas.add(z);
            }
        }
        Map<String, Object> topoAgora = null, zonaTopo = null;
        if (g.getLookedAt() != null) {
            for (LookedAtView r : g.getLookedAt()) {
                Map<String, Object> z = new LinkedHashMap<>();
                z.put("nome", "Olhando: " + r.getName());
                List<Map<String, Object>> l = new ArrayList<>();
                for (SimpleCardView s : r.getCards().values()) {
                    Map<String, Object> c = new LinkedHashMap<>();
                    c.put("id", s.getId().toString());
                    c.put("set", s.getExpansionSetCode());
                    c.put("num", s.getCardNumber());
                    c.put("nome", "");
                    // o XMage só manda edição e número; o nome vem do banco de cartas (serve para a tela juntar
                    // esta carta, ex.: o topo do grimório com Bolas's Citadel, com o que dá para jogar dela)
                    try {
                        mage.cards.repository.CardInfo ci = mage.cards.repository.CardRepository.instance.findCard(s.getExpansionSetCode(), s.getCardNumber());
                        if (ci != null) {
                            c.put("nome", ci.getName());
                            String v = ci.getDoubleFacedSecondSideName();
                            if (v == null || v.isEmpty()) v = ci.getSecondSideName();
                            if (v != null && !v.isEmpty()) c.put("nomeVerso", v);
                        }
                    } catch (Throwable ignored) { }
                    l.add(c);
                }
                z.put("cartas", l);
                if (r.getName() != null && r.getName().toLowerCase().startsWith("top card of")) z.put("topoOlhado", true);
                if ("Top card of your library".equals(r.getName()) && l.size() == 1) { topoAgora = l.get(0); zonaTopo = z; }
                zonas.add(z);
            }
        }
        if (!assistindo && playerId != null) try {
            for (PlayerView p : g.getPlayers()) {
                if (!p.getPlayerId().equals(playerId)) continue;
                List<List<String>> regras = new ArrayList<>();
                Set<String> naoLa = new HashSet<>();
                for (PermanentView x : p.getBattlefield().values()) { regras.add(x.getRules()); naoLa.add(x.getId().toString()); }
                for (CardsView cv : Arrays.asList(g.getMyHand(), p.getGraveyard(), p.getExile(), g.getStack())) if (cv != null) naoLa.addAll(ids(cv.keySet()));
                Map<String, Object> t = topoVisto.ver(String.valueOf(gameId), topoAgora, p.getLibraryCount(), regras, naoLa);
                if (t == null) break;
                for (Map<String, Object> j : jogadores) if (Boolean.TRUE.equals(j.get("eu"))) j.put("topoVisto", t);
                if (zonaTopo != null) zonas.remove(zonaTopo);   // já aparece na pilha do grimório: não abre a janela
            }
        } catch (Exception e) { e.printStackTrace(); }
        // mãos que você pode ver (Telepathy, Glasses of Urza...)
        java.util.function.BiConsumer<String, SimpleCardsView> mao = (nome, cs) -> {
            if (cs == null || cs.isEmpty()) return;
            Map<String, Object> z = new LinkedHashMap<>();
            z.put("nome", "Mão de " + nome);
            List<Map<String, Object>> l = new ArrayList<>();
            for (SimpleCardView sc : cs.values()) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("id", sc.getId().toString()); c.put("set", sc.getExpansionSetCode()); c.put("num", sc.getCardNumber()); c.put("nome", "");
                l.add(c);
            }
            z.put("cartas", l); zonas.add(z);
        };
        if (g.getOpponentHands() != null) g.getOpponentHands().forEach(mao);
        if (g.getWatchedHands() != null) g.getWatchedHands().forEach(mao);
        m.put("zonas", zonas);
        List<String> jog = new ArrayList<>();
        if (comJogaveis && g.getCanPlayObjects() != null) jog = ids(g.getCanPlayObjects().getObjects().keySet());
        m.put("jogaveis", jog);
        // nomes das jogadas de cada objeto jogável (ex.: "Cast Lightning Bolt"): serve para mostrar cartas
        // jogáveis que não estão em nenhuma zona visível, como o topo do grimório com Bolas's Citadel
        Map<String, Object> nomesJog = new LinkedHashMap<>();
        if (comJogaveis && g.getCanPlayObjects() != null) {
            try {
                for (Map.Entry<UUID, mage.players.PlayableObjectStats> e : g.getCanPlayObjects().getObjects().entrySet()) {
                    List<String> n = e.getValue().getPlayableAbilityNames();
                    if (n != null && !n.isEmpty()) nomesJog.put(e.getKey().toString(), n);
                }
            } catch (Throwable ignored) { }
        }
        m.put("nomesJogaveis", nomesJog);
        return m;
    }

    static List<Map<String, Object>> cartas(Map<UUID, ? extends CardView> cv) {
        List<Map<String, Object>> l = new ArrayList<>();
        if (cv != null) for (CardView c : cv.values()) l.add(carta(c));
        return l;
    }

    static final String[] CHAVES = {"Flying", "First strike", "Double strike", "Deathtouch", "Lifelink", "Vigilance", "Trample",
            "Menace", "Haste", "Reach", "Hexproof", "Shroud", "Indestructible", "Defender", "Infect", "Flash", "Ward", "Protection",
            "Poisonous", "Toxic", "Wither"};
    /** Veneno que a carta dá ("Poisonous 1", "Toxic 2"), inclusive ganho de outra carta (Virulent Sliver). 0 = nenhum. */
    static int venenoDe(CardView c) {
        int t = 0;
        if (c.getRules() != null) for (String regra : c.getRules()) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^\\s*(?:poisonous|toxic) (\\d+)").matcher(regra.replaceAll("<[^>]+>", ""));
            if (m.find()) t += Integer.parseInt(m.group(1));
        }
        return t;
    }

    /** Habilidades-chave atuais da carta (inclui as ganhas por efeitos, ex. lifelink de um buff). */
    static List<String> palavrasChave(CardView c) {
        LinkedHashSet<String> r = new LinkedHashSet<>();
        try {
            if (c.getCardIcons() != null) {
                for (mage.abilities.icon.CardIcon i : c.getCardIcons()) {
                    String n = i.getIconType().name();
                    if (n.startsWith("ABILITY_") && !n.equals("ABILITY_CREW") && !n.equals("ABILITY_CLASS_LEVEL")) {
                        String k = n.substring(8).replace('_', ' ').toLowerCase();
                        // o XMage usa o ícone de hexproof também para Ward (a dica é "Ward {2}"): o Roaming Throne
                        // aparecia com hexproof sem ter. Vale a palavra-chave da dica quando ela for outra
                        String dica = i.getHint() == null ? "" : i.getHint().replaceAll("<[^>]+>", "").trim().toLowerCase();
                        for (String ch : CHAVES) {
                            String cl = ch.toLowerCase();
                            if (!cl.equals(k) && (dica.equals(cl) || dica.startsWith(cl + " ") || dica.startsWith(cl + "—") || dica.startsWith(cl + "&"))) { k = cl; break; }
                        }
                        r.add(Character.toUpperCase(k.charAt(0)) + k.substring(1));
                    }
                }
            }
        } catch (Exception ignored) { }
        // linhas de texto que são só palavras-chave ("Flying, vigilance", "Protection from red"). Uma frase que só cita
        // palavras-chave não conta: "The same is true for flying, deathtouch, double strike..." (Odric, Concerted Effort)
        // virava um ícone para cada uma, sem a carta ter nenhuma
        if (c.getRules() != null) {
            for (String regra : c.getRules()) {
                String t = regra.replaceAll("<[^>]+>", "").replaceAll("\\([^)]*\\)", "").trim();
                List<String> achadas = new ArrayList<>();
                boolean soChaves = !t.isEmpty();
                for (String parte : t.split("[,;]")) {
                    String p = parte.trim().toLowerCase().replaceFirst("^and ", "").replaceFirst("\\.$", "").trim();
                    if (p.isEmpty()) continue;
                    String achou = null;
                    for (String k : CHAVES) {
                        String kl = k.toLowerCase();
                        if (p.equals(kl) || p.startsWith(kl + " ") || p.startsWith(kl + "—") || p.startsWith(kl + " from")) { achou = k; break; }
                    }
                    if (achou == null) { soChaves = false; break; }
                    achadas.add(achou);
                }
                if (soChaves) r.addAll(achadas);
            }
        }
        return new ArrayList<>(r);
    }

    /** Separa o texto da carta das dicas que o motor calcula na hora. O "Chosen type: Elf" fica de fora: já vai em "escolhas". */
    static void separarDicas(List<String> linhas, List<String> regras, List<String> dicas) {
        if (linhas == null) return;
        boolean dica = false;
        for (String l : linhas) {
            if (l == null) continue;
            int i = l.indexOf("<hintstart/>");
            if (i >= 0) { dica = true; l = l.substring(i + 12); }
            if (!dica) { regras.add(l); continue; }
            for (String p : l.split("(?i)<br\\s*/?>")) {
                String t = p.replaceAll("<[^>]+>", "").trim();
                if (t.isEmpty() || t.matches("(?i)^(chosen [a-z ]{1,30}?|named card)\\s*:.*") || dicas.contains(t)) continue;
                dicas.add(t);
            }
        }
    }

    static Map<String, Object> carta(CardView c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId().toString());
        m.put("nome", c.getDisplayName() != null ? c.getDisplayName() : c.getName());
        m.put("set", c.getExpansionSetCode());
        m.put("num", c.getCardNumber());
        m.put("ficha", c.isToken());
        if (c.isTransformed()) m.put("verso", true);   // carta transformada: a imagem é a do verso
        m.put("viradaPraBaixo", c.isFaceDown());
        m.put("tipo", c.getTypeText());
        m.put("custo", c.getManaCostStr());
        m.put("mv", c.getManaValue());
        m.put("criatura", c.isCreature());
        m.put("terreno", c.isLand());
        m.put("pw", c.isPlaneswalker());
        m.put("habilidade", c.isAbility());
        if (c.showPT()) {
            m.put("poder", c.getPower());
            m.put("resist", c.getToughness());
        }
        if (c.isPlaneswalker()) m.put("lealdade", c.getLoyalty());
        if (c.isBattle()) m.put("defesa", c.getDefense());
        // o XMage põe as dicas ("Differently named lands you control: 9") no fim das regras, depois de uma marca
        List<String> regrasCarta = new ArrayList<>(), dicas = new ArrayList<>();
        separarDicas(c.getRules(), regrasCarta, dicas);
        m.put("regras", regrasCarta);
        if (!dicas.isEmpty()) m.put("dicas", dicas);
        if (c instanceof StackAbilityView && ((StackAbilityView) c).getSourceCard() != null) {
            // habilidade na pilha: mostra a carta de onde ela veio
            CardView f = ((StackAbilityView) c).getSourceCard();
            m.put("origem", f.getDisplayName() != null ? f.getDisplayName() : f.getName());
            m.put("nome", m.get("origem"));
            m.put("set", f.getExpansionSetCode());
            m.put("num", f.getCardNumber());
            m.put("ficha", f.isToken());
            AbilityType at = ((StackAbilityView) c).getAbilityType();
            m.put("tipoPilha", at == null ? "HABILIDADE" : at.name());   // TRIGGERED / ACTIVATED / ...
        } else if (c instanceof AbilityView && ((AbilityView) c).getSourceCard() != null) {
            // gatilho esperando a ordem (antes de ir para a pilha): também mostra a carta de onde veio
            CardView f = ((AbilityView) c).getSourceCard();
            m.put("origem", f.getDisplayName() != null ? f.getDisplayName() : f.getName());
            m.put("nome", m.get("origem"));
            m.put("set", f.getExpansionSetCode());
            m.put("num", f.getCardNumber());
            m.put("ficha", f.isToken());
        }
        m.put("chaves", palavrasChave(c));
        { int v = venenoDe(c); if (v > 0) m.put("veneno", v); }
        // portador do Anel (O Senhor dos Anéis) e de quê é a proteção ("from red", cor escolhida...)
        boolean portador = false; LinkedHashSet<String> prot = new LinkedHashSet<>();
        try {
            if (c.getCardIcons() != null) for (mage.abilities.icon.CardIcon i : c.getCardIcons()) {
                String n = i.getIconType().name();
                if (n.equals("RINGBEARER")) portador = true;
                if (n.equals("ABILITY_PROTECTION") && i.getHint() != null) {
                    java.util.regex.Matcher mm = java.util.regex.Pattern.compile("(?i)protection from ([^.;<(]+)").matcher(i.getHint().replaceAll("<[^>]+>", " "));
                    while (mm.find()) prot.add(mm.group(1).trim());
                }
            }
        } catch (Exception ignored) { }
        if (c.getRules() != null) for (String regra : c.getRules()) {
            String t = regra.replaceAll("<[^>]+>", " ");
            java.util.regex.Matcher mm = java.util.regex.Pattern.compile("(?i)protection from ([^.;(]+)").matcher(t);
            while (mm.find()) prot.add(mm.group(1).trim());
            java.util.regex.Matcher cc = java.util.regex.Pattern.compile("(?i)chosen color:? *(white|blue|black|red|green)").matcher(t);
            while (cc.find()) prot.add("cor escolhida: " + cc.group(1));
            if (t.toLowerCase().contains("ring-bearer") && t.toLowerCase().contains("is your ring-bearer")) portador = true;
        }
        if (portador) m.put("portadorAnel", true);
        if (!prot.isEmpty()) m.put("protecoes", new ArrayList<>(prot));
        // o que foi escolhido/nomeado ao entrar (Unclaimed Territory, Roaming Throne, Pithing Needle...): o XMage
        // anota na permanente "Chosen type: Elf", "Chosen name: Sol Ring", "Chosen color: Red", "Chosen player: Fulano"
        List<Map<String, String>> escolhas = new ArrayList<>();
        if (c.getRules() != null) for (String regra : c.getRules()) {
            String t = regra.replaceAll("<[^>]+>", "").trim();
            java.util.regex.Matcher es = java.util.regex.Pattern.compile("(?i)^(chosen [a-z ]{1,30}?|named card)\\s*:\\s*(.+?)\\s*\\.?$").matcher(t);
            if (es.find()) {
                Map<String, String> e = new LinkedHashMap<>();
                e.put("r", es.group(1).toLowerCase());
                e.put("v", es.group(2));
                escolhas.add(e);
            }
        }
        if (!escolhas.isEmpty()) m.put("escolhas", escolhas);
        // carta deitada no zoom: só as divididas de verdade ("Fire // Ice", Rooms). O XMage também diz isSplitCard
        // para cartas com Aventura (ex.: Midgar, City of Mako), que são em pé e não têm " // " no nome
        String nomeDiv = c.getName() != null ? c.getName() : "";
        m.put("dividida", (c.isSplitCard() && nomeDiv.contains(" // ")) || (c.getTypeText() != null && c.getTypeText().contains("Room")));
        if (c.getTargets() != null && !c.getTargets().isEmpty()) m.put("alvos", ids(c.getTargets()));
        List<Object> cont = new ArrayList<>();
        if (c.getCounters() != null) for (CounterView k : c.getCounters()) cont.add(Arrays.asList(k.getName(), k.getCount()));
        m.put("marcadores", cont);
        // nome da outra face; "verso" (true) fica só para a carta que está transformada (a tela pede a imagem do verso)
        if (c.getSecondCardFace() != null) m.put("nomeVerso", c.getSecondCardFace().getName());
        if (c instanceof PermanentView) {
            PermanentView p = (PermanentView) c;
            m.put("virada", p.isTapped());
            m.put("dano", p.getDamage());
            m.put("enjoo", p.hasSummoningSickness());
            m.put("copia", p.isCopy());
            if (p.getAttachedTo() != null) m.put("presoEm", p.getAttachedTo().toString());
            m.put("anexos", ids(p.getAttachments()));
            m.put("dono", p.getNameOwner());
            m.put("controlador", p.getNameController());
            Map<String, Object> mudou = tipoMudou(p);
            if (mudou != null) m.put("tipoMudou", mudou);
        }
        return m;
    }

    // tipos impressos das cartas que não vêm em getOriginal (cópias, verso): {supertipos, tipos, subtipos}
    static final Map<String, List<List<String>>> TIPOS_IMPRESSOS = new java.util.concurrent.ConcurrentHashMap<>();

    // ordem em que as cartas escrevem os tipos: o XMage põe o ganho no fim ("Creature Artifact")
    static final List<String> ORDEM_TIPOS = Arrays.asList("Kindred", "Tribal", "Enchantment", "Artifact", "Land", "Planeswalker", "Battle", "Creature");

    static List<String> textos(Collection<?> l) {
        List<String> r = new ArrayList<>();
        if (l != null) for (Object o : l) r.add(String.valueOf(o));
        return r;
    }

    /**
     * O tipo da permanente agora, quando um efeito o deixou diferente do que está impresso (assimilate da Borg Queen,
     * veículo tripulado, terreno que virou criatura, Blood Moon...). A imagem mostra só o impresso.
     * "tipos" e "sub" = lista de [texto, é novo]; "perdeu" = o que está impresso e não vale mais. null = nada mudou.
     */
    static Map<String, Object> tipoMudou(PermanentView p) {
        try {
            if (p.isFaceDown()) return null;   // o tipo impresso de uma carta virada para baixo é segredo
            List<List<String>> impresso = null;
            CardView o = p.getOriginal();
            boolean todosImpresso = false;
            if (o != null && p.getName() != null && p.getName().equals(o.getName())) {
                impresso = Arrays.asList(textos(o.getSuperTypes()), textos(o.getCardTypes()), textos(o.getSubTypes()));
                todosImpresso = o.getSubTypes().isAllCreatureTypes();
            } else if (!p.isToken() && p.getName() != null && !p.getName().isEmpty()) {
                // cópia ou verso: vale o que está impresso na carta que aparece na imagem
                impresso = TIPOS_IMPRESSOS.computeIfAbsent(p.getName(), n -> {
                    List<mage.cards.repository.CardInfo> l = mage.cards.repository.CardRepository.instance.findCards(n);
                    if (l.isEmpty()) return Collections.emptyList();
                    mage.cards.repository.CardInfo ci = l.get(0);
                    return Arrays.asList(textos(ci.getSupertypes()), textos(ci.getTypes()), textos(ci.getSubTypes()));
                });
            }
            if (impresso == null || impresso.isEmpty()) return null;
            List<List<String>> agora = Arrays.asList(textos(p.getSuperTypes()), textos(p.getCardTypes()), textos(p.getSubTypes()));
            agora.get(1).sort(Comparator.comparingInt(x -> { int i = ORDEM_TIPOS.indexOf(x); return i < 0 ? ORDEM_TIPOS.size() : i; }));
            List<List<Object>> tipos = new ArrayList<>(), sub = new ArrayList<>();
            List<String> perdeu = new ArrayList<>();
            boolean mudou = false;
            for (int i = 0; i < 3; i++) {
                for (String s : agora.get(i)) {
                    boolean novo = !impresso.get(i).contains(s);
                    mudou |= novo;
                    (i < 2 ? tipos : sub).add(Arrays.asList(s, novo));
                }
                for (String s : impresso.get(i)) if (!agora.get(i).contains(s)) { perdeu.add(s); mudou = true; }
            }
            // "é de todos os tipos de criatura" (Maskwood Nexus) não vem na lista; quem já tem changeling não mudou
            boolean todos = p.getSubTypes().isAllCreatureTypes() && !todosImpresso;
            if (todos && p.getRules() != null) for (String r : p.getRules()) if (r.replaceAll("<[^>]+>", "").trim().toLowerCase().startsWith("changeling")) todos = false;
            if (!mudou && !todos) return null;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tipos", tipos); m.put("sub", sub); m.put("perdeu", perdeu);
            if (todos) m.put("todos", true);
            return m;
        } catch (Exception e) { return null; }
    }

    // =====================================================================
    // Imagens (Scryfall) com cache em disco
    final Object travaScry = new Object();
    long ultimaScry = 0;

    /** Arte de emblema: a oficial do Scryfall (ex.: "Sephiroth Emblem", "The Ring"); senão, a arte da carta que o criou. */
    byte[] imagemEmblema(String nome, String ver) {
        String base = nome.replaceFirst("(?i)^emblem\\s*[-:]?\\s*", "").replaceFirst("(?i)\\s+emblem$", "").trim();
        if (base.isEmpty()) return null;
        try {
            byte[] js = baixar("https://api.scryfall.com/cards/search?include_extras=true&unique=art&q=" + enc("t:emblem \"" + base + "\""));
            if (js == null && base.contains(",")) js = baixar("https://api.scryfall.com/cards/search?include_extras=true&unique=art&q=" + enc("t:emblem \"" + base.split(",")[0] + "\""));
            if (js != null) {
                for (com.google.gson.JsonElement e : JsonParser.parseString(new String(js, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("data")) {
                    JsonObject c = e.getAsJsonObject();
                    JsonObject iu = c.has("image_uris") ? c.getAsJsonObject("image_uris") : null;
                    if (iu != null && iu.has(ver)) { byte[] b = baixar(iu.get(ver).getAsString()); if (b != null) return b; }
                }
            }
        } catch (Exception ignored) { }
        try { return baixar("https://api.scryfall.com/cards/named?fuzzy=" + enc(base) + "&format=image&version=" + ver); } catch (Exception e) { return null; }   // arte da carta que criou
    }

    void imagem(HttpExchange ex) throws IOException {
        Map<String, String> q = query(ex.getRequestURI().getRawQuery());
        String set = q.getOrDefault("s", ""), num = q.getOrDefault("n", ""), nome = q.getOrDefault("nm", "");
        boolean ficha = "1".equals(q.get("f"));
        // arte que o dono escolheu para a ficha (tela do deck → Tokens): usa exatamente essa edição/número
        boolean escolhida = ficha && "1".equals(q.get("a")) && !set.isEmpty() && !num.isEmpty();
        boolean verso = "1".equals(q.get("b")), emblema = "1".equals(q.get("e"));
        String faceVerso = verso ? "&face=back" : "";
        if (ficha) nome = nome.replaceAll("(?i)\\s+token$", "").trim();   // "Vampire Token" -> "Vampire"
        String ver = "art".equals(q.get("v")) ? "art_crop" : "normal";   // art_crop = só a arte (cartas minimizadas)
        boolean pt = "pt".equals(q.get("l")) && !ficha;   // imagem em português, quando existir
        String chave = (emblema ? "emb_" : "") + (verso ? "back_" : "") + (pt ? "pt_" : "") + (ver.equals("art_crop") ? "art_" : "") + (escolhida ? "tok_" + set + "_" + num + "_" + nome : ficha ? "tok_" + nome : set + "_" + num + "_" + nome).replaceAll("[^A-Za-z0-9_.-]", "_");
        if (chave.length() > 120) chave = chave.substring(0, 120);
        Path f = CACHE.resolve(chave + ".jpg");
        // fichas usam outro marcador de falha: as cópias (ex.: Necrotic Ooze copiada) antes falhavam e ficavam
        // marcadas para sempre; com o novo marcador elas tentam de novo, agora com a arte da carta copiada
        Path falha = CACHE.resolve(chave + (ficha ? ".falhou2" : ".falhou"));
        // a marca de falha vale 6 horas: uma queda de internet ou bloqueio do Scryfall não deixa a imagem quebrada para sempre
        try { if (Files.exists(falha) && System.currentTimeMillis() - Files.getLastModifiedTime(falha).toMillis() > 6L * 3600_000) Files.deleteIfExists(falha); } catch (Exception ignored) { }
        if (!Files.exists(f) && !Files.exists(falha)) {
            byte[] b = null;
            try {
                if (emblema) b = imagemEmblema(nome, ver);
                if (escolhida) {   // a ficha com a arte escolhida (token do Scryfall, ex.: TC21/12, ou a carta copiada)
                    b = baixar("https://api.scryfall.com/cards/" + enc(set.toLowerCase()) + "/" + enc(num) + "?format=image&version=" + ver);
                }
                if (b == null && pt && !set.isEmpty() && !num.isEmpty()) {   // mesma edição, impressão em português
                    b = baixar("https://api.scryfall.com/cards/" + enc(set.toLowerCase()) + "/" + enc(num) + "/pt?format=image&version=" + ver + faceVerso);
                }
                // a edição escolhida não existe em português: usa essa mesma edição em inglês (a arte escolhida vale mais que o idioma)
                if (b == null && pt && !set.isEmpty() && !num.isEmpty()) {
                    b = baixar("https://api.scryfall.com/cards/" + enc(set.toLowerCase()) + "/" + enc(num) + "?format=image&version=" + ver + faceVerso);
                }
                if (b == null && pt && !nome.isEmpty() && (set.isEmpty() || num.isEmpty())) {   // sem edição definida: qualquer impressão em português
                    byte[] js = baixar("https://api.scryfall.com/cards/search?unique=prints&include_multilingual=true&q=" + enc("!\"" + nome + "\" lang:pt"));
                    if (js != null) {
                        JsonObject o = JsonParser.parseString(new String(js, StandardCharsets.UTF_8)).getAsJsonObject();
                        for (com.google.gson.JsonElement e : o.getAsJsonArray("data")) {
                            JsonObject c = e.getAsJsonObject();
                            JsonObject iu = c.has("image_uris") ? c.getAsJsonObject("image_uris")
                                    : c.has("card_faces") ? c.getAsJsonArray("card_faces").get(0).getAsJsonObject().getAsJsonObject("image_uris") : null;
                            if (iu != null && iu.has(ver) && !"placeholder".equals(c.has("image_status") ? c.get("image_status").getAsString() : "")) {
                                b = baixar(iu.get(ver).getAsString());
                                if (b != null) break;
                            }
                        }
                    }
                }
                if (b == null && !ficha && !set.isEmpty() && !num.isEmpty()) {
                    b = baixar("https://api.scryfall.com/cards/" + enc(set.toLowerCase()) + "/" + enc(num) + "?format=image&version=" + ver + faceVerso);
                }
                if (b == null && !ficha && !nome.isEmpty()) {
                    b = baixar("https://api.scryfall.com/cards/named?exact=" + enc(nome) + "&format=image&version=" + ver);
                    if (b != null && !set.isEmpty() && !num.isEmpty()) {   // reserva: mostra agora, tenta a edição certa da próxima vez
                        ex.getResponseHeaders().set("Content-Type", "image/jpeg");
                        ex.getResponseHeaders().set("Cache-Control", "no-store");
                        ex.sendResponseHeaders(200, b.length);
                        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
                        return;
                    }
                }
                if (b == null && !nome.isEmpty()) {
                    byte[] js = baixar("https://api.scryfall.com/cards/search?unique=art&q=" + enc("!\"" + nome + "\" t:token"));
                    if (js != null) {
                        JsonObject o = JsonParser.parseString(new String(js, StandardCharsets.UTF_8)).getAsJsonObject();
                        // fichas de duas faces (ex.: "Dinosaur // Treasure"): usa a face com o nome certo,
                        // e dá preferência às fichas de uma face só
                        JsonObject iu = null;
                        for (com.google.gson.JsonElement e : o.getAsJsonArray("data")) {
                            JsonObject c = e.getAsJsonObject();
                            if (c.has("image_uris") && nome.equalsIgnoreCase(c.get("name").getAsString())) { iu = c.getAsJsonObject("image_uris"); break; }
                        }
                        if (iu == null) {
                            for (com.google.gson.JsonElement e : o.getAsJsonArray("data")) {
                                JsonObject c = e.getAsJsonObject();
                                if (!c.has("card_faces")) continue;
                                for (com.google.gson.JsonElement fe : c.getAsJsonArray("card_faces")) {
                                    JsonObject face = fe.getAsJsonObject();
                                    if (nome.equalsIgnoreCase(face.get("name").getAsString())) {
                                        iu = face.has("image_uris") ? face.getAsJsonObject("image_uris") : c.getAsJsonObject("image_uris");
                                        break;
                                    }
                                }
                                if (iu != null) break;
                            }
                        }
                        if (iu != null && iu.has(ver)) b = baixar(iu.get(ver).getAsString());
                    }
                }
                // ficha que é cópia de uma carta (Uurg, Mirror March, clones de ficha...): não existe ficha com esse
                // nome no Scryfall, então usa a arte da própria carta copiada (a edição que veio, senão qualquer uma)
                if (b == null && ficha && !set.isEmpty() && !num.isEmpty() && !nome.isEmpty()) {
                    // só vale se essa edição/número for mesmo a carta copiada (fichas comuns às vezes vêm com o número de outra carta)
                    byte[] js = baixar("https://api.scryfall.com/cards/" + enc(set.toLowerCase()) + "/" + enc(num));
                    if (js != null) {
                        JsonObject c = JsonParser.parseString(new String(js, StandardCharsets.UTF_8)).getAsJsonObject();
                        String nc = c.has("name") ? c.get("name").getAsString() : "";
                        JsonObject iu = c.has("image_uris") ? c.getAsJsonObject("image_uris")
                                : c.has("card_faces") ? c.getAsJsonArray("card_faces").get(0).getAsJsonObject().getAsJsonObject("image_uris") : null;
                        if ((nc.equalsIgnoreCase(nome) || nc.toLowerCase().startsWith(nome.toLowerCase() + " //")) && iu != null && iu.has(ver)) b = baixar(iu.get(ver).getAsString());
                    }
                }
                if (b == null && ficha && !nome.isEmpty()) {
                    b = baixar("https://api.scryfall.com/cards/named?exact=" + enc(nome) + "&format=image&version=" + ver);
                }
            } catch (Exception e) {
                b = null;
            }
            if (b != null) Files.write(f, b);
            else Files.write(falha, new byte[0]);
        }
        if (Files.exists(f)) {
            byte[] b = Files.readAllBytes(f);
            ex.getResponseHeaders().set("Content-Type", "image/jpeg");
            ex.getResponseHeaders().set("Cache-Control", "max-age=604800");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
        } else {
            ex.sendResponseHeaders(404, -1);
        }
        ex.close();
    }

    byte[] baixar(String url) {
        synchronized (travaScry) {   // Scryfall pede no máximo ~10 pedidos/segundo
            long espera = 120 - (System.currentTimeMillis() - ultimaScry);
            if (espera > 0) {
                try { Thread.sleep(espera); } catch (InterruptedException ignored) { }
            }
            ultimaScry = System.currentTimeMillis();
        }
        try {
            String atual = url;
            for (int i = 0; i < 4; i++) {
                HttpURLConnection c = (HttpURLConnection) new URL(atual).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", "MesaXMage/0.1");
                c.setRequestProperty("Accept", "*/*");
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    atual = c.getHeaderField("Location");
                    continue;
                }
                if (code != 200) return null;
                try (InputStream in = c.getInputStream()) {
                    return readAll(in);
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    static String enc(String s) throws UnsupportedEncodingException {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    static Map<String, String> query(String q) throws UnsupportedEncodingException {
        Map<String, String> m = new HashMap<>();
        if (q == null) return m;
        for (String par : q.split("&")) {
            int i = par.indexOf('=');
            if (i > 0) m.put(URLDecoder.decode(par.substring(0, i), "UTF-8"), URLDecoder.decode(par.substring(i + 1), "UTF-8"));
        }
        return m;
    }

    /** Memória do servidor de regras: a IA simula partidas inteiras e, com a mesa cheia, 1,5 GB acabava (a partida travava).
     *  Usa 1/4 da memória do PC, entre 1,5 e 3 GB. */
    static int memoriaServidorMb() {
        try {
            java.lang.management.OperatingSystemMXBean os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            long total = ((com.sun.management.OperatingSystemMXBean) os).getTotalPhysicalMemorySize() / (1024 * 1024);
            return (int) Math.max(2048, Math.min(6144, total / 4));   // um quarto da RAM, entre 2 e 6 GB (é teto, não reserva)
        } catch (Throwable t) { return 2048; }
    }
}
