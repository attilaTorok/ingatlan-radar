package dev.attilatorok.radar.property.service;

import dev.attilatorok.radar.property.entity.ListingStatus;
import dev.attilatorok.radar.property.entity.PropertyListing;
import dev.attilatorok.radar.property.repository.PropertyListingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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

    @Transactional
    public PropertyListing setStatus(String id, ListingStatus status) {
        PropertyListing listing = repo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found: " + id));
        listing.setStatus(status);
        log.info("Listing {} status → {}", id, status);
        return repo.save(listing);
    }
}

