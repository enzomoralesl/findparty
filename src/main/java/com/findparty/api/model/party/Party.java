package com.findparty.api.model.party;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import com.findparty.api.model.user.User;
import com.findparty.api.model.venue.Venue;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Point;

/**
 * Festa. Os contadores (likes, favoritos, presença, avaliações, trending) são mantidos por UPDATEs
 * atômicos no banco; por isso são {@code insertable = false, updatable = false}: o Hibernate nunca os
 * sobrescreve com um valor desatualizado ao salvar a entidade.
 */
@Entity
@Table(name = "parties")
public class Party extends BaseEntity {

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(nullable = false)
    private String title = "";

    private @Nullable String description;

    @Column(nullable = false)
    private Instant startsAt = Instant.EPOCH;

    @Column(nullable = false)
    private Instant endsAt = Instant.EPOCH;

    @Column(nullable = false)
    private String timezone = "America/Sao_Paulo";

    /** Local cadastrado, quando houver. Nome, endereço, cidade e coordenadas ficam copiados na festa. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venue_id")
    private @Nullable Venue venue;

    @Column(nullable = false)
    private String venueName = "";

    private @Nullable String address;

    @Column(nullable = false)
    private String city = "";

    @Column(nullable = false)
    private String cityNormalized = "";

    @Column(nullable = false, columnDefinition = "geometry(Point,4326)")
    private @Nullable Point location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PriceType priceType = PriceType.UNKNOWN;

    private @Nullable BigDecimal priceMin;

    private @Nullable BigDecimal priceMax;

    @Column(nullable = false)
    private String currency = "BRL";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AgeRating ageRating = AgeRating.DEZOITO;

    private @Nullable String ticketUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organizer_id")
    private @Nullable User organizer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PartyStatus status = PartyStatus.RASCUNHO;

    /** Motivo do cancelamento, do adiamento ou da remoção pela moderação. */
    private @Nullable String statusReason;

    /** Status que a festa tinha ao ser suspensa (organizador banido), para a volta. */
    @Enumerated(EnumType.STRING)
    private @Nullable PartyStatus suspendedFrom;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private PartyOrigin origin = PartyOrigin.MANUAL;

    @Column(updatable = false)
    private @Nullable String provider;

    @Column(updatable = false)
    private @Nullable String externalId;

    private @Nullable String externalUrl;

    private @Nullable Instant lastSyncedAt;

    private int missedSyncs;

    private boolean syncLocked;

    /** Festas geradas por repetição (semanal, quinzenal, mensal) compartilham a mesma série. */
    private @Nullable UUID seriesId;

