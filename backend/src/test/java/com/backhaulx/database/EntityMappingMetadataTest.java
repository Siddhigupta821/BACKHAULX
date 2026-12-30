package com.backhaulx.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.backhaulx.booking.entity.Booking;
import com.backhaulx.booking.entity.BookingItem;
import com.backhaulx.booking.entity.PaymentRecord;
import com.backhaulx.delivery.entity.DeliveryEvent;
import com.backhaulx.delivery.entity.DeliveryOtp;
import com.backhaulx.integration.routing.RouteCache;
import com.backhaulx.load.entity.LoadRequest;
import com.backhaulx.matching.entity.MatchResult;
import com.backhaulx.rating.entity.Rating;
import com.backhaulx.trip.entity.Trip;
import com.backhaulx.truck.entity.Truck;
import com.backhaulx.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.Generated;
import org.junit.jupiter.api.Test;

/**
 * Fast, database-free metadata tests checking BackhaulX JPA mapping invariants.
 */
class EntityMappingMetadataTest {

    private static final Map<Class<?>, String> EXPECTED_TABLES = Map.ofEntries(
            Map.entry(User.class, "users"),
            Map.entry(Truck.class, "trucks"),
            Map.entry(Trip.class, "trips"),
            Map.entry(LoadRequest.class, "load_requests"),
            Map.entry(MatchResult.class, "match_results"),
            Map.entry(Booking.class, "bookings"),
            Map.entry(BookingItem.class, "booking_items"),
            Map.entry(DeliveryEvent.class, "delivery_events"),
            Map.entry(DeliveryOtp.class, "delivery_otps"),
            Map.entry(PaymentRecord.class, "payment_records"),
            Map.entry(Rating.class, "ratings"),
            Map.entry(RouteCache.class, "route_cache")
    );

    @Test
    void allTwelveEntitiesHaveExpectedTableNames() {
        EXPECTED_TABLES.forEach((entityClass, expectedTable) -> {
            assertThat(entityClass.getAnnotation(Entity.class))
                    .as("Missing @Entity on %s", entityClass.getSimpleName())
                    .isNotNull();
            Table table = entityClass.getAnnotation(Table.class);
            assertThat(table)
                    .as("Missing @Table on %s", entityClass.getSimpleName())
                    .isNotNull();
            assertThat(table.name()).isEqualTo(expectedTable);
        });
    }

    @Test
    void allToOneAssociationsUseLazyFetching() {
        for (Class<?> entityClass : EXPECTED_TABLES.keySet()) {
            for (Field field : entityClass.getDeclaredFields()) {
                ManyToOne manyToOne = field.getAnnotation(ManyToOne.class);
                if (manyToOne != null) {
                    assertThat(manyToOne.fetch())
                            .as("%s.%s must use FetchType.LAZY", entityClass.getSimpleName(), field.getName())
                            .isEqualTo(FetchType.LAZY);
                }
                OneToOne oneToOne = field.getAnnotation(OneToOne.class);
                if (oneToOne != null) {
                    assertThat(oneToOne.fetch())
                            .as("%s.%s must use FetchType.LAZY", entityClass.getSimpleName(), field.getName())
                            .isEqualTo(FetchType.LAZY);
                }
            }
        }
    }

    @Test
    void tripGeneratedColumnsAreReadOnlyAndMarkedGenerated() throws NoSuchFieldException {
        for (String fieldName : List.of("availableWeightKg", "availableVolumeM3")) {
            Field field = Trip.class.getDeclaredField(fieldName);
            Column col = field.getAnnotation(Column.class);
            assertThat(col).isNotNull();
            assertThat(col.insertable()).as("Trip.%s insertable", fieldName).isFalse();
            assertThat(col.updatable()).as("Trip.%s updatable", fieldName).isFalse();
            assertThat(field.getAnnotation(Generated.class))
                    .as("Trip.%s must carry @Generated", fieldName)
                    .isNotNull();
        }
    }

    @Test
    void optimisticLockVersionPresentOnMutableAggregateRoots() throws NoSuchFieldException {
        for (Class<?> entityClass : List.of(Trip.class, LoadRequest.class, Booking.class)) {
            Field version = entityClass.getDeclaredField("version");
            assertThat(version.getAnnotation(Version.class))
                    .as("%s.version must carry @Version", entityClass.getSimpleName())
                    .isNotNull();
        }
    }

    @Test
    void numericFieldsNeverUseFloatingPoint() {
        for (Class<?> entityClass : EXPECTED_TABLES.keySet()) {
            for (Field field : entityClass.getDeclaredFields()) {
                assertThat(field.getType())
                        .as("%s.%s must not use float/double", entityClass.getSimpleName(), field.getName())
                        .isNotIn(float.class, Float.class, double.class, Double.class);
            }
        }
    }

    @Test
    void activeLoadGuardIsNullableAndUnique() throws NoSuchFieldException {
        Field guard = BookingItem.class.getDeclaredField("activeLoadGuard");
        Column col = guard.getAnnotation(Column.class);
        assertThat(col).isNotNull();
        assertThat(col.name()).isEqualTo("active_load_guard");
        assertThat(col.unique()).isTrue();
        assertThat(col.nullable()).isTrue();
    }

    @Test
    void currencyAndCapacityFieldsUseBigDecimal() throws NoSuchFieldException {
        assertThat(Trip.class.getDeclaredField("maxWeightKg").getType()).isEqualTo(BigDecimal.class);
        assertThat(Trip.class.getDeclaredField("reservedWeightKg").getType()).isEqualTo(BigDecimal.class);
        assertThat(Booking.class.getDeclaredField("totalPriceInr").getType()).isEqualTo(BigDecimal.class);
        assertThat(BookingItem.class.getDeclaredField("agreedPriceInr").getType()).isEqualTo(BigDecimal.class);
        assertThat(PaymentRecord.class.getDeclaredField("amountInr").getType()).isEqualTo(BigDecimal.class);
    }
}

