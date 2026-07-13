package dev.attilatorok.radar.savings.repository;

import dev.attilatorok.radar.savings.entity.SavingsProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SavingsProfileRepository extends JpaRepository<SavingsProfile, Long> {
}

