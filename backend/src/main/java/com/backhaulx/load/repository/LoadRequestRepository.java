package com.backhaulx.load.repository;

import com.backhaulx.load.entity.LoadRequest;
import com.backhaulx.load.entity.LoadStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoadRequestRepository extends JpaRepository<LoadRequest, Long> {

    /**
     * Acquires pessimistic write locks in deterministic ascending ID order to prevent deadlocks
     * when multi-item bookings contend on overlapping loads.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM LoadRequest l WHERE l.id IN :ids ORDER BY l.id ASC")
    List<LoadRequest> findAllByIdInForUpdate(@Param("ids") Collection<Long> ids);

    List<LoadRequest> findByShipperIdAndStatus(Long shipperId, LoadStatus status);

    List<LoadRequest> findByStatus(LoadStatus status);
}

