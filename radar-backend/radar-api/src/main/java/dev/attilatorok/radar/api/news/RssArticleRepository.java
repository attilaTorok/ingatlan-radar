package dev.attilatorok.radar.api.news;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RssArticleRepository extends JpaRepository<RssArticle, Long> {

    /** Latest articles across all sources, newest first. */
    List<RssArticle> findTop100ByOrderByPublishedAtDescFetchedAtDesc();

    /** Check whether a URL from a given source is already stored (duplicate guard). */
    boolean existsBySourceKeyAndUrl(String sourceKey, String url);

    /** Articles from one source, newest first. */
    @Query("SELECT a FROM RssArticle a WHERE a.sourceKey = :key ORDER BY a.publishedAt DESC, a.fetchedAt DESC")
    List<RssArticle> findBySourceKey(String key);
}

