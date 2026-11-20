package com.mergemate.controller;

import com.mergemate.dto.ReviewDtos.BuildErrorItem;
import com.mergemate.dto.ReviewDtos.DashboardStats;
import com.mergemate.dto.ReviewDtos.ReviewDetail;
import com.mergemate.dto.ReviewDtos.ReviewSummary;
import com.mergemate.entity.RiskLevel;
import com.mergemate.security.CurrentUser;
import com.mergemate.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Read-only endpoints behind the Dashboard, Reviews, Review Detail and Build Errors pages. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReviewController {

    private final DashboardService dashboardService;

    @GetMapping("/reviews")
    public Page<ReviewSummary> reviews(@AuthenticationPrincipal CurrentUser user,
                                       @RequestParam(required = false) Long repoId,
                                       @RequestParam(required = false) RiskLevel risk,
                                       @RequestParam(defaultValue = "0") int page) {
        return dashboardService.reviews(user.id(), repoId, risk, page);
    }

    @GetMapping("/reviews/{id}")
    public ReviewDetail review(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return dashboardService.review(user.id(), id);
    }

    @GetMapping("/reviews/export")
    public ResponseEntity<String> export(@AuthenticationPrincipal CurrentUser user,
                                         @RequestParam(required = false) Long repoId,
                                         @RequestParam(required = false) RiskLevel risk) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"mergemate-reviews.csv\"")
                .contentType(new MediaType("text", "csv"))
                .body(dashboardService.csv(user.id(), repoId, risk));
    }

    @GetMapping("/build-errors")
    public List<BuildErrorItem> buildErrors(@AuthenticationPrincipal CurrentUser user) {
        return dashboardService.buildErrors(user.id());
    }

    @GetMapping("/dashboard/stats")
    public DashboardStats stats(@AuthenticationPrincipal CurrentUser user) {
        return dashboardService.stats(user.id());
    }
}
