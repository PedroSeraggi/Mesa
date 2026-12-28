package mesa.testes;

import org.junit.Assert;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** O que os plugins pegam por reflexão continua existindo no XMage instalado? Rode antes de trocar de versão. */
public class CamposTest {

    /** campos que a Mesa usa por reflexão: classe, nome, tipo */
    static final String[][] CAMPOS = {
            {"mage.game.GameState", "combat", "mage.game.combat.Combat"},
            {"mage.game.GameState", "turnMods", "mage.game.turn.TurnMods"},
            {"mage.game.combat.Combat", "attackersTappedByAttack", "java.util.HashSet"},
            {"mage.players.PlayerImpl", "life", "int"},
            // MesaCabecasConexao: do jogo até o servidor
            {"mage.game.events.PlayerQueryEventSource", "dispatcher", "mage.game.events.EventDispatcher"},
            {"mage.game.events.EventDispatcher", "listeners", "java.util.List"},
            {"mage.server.game.GameController", "managerFactory", "mage.server.managers.ManagerFactory"},
            {"mage.server.game.GameController", "userPlayerMap", "java.util.concurrent.ConcurrentMap"},
            {"mage.players.PlayerImpl", "counters", "mage.counters.Counters"},
            // MesaCabecasEfeitos: de quem é a carta que pergunta de quem é o turno
            {"mage.game.GameState", "effects", "mage.abilities.effects.ContinuousEffects"},
            {"mage.game.GameState", "triggers", "mage.abilities.TriggeredAbilities"},
            {"mage.abilities.effects.ContinuousEffects", "asThoughEffectsMap", "java.util.Map"},
            {"mage.abilities.effects.ContinuousEffects", "layeredEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "continuousRuleModifyingEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "replacementEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "preventionEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "requirementEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "restrictionEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "restrictionUntapNotMoreThanEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "costModificationEffects", "mage.abilities.effects.ContinuousEffectsList"},
            {"mage.abilities.effects.ContinuousEffects", "spliceCardEffects", "mage.abilities.effects.ContinuousEffectsList"},
            // MesaJornadaJogo (A Jornada, ainda em teste)
            {"mage.game.permanent.PermanentImpl", "damage", "int"},
            {"mage.game.permanent.PermanentImpl", "controlledFromStartOfControllerTurn", "boolean"},
    };

    static final java.util.Set<String> TROCADOS = new java.util.HashSet<>(java.util.Arrays.asList("combat", "turnMods", "life",
            "effects", "triggers", "layeredEffects", "continuousRuleModifyingEffects", "replacementEffects", "preventionEffects", "requirementEffects", "restrictionEffects", "restrictionUntapNotMoreThanEffects", "costModificationEffects", "spliceCardEffects"));

    @Test
    public void camposExistemEPodemSerTrocados() throws Exception {
        for (String[] c : CAMPOS) {
            Field f = Class.forName(c[0]).getDeclaredField(c[1]);
            Assert.assertEquals(c[0] + "." + c[1], c[2], f.getType().getName());
            // os que são trocados não podem ser finais; os outros são só lidos, ou listas mexidas por dentro
            if (TROCADOS.contains(c[1])) Assert.assertFalse(c[0] + "." + c[1] + " virou final", Modifier.isFinal(f.getModifiers()));
            f.setAccessible(true);
        }
    }

    /** MesaCabecasEfeitos chama este, que é privado, e os nomes de classe são os das cartas que falam do turno de outro jogador */
    @Test
    public void gatilhosECartasDeEfeitos() throws Exception {
        Assert.assertNotNull(mage.abilities.TriggeredAbilities.class.getDeclaredMethod("checkTrigger", mage.abilities.TriggeredAbility.class, mage.game.events.GameEvent.class, mage.game.Game.class));
        for (String c : new String[]{"d.DefenseGridCostModificationEffect", "s.ShareTheSpoilsPlayExiledCardEffect", "w.WeftwalkingEffect"}) Assert.assertNotNull(Class.forName("mage.cards." + c));
    }

    /** todo getDeclaredField("...") dos plugins precisa estar na lista de cima */
    @Test
    public void listaCobreOsPlugins() throws Exception {
        Path src = Paths.get(System.getProperty("mesa.plugin"), "src");
        List<Path> arqs;
        try (Stream<Path> s = Files.walk(src)) { arqs = s.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList()); }
        int vistos = 0;
        Pattern pt = Pattern.compile("([\\w.]+)\\.class\\.getDeclaredField\\(\"(\\w+)\"\\)");
        for (Path p : arqs) {
            String txt = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
            Matcher m = pt.matcher(txt);
            int achados = 0;
            while (m.find()) {
                achados++;
                String classe = m.group(1).substring(m.group(1).lastIndexOf('.') + 1), campo = m.group(2);
                boolean tem = false;
                for (String[] c : CAMPOS) tem |= c[0].endsWith("." + classe) && c[1].equals(campo);
                Assert.assertTrue(p.getFileName() + " usa " + classe + "." + campo + ", que não está em CamposTest.CAMPOS", tem);
            }
            Assert.assertEquals(p.getFileName() + ": getDeclaredField num formato que este teste não reconhece", txt.split("getDeclaredField\\(", -1).length - 1, achados);
            vistos += achados;
        }
        Assert.assertTrue("não achei nenhum uso de reflexão: o teste parou de olhar os arquivos certos?", vistos > 0);
    }
}
