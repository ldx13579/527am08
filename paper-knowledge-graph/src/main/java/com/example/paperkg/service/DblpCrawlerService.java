package com.example.paperkg.service;

import com.example.paperkg.crawler.DblpClient;
import com.example.paperkg.crawler.SemanticScholarClient;
import com.example.paperkg.dto.CrawlStatus;
import com.example.paperkg.model.Author;
import com.example.paperkg.model.Paper;
import com.example.paperkg.model.Venue;
import com.example.paperkg.repository.AuthorRepository;
import com.example.paperkg.repository.PaperRepository;
import com.example.paperkg.repository.VenueRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class DblpCrawlerService {

    private static final Logger log = LoggerFactory.getLogger(DblpCrawlerService.class);
    private static final int MAX_STATUS_ENTRIES = 200;
    private static final int STATUS_EXPIRE_HOURS = 24;

    private final DblpClient dblpClient;
    private final SemanticScholarClient semanticScholarClient;
    private final PaperRepository paperRepository;
    private final AuthorRepository authorRepository;
    private final VenueRepository venueRepository;
    private final Neo4jClient neo4jClient;

    private final ThreadPoolExecutor schedulerExecutor;
    private final ThreadPoolExecutor workerExecutor;
    private final ScheduledExecutorService cleanupScheduler;
    private final ConcurrentMap<String, CrawlStatus> statusRegistry = new ConcurrentHashMap<>();
    private final ReentrantLock evictionLock = new ReentrantLock();

    public DblpCrawlerService(DblpClient dblpClient,
                              SemanticScholarClient semanticScholarClient,
                              PaperRepository paperRepository,
                              AuthorRepository authorRepository,
                              VenueRepository venueRepository,
                              Neo4jClient neo4jClient) {
        this.dblpClient = dblpClient;
        this.semanticScholarClient = semanticScholarClient;
        this.paperRepository = paperRepository;
        this.authorRepository = authorRepository;
        this.venueRepository = venueRepository;
        this.neo4jClient = neo4jClient;

        this.schedulerExecutor = new ThreadPoolExecutor(
                2, 2, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(50),
                newDaemonFactory("crawl-scheduler"),
                new ThreadPoolExecutor.CallerRunsPolicy());

        this.workerExecutor = new ThreadPoolExecutor(
                4, 8, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(200),
                newDaemonFactory("crawl-worker"),
                new ThreadPoolExecutor.CallerRunsPolicy());

        this.cleanupScheduler = Executors.newSingleThreadScheduledExecutor(
                newDaemonFactory("status-cleanup"));
        this.cleanupScheduler.scheduleAtFixedRate(this::evictStaleStatuses, 1, 1, TimeUnit.HOURS);
    }

    private static ThreadFactory newDaemonFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(0);
        return r -> {
            Thread t = new Thread(r, prefix + "-" + counter.incrementAndGet());
            t.setDaemon(true);
            t.setUncaughtExceptionHandler((thread, ex) ->
                    LoggerFactory.getLogger(DblpCrawlerService.class)
                            .error("Uncaught exception in thread {}: {}", thread.getName(), ex.getMessage(), ex));
            return t;
        };
    }

    public CrawlStatus submitCrawl(List<String> venues, List<Integer> years) {
        evictIfOverLimit();
        String taskId = UUID.randomUUID().toString().substring(0, 8);
        CrawlStatus status = new CrawlStatus(taskId);
        int totalTasks = venues.size() * years.size();
        status.setTotalVenues(totalTasks);
        statusRegistry.put(taskId, status);

        schedulerExecutor.execute(() -> {
            status.markRunning();
            List<Future<?>> futures = new ArrayList<>();

            for (String venue : venues) {
                for (int year : years) {
                    String key = venue + "/" + year;
                    futures.add(workerExecutor.submit(() -> {
                        status.venueStarted(key);
                        try {
                            int count = crawlAndImport(venue, year);
                            status.venueCompleted(key, count);
                        } catch (Exception e) {
                            log.error("Failed to crawl {}: {}", key, e.getMessage());
                            status.venueFailed(key, e.getMessage());
                        }
                    }));
                }
            }

            for (Future<?> f : futures) {
                try { f.get(); } catch (Exception ignored) {}
            }
            status.markCompleted();
        });

        return status;
    }

    public CrawlStatus submitEnrichCitations() {
        evictIfOverLimit();
        String taskId = "enrich-" + UUID.randomUUID().toString().substring(0, 8);
        CrawlStatus status = new CrawlStatus(taskId);
        statusRegistry.put(taskId, status);

        schedulerExecutor.execute(() -> {
            status.markRunning();
            try {
                enrichCitations(status);
                status.markCompleted();
            } catch (Exception e) {
                status.markFailed(e.getMessage());
            }
        });

        return status;
    }

    public CrawlStatus getStatus(String taskId) {
        return statusRegistry.get(taskId);
    }

    public Collection<CrawlStatus> getAllStatuses() {
        return statusRegistry.values();
    }

    public int crawlAndImport(String venueKey, int year) {
        log.info("Starting crawl for venue={} year={}", venueKey, year);

        List<Map<String, Object>> papers = dblpClient.fetchPapers(venueKey, year);
        log.info("Fetched {} papers from DBLP for {}/{}", papers.size(), venueKey, year);

        String venueName = extractVenueName(venueKey);
        String venueType = venueKey.startsWith("journals/") ? "JOURNAL" : "CONFERENCE";
        Venue venue = venueRepository.findByName(venueName)
                .orElseGet(() -> venueRepository.save(new Venue(venueName, venueType)));

        int imported = 0;
        for (Map<String, Object> paperData : papers) {
            if (importPaper(paperData, venue)) {
                imported++;
            }
        }

        log.info("Import complete for venue={} year={}, imported={}", venueKey, year, imported);
        return imported;
    }

    private void enrichCitations(CrawlStatus status) {
        log.info("Starting citation enrichment via Semantic Scholar");
        List<Paper> allPapers = paperRepository.findAll();
        status.setTotalVenues(allPapers.size());

        int processed = 0;
        for (Paper paper : allPapers) {
            try {
                // Step 1: resolve and persist S2 ID mapping for this paper
                if (paper.getS2Id() == null) {
                    String s2Id = semanticScholarClient.resolveS2Id(paper.getTitle());
                    if (s2Id != null) {
                        paper.setS2Id(s2Id);
                        paperRepository.save(paper);
                    }
                }

                // Step 2: fetch citation refs (each has s2Id + title)
                var citationRefs = semanticScholarClient.fetchCitations(paper.getTitle());
                int linked = 0;
                for (var ref : citationRefs) {
                    // Try match by s2Id first
                    boolean matched = linkByS2Id(paper.getPaperId(), ref.s2Id());
                    // Fallback: fuzzy title match
                    if (!matched && ref.title() != null) {
                        matched = linkByFuzzyTitle(paper.getPaperId(), ref.title());
                    }
                    if (matched) linked++;
                }
                processed++;
                status.venueCompleted(paper.getPaperId(), linked);
            } catch (Exception e) {
                log.warn("Citation enrichment failed for paper {}: {}", paper.getPaperId(), e.getMessage());
                status.venueFailed(paper.getPaperId(), e.getMessage());
            }
        }
        log.info("Citation enrichment done, processed {} papers", processed);
    }

    private boolean linkByS2Id(String fromDblpId, String citedS2Id) {
        var result = neo4jClient.query(
                "MATCH (a:Paper {paperId: $fromId}), (b:Paper {s2Id: $s2Id}) " +
                "MERGE (a)-[:CITES]->(b) RETURN count(*) AS cnt")
                .bind(fromDblpId).to("fromId")
                .bind(citedS2Id).to("s2Id")
                .fetch().one();
        return result.map(r -> ((Number) r.get("cnt")).intValue() > 0).orElse(false);
    }

    private boolean linkByFuzzyTitle(String fromDblpId, String citedTitle) {
        // Use Neo4j CONTAINS for initial candidate filter, then verify with Jaccard in Java
        String normalized = citedTitle.toLowerCase().replaceAll("[^a-z0-9\\s]", "").trim();
        String[] words = normalized.split("\\s+");
        // Use first 3 significant words (>3 chars) for Neo4j filter
        String filterWord = java.util.Arrays.stream(words)
                .filter(w -> w.length() > 3)
                .findFirst()
                .orElse(words.length > 0 ? words[0] : "");

        if (filterWord.isEmpty()) return false;

        var candidates = neo4jClient.query(
                "MATCH (b:Paper) WHERE toLower(b.title) CONTAINS $word " +
                "RETURN b.paperId AS paperId, b.title AS title LIMIT 10")
                .bind(filterWord).to("word")
                .fetch().all();

        for (var row : candidates) {
            String candidateTitle = (String) row.get("title");
            if (SemanticScholarClient.isFuzzyMatch(citedTitle, candidateTitle)) {
                String candidateId = (String) row.get("paperId");
                neo4jClient.query(
                        "MATCH (a:Paper {paperId: $fromId}), (b:Paper {paperId: $toId}) " +
                        "MERGE (a)-[:CITES]->(b)")
                        .bind(fromDblpId).to("fromId")
                        .bind(candidateId).to("toId")
                        .run();
                return true;
            }
        }
        return false;
    }

    public void generateSyntheticCitations() {
        log.info("Generating synthetic citation relationships");
        neo4jClient.query(
                "MATCH (p:Paper) WHERE p.year > 2024 " +
                "WITH p " +
                "MATCH (cited:Paper) WHERE cited.year < p.year AND rand() < 0.01 " +
                "WITH p, cited LIMIT 5 " +
                "MERGE (p)-[:CITES]->(cited)")
                .run();
        log.info("Synthetic citations generated");
    }

    private boolean importPaper(Map<String, Object> paperData, Venue venue) {
        String paperId = (String) paperData.get("key");
        if (paperId == null || paperRepository.findByPaperId(paperId).isPresent()) {
            return false;
        }

        Paper paper = new Paper();
        paper.setPaperId(paperId);
        paper.setTitle((String) paperData.get("title"));
        paper.setYear(((Number) paperData.get("year")).intValue());
        paper.setDoi((String) paperData.get("doi"));
        paper.setVenue(venue);

        @SuppressWarnings("unchecked")
        List<Map<String, String>> authorsList = (List<Map<String, String>>) paperData.get("authors");
        if (authorsList != null) {
            List<Author> authors = new ArrayList<>();
            for (Map<String, String> authorData : authorsList) {
                String name = authorData.get("name");
                Author author = authorRepository.findByName(name)
                        .orElseGet(() -> {
                            Author a = new Author(name);
                            a.setDblpPid(authorData.get("pid"));
                            return authorRepository.save(a);
                        });
                authors.add(author);
            }
            paper.setAuthors(authors);
        }

        paperRepository.save(paper);
        return true;
    }

    private String extractVenueName(String venueKey) {
        String[] parts = venueKey.split("/");
        return parts[parts.length - 1].toUpperCase();
    }

    private void evictStaleStatuses() {
        evictionLock.lock();
        try {
            LocalDateTime cutoff = LocalDateTime.now().minusHours(STATUS_EXPIRE_HOURS);
            statusRegistry.entrySet().removeIf(entry -> {
                CrawlStatus s = entry.getValue();
                return s.getEndTime() != null && s.getEndTime().isBefore(cutoff);
            });
        } finally {
            evictionLock.unlock();
        }
    }

    private void evictIfOverLimit() {
        if (statusRegistry.size() < MAX_STATUS_ENTRIES) {
            return;
        }
        evictionLock.lock();
        try {
            if (statusRegistry.size() < MAX_STATUS_ENTRIES) {
                return;
            }
            statusRegistry.entrySet().stream()
                    .filter(e -> e.getValue().getState() == CrawlStatus.State.COMPLETED
                              || e.getValue().getState() == CrawlStatus.State.FAILED)
                    .sorted(Comparator.comparing(e -> e.getValue().getStartTime()))
                    .limit(statusRegistry.size() - MAX_STATUS_ENTRIES / 2)
                    .map(Map.Entry::getKey)
                    .toList()
                    .forEach(statusRegistry::remove);
        } finally {
            evictionLock.unlock();
        }
    }
}
