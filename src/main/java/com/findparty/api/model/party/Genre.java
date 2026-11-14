package com.findparty.api.model.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "genres")
public class Genre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(nullable = false, unique = true)
    private String slug = "";

    @Column(nullable = false)
    private String name = "";

    protected Genre() {
    }

    public Genre(String slug, String name) {
        this.slug = slug;
        this.name = name;
    }

    public @Nullable Long getId() { return id; }
    public String getSlug() { return slug; }
    public String getName() { return name; }
}
