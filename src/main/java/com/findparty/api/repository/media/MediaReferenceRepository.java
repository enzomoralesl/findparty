package com.findparty.api.repository.media;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;

/**
 * Consulta quais chaves de storage ainda são referenciadas por alguma entidade (avatar, imagens de festa,
 * de local e de post — inclusive de posts removidos, que podem ser restaurados por moderação).
 */
@Repository
public class MediaReferenceRepository {

    @PersistenceContext
    private EntityManager em;

    @SuppressWarnings("unchecked")
    public Set<String> findReferenced(Collection<String> keys) {
        if (keys.isEmpty()) {
            return Set.of();
        }
        var rows = em.createNativeQuery("""
                        select photo_key from users where photo_key in (:keys)
                        union
                        select image_ref from party_images where image_ref in (:keys)
                        union
                        select storage_key from post_images where storage_key in (:keys)
                        union
                        select image_key from venues where image_key in (:keys)
                        """)
                .setParameter("keys", keys)
                .getResultList();
        Set<String> referenced = new HashSet<>();
        for (Object row : rows) {
            if (row != null) {
                referenced.add(row.toString());
            }
        }
        return referenced;
    }
}
