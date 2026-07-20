package dev.attilatorok.radar.api.repository;

import dev.attilatorok.radar.api.entity.LoanProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface LoanProfileRepository extends JpaRepository<LoanProfile, Long> {

    /** Returns all profiles ordered newest first. */
    List<LoanProfile> findAllByOrderBySavedAtDesc();
}

