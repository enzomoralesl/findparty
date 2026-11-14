package com.findparty.api.repository.party;

import java.util.Collection;
import java.util.List;

import com.findparty.api.model.party.Genre;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GenreRepository extends JpaRepository<Genre, Long> {

    List<Genre> findBySlugIn(Collection<String> slugs);

    List<Genre> findAllByOrderByNameAsc();
}
