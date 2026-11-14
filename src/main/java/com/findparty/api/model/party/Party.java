package com.findparty.api.model.party;

import java.math.BigDecimal;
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

    @Column(nullable = false)
    private String venueName = "";

    private @Nullable String address;

    @Column(nullable = false)
    private String city = "";

    @Column(nullable = false)
    private String cityNormalized = "";

    @Column(nullable = false, columnDefinition = "geometry(Point,4326)")
    private @Nullable Point location;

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

    private @Nullable String cancelReason;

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

    public boolean hasEnded(Instant now) {
        return !endsAt.isAfter(now);
    }

    public boolean isFree() {
        return priceMax == null || priceMax.signum() == 0;
    }

    public @Nullable Double getRatingAverage() {
        return ratingCount == 0 ? null : Math.round((double) ratingSum / ratingCount * 100.0) / 100.0;
    }

    public void publish() {
        this.status = PartyStatus.PUBLICADA;
    }

    public void cancel(@Nullable String reason) {
        this.status = PartyStatus.CANCELADA;
        this.cancelReason = reason;
    }

    public void markEnded() {
        this.status = PartyStatus.ENCERRADA;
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
    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }
    public @Nullable String getAddress() { return address; }
    public void setAddress(@Nullable String address) { this.address = address; }
    public String getCity() { return city; }
    public void setCity(String city, String cityNormalized) { this.city = city; this.cityNormalized = cityNormalized; }
    public String getCityNormalized() { return cityNormalized; }
    @SuppressWarnings("NullAway")
    public Point getLocation() { return location; }
    public void setLocation(Point location) { this.location = location; }
    public @Nullable BigDecimal getPriceMin() { return priceMin; }
    public @Nullable BigDecimal getPriceMax() { return priceMax; }
    public void setPrice(@Nullable BigDecimal min, @Nullable BigDecimal max, String currency) {
        this.priceMin = min;
        this.priceMax = max;
        this.currency = currency;
    }
    public String getCurrency() { return currency; }
    public AgeRating getAgeRating() { return ageRating; }
    public void setAgeRating(AgeRating ageRating) { this.ageRating = ageRating; }
    public @Nullable String getTicketUrl() { return ticketUrl; }
    public void setTicketUrl(@Nullable String ticketUrl) { this.ticketUrl = ticketUrl; }
    public @Nullable User getOrganizer() { return organizer; }
    public PartyStatus getStatus() { return status; }
    public @Nullable String getCancelReason() { return cancelReason; }
    public PartyOrigin getOrigin() { return origin; }
    public @Nullable String getProvider() { return provider; }
    public @Nullable String getExternalId() { return externalId; }
    public @Nullable String getExternalUrl() { return externalUrl; }
    public @Nullable Instant getLastSyncedAt() { return lastSyncedAt; }
    public boolean isSyncLocked() { return syncLocked; }
    public Set<Genre> getGenres() { return genres; }
    public List<String> getImages() { return images; }
    public int getLikeCount() { return likeCount; }
    public int getFavoriteCount() { return favoriteCount; }
    public int getGoingCount() { return goingCount; }
    public int getRatingCount() { return ratingCount; }
    public int getRatingSum() { return ratingSum; }
    public double getTrendingScore() { return trendingScore; }
}
