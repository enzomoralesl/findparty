package com.findparty.api.repository.export;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserDataExport.AttendanceItem;
import com.findparty.api.dto.response.user.UserDataExport.CommentItem;
import com.findparty.api.dto.response.user.UserDataExport.PartyItem;
import com.findparty.api.dto.response.user.UserDataExport.PostItem;
import com.findparty.api.dto.response.user.UserDataExport.RatingItem;
import com.findparty.api.dto.response.user.UserDataExport.ReportItem;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Consultas somente leitura para a exportação dos dados do usuário (LGPD). Cada lista traz os itens mais
 * recentes, até {@value #LIMIT}.
 */
@Repository
public class DataExportRepository {

    static final int LIMIT = 5000;

    private final JdbcClient jdbc;

    public DataExportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> following(Long userId) {
        return usernames("""
                select u.username from follows f join users u on u.id = f.followee_id
                where f.follower_id = :id and u.deleted_at is null order by f.created_at desc limit 5000
                """, userId);
    }

    public List<String> followers(Long userId) {
        return usernames("""
                select u.username from follows f join users u on u.id = f.follower_id
                where f.followee_id = :id and u.deleted_at is null order by f.created_at desc limit 5000
                """, userId);
    }

    public List<String> blockedUsers(Long userId) {
        return usernames("""
                select u.username from user_blocks b join users u on u.id = b.blocked_id
                where b.blocker_id = :id and u.deleted_at is null order by b.created_at desc limit 5000
                """, userId);
    }

    public List<String> followedVenues(Long userId) {
        return usernames("""
                select v.name from venue_follows f join venues v on v.id = f.venue_id
                where f.user_id = :id order by f.created_at desc limit 5000
                """, userId);
    }

    public List<PartyItem> likedParties(Long userId) {
        return jdbc.sql("""
                        select p.public_id, p.title, l.created_at from party_likes l join parties p on p.id = l.party_id
                        where l.user_id = :id order by l.created_at desc limit 5000
                        """)
                .param("id", userId)
                .query((rs, n) -> new PartyItem(uuid(rs, 1), rs.getString(2), instant(rs, 3)))
                .list();
    }

    public List<PartyItem> favoriteParties(Long userId) {
        return jdbc.sql("""
                        select p.public_id, p.title, f.created_at from favorites f join parties p on p.id = f.party_id
                        where f.user_id = :id order by f.created_at desc limit 5000
                        """)
                .param("id", userId)
                .query((rs, n) -> new PartyItem(uuid(rs, 1), rs.getString(2), instant(rs, 3)))
                .list();
    }

    public List<AttendanceItem> attendances(Long userId) {
        return jdbc.sql("""
                        select p.public_id, p.title, a.status, a.created_at
                        from attendances a join parties p on p.id = a.party_id
                        where a.user_id = :id order by a.created_at desc limit 5000
                        """)
                .param("id", userId)
                .query((rs, n) -> new AttendanceItem(uuid(rs, 1), rs.getString(2), rs.getString(3), instant(rs, 4)))
                .list();
    }

    public List<RatingItem> ratings(Long userId) {
        return jdbc.sql("""
                        select p.public_id, p.title, r.score, r.text, r.created_at
                        from ratings r join parties p on p.id = r.party_id
                        where r.user_id = :id order by r.created_at desc limit 5000
                        """)
                .param("id", userId)
                .query((rs, n) -> new RatingItem(uuid(rs, 1), rs.getString(2), rs.getInt(3), rs.getString(4),
                        instant(rs, 5)))
                .list();
    }

    public List<PostItem> posts(Long userId) {
        return jdbc.sql("""
                        select o.public_id, p.public_id, o.text, o.created_at
                        from posts o join parties p on p.id = o.party_id
                        where o.author_id = :id and o.deleted_at is null order by o.created_at desc limit 5000
                        """)
                .param("id", userId)
                .query((rs, n) -> new PostItem(uuid(rs, 1), uuid(rs, 2), rs.getString(3), instant(rs, 4)))
                .list();
    }

    public List<CommentItem> comments(Long userId) {
        return jdbc.sql("""
                        select c.public_id, c.text, c.created_at from comments c
                        where c.author_id = :id and c.deleted_at is null order by c.created_at desc limit 5000
                        """)
                .param("id", userId)
                .query((rs, n) -> new CommentItem(uuid(rs, 1), rs.getString(2), instant(rs, 3)))
                .list();
    }

    public List<ReportItem> reports(Long userId) {
        return jdbc.sql("""
                        select r.target_type, r.target_public_id, r.reason, r.status, r.created_at from reports r
                        where r.reporter_id = :id order by r.created_at desc limit 5000
                        """)
                .param("id", userId)
                .query((rs, n) -> new ReportItem(rs.getString(1), uuid(rs, 2), rs.getString(3), rs.getString(4),
                        instant(rs, 5)))
                .list();
    }

    private List<String> usernames(String sql, Long userId) {
        return jdbc.sql(sql).param("id", userId).query(String.class).list();
    }

    private static UUID uuid(ResultSet rs, int column) throws SQLException {
        return rs.getObject(column, UUID.class);
    }

    private static Instant instant(ResultSet rs, int column) throws SQLException {
        return rs.getTimestamp(column).toInstant();
    }
}
