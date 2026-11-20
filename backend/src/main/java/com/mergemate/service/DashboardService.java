package com.mergemate.service;

import com.mergemate.dto.ReviewDtos.*;
import com.mergemate.entity.Review;
import com.mergemate.entity.ReviewStatus;
import com.mergemate.entity.RiskLevel;
import com.mergemate.exception.ApiException;
import com.mergemate.repository.BuildErrorRepository;
import com.mergemate.repository.ReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Review history, review details, build errors, CSV export and dashboard numbers - only the user's own data. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)   // lets the DTOs read lazy issues/alerts
public class DashboardService {

    private static final int WEEKS = 8;
    private static final int PAGE_SIZE = 15;

    private final ReviewRepository reviewRepository;
    private final BuildErrorRepository buildErrorRepository;

    public Page<ReviewSummary> reviews(Long userId, Long repoId, RiskLevel risk, int page) {
        return reviewRepository.search(userId, repoId, risk, PageRequest.of(Math.max(page, 0), PAGE_SIZE))
                .map(ReviewSummary::from);
    }

    public ReviewDetail review(Long userId, Long reviewId) {
        Review r = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Review not found"));
        if (!Objects.equals(r.getRepo().getUser().getId(), userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This review belongs to another user");
        }
        return ReviewDetail.from(r);
    }

    public List<BuildErrorItem> buildErrors(Long userId) {
        return buildErrorRepository.findAllForUser(userId).stream().map(BuildErrorItem::from).toList();
    }

    public DashboardStats stats(Long userId) {
        List<Review> reviews = reviewRepository.findAllForUser(userId).stream()
                .filter(r -> r.getStatus() == ReviewStatus.DONE).toList();

        Map<String, Long> risk = new LinkedHashMap<>();
        for (RiskLevel level : RiskLevel.values()) {
            risk.put(level.name(), reviews.stream().filter(r -> r.getRiskLevel() == level).count());
        }

        // reviews per week (Monday-based) for the last 8 weeks, oldest first
        LocalDate thisMonday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<WeekCount> perWeek = new ArrayList<>();
        for (int i = WEEKS - 1; i >= 0; i--) {
            LocalDate start = thisMonday.minusWeeks(i);
            LocalDate end = start.plusWeeks(1);
            long count = reviews.stream().map(r -> r.getCreatedAt().toLocalDate())
                    .filter(d -> !d.isBefore(start) && d.isBefore(end)).count();
            perWeek.add(new WeekCount(start.format(DateTimeFormatter.ofPattern("d MMM")), count));
        }

        return new DashboardStats(
                reviews.size(),
                reviews.stream().mapToLong(Review::getBreakingChanges).sum(),
                reviews.stream().mapToLong(r -> r.getAlerts().size()).sum(),
                reviews.stream().mapToLong(Review::getFindingsBlocked).sum(),
                reviews.stream().mapToLong(Review::getSuggestionsPosted).sum(),
                buildErrorRepository.findAllForUser(userId).size(),
                risk, perWeek,
                reviews.stream().limit(5).map(ReviewSummary::from).toList());
    }

    /** All matching reviews as CSV (opens in Excel). */
    public String csv(Long userId, Long repoId, RiskLevel risk) {
        StringBuilder csv = new StringBuilder("id,repository,pr_number,title,author,risk,score,lines_added,"
                + "lines_removed,files_changed,changed_methods,context_chunks,breaking_changes,security_alerts,"
                + "findings_blocked,suggestions_posted,status,created_at\n");
        int page = 0;
        Page<Review> batch;
        do {
            batch = reviewRepository.search(userId, repoId, risk, PageRequest.of(page++, 200));
            for (Review r : batch) {
                csv.append(String.join(",", String.valueOf(r.getId()), q(r.getRepo().getFullName()),
                        String.valueOf(r.getPrNumber()), q(r.getPrTitle()), q(r.getAuthor()),
                        String.valueOf(r.getRiskLevel()), r.getScore() == null ? "" : String.valueOf(r.getScore()),
                        String.valueOf(r.getLinesAdded()), String.valueOf(r.getLinesRemoved()),
                        String.valueOf(r.getFilesChanged()), String.valueOf(r.getChangedMethods()),
                        String.valueOf(r.getContextChunksUsed()), String.valueOf(r.getBreakingChanges()),
                        String.valueOf(r.getAlerts().size()), String.valueOf(r.getFindingsBlocked()),
                        String.valueOf(r.getSuggestionsPosted()), r.getStatus().name(),
                        r.getCreatedAt().toString())).append('\n');
            }
        } while (batch.hasNext());
        return csv.toString();
    }

    /** CSV quoting: wrap in quotes, double any quote inside; neutralise spreadsheet formulas. */
    static String q(String value) {
        if (value == null) return "";
        String v = value.matches("^[=+\\-@].*") ? "'" + value : value;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
