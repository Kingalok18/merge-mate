package com.mergemate.service.rag;

import com.mergemate.TestUsers;
import com.mergemate.dto.RepoDto;
import com.mergemate.entity.ChunkType;
import com.mergemate.exception.ApiException;
import com.mergemate.repository.CodeReferenceRepository;
import com.mergemate.repository.RagChunkRepository;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Builds the knowledge base of the sample shop repo (fake GitHub + fake embeddings) and asks questions. */
@SpringBootTest
@ActiveProfiles("test")
class KnowledgeBaseTest {

    @Autowired IndexingService indexingService;
    @Autowired RagChatService ragChatService;
    @Autowired RepoService repoService;
    @Autowired AuthService authService;
    @Autowired RagChunkRepository chunkRepository;
    @Autowired CodeReferenceRepository referenceRepository;
    @Autowired FakeEmbeddingService fakeEmbeddings;

    private Long userId;
    private RepoDto repo;

    @BeforeEach
    void setUp() {
        var me = TestUsers.create(authService, "rag");
        userId = me.user().getId();
        repo = repoService.addRepo(userId, "demo-user/sample-shop");
    }

    @Test
    void indexesMethodsClassesTextAndTheCallMap() {
        var result = indexingService.index(repo.id());

        // 21 Java files: 55 methods/constructors and 23 classes/records/interfaces; README + properties = 2 text chunks
        assertThat(result.methods()).isEqualTo(55);
        assertThat(chunkRepository.countByRepoIdAndChunkType(repo.id(), ChunkType.CLASS)).isEqualTo(23);
        assertThat(chunkRepository.countByRepoIdAndChunkType(repo.id(), ChunkType.TEXT)).isEqualTo(2);
        assertThat(result.chunks()).isEqualTo(80);

        // calculateTotal is called from CheckoutController.preview, OrderService.placeOrder and twice in the test
        var callers = referenceRepository.findByRepoIdAndCalledMethod(repo.id(), "calculateTotal");
        assertThat(callers).extracting(r -> r.getCallerClass() + "." + r.getCallerMethod() + ":" + r.getCallLine())
                .containsExactlyInAnyOrder(
                        "CheckoutController.preview:49",
                        "OrderService.placeOrder:42",
                        "PriceCalculatorTest.totalWithoutCouponAddsTax:23",
                        "PriceCalculatorTest.couponIsAppliedBeforeTax:29");
        assertThat(callers).allSatisfy(r -> assertThat(r.getArgCount()).isEqualTo(2));

        var status = repoService.toDto(repoService.getOwnedRepo(userId, repo.id()));
        assertThat(status.indexStatus()).isEqualTo("READY");
        assertThat(status.methodCount()).isEqualTo(55);
        assertThat(status.callLinkCount()).isEqualTo(result.callLinks());
        assertThat(status.lastIndexedSha()).isNotBlank();
    }

    @Test
    void reindexingUnchangedFilesCreatesNoNewEmbeddings() {
        var first = indexingService.index(repo.id());
        int before = fakeEmbeddings.getTextsEmbedded();

        var second = indexingService.index(repo.id());

        assertThat(first.newEmbeddings()).isEqualTo(80);
        assertThat(second.newEmbeddings()).isZero();
        assertThat(fakeEmbeddings.getTextsEmbedded()).isEqualTo(before);
        assertThat(chunkRepository.countByRepoId(repo.id())).isEqualTo(80);   // replaced, not duplicated
    }

    @Test
    void whoCallsCalculateTotalFindsTheCallers() {
        indexingService.index(repo.id());
        var answer = ragChatService.ask(userId, repo.id(), "Who calls calculateTotal?");

        assertThat(answer.found()).isTrue();
        // every real caller is a source, whether search or the call map found it
        assertThat(answer.sources()).extracting(s -> s.className() + "." + s.methodName())
                .contains("CheckoutController.preview", "OrderService.placeOrder",
                        "PriceCalculatorTest.totalWithoutCouponAddsTax");
        assertThat(answer.answer()).containsPattern("\\[\\d]");
        assertThat(answer.sources().getFirst().url())
                .startsWith("https://github.com/demo-user/sample-shop/blob/main/src/").contains("#L");
    }

    @Test
    void whereIsLoginHandledFindsTheAuthMethods() {
        indexingService.index(repo.id());
        var answer = ragChatService.ask(userId, repo.id(), "Where is user login handled?");

        assertThat(answer.sources()).extracting(s -> s.className() + "." + s.methodName())
                .contains("AuthService.login", "AuthController.login");
    }

    @Test
    void unrelatedQuestionIsNotAnswered() {
        indexingService.index(repo.id());
        var answer = ragChatService.ask(userId, repo.id(), "What is the capital of France?");

        assertThat(answer.found()).isFalse();
        assertThat(answer.answer()).isEqualTo(RagChatService.NOT_FOUND);
        assertThat(answer.sources()).isEmpty();
    }

    @Test
    void invalidCitationsAreRemovedAndCounted() {
        indexingService.index(repo.id());
        var answer = ragChatService.ask(userId, repo.id(), "Who calls calculateTotal? [test:bad-citation]");

        assertThat(answer.citationsRemoved()).isEqualTo(1);
        assertThat(answer.answer()).doesNotContain("[12]");
        assertThat(answer.found()).isTrue();
    }

    @Test
    void answerWithoutCitationsIsReplaced() {
        indexingService.index(repo.id());
        var answer = ragChatService.ask(userId, repo.id(), "Who calls calculateTotal? [test:no-citation]");

        assertThat(answer.found()).isFalse();
        assertThat(answer.answer()).isEqualTo(RagChatService.NO_RELIABLE_ANSWER);
    }

    @Test
    void askingBeforeIndexingIsRefusedAndHistoryIsKept() {
        assertThatThrownBy(() -> ragChatService.ask(userId, repo.id(), "Who calls calculateTotal?"))
                .isInstanceOf(ApiException.class).hasMessageContaining("Build the knowledge base first");

        indexingService.index(repo.id());
        ragChatService.ask(userId, repo.id(), "Who calls calculateTotal?");
        assertThat(ragChatService.history(userId, repo.id())).singleElement()
                .satisfies(m -> assertThat(m.sources()).isNotEmpty());
    }

    @Test
    void otherUsersCannotAskAboutMyRepo() {
        var stranger = TestUsers.create(authService, "stranger");
        assertThatThrownBy(() -> ragChatService.ask(stranger.user().getId(), repo.id(), "Who calls calculateTotal?"))
                .isInstanceOf(ApiException.class).hasMessageContaining("another user");
    }
}
