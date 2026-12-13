package com.findparty.api.model.party;

/** NAO_INFORMADA só vale para festas importadas cujo provedor não informa a classificação. */
public enum AgeRating {
    LIVRE(0), CATORZE(14), DEZESSEIS(16), DEZOITO(18), NAO_INFORMADA(0);

    private final int minimumAge;

    AgeRating(int minimumAge) {
        this.minimumAge = minimumAge;
    }

    public int minimumAge() {
        return minimumAge;
    }
}
