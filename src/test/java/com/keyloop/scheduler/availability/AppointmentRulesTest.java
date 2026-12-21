package com.keyloop.scheduler.availability;

import com.keyloop.scheduler.catalog.Dealership;
import com.keyloop.scheduler.catalog.ServiceType;
import com.keyloop.scheduler.common.BadRequestException;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppointmentRulesTest {

    private static final Dealership DEALERSHIP = new Dealership(
            UUID.randomUUID(),
            "Test dealership",
            "Asia/Bangkok"
    );
    private static final ServiceType OIL_CHANGE = new ServiceType(
            UUID.randomUUID(),
            "OIL_CHANGE",
            "Oil change",
            60,
            false
    );
    private static final ServiceType CUSTOM_SERVICE = new ServiceType(
            UUID.randomUUID(),
            "CUSTOM_SERVICE",
            "Custom service",
            null,
            true
    );

    private final AppointmentRules rules = new AppointmentRules();

    @Test
    void derivesFixedEndAndUsesDealershipTimezone() {
        var result = rules.normalize(
                DEALERSHIP,
                OIL_CHANGE,
                OffsetDateTime.parse("2026-06-10T09:00:00+07:00"),
                null,
                null
        );

        assertThat(result.durationMinutes()).isEqualTo(60);
        assertThat(result.startsAt()).isEqualTo(OffsetDateTime.parse("2026-06-10T02:00:00Z").toInstant());
        assertThat(result.endsAt()).isEqualTo(OffsetDateTime.parse("2026-06-10T03:00:00Z").toInstant());
        assertThat(result.localStart()).isEqualTo(LocalTime.of(9, 0));
        assertThat(result.localEnd()).isEqualTo(LocalTime.of(10, 0));
    }

    @Test
    void acceptsExactFixedEndButRejectsAnOverriddenDuration() {
        var exact = rules.normalize(
                DEALERSHIP,
                OIL_CHANGE,
                OffsetDateTime.parse("2026-06-10T09:00:00+07:00"),
                OffsetDateTime.parse("2026-06-10T10:00:00+07:00"),
                null
        );

        assertThat(exact.durationMinutes()).isEqualTo(60);
        assertThatThrownBy(() -> rules.normalize(
                DEALERSHIP,
                OIL_CHANGE,
                OffsetDateTime.parse("2026-06-10T09:00:00+07:00"),
                OffsetDateTime.parse("2026-06-10T11:00:00+07:00"),
                null
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("fixed duration");
    }

    @Test
    void normalizesCustomDescriptionAndRequiresExplicitInterval() {
        var result = rules.normalize(
                DEALERSHIP,
                CUSTOM_SERVICE,
                OffsetDateTime.parse("2026-06-10T09:00:00+07:00"),
                OffsetDateTime.parse("2026-06-10T10:30:00+07:00"),
                "  Electrical diagnostics  "
        );

        assertThat(result.customServiceDescription()).isEqualTo("Electrical diagnostics");
        assertThat(result.durationMinutes()).isEqualTo(90);
        assertThatThrownBy(() -> rules.normalize(
                DEALERSHIP,
                CUSTOM_SERVICE,
                OffsetDateTime.parse("2026-06-10T09:00:00+07:00"),
                null,
                "Electrical diagnostics"
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("endsAt is required");
    }

    @Test
    void rejectsMisalignedOrNonPositiveIntervals() {
        assertThatThrownBy(() -> rules.normalize(
                DEALERSHIP,
                OIL_CHANGE,
                OffsetDateTime.parse("2026-06-10T09:15:00+07:00"),
                null,
                null
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("30-minute");

        assertThatThrownBy(() -> rules.normalize(
                DEALERSHIP,
                CUSTOM_SERVICE,
                OffsetDateTime.parse("2026-06-10T10:00:00+07:00"),
                OffsetDateTime.parse("2026-06-10T09:30:00+07:00"),
                "Diagnostics"
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("after startsAt");
    }

    @Test
    void rejectsIntervalsCrossingTheDealershipLocalDay() {
        assertThatThrownBy(() -> rules.normalize(
                DEALERSHIP,
                CUSTOM_SERVICE,
                OffsetDateTime.parse("2026-06-10T23:00:00+07:00"),
                OffsetDateTime.parse("2026-06-11T00:00:00+07:00"),
                "Diagnostics"
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("same dealership-local day");
    }

    @Test
    void businessHoursTreatCloseAsAnAllowedEndAndOpeningAsAnAllowedStart() {
        var hours = new BusinessHours(LocalTime.of(8, 0), LocalTime.of(17, 0));

        assertThat(hours.contains(LocalTime.of(8, 0), LocalTime.of(17, 0))).isTrue();
        assertThat(hours.contains(LocalTime.of(7, 30), LocalTime.of(8, 30))).isFalse();
        assertThat(hours.contains(LocalTime.of(16, 30), LocalTime.of(17, 30))).isFalse();
    }
}
