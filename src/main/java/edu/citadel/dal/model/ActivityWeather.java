package edu.citadel.dal.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Historical conditions cached on an activity row.
 *
 * <p>Embedded rather than a table of its own: a reading only ever belongs to one
 * activity, and storing it inline is what lets a repeated request be answered
 * without calling the provider again.
 */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@Schema(
        name = "ActivityWeather",
        description = """
                The historical conditions recorded for an activity, as returned \
                by the weather route and as nested in each activity the GET \
                routes return. Null on an activity that has never had weather \
                attached, and cleared if the activity's date is edited.

                The first four fields echo what was asked for, so a client can \
                tell which request produced a cached reading; the rest are the \
                measurements themselves.""",
        example = """
                {"latitude":32.78,"longitude":-79.93,"localTime":"2026-10-15T07:30:00",\
                "utcOffset":"-04:00","sampledAt":"2026-10-15T11:00:00Z","temperatureC":18.4,\
                "precipitationMm":0.0,"windSpeedKmh":11.2,"weatherCode":2,\
                "fetchedAt":"2026-10-20T13:45:09Z"}""")
public class ActivityWeather {

    @Schema(description = "Latitude the reading was taken for, in decimal degrees.",
            example = "32.78")
    private Double latitude;

    @Schema(description = "Longitude the reading was taken for, in decimal degrees.",
            example = "-79.93")
    private Double longitude;

    @Schema(description = """
            The occurredAt that was requested, as a local date and time with the \
            offset stripped off into utcOffset.""",
            example = "2026-10-15T07:30:00", format = "date-time")
    @Column(name = "weather_local_time")
    private LocalDateTime localTime;

    @Schema(description = """
            The UTC offset that came with occurredAt. Kept alongside localTime \
            so the original instant can be reconstructed exactly.""",
            example = "-04:00")
    @Column(name = "weather_utc_offset")
    private String utcOffset;

    @Schema(description = """
            The UTC hour the archive was actually queried for -- occurredAt \
            truncated to the hour. Querying in UTC keeps the two repeated local \
            hours at a daylight-saving transition distinct.""",
            example = "2026-10-15T11:00:00Z", format = "date-time")
    private Instant sampledAt;

    @Schema(description = "Air temperature in degrees Celsius.", example = "18.4")
    @Column(name = "temperature_c")
    private Double temperatureC;

    @Schema(description = "Precipitation over that hour, in millimetres.", example = "0.0")
    private Double precipitationMm;

    @Schema(description = "Wind speed in kilometres per hour, measured 10 m up.",
            example = "11.2")
    private Double windSpeedKmh;

    @Schema(description = """
            WMO weather interpretation code, as published by Open-Meteo -- 0 is \
            clear sky, 2 partly cloudy, 61 light rain.""",
            example = "2")
    private Integer weatherCode;

    @Schema(description = """
            When this reading was retrieved from the provider. A later call with \
            the same coordinates and time is served from the stored copy, so \
            this is not refreshed on every request.""",
            example = "2026-10-20T13:45:09Z", format = "date-time")
    private Instant fetchedAt;
}
