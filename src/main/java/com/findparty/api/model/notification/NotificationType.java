package com.findparty.api.model.notification;

public enum NotificationType {
    /** Alguém começou a me seguir. */
    NEW_FOLLOWER,
    /** Alguém pediu para seguir a minha conta privada. */
    FOLLOW_REQUEST,
    /** O dono de uma conta privada aceitou o meu pedido para segui-lo. */
    FOLLOW_ACCEPTED,
    /** Responderam a um comentário meu. */
    COMMENT_REPLY,
    /** Comentaram em um post meu. */
    POST_COMMENT,
    /** Fui mencionado num comentário; {@code targetId} é o comentário de topo da conversa. */
    COMMENT_MENTION,
    /** Fui mencionado num post; {@code targetId} é o post. */
    POST_MENTION,
    /** Uma festa que organizo recebeu avaliação. */
    PARTY_RATED,
    /** O organizador respondeu à minha avaliação. */
    RATING_REPLY,
    /** Uma avaliação que respondi foi editada: a minha resposta ficou desatualizada. */
    RATING_EDITED,
    /** Uma festa em que marquei "vou" ou que favoritei mudou de local. */
    PARTY_CHANGED,
    /** A festa mudou de data (remarcação ou edição da data). */
    PARTY_RESCHEDULED,
    PARTY_POSTPONED,
    PARTY_CANCELLED,
    /** O organizador foi suspenso e a festa está fora do ar. */
    PARTY_SUSPENDED,
    /** A festa suspensa voltou ao ar. */
    PARTY_RESUMED,
    /** Lembrete: a festa em que marquei "vou" começa em breve. */
    PARTY_REMINDER,
    /** Um local que sigo anunciou uma festa. */
    NEW_PARTY_AT_VENUE,
    /**
     * A festa foi retirada do ar pela moderação. Vai para o organizador e para quem marcou "vou" ou
     * favoritou; para estes últimos a notificação traz só o título e a data (sem link).
     */
    PARTY_REMOVED,
    ORGANIZER_REQUEST_APPROVED,
    ORGANIZER_REQUEST_REJECTED,
    PARTY_CLAIM_APPROVED,
    PARTY_CLAIM_REJECTED
}
