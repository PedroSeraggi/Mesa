package mage.game;

import mage.game.match.MatchType;

/** Tipo de jogo "Commander Gigante Mesa": 2 contra 2 no estilo Two-Headed Giant (ver MesaGiganteJogo). */
public class MesaGiganteType extends MatchType {

    public MesaGiganteType() {
        this.name = "Commander Gigante Mesa";
        this.maxPlayers = 4;
        this.minPlayers = 4;
        this.numTeams = 0;
        this.useAttackOption = true;
        this.useRange = true;
        this.sideboardingAllowed = false;
    }

    protected MesaGiganteType(final MesaGiganteType mt) {
        super(mt);
    }

    @Override
    public MesaGiganteType copy() {
        return new MesaGiganteType(this);
    }
}
