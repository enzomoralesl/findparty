package com.findparty.api.repository.venue;

import java.util.Optional;
import java.util.UUID;

import com.findparty.api.model.venue.Venue;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VenueRepository extends JpaRepository<Venue, Long> {

    Optional<Venue> findByPublicId(UUID publicId);

    Optional<Venue> findByProviderAndExternalId(String provider, String externalId);

    /** {@code city} e {@code q} já normalizados (minúsculas); string vazia = sem filtro. */
    @Query("""
            select v from Venue v
            where (:city = '' or v.cityNormalized = :city)
              and (:q = '' or lower(v.name) like concat('%', :q, '%') escape '\\')
            order by v.followerCount desc, v.name asc
            """)
    Page<Venue> search(@Param("city") String city, @Param("q") String q, Pageable pageable);

    @Modifying
    @Query(value = "update venues set follower_count = greatest(follower_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementFollowers(@Param("id") Long id, @Param("delta") int delta);
}
