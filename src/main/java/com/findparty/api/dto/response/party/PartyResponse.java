package com.findparty.api.dto.response.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.PartyOrigin;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.party.PriceType;
import org.jspecify.annotations.Nullable;

/**
 * Detalhe da festa. {@code viewer} só vem quando há usuário autenticado. {@code statusReason} é o motivo do
 * cancelamento, do adiamento ou da remoção. {@code stale}: festa importada que o provedor deixou de listar.
 */
public record PartyResponse(UUID id,
                            String title,
                            @Nullable String description,
                            Instant startsAt,
                            Instant endsAt,
                            String timezone,
                            Venue venue,
                            PriceType pricing,
                            @Nullable BigDecimal priceMin,
                            @Nullable BigDecimal priceMax,
                            String currency,
                            boolean free,
                            AgeRating ageRating,
                            @Nullable String ticketUrl,
                            List<String> imageUrls,
                            List<GenreResponse> genres,
                            List<String> lineup,
                            @Nullable UserSummary organizer,
                            PartyStatus status,
                            @Nullable String statusReason,
                            PartyOrigin origin,
                            @Nullable String provider,
                            @Nullable String externalUrl,
                            boolean stale,
                            @Nullable UUID seriesId,
                            Stats stats,
                            @Nullable ViewerState viewer,
                            Instant createdAt,
                            Instant updatedAt) {

    /** {@code id} só vem quando a festa acontece em um local cadastrado. */
    public record Venue(@Nullable UUID id, String name, @Nullable String address, String city,
                        double latitude, double longitude) {
    }

    public record Stats(int likeCount, int favoriteCount, int goingCount,
                        @Nullable Double ratingAverage, int ratingCount) {
    }

    /**
     * {@code myRating} e {@code myRatingText}: a avaliação de quem está vendo. {@code canMarkGoing},
     * {@code canMarkAttended} e {@code canRate}: o que o estado e os prazos da festa permitem agora, para o
     * cliente não repetir as regras; a ação ainda pode ser recusada por regras da conta (idade, conta nova).
     */
    public record ViewerState(boolean liked, boolean favorited, @Nullable AttendanceStatus attendance,
                              @Nullable Integer myRating, @Nullable String myRatingText, boolean canEdit,
                              boolean canMarkGoing, boolean canMarkAttended, boolean canRate) {
    }
}
