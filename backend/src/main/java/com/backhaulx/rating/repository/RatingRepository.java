package com.backhaulx.rating.repository;

import com.backhaulx.rating.entity.Rating;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RatingRepository extends JpaRepository<Rating, Long> {

    Optional<Rating> findByBookingIdAndRaterId(Long bookingId, Long raterId);

    List<Rating> findByRateeId(Long rateeId);

    @Query("SELECT AVG(r.score) FROM Rating r WHERE r.ratee.id = :rateeId")
    Optional<BigDecimal> calculateAverageScoreByRateeId(@Param("rateeId") Long rateeId);
}

