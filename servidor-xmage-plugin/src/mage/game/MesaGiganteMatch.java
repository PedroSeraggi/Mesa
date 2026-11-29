package mage.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mage.game.match.MatchImpl;
import mage.game.match.MatchOptions;
import mage.game.match.MatchPlayer;
import mage.game.mulligan.Mulligan;
import mage.util.RandomUtil;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

/**
 * 2v2 Gigante da Mesa: a ordem fica time A, time A, time B, time B (os dois de um time jogam em seguida).
 * Os times: contra bots, os humanos são um time; online, vêm do arquivo times/<mesa>.json (o servidor de amigos grava).
 */
public class MesaGiganteMatch extends MatchImpl {

    public MesaGiganteMatch(MatchOptions options) {
        super(options);
    }

    @Override
    protected void shufflePlayers() {
        List<MatchPlayer> a = new ArrayList<>(), b = new ArrayList<>();
        List<MatchPlayer> humanos = new ArrayList<>(), bots = new ArrayList<>();
        for (MatchPlayer mp : players) (mp.getPlayer().isHuman() ? humanos : bots).add(mp);
        if (!bots.isEmpty() && humanos.size() == 2 && bots.size() == 2) { a.addAll(humanos); b.addAll(bots); }
        else if (!bots.isEmpty()) {   // 1 humano + 3 bots: o humano e um bot contra dois bots
            a.addAll(humanos); for (MatchPlayer mp : bots) (a.size() < 2 ? a : b).add(mp);
        } else {
            Set<String> timeA = lerTimeA();
            if (timeA == null) { List<MatchPlayer> l = new ArrayList<>(players); Collections.shuffle(l, RandomUtil.getRandom()); a.addAll(l.subList(0, 2)); b.addAll(l.subList(2, l.size())); }
            else for (MatchPlayer mp : players) (timeA.contains(mp.getName()) ? a : b).add(mp);
        }
        if (a.size() != 2 || b.size() != 2) { super.shufflePlayers(); return; }
        Collections.shuffle(a, RandomUtil.getRandom());
        Collections.shuffle(b, RandomUtil.getRandom());
        boolean aPrimeiro = RandomUtil.nextBoolean();
        players.clear();
        if (aPrimeiro) { players.addAll(a); players.addAll(b); } else { players.addAll(b); players.addAll(a); }
    }

    private Set<String> lerTimeA() {
        try {
            if (tableId == null) return null;
            Path f = Paths.get("times", tableId + ".json");
            if (!Files.exists(f)) return null;
            JsonObject o = JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray arr = o.getAsJsonArray("timeA");
            Set<String> s = new HashSet<>();
            for (JsonElement e : arr) s.add(e.getAsString());
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void startGame() throws GameException {
        int vida = options.isCustomStartLifeEnabled() ? options.getCustomStartLife() : 60;
        Mulligan mulligan = options.getMulliganType().getMulligan(options.getFreeMulligans());
        int mao = options.isCustomStartHandSizeEnabled() ? options.getCustomStartHandSize() : 7;
        MesaGiganteJogo game = new MesaGiganteJogo(options.getAttackOption(), options.getRange(), mulligan, vida, mao);
        game.setStartMessage(this.createGameStartMessage());
        initGame(game);
        games.add(game);
    }
}
