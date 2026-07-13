package dev.attilatorok.radar.ui.controller;

import dev.attilatorok.radar.ui.entity.ListingStatus;
import dev.attilatorok.radar.ui.entity.PropertyListing;
import dev.attilatorok.radar.ui.repository.PropertyListingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Slf4j
@Controller
@RequiredArgsConstructor
public class PropertyController {

    private final PropertyListingRepository listingRepository;

    // -----------------------------------------------------------------------
    // Dashboard
    // -----------------------------------------------------------------------

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "active") String filter, Model model) {
        List<PropertyListing> listings;

        if ("highlighted".equals(filter)) {
            listings = listingRepository.findByStatusOrderByDiscoveredAtDesc(ListingStatus.HIGHLIGHTED);
        } else {
            filter   = "active"; // normalise any unknown value
            listings = listingRepository.findActive(ListingStatus.DISCARDED);
        }

        model.addAttribute("listings",        listings);
        model.addAttribute("filter",          filter);
        model.addAttribute("activeCount",     listingRepository.countActive(ListingStatus.DISCARDED));
        model.addAttribute("highlightedCount",listingRepository.countByStatus(ListingStatus.HIGHLIGHTED));
        model.addAttribute("discardedCount",  listingRepository.countByStatus(ListingStatus.DISCARDED));

        log.debug("Dashboard loaded – filter='{}', {} listing(s) shown.", filter, listings.size());
        return "index";
    }

    // -----------------------------------------------------------------------
    // Status mutations (POST → Redirect → GET)
    // -----------------------------------------------------------------------

    @PostMapping("/listing/{id}/highlight")
    public String highlight(@PathVariable String id,
                            @RequestParam(defaultValue = "active") String returnFilter) {
        setStatus(id, ListingStatus.HIGHLIGHTED);
        return "redirect:/?filter=" + returnFilter;
    }

    @PostMapping("/listing/{id}/discard")
    public String discard(@PathVariable String id,
                          @RequestParam(defaultValue = "active") String returnFilter) {
        setStatus(id, ListingStatus.DISCARDED);
        return "redirect:/?filter=" + returnFilter;
    }

    /** Clears the status back to {@code null} (untouched / active). */
    @PostMapping("/listing/{id}/reset")
    public String reset(@PathVariable String id,
                        @RequestParam(defaultValue = "active") String returnFilter) {
        setStatus(id, null);
        return "redirect:/?filter=" + returnFilter;
    }

    // -----------------------------------------------------------------------

    private void setStatus(String id, ListingStatus status) {
        listingRepository.findById(id).ifPresentOrElse(
                listing -> {
                    listing.setStatus(status);
                    listingRepository.save(listing);
                    log.info("Listing {} status set to {}.", id, status);
                },
                () -> log.warn("Listing {} not found – status update skipped.", id)
        );
    }
}

