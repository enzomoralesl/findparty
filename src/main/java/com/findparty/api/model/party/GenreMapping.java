package com.findparty.api.model.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.jspecify.annotations.Nullable;

/** De-para entre o gênero de um provedor externo e o gênero interno. */
@Entity
@Table(name = "genre_mappings")
public class GenreMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(nullable = false)
    private String provider = "";

    @Column(nullable = false)
    private String externalName = "";

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "genre_id")
    private @Nullable Genre genre;

    protected GenreMapping() {
    }

    public String getProvider() { return provider; }
    public String getExternalName() { return externalName; }
    @SuppressWarnings("NullAway")
    public Genre getGenre() { return genre; }
}
