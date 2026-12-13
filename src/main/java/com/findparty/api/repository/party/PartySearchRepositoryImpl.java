package com.findparty.api.repository.party;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import com.findparty.api.model.party.Party;
import com.findparty.api.util.TextUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * Busca com SQL nativo montado só com fragmentos fixos + parâmetros nomeados (sem concatenar entrada do
 * usuário). Usa PostGIS: raio com ST_DWithin/ST_Distance sobre geography (índice GIST em
 * cast(location as geography)) e área do mapa com ST_Intersects sobre a geometria (índice GIST em location).
 * O texto usa o índice de trigramas em search_text. Em 2 passos: (1) ids paginados + distância;
 * (2) carrega as entidades com organizador e gêneros.
 */
public class PartySearchRepositoryImpl implements PartySearchRepository {

    private static final String POINT = "cast(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) as geography)";

    @PersistenceContext
    private EntityManager em;

    @Override
    public Page<PartyHit> search(PartySearchCriteria c, Pageable pageable) {
        // parâmetros usados no WHERE (valem para a query de ids e para a de contagem)
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = new StringBuilder(" where p.status = 'PUBLICADA'");

        if (c.cityNormalized() != null) {
            where.append(" and p.city_normalized = :city");
            params.put("city", c.cityNormalized());
        }
        if (!c.zoneWindows().isEmpty()) {
            where.append(" and (");
            for (int i = 0; i < c.zoneWindows().size(); i++) {
                PartySearchCriteria.ZoneWindow w = c.zoneWindows().get(i);
                where.append(i == 0 ? "" : " or ")
                        .append("(p.timezone = :tz").append(i)
                        .append(" and p.ends_at >= :zf").append(i)
                        .append(" and p.starts_at <= :zt").append(i).append(")");
                params.put("tz" + i, w.timezone());
                params.put("zf" + i, w.from());
                params.put("zt" + i, w.to());
            }
            where.append(")");
        } else {
            if (c.from() != null) {
                where.append(" and p.ends_at >= :from");
                params.put("from", c.from());
            }
            if (c.to() != null) {
                where.append(" and p.starts_at <= :to");
                params.put("to", c.to());
            }
        }
        boolean radiusFilter = c.hasPoint() && c.radiusMeters() != null;
        if (radiusFilter) {
            where.append(" and ST_DWithin(cast(p.location as geography), ").append(POINT).append(", :radius)");
            params.put("lat", c.latitude());
            params.put("lng", c.longitude());
            params.put("radius", c.radiusMeters());
        }
        if (c.box() != null) {
            where.append(" and ST_Intersects(p.location, ST_MakeEnvelope(:minLng, :minLat, :maxLng, :maxLat, 4326))");
            params.put("minLng", c.box().minLng());
            params.put("minLat", c.box().minLat());
            params.put("maxLng", c.box().maxLng());
            params.put("maxLat", c.box().maxLat());
        }
        if (!c.genreSlugs().isEmpty()) {
            where.append(" and exists (select 1 from party_genres pg join genres g on g.id = pg.genre_id")
                    .append(" where pg.party_id = p.id and g.slug in (:genres))");
            params.put("genres", c.genreSlugs());
        }
        if (c.freeOnly()) {
            where.append(" and p.price_type = 'FREE'");
        }
        if (c.priceMax() != null) {
            // preço não informado fica de fora: não dá para afirmar que cabe no orçamento
            where.append(" and (p.price_type = 'FREE' or (p.price_type = 'PAID'")
                    .append(" and coalesce(p.price_min, p.price_max) <= :priceMax))");
            params.put("priceMax", c.priceMax());
        }
        if (c.ageRating() != null) {
            where.append(" and p.age_rating = :ageRating");
            params.put("ageRating", c.ageRating().name());
        }
        if (c.text() != null) {
            where.append(" and p.search_text like :text");
            params.put("text", "%" + TextUtils.escapeLike(c.text()) + "%");
        }
        if (c.organizerId() != null) {
            where.append(" and p.organizer_id = :organizerId");
            params.put("organizerId", c.organizerId());
        }
        if (c.venueId() != null) {
            where.append(" and p.venue_id = :venueId");
            params.put("venueId", c.venueId());
        }
        if (c.trendingOnly()) {
            where.append(" and p.trending_score > 0");
        }

        String distance = c.hasPoint()
                ? "ST_Distance(cast(p.location as geography), " + POINT + ")"
                : "cast(null as double precision)";
        String orderBy = switch (c.sort()) {
            case DATE -> " order by p.starts_at asc, p.id asc";
            case POPULARITY -> " order by (p.like_count + 2 * p.favorite_count + p.going_count) desc, p.starts_at asc, p.id asc";
            case RATING -> " order by (p.rating_count = 0), " + bayesianAverage(c) + " desc, p.rating_count desc, p.id asc";
            case DISTANCE -> " order by distance_m asc, p.id asc";
            case TRENDING -> " order by p.trending_score desc, p.id asc";
        };

        Query idQuery = em.createNativeQuery("select p.id, " + distance + " as distance_m from parties p"
                + where + orderBy + " limit :limit offset :offset");
        params.forEach(idQuery::setParameter);
        if (c.hasPoint() && !radiusFilter) {
            idQuery.setParameter("lat", c.latitude());
            idQuery.setParameter("lng", c.longitude());
        }
        idQuery.setParameter("limit", pageable.getPageSize());
        idQuery.setParameter("offset", pageable.getOffset());

        @SuppressWarnings("unchecked")
        List<Object[]> rows = idQuery.getResultList();

        Query countQuery = em.createNativeQuery("select count(*) from parties p" + where);
        params.forEach(countQuery::setParameter);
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

    /**
     * Média bayesiana: (peso * média assumida + soma das notas) / (peso + quantidade). Uma festa com uma única
     * nota 5 não passa na frente de outra com cem notas 4,8. Os dois parâmetros vêm da configuração (são
     * números, não entrada do usuário), por isso entram como literais.
     */
    private static String bayesianAverage(PartySearchCriteria c) {
        String weight = String.format(Locale.ROOT, "%.4f", c.ratingPriorWeight());
        String mean = String.format(Locale.ROOT, "%.4f", c.ratingPriorMean());
        return "((" + weight + " * " + mean + " + p.rating_sum) / (" + weight + " + p.rating_count))";
    }
}
