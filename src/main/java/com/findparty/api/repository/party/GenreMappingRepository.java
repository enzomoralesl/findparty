package com.findparty.api.repository.party;

import java.util.List;

import com.findparty.api.model.party.GenreMapping;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GenreMappingRepository extends JpaRepository<GenreMapping, Long> {

    List<GenreMapping> findByProvider(String provider);
}
