package dev.attilatorok.radar.api.service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import dev.attilatorok.radar.api.dto.LoanProfileRequest;
import dev.attilatorok.radar.api.dto.LoanProfileResponse;
import dev.attilatorok.radar.api.entity.LoanProfile;
import dev.attilatorok.radar.api.repository.LoanProfileRepository;
import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/**
 * CRUD service for {@link LoanProfile} – saved loan planning profiles.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoanProfileService {

    private final LoanProfileRepository repository;
    private final ObjectMapper           objectMapper;

    /** Returns all profiles ordered newest first. */
    public List<LoanProfileResponse> getAll() {
        return repository.findAllByOrderBySavedAtDesc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /** Creates a new profile and returns it with its server-assigned id. */
    @Transactional
    public LoanProfileResponse create(LoanProfileRequest request) {
        LoanProfile entity = new LoanProfile();
        applyRequest(entity, request);
        entity.setSavedAt(LocalDateTime.now());
        entity.setUpdatedAt(LocalDateTime.now());
        return toResponse(repository.save(entity));
    }

    /**
     * Replaces an existing profile with the supplied data.
     * The {@code savedAt} timestamp is preserved; {@code updatedAt} is refreshed.
     */
    @Transactional
    public LoanProfileResponse update(Long id, LoanProfileRequest request) {
        LoanProfile entity = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Loan profile not found: " + id));
        applyRequest(entity, request);
        entity.setUpdatedAt(LocalDateTime.now());
        return toResponse(repository.save(entity));
    }

    /** Deletes a profile. Silently succeeds if the id does not exist. */
    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
    }

    // ── Mapping ───────────────────────────────────────────────────────────────

    private void applyRequest(LoanProfile entity, LoanProfileRequest req) {
        entity.setName(req.name() != null ? req.name() : "Névtelen profil");
        entity.setPropertyPrice(req.propertyPrice());
        entity.setOwnContribution(req.ownContribution());
        entity.setNetMonthlyIncome(req.netMonthlyIncome());
        entity.setNotes(req.notes());
        entity.setIncludeRenovationCosts(req.includeRenovationCosts());
        entity.setComponentsJson(serializeComponents(req.components()));
    }

    private LoanProfileResponse toResponse(LoanProfile entity) {
        return new LoanProfileResponse(
                entity.getId(),
                entity.getName(),
                entity.getPropertyPrice(),
                entity.getOwnContribution(),
                entity.getNetMonthlyIncome(),
                entity.getNotes(),
                entity.isIncludeRenovationCosts(),
                deserializeComponents(entity.getComponentsJson()),
                entity.getSavedAt(),
                entity.getUpdatedAt()
        );
    }

    // ── JSON helpers ──────────────────────────────────────────────────────────

    private String serializeComponents(List<LoanComponentRequest> components) {
        if (components == null || components.isEmpty()) return "[]";
        try {
            return objectMapper.writeValueAsString(components);
        } catch (Exception e) {
            log.warn("Failed to serialize loan components", e);
            return "[]";
        }
    }

    private List<LoanComponentRequest> deserializeComponents(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<List<LoanComponentRequest>>() {});
        } catch (Exception e) {
            log.warn("Failed to deserialize loan components from JSON: {}", json, e);
            return List.of();
        }
    }
}


