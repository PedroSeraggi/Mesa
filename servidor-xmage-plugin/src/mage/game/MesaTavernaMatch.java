package mage.game;

import mage.game.match.MatchImpl;
import mage.game.match.MatchOptions;
import mage.game.mulligan.Mulligan;

/** Commander Free For All com a regra da Taverna escolhida. O modo vem no nome da mesa: "Taverna · <modo> · ...". */
public class MesaTavernaMatch extends MatchImpl {

    public MesaTavernaMatch(MatchOptions options) {
        super(options);
    }

    @Override
    public void startGame() throws GameException {
        int vida = options.isCustomStartLifeEnabled() ? options.getCustomStartLife() : 40;
        Mulligan mulligan = options.getMulliganType().getMulligan(options.getFreeMulligans());
        int mao = options.isCustomStartHandSizeEnabled() ? options.getCustomStartHandSize() : 7;
        MesaTavernaJogo game = new MesaTavernaJogo(options.getAttackOption(), options.getRange(), mulligan, vida, mao, MesaTavernaJogo.modoDoNome(options.getName()));
        for (mage.game.match.MatchPlayer mp : players) {
            String dn = mp.getDeck() == null ? null : mp.getDeck().getName();
            if (dn != null && dn.startsWith("bolsa:")) game.coresBolsa.put(mp.getName(), dn.substring(6));
            if ("vilao".equals(dn)) game.vilaoNome = mp.getName();
        }
        game.setStartMessage(this.createGameStartMessage());
        initGame(game);
        games.add(game);
    }
}
