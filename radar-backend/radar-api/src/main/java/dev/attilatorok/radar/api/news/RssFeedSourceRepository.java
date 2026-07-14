package dev.attilatorok.radar.api.news;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RssFeedSourceRepository extends JpaRepository<RssFeedSource, String> {
    List<RssFeedSource> findByEnabledTrue();
}

