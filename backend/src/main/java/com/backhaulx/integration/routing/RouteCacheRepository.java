package com.backhaulx.integration.routing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RouteCacheRepository extends JpaRepository<RouteCache, Long> {

    Optional<RouteCache> findByFromLatRAndFromLngRAndToLatRAndToLngR(
            BigDecimal fromLatR,
            BigDecimal fromLngR,
            BigDecimal toLatR,
            BigDecimal toLngR
    );

    long deleteByFetchedAtBefore(Instant cutoff);
}

