package com.findparty.api.util;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

/** Pontos WGS84 (SRID 4326). Atenção: no JTS/PostGIS x = longitude, y = latitude. */
public final class GeoUtils {

    public static final int WGS84 = 4326;
    private static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), WGS84);

    private GeoUtils() {
    }

    public static Point point(double latitude, double longitude) {
        return FACTORY.createPoint(new Coordinate(longitude, latitude));
    }

    public static double latitude(Point p) {
        return p.getY();
    }

    public static double longitude(Point p) {
        return p.getX();
    }
}
