package com.mergemate.config;

import com.mergemate.entity.*;
import com.mergemate.repository.BuildErrorRepository;
import com.mergemate.repository.GitRepoRepository;
import com.mergemate.repository.ReviewRepository;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Random;

/**
 * Demo data so the dashboard charts look realistic (Spring profile "demo", fake GitHub mode):
 * ~30 reviews over the last 8 weeks + a few build errors for demo-user/sample-shop.
 * Run: mvn spring-boot:run -Dspring-boot.run.profiles=demo
 */
@Slf4j
@Component
@Profile("demo")
@RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {

    private static final String[] TITLES = {"Add coupon expiry check", "Refactor checkout flow", "Fix stock release on failed payment",
            "Add order history endpoint", "Upgrade Spring Boot", "Email template cleanup", "Speed up price calculation",
            "Add admin order search", "Handle empty carts", "Rename user fields", "Add password reset",
            "Log payment failures", "Cache coupon lookups", "Paginate orders list", "Validate cart quantities"};
    private static final String[] AUTHORS = {"riya-dev", "karan-k", "neha-s", "amit-p", "demo-user"};
    private static final String[] FILES = {"src/main/java/com/shop/service/OrderService.java",
            "src/main/java/com/shop/service/PriceCalculator.java", "src/main/java/com/shop/controller/CheckoutController.java",
            "src/main/java/com/shop/service/UserService.java", "src/main/java/com/shop/service/InventoryService.java"};

    private final AuthService authService;
    private final RepoService repoService;
    private final GitRepoRepository repoRepository;
    private final ReviewRepository reviewRepository;
    private final BuildErrorRepository buildErrorRepository;
    private final AppProperties props;
    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        if (!props.github().fake()) {
            log.warn("DataSeeder only runs in fake GitHub mode - skipped");
            return;
        }
        Long userId = authService.demoLogin().user().id();
        GitRepo repo = repoRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(r -> r.getFullName().equals("demo-user/sample-shop")).findFirst()
                .orElseGet(() -> repoRepository.findById(repoService.addRepo(userId, "demo-user/sample-shop").id()).orElseThrow());
        if (reviewRepository.findByRepoId(repo.getId()).size() >= 20) {
            log.info("Demo data already present - skipped");
            return;
        }

        Random random = new Random(42);   // same data every time
        for (int i = 0; i < 30; i++) {
            Review r = new Review();
            r.setRepo(repo);
            r.setPrNumber(100 + i);
            r.setPrTitle(TITLES[i % TITLES.length]);
            r.setAuthor(AUTHORS[random.nextInt(AUTHORS.length)]);
            r.setCommitSha(String.format("%040x", 0xd3e0L + i));
            r.setStatus(ReviewStatus.DONE);
            r.setAiAvailable(true);
            r.setLinesAdded(5 + random.nextInt(250));
            r.setLinesRemoved(random.nextInt(80));
            r.setFilesChanged(1 + random.nextInt(8));
            r.setChangedMethods(1 + random.nextInt(6));
            r.setContextChunksUsed(random.nextInt(9));
            r.setFindingsBlocked(random.nextInt(10) < 3 ? 1 + random.nextInt(2) : 0);
            r.setSummary("Demo review: " + r.getPrTitle() + ".");

            int roll = random.nextInt(10);
            RiskLevel risk = roll < 5 ? RiskLevel.LOW : roll < 8 ? RiskLevel.MEDIUM : RiskLevel.HIGH;
            r.setRiskLevel(risk);
            r.setScore(risk == RiskLevel.LOW ? 8 + random.nextInt(3) : risk == RiskLevel.MEDIUM ? 5 + random.nextInt(3) : 2 + random.nextInt(4));

            if (risk == RiskLevel.HIGH && random.nextBoolean()) {
                r.setBreakingChanges(1);
                r.addIssue(issue(IssueType.BREAKING_CHANGE, IssueSource.RULE, FILES[1],
                        "`PriceCalculator.calculateTotal` now takes 3 parameters, but `CheckoutController.preview` still calls it with 2",
                        FILES[2], 49));
            } else if (risk == RiskLevel.HIGH) {
                SecurityAlert alert = new SecurityAlert();
                alert.setFileName("src/main/resources/application.properties");
                alert.setLineNumber(12);
                alert.setAlertType(AlertType.AWS_KEY);
                r.addAlert(alert);
            }
            if (risk != RiskLevel.LOW) {
                ReviewIssue bug = issue(IssueType.BUG, IssueSource.AI, FILES[random.nextInt(FILES.length)],
                        "Possible NullPointerException when the value is missing.", null, null);
                bug.setLineNumber(20 + random.nextInt(30));
                bug.setSuggestionText("Check for null before using it.");
                r.addIssue(bug);
                r.setSuggestionsPosted(random.nextBoolean() ? 1 : 0);
            }
            r = reviewRepository.save(r);
            // spread the reviews over the last 8 weeks (created_at is not updatable through JPA)
            jdbc.update("UPDATE reviews SET created_at = ? WHERE id = ?",
                    LocalDateTime.now().minusDays(random.nextInt(56)).minusHours(random.nextInt(24)), r.getId());
        }

        for (BuildErrorType type : List.of(BuildErrorType.TEST_FAILURE, BuildErrorType.COMPILE_ERROR, BuildErrorType.DEPENDENCY_ERROR)) {
            BuildError e = new BuildError();
            e.setRepo(repo);
            e.setPrNumber(110 + type.ordinal());
            e.setRunId(800000L + type.ordinal());
            e.setWorkflowName("CI");
            e.setJobName("build");
            e.setErrorType(type);
            e.setExplanation(switch (type) {
                case TEST_FAILURE -> "PriceCalculatorTest.couponIsAppliedBeforeTax failed.\nThe test expected 212.40 but the code returned 236.00, so the coupon is no longer applied.";
                case COMPILE_ERROR -> "CheckoutController.java line 49 does not compile.\ncalculateTotal now needs 3 arguments but is called with 2.";
                default -> "Maven could not download com.example:payments-sdk:9.9.\nThis version does not exist in Maven Central.";
            });
            e.setFix(switch (type) {
                case TEST_FAILURE -> "Run PriceCalculatorTest locally and check applyDiscount.";
                case COMPILE_ERROR -> "Pass the region argument in CheckoutController.preview.";
                default -> "Use an existing version of payments-sdk in pom.xml.";
            });
            e.setRunUrl("https://github.com/demo-user/sample-shop/actions/runs/" + e.getRunId());
            if (!buildErrorRepository.existsByRunId(e.getRunId())) buildErrorRepository.save(e);
        }
        log.info("Demo data created: 30 reviews and 3 build errors for {}", repo.getFullName());
    }

    private static ReviewIssue issue(IssueType type, IssueSource source, String file, String message,
                                     String relatedFile, Integer relatedLine) {
        ReviewIssue i = new ReviewIssue();
        i.setIssueType(type);
        i.setSource(source);
        i.setFileName(file);
        i.setMessage(message);
        i.setRelatedFile(relatedFile);
        i.setRelatedLine(relatedLine);
        return i;
    }
}
