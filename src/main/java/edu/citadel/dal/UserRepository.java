package edu.citadel.dal;

import edu.citadel.dal.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Case-insensitive lookup, matching the lower(username) unique index added
     * in V4 so that "Alice" and "alice" are the same login.
     */
    Optional<User> findByUsernameIgnoreCase(String username);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    /**
     * Uniqueness check for a profile edit: is this username taken by somebody
     * other than the user being edited?
     *
     * <p>The {@code IdNot} clause is what makes re-saving a profile without
     * touching the username succeed. Without it the user would collide with
     * their own row and every edit would answer 409.
     */
    boolean existsByUsernameIgnoreCaseAndIdNot(String username, Long id);

    /** The same exclusion, for the email address. */
    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);
}
