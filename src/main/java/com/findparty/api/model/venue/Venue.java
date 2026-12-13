package com.findparty.api.model.venue;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Point;

/**
 * Local de festas (casa noturna, espaço de eventos). Criado por um organizador ou pela importação
 * (identificado por provider + external_id). {@code followerCount} é mantido por UPDATE atômico.
 */
@Entity
@Table(name = "venues")
public class Venue extends BaseEntity {

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(nullable = false)
    private String name = "";

    private @Nullable String address;

    @Column(nullable = false)
    private String city = "";

    @Column(nullable = false)
    private String cityNormalized = "";

    @Column(nullable = false, columnDefinition = "geometry(Point,4326)")
    private @Nullable Point location;

    private @Nullable String description;

    private @Nullable String imageKey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", updatable = false)
    private @Nullable User createdBy;

    @Column(updatable = false)
    private @Nullable String provider;

    @Column(updatable = false)
    private @Nullable String externalId;

    @Column(insertable = false, updatable = false)
    private int followerCount;

    protected Venue() {
    }

    public static Venue createdBy(User creator) {
        Venue v = new Venue();
        v.createdBy = creator;
        return v;
    }

    public static Venue imported(String provider, String externalId) {
        Venue v = new Venue();
        v.provider = provider;
        v.externalId = externalId;
        return v;
    }

    public void place(String name, @Nullable String address, String city, String cityNormalized, Point location) {
        this.name = name;
        this.address = address;
        this.city = city;
        this.cityNormalized = cityNormalized;
        this.location = location;
    }

    public boolean isCreatedBy(Long userId) {
        return createdBy != null && createdBy.getId().equals(userId);
    }

    public UUID getPublicId() { return publicId; }
    public String getName() { return name; }
    public @Nullable String getAddress() { return address; }
    public String getCity() { return city; }
    public String getCityNormalized() { return cityNormalized; }
    @SuppressWarnings("NullAway")
    public Point getLocation() { return location; }
    public @Nullable String getDescription() { return description; }
    public void setDescription(@Nullable String description) { this.description = description; }
    public @Nullable String getImageKey() { return imageKey; }
    public void setImageKey(@Nullable String imageKey) { this.imageKey = imageKey; }
    public @Nullable User getCreatedBy() { return createdBy; }
    public @Nullable String getProvider() { return provider; }
    public int getFollowerCount() { return followerCount; }
}
