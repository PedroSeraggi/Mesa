package mage.game;

import mage.game.match.MatchOptions;

/** Partida do Two-Headed Giant (ver MesaCabecasJogo). Os times e a ordem dos lugares são os mesmos do 2v2 Gigante. */
public class MesaCabecasMatch extends MesaGiganteMatch {

    public MesaCabecasMatch(MatchOptions options) { super(options); }

    @Override
    public void startGame() throws GameException {
        int vida = options.isCustomStartLifeEnabled() ? options.getCustomStartLife() : 60;
        int mao = options.isCustomStartHandSizeEnabled() ? options.getCustomStartHandSize() : 7;
        MesaCabecasJogo game = new MesaCabecasJogo(options.getAttackOption(), options.getRange(), options.getMulliganType().getMulligan(options.getFreeMulligans()), vida, mao);
        game.setStartMessage(this.createGameStartMessage());
        initGame(game);
        games.add(game);
    }
}
