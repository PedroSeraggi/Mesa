package mage.game;

import mage.game.match.MatchType;

/** Tipo de jogo "Commander Two-Headed Mesa": 2 contra 2 com turno do time (ver MesaCabecasJogo). */
public class MesaCabecasType extends MatchType {

    public MesaCabecasType() {
        this.name = "Commander Two-Headed Mesa";
        this.maxPlayers = 4;
        this.minPlayers = 4;
        this.numTeams = 0;
        this.useAttackOption = true;
        this.useRange = true;
        this.sideboardingAllowed = false;
    }

    protected MesaCabecasType(final MesaCabecasType mt) { super(mt); }

    @Override
    public MesaCabecasType copy() { return new MesaCabecasType(this); }
}
