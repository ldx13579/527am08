package com.example.paperkg.dto;

import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

public class CrawlStatus {

    public enum State { PENDING, RUNNING, COMPLETED, FAILED }

    private final String taskId;
    private volatile State state = State.PENDING;
    private final LocalDateTime startTime;
    private volatile LocalDateTime endTime;
    private final AtomicInteger totalVenues = new AtomicInteger(0);
    private final AtomicInteger completedVenues = new AtomicInteger(0);
    private final AtomicInteger totalPapers = new AtomicInteger(0);
    private volatile String errorMessage;
    private final ConcurrentMap<String, String> venueStatus = new ConcurrentHashMap<>();

    public CrawlStatus(String taskId) {
        this.taskId = taskId;
        this.startTime = LocalDateTime.now();
    }

    public void markRunning() { this.state = State.RUNNING; }

    public void markCompleted() {
        this.state = State.COMPLETED;
        this.endTime = LocalDateTime.now();
    }

    public void markFailed(String error) {
        this.state = State.FAILED;
        this.errorMessage = error;
        this.endTime = LocalDateTime.now();
    }

    public void venueStarted(String venue) {
        venueStatus.put(venue, "RUNNING");
    }

    public void venueCompleted(String venue, int paperCount) {
        venueStatus.put(venue, "DONE:" + paperCount);
        completedVenues.incrementAndGet();
        totalPapers.addAndGet(paperCount);
    }

    public void venueFailed(String venue, String error) {
        venueStatus.put(venue, "FAILED:" + error);
        completedVenues.incrementAndGet();
    }

    public String getTaskId() { return taskId; }
    public State getState() { return state; }
    public LocalDateTime getStartTime() { return startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public int getTotalVenues() { return totalVenues.get(); }
    public void setTotalVenues(int total) { totalVenues.set(total); }
    public int getCompletedVenues() { return completedVenues.get(); }
    public int getTotalPapers() { return totalPapers.get(); }
    public String getErrorMessage() { return errorMessage; }
    public ConcurrentMap<String, String> getVenueStatus() { return venueStatus; }
}
