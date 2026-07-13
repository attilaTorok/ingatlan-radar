package dev.attilatorok.radar.ui.repository;

import dev.attilatorok.radar.ui.entity.ListingStatus;
import dev.attilatorok.radar.ui.entity.PropertyListing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PropertyListingRepository extends JpaRepository<PropertyListing, String> {

    /**
     * "Active" view: every listing that is NOT discarded
     * (i.e. status IS NULL or status = HIGHLIGHTED).
     */
    @Query("SELECT l FROM PropertyListing l WHERE l.status IS NULL OR l.status <> :excluded ORDER BY l.discoveredAt DESC")
    List<PropertyListing> findActive(@Param("excluded") ListingStatus excluded);

    /**
     * "Highlighted" view: only listings explicitly starred by the user.
     */
    List<PropertyListing> findByStatusOrderByDiscoveredAtDesc(ListingStatus status);

    /** Count active listings (for the tab badge). */
    @Query("SELECT COUNT(l) FROM PropertyListing l WHERE l.status IS NULL OR l.status <> :excluded")
    long countActive(@Param("excluded") ListingStatus excluded);

    /** Count listings with a specific status (for tab badges / info line). */
    long countByStatus(ListingStatus status);
}

