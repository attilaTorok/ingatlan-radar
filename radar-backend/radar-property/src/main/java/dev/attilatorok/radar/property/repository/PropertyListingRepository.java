package dev.attilatorok.radar.property.repository;

import dev.attilatorok.radar.property.entity.ListingStatus;
import dev.attilatorok.radar.property.entity.PropertyListing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PropertyListingRepository extends JpaRepository<PropertyListing, String> {

    /** All non-discarded listings, newest first (default "Active" view). */
    @Query("SELECT l FROM PropertyListing l WHERE l.status IS NULL OR l.status <> :excluded ORDER BY l.discoveredAt DESC")
    List<PropertyListing> findActive(@Param("excluded") ListingStatus excluded);

    /** Highlighted listings only. */
    List<PropertyListing> findByStatusOrderByDiscoveredAtDesc(ListingStatus status);

    /** All IDs for listings in a given status – used e.g. to export discarded IDs. */
    @Query("SELECT l.id FROM PropertyListing l WHERE l.status = :status")
    List<String> findIdsByStatus(@Param("status") ListingStatus status);

    /** Count badge helpers. */
    @Query("SELECT COUNT(l) FROM PropertyListing l WHERE l.status IS NULL OR l.status <> :excluded")
    long countActive(@Param("excluded") ListingStatus excluded);

    long countByStatus(ListingStatus status);

    /** All distinct non-null, non-empty location strings – used to derive the settlements list. */
    @Query("SELECT DISTINCT l.location FROM PropertyListing l WHERE l.location IS NOT NULL AND l.location <> ''")
    List<String> findDistinctLocations();
}
