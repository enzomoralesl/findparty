package com.findparty.api.dto.response.user;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** Cópia dos dados pessoais do usuário (portabilidade, LGPD art. 18). Cada lista é limitada a 5.000 itens. */
public record UserDataExport(Instant generatedAt,
                             UserProfileResponse profile,
                             @Nullable Instant termsAcceptedAt,
                             @Nullable String termsVersion,
                             List<String> following,
                             List<String> followers,
                             List<String> blockedUsers,
                             List<String> followedVenues,
                             List<PartyItem> likedParties,
                             List<PartyItem> favoriteParties,
                             List<AttendanceItem> attendances,
                             List<RatingItem> ratings,
                             List<PostItem> posts,
                             List<CommentItem> comments,
                             List<ReportItem> reports) {

    public record PartyItem(UUID partyId, String partyTitle, Instant at) {
    }

    public record AttendanceItem(UUID partyId, String partyTitle, String status, Instant at) {
    }

    public record RatingItem(UUID partyId, String partyTitle, int score, @Nullable String text, Instant at) {
    }

    public record PostItem(UUID id, UUID partyId, String text, Instant at) {
    }

    public record CommentItem(UUID id, String text, Instant at) {
    }

    public record ReportItem(String targetType, UUID targetId, String reason, String status, Instant at) {
    }
}
