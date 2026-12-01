package edu.citadel.dal.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "activities")
@Schema(
        name = "Activity",
        description = """
                One recorded activity, as returned by the GET routes. This is \
                the persisted entity, so unlike ActivityResponse it also carries \
                the owning user and any cached weather. Only the caller's own \
                activities are ever reachable, so the nested user is always the \
                caller.""",
        example = """
                {"id":41,"user":{"id":7,"name":"Avery Shaw",\
                "username":"trailrunner42","email":"avery.shaw@example.com"},\
                "activityType":"Running","durationMinutes":45,\
                "activityDate":"2026-10-15","weather":null}""")
public class Activity {

    @Schema(description = "Database id of the activity.", example = "41")
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Schema(description = """
            The owner. Always the authenticated caller, because the {userId} in \
            the path has to equal the token subject. Never carries a password \
            hash -- that field is excluded from serialization on the entity \
            itself.""")
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Schema(description = "What the user did, as stored.", example = "Running")
    @Column(name = "activity_type", nullable = false)
    private String activityType;

    @Schema(description = "Duration in whole minutes.", example = "45")
    @Column(name = "duration_minutes", nullable = false)
    private Integer durationMinutes;

    @Schema(description = "The day the activity happened, as yyyy-MM-dd.",
            example = "2026-10-15", format = "date")
    @Column(name = "activity_date", nullable = false)
    private LocalDate activityDate;

    @Schema(description = """
            The cached historical conditions, or null when none have been \
            attached. Cleared automatically if activityDate changes.""",
            nullable = true)
    @Embedded
    private ActivityWeather weather;

    public Activity() {
    }

    public Activity(User user, String activityType,
                    Integer durationMinutes, LocalDate activityDate) {
        this.user = user;
        this.activityType = activityType;
        this.durationMinutes = durationMinutes;
        this.activityDate = activityDate;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getActivityType() {
        return activityType;
    }

    public void setActivityType(String activityType) {
        this.activityType = activityType;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public void setDurationMinutes(Integer durationMinutes) {
        this.durationMinutes = durationMinutes;
    }

    public LocalDate getActivityDate() {
        return activityDate;
    }

    public void setActivityDate(LocalDate activityDate) {
        if (!java.util.Objects.equals(this.activityDate, activityDate)) {
            weather = null;
        }
        this.activityDate = activityDate;
    }

    public ActivityWeather getWeather() {
        return weather;
    }

    public void setWeather(ActivityWeather weather) {
        this.weather = weather;
    }
}