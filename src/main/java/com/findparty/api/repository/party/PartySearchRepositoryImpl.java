package com.findparty.api.repository.party;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import com.findparty.api.model.party.Party;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * Busca com SQL nativo montado só com fragmentos fixos + parâmetros nomeados (sem concatenar entrada do
 * usuário). Usa PostGIS (ST_DWithin/ST_Distance sobre geography) e o índice GIST em location::geography.
 * Em 2 passos: (1) ids paginados + distância; (2) carrega as entidades com organizer/gêneros.
 */
public class PartySearchRepositoryImpl implements PartySearchRepository {

    private static final String POINT = "cast(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) as geography)";

    @PersistenceContext
    private EntityManager em;

    @Override
    public Page<PartyHit> search(PartySearchCriteria c, Pageable pageable) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = new StringBuilder(" where p.status = :status");
        params.put("status", c.status().name());

        if (c.cityNormalized() != null) {
            where.append(" and p.city_normalized = :city");
            params.put("city", c.cityNormalized());
        }
        if (c.from() != null) {
            where.append(" and p.ends_at >= :from");
            params.put("from", c.from());
        }
        if (c.to() != null) {
            where.append(" and p.starts_at <= :to");
            params.put("to", c.to());
        }
        if (c.hasPoint()) {
            params.put("lat", c.latitude());
            params.put("lng", c.longitude());
            if (c.radiusMeters() != null) {
                where.append(" and ST_DWithin(cast(p.location as geography), ").append(POINT).append(", :radius)");
                params.put("radius", c.radiusMeters());
            }
        }
        if (!c.genreSlugs().isEmpty()) {
            where.append(" and exists (select 1 from party_genres pg join genres g on g.id = pg.genre_id")
                    .append(" where pg.party_id = p.id and g.slug in (:genres))");
            params.put("genres", c.genreSlugs());
        }
        if (c.priceMax() != null) {
            where.append(" and (p.price_min is null or p.price_min <= :priceMax)");
            params.put("priceMax", c.priceMax());
        }
        if (c.freeOnly()) {
            where.append(" and (p.price_max is null or p.price_max = 0)");
        }
        if (c.ageRating() != null) {
            where.append(" and p.age_rating = :ageRating");
            params.put("ageRating", c.ageRating().name());
        }
        if (c.text() != null) {
            where.append(" and (p.title ilike :text or p.venue_name ilike :text or p.description ilike :text)");
            params.put("text", "%" + escapeLike(c.text()) + "%");
        }
        if (c.trendingOnly()) {
            where.append(" and p.trending_score > 0");
        }

        String distance = c.hasPoint() ? "ST_Distance(cast(p.location as geography), " + POINT + ")" : "cast(null as double precision)";
        String orderBy = switch (c.sort()) {
            case DATE -> " order by p.starts_at asc, p.id asc";
            case POPULARITY -> " order by (p.like_count + 2 * p.favorite_count + p.going_count) desc, p.starts_at asc, p.id asc";
            case RATING -> " order by (case when p.rating_count >= 3 then cast(p.rating_sum as float) / p.rating_count end) desc nulls last,"
                    + " p.rating_count desc, p.id asc";
            case DISTANCE -> " order by distance_m asc, p.id asc";
            case TRENDING -> " order by p.trending_score desc, p.id asc";
        };

        Query idQuery = em.createNativeQuery("select p.id, " + distance + " as distance_m from parties p"
                + where + orderBy + " limit :limit offset :offset");
        params.forEach(idQuery::setParameter);
        idQuery.setParameter("limit", pageable.getPageSize());
        idQuery.setParameter("offset", pageable.getOffset());

        @SuppressWarnings("unchecked")
        List<Object[]> rows = idQuery.getResultList();

        Query countQuery = em.createNativeQuery("select count(*) from parties p" + where);
        params.forEach((k, v) -> {
            if (!k.equals("lat") && !k.equals("lng") || c.radiusMeters() != null) {
                countQuery.setParameter(k, v);
            }
        });
        long total = ((Number) countQuery.getSingleResult()).longValue();

        if (rows.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, total);
        }

        LinkedHashMap<Long, Double> distanceById = new LinkedHashMap<>();
        for (Object[] row : rows) {
            Long id = ((Number) row[0]).longValue();
            distanceById.put(id, row[1] == null ? null : ((Number) row[1]).doubleValue());
        }

        Map<Long, Party> parties = em.createQuery(
                        "select distinct p from Party p left join fetch p.organizer left join fetch p.genres where p.id in :ids",
                        Party.class)
                .setParameter("ids", distanceById.keySet())
                .getResultList().stream()
                .collect(Collectors.toMap(Party::getId, Function.identity()));

        List<PartyHit> hits = new ArrayList<>(rows.size());
        distanceById.forEach((id, dist) -> {
            Party p = parties.get(id);
            if (p != null) {
                hits.add(new PartyHit(p, dist));
            }
        });
        return new PageImpl<>(hits, pageable, total);
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
