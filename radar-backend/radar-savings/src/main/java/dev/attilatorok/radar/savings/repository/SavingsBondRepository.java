package dev.attilatorok.radar.savings.repository;

import dev.attilatorok.radar.savings.entity.SavingsBond;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface SavingsBondRepository extends JpaRepository<SavingsBond, Long> {

    List<SavingsBond> findAllByOrderByMaturityDateAsc();

    /** Bonds that mature on or before a given date – useful for "available at X" queries. */
    List<SavingsBond> findByMaturityDateLessThanEqualOrderByMaturityDateAsc(LocalDate date);

    /** Bonds still active (not yet matured) as of a given date. */
    List<SavingsBond> findByMaturityDateGreaterThanOrderByMaturityDateAsc(LocalDate date);
}

