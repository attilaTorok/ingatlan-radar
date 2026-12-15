package dev.attilatorok.radar.property.service;

import dev.attilatorok.radar.property.entity.ListingStatus;
import dev.attilatorok.radar.property.entity.PropertyListing;
import dev.attilatorok.radar.property.repository.PropertyListingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyService {

    private final PropertyListingRepository repo;

    public List<PropertyListing> getActive() {
        return repo.findActive(ListingStatus.DISCARDED);
    }

    public List<PropertyListing> getHighlighted() {
        return repo.findByStatusOrderByDiscoveredAtDesc(ListingStatus.HIGHLIGHTED);
    }

    public List<PropertyListing> getDiscarded() {
        return repo.findByStatusOrderByDiscoveredAtDesc(ListingStatus.DISCARDED);
    }

    public long countActive()      { return repo.countActive(ListingStatus.DISCARDED); }
    public long countHighlighted() { return repo.countByStatus(ListingStatus.HIGHLIGHTED); }
    public long countDiscarded()   { return repo.countByStatus(ListingStatus.DISCARDED); }

    /**
     * Returns an alphabetically sorted, deduplicated list of settlements extracted from
     * all stored property locations.  The settlement is the part of the {@code location}
     * string before the first comma (e.g. {@code "Debrecen, Bem tér 1."} → {@code "Debrecen"}).
     */
    public List<String> getSettlements() {
        return repo.findDistinctLocations()
                .stream()
                .map(loc -> {
                    int comma = loc.indexOf(',');
                    return (comma >= 0 ? loc.substring(0, comma) : loc).strip();
                })
                .filter(s -> !s.isEmpty())
                .distinct()
                .sorted()
                .collect(Collectors.toList());
    }

    public PropertyListing getById(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("A hirdetés nem található: " + id));
    }

    @Transactional
    public PropertyListing setStatus(String id, ListingStatus status) {
        PropertyListing listing = repo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found: " + id));
        listing.setStatus(status);
        log.info("Listing {} status → {}", id, status);
        return repo.save(listing);
    }

    @Transactional
    public PropertyListing setNotes(String id, String notes) {
        PropertyListing listing = repo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found: " + id));
        listing.setNotes(notes);
        return repo.save(listing);
    }
}

