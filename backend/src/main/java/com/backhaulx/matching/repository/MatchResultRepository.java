package com.backhaulx.matching.repository;

import com.backhaulx.matching.entity.MatchResult;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchResultRepository extends JpaRepository<MatchResult, Long> {

    Optional<MatchResult> findByTripIdAndLoadRequestId(Long tripId, Long loadRequestId);

    List<MatchResult> findByTripIdAndEligibleTrueOrderByTotalScoreDesc(Long tripId);

    List<MatchResult> findByLoadRequestIdAndEligibleTrueOrderByTotalScoreDesc(Long loadRequestId);
}

