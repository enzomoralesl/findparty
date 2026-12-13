package com.findparty.api.repository.user;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Limpeza do que uma conta excluída deixa para trás, sempre ajustando os contadores denormalizados na mesma
 * instrução. Roda dentro da transação da exclusão.
 */
@Repository
public class AccountCleanupRepository {

    private final JdbcClient jdbc;

    public AccountCleanupRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Remove os likes do usuário e desconta-os de {@code parties.like_count}. */
    public int removeLikes(Long userId) {
        run("""
                update parties set like_count = greatest(like_count - 1, 0)
                where id in (select party_id from party_likes where user_id = :userId)
                """, userId);
        return run("delete from party_likes where user_id = :userId", userId);
    }

    /** Remove os favoritos do usuário e desconta-os de {@code parties.favorite_count}. */
    public int removeFavorites(Long userId) {
        run("""
                update parties set favorite_count = greatest(favorite_count - 1, 0)
                where id in (select party_id from favorites where user_id = :userId)
                """, userId);
        return run("delete from favorites where user_id = :userId", userId);
    }

    /** Remove as presenças "vou" (as futuras) e desconta-as de {@code parties.going_count}. */
    public int removeGoing(Long userId) {
        run("""
                update parties set going_count = greatest(going_count - 1, 0)
                where id in (select party_id from attendances where user_id = :userId and status = 'GOING')
                """, userId);
        return run("delete from attendances where user_id = :userId and status = 'GOING'", userId);
    }

    /** Deixa de seguir os locais e desconta de {@code venues.follower_count}. */
    public int removeVenueFollows(Long userId) {
        run("""
                update venues set follower_count = greatest(follower_count - 1, 0)
                where id in (select venue_id from venue_follows where user_id = :userId)
                """, userId);
        return run("delete from venue_follows where user_id = :userId", userId);
    }

    /** Apaga as entradas do feed geradas pelo usuário. */
    public int removeActivities(Long userId) {
        return run("delete from activities where actor_id = :userId", userId);
    }

    /** Menções à conta excluída deixam de ligar ao perfil; o texto continua como foi escrito. */
    public int removeMentionsOf(Long userId) {
        return run("delete from mentions where mentioned_user_id = :userId", userId);
    }

    private int run(String sql, Long userId) {
        return jdbc.sql(sql).param("userId", userId).update();
    }
}
