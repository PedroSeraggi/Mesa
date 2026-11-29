package mage.game;

import mage.game.match.MatchType;

/** Tipo de jogo "Commander Taverna Mesa": Commander com uma regra da Taverna para todos (ver MesaTavernaJogo). */
public class MesaTavernaType extends MatchType {

    public MesaTavernaType() {
        this.name = "Commander Taverna Mesa";
        this.maxPlayers = 10;
        this.minPlayers = 2;
        this.numTeams = 0;
        this.useAttackOption = true;
        this.useRange = true;
        this.sideboardingAllowed = false;
    }

    protected MesaTavernaType(final MesaTavernaType mt) {
        super(mt);
    }

    @Override
    public MesaTavernaType copy() {
        return new MesaTavernaType(this);
    }
}