    /** Título, local, cidade, line-up e descrição em minúsculas e sem acento, para a busca por texto. */
    @Column(nullable = false)
    private String searchText = "";

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "party_genres",
            joinColumns = @JoinColumn(name = "party_id"),
            inverseJoinColumns = @JoinColumn(name = "genre_id"))
    private Set<Genre> genres = new LinkedHashSet<>();

    /** Chave do storage ou URL absoluta (imagens de festas importadas). Posição 0 = capa. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "party_images", joinColumns = @JoinColumn(name = "party_id"))
    @OrderColumn(name = "position")
    @Column(name = "image_ref", nullable = false)
    private List<String> images = new ArrayList<>();

    /** Atrações, na ordem de destaque. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "party_lineup", joinColumns = @JoinColumn(name = "party_id"))
    @OrderColumn(name = "position")
    @Column(name = "artist_name", nullable = false)
    private List<String> lineup = new ArrayList<>();

    @Column(insertable = false, updatable = false)
    private int likeCount;

    @Column(insertable = false, updatable = false)
    private int favoriteCount;

    @Column(insertable = false, updatable = false)
    private int goingCount;

    @Column(insertable = false, updatable = false)
    private int ratingCount;

    @Column(insertable = false, updatable = false)
    private int ratingSum;

    @Column(insertable = false, updatable = false)
    private double trendingScore;

    protected Party() {
    }

    public static Party manual(User organizer) {
        Party p = new Party();
        p.origin = PartyOrigin.MANUAL;
        p.organizer = organizer;
        return p;
    }

    public static Party imported(String provider, String externalId) {
        Party p = new Party();
        p.origin = PartyOrigin.IMPORTADA;
        p.provider = provider;
        p.externalId = externalId;
        p.status = PartyStatus.PUBLICADA;
        return p;
    }

    public boolean isImported() {
        return origin == PartyOrigin.IMPORTADA;
    }

    public boolean isOwnedBy(Long userId) {
        return organizer != null && organizer.getId().equals(userId);
    }

    /** Aceita "vou": publicada que ainda não terminou, ou adiada (a data original não importa mais). */
    public boolean acceptsGoing(Instant now) {
        return status == PartyStatus.ADIADA || (status == PartyStatus.PUBLICADA && !hasEnded(now));
    }

    /** A festa aconteceu, já terminou e o prazo contado do término ({@code window}) ainda não venceu. */
    public boolean isWithinWindowAfterEnd(Instant now, Duration window) {
        return status.isPublic() && !status.didNotHappen() && hasEnded(now) && !now.isAfter(endsAt.plus(window));
    }

    public boolean hasEnded(Instant now) {
        return !endsAt.isAfter(now);
    }

    public boolean isFree() {
        return priceType == PriceType.FREE;
    }

    public @Nullable Double getRatingAverage() {
        return ratingCount == 0 ? null : Math.round((double) ratingSum / ratingCount * 100.0) / 100.0;
    }

    public void publish() {
        this.status = PartyStatus.PUBLICADA;
        this.statusReason = null;
    }

    public void cancel(@Nullable String reason) {
        this.status = PartyStatus.CANCELADA;
        this.statusReason = reason;
        this.suspendedFrom = null;
    }

    /** Adia sem nova data: a festa sai das buscas até ser remarcada. */
    public void postpone(@Nullable String reason) {
        this.status = PartyStatus.ADIADA;
        this.statusReason = reason;
    }

    /** Organizador banido: a festa sai do ar para novas presenças até ele ser reativado. */
    public void suspend(@Nullable String reason) {
        this.suspendedFrom = status;
        this.status = PartyStatus.SUSPENSA;
        this.statusReason = reason;
    }

    /** Organizador reativado: a festa volta ao status que tinha antes da suspensão. */
    public void resume() {
        this.status = suspendedFrom == null ? PartyStatus.PUBLICADA : suspendedFrom;
        this.suspendedFrom = null;
        this.statusReason = null;
    }

    /** Remarca uma festa adiada e a devolve às buscas. */
    public void reschedule(Instant newStartsAt, Instant newEndsAt) {
        this.startsAt = newStartsAt;
        this.endsAt = newEndsAt;
        this.status = PartyStatus.PUBLICADA;
        this.statusReason = null;
    }

    public void markEnded() {
        this.status = PartyStatus.ENCERRADA;
    }

    /** Retira a festa do ar: deixa de ser visível para o público. */
    public void removeByModeration(@Nullable String reason) {
        this.status = PartyStatus.REMOVIDA;
        this.statusReason = reason;
    }

    /** Usado quando a reivindicação de uma festa importada é aprovada. */
    public void assignOrganizer(User newOrganizer) {
        this.organizer = newOrganizer;
    }

    public void markSynced(Instant now, @Nullable String externalUrl) {
        this.lastSyncedAt = now;
        this.missedSyncs = 0;
        this.externalUrl = externalUrl;
    }

    public void lockSync() {
        this.syncLocked = true;
    }

    public void replaceGenres(Set<Genre> newGenres) {
        this.genres.clear();
        this.genres.addAll(newGenres);
    }

    public void replaceImages(List<String> newImages) {
        this.images.clear();
        this.images.addAll(newImages);
    }

    public void replaceLineup(List<String> newLineup) {
        this.lineup.clear();
        this.lineup.addAll(newLineup);
    }

    /** Local avulso, informado na própria festa. */
    public void placeAt(String venueName, @Nullable String address, String city, String cityNormalized, Point location) {
        this.venue = null;
        this.venueName = venueName;
        this.address = address;
        this.city = city;
        this.cityNormalized = cityNormalized;
        this.location = location;
    }

    /** Local cadastrado: os dados de endereço são copiados para a festa (usados nas buscas). */
    public void placeAt(Venue venue) {
        this.venue = venue;
        this.venueName = venue.getName();
        this.address = venue.getAddress();
        this.city = venue.getCity();
        this.cityNormalized = venue.getCityNormalized();
        this.location = venue.getLocation();
    }

    /** FREE e UNKNOWN não guardam valores. */
    public void setPrice(PriceType type, @Nullable BigDecimal min, @Nullable BigDecimal max, String currency) {
        this.priceType = type;
        this.priceMin = type == PriceType.PAID ? min : null;
        this.priceMax = type == PriceType.PAID ? max : null;
        this.currency = currency;
    }

    /** Recalcula o texto de busca. Chame depois de alterar título, local, line-up ou descrição. */
    public void refreshSearchText() {
        StringBuilder sb = new StringBuilder(title).append(' ').append(venueName).append(' ').append(city);
        for (String artist : lineup) {
            sb.append(' ').append(artist);
        }
        if (description != null) {
            sb.append(' ').append(description);
        }
        this.searchText = TextUtils.normalize(sb.toString());
    }

    public UUID getPublicId() { return publicId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public @Nullable String getDescription() { return description; }
    public void setDescription(@Nullable String description) { this.description = description; }
    public Instant getStartsAt() { return startsAt; }
    public void setStartsAt(Instant startsAt) { this.startsAt = startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public void setEndsAt(Instant endsAt) { this.endsAt = endsAt; }
    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public @Nullable Venue getVenue() { return venue; }
    public String getVenueName() { return venueName; }
    public @Nullable String getAddress() { return address; }
    public String getCity() { return city; }
    public String getCityNormalized() { return cityNormalized; }
    @SuppressWarnings("NullAway")
    public Point getLocation() { return location; }
    public PriceType getPriceType() { return priceType; }
    public @Nullable BigDecimal getPriceMin() { return priceMin; }
    public @Nullable BigDecimal getPriceMax() { return priceMax; }
    public String getCurrency() { return currency; }
    public AgeRating getAgeRating() { return ageRating; }
    public void setAgeRating(AgeRating ageRating) { this.ageRating = ageRating; }
    public @Nullable String getTicketUrl() { return ticketUrl; }
    public void setTicketUrl(@Nullable String ticketUrl) { this.ticketUrl = ticketUrl; }
    public @Nullable User getOrganizer() { return organizer; }
    public PartyStatus getStatus() { return status; }
    public @Nullable String getStatusReason() { return statusReason; }
    public PartyOrigin getOrigin() { return origin; }
    public @Nullable String getProvider() { return provider; }
    public @Nullable String getExternalId() { return externalId; }
    public @Nullable String getExternalUrl() { return externalUrl; }
    public @Nullable Instant getLastSyncedAt() { return lastSyncedAt; }
    public int getMissedSyncs() { return missedSyncs; }
    public boolean isSyncLocked() { return syncLocked; }
    public @Nullable UUID getSeriesId() { return seriesId; }
    public void setSeriesId(@Nullable UUID seriesId) { this.seriesId = seriesId; }
    public Set<Genre> getGenres() { return genres; }
    public List<String> getImages() { return images; }
    public List<String> getLineup() { return lineup; }
    public int getLikeCount() { return likeCount; }
    public int getFavoriteCount() { return favoriteCount; }
    public int getGoingCount() { return goingCount; }
    public int getRatingCount() { return ratingCount; }
    public int getRatingSum() { return ratingSum; }
    public double getTrendingScore() { return trendingScore; }
}
