package org.example.myselfblog.essay.service;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.essay.request.CreateDraftRequest;
import org.example.myselfblog.essay.request.CreateEssayRequest;
import org.example.myselfblog.essay.request.SetEssayTagsRequest;
import org.example.myselfblog.essay.vo.EssayDetailVO;
import org.example.myselfblog.tag.entity.Tag;
import org.example.myselfblog.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EssayLifecycleIntegrationTest {

    @Autowired
    private EssayService essayService;
    @Autowired
    private DraftService draftService;
    @Autowired
    private JdbcTemplate jdbc;

    private User admin;
    private User member;

    @BeforeEach
    void prepareData() {
        // 外键保留在测试库中，清理、彻底删除和事务回滚都要遵守真实的关联约束。
        jdbc.update("DELETE FROM comment_message WHERE parent_id IS NOT NULL");
        jdbc.update("DELETE FROM comment_message");
        jdbc.update("DELETE FROM essay_like");
        jdbc.update("DELETE FROM essay_tag");
        jdbc.update("DELETE FROM essay_message");
        jdbc.update("DELETE FROM usermessage");
        jdbc.update("DELETE FROM category");
        jdbc.update("DELETE FROM tag");
        jdbc.update("INSERT INTO usermessage (id, account, access) VALUES (1, 'admin', '1'), (2, 'member', '0'), (3, 'other', '0')");
        jdbc.update("INSERT INTO category (id, name) VALUES (1, 'Java')");
        jdbc.update("INSERT INTO tag (id, name) VALUES (1, 'Spring'), (2, 'Testing')");
        for (int id = 1; id <= 3; id++) {
            jdbc.update("INSERT INTO essay_message (id, title, essay, status, publish_time, category_id) VALUES (?, ?, ?, ?, ?, 1)",
                    id, "文章" + id, "正文" + id, id == 1 ? 1 : id == 2 ? 0 : 2,
                    LocalDateTime.of(2026, 1, id, 12, 0));
        }
        admin = user(1L, "1");
        member = user(2L, "0");
    }

    @Test
    void publishesEssayWithDistinctTagsAndGeneratedId() {
        CreateEssayRequest request = new CreateEssayRequest();
        request.setTitle("新文章");
        request.setEssay("文章正文");
        request.setCategoryId(1L);
        request.setSummary("摘要");
        request.setCoverUrl("/images/cover.png");
        request.setTagIds(List.of(2L, 1L, 2L));

        assertThat(essayService.addEssay(request, admin)).isTrue();

        Long id = jdbc.queryForObject("SELECT id FROM essay_message WHERE title = '新文章'", Long.class);
        assertThat(id).isGreaterThan(0);
        assertThat(jdbc.queryForObject("SELECT status FROM essay_message WHERE id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT publish_time FROM essay_message WHERE id = ?", LocalDateTime.class, id)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT summary FROM essay_message WHERE id = ?", String.class, id)).isEqualTo("摘要");
        assertThat(jdbc.queryForObject("SELECT cover_url FROM essay_message WHERE id = ?", String.class, id)).isEqualTo("/images/cover.png");
        assertThat(jdbc.queryForList("SELECT tag_id FROM essay_tag WHERE essay_id = ? ORDER BY tag_id", Long.class, id))
                .containsExactly(1L, 2L);
    }

    @Test
    void incrementsViewsOnlyForPublishedEssays() {
        assertThat(essayService.getEssay(1L, null).getViewCount()).isEqualTo(1);
        assertThat(essayService.getEssay(1L, member).getViewCount()).isEqualTo(2);
        assertThat(essayService.getEssay(2L, admin).getViewCount()).isZero();
        assertThat(countValue("view_count", 1L)).isEqualTo(2);
        assertThat(countValue("view_count", 2L)).isZero();
    }

    @ParameterizedTest
    @CsvSource({"guest, 401", "member, 403"})
    void protectsDraftContentAndTags(String role, int status) {
        User viewer = role.equals("guest") ? null : member;

        assertBusinessStatus(() -> essayService.getEssay(2L, viewer), status);
        assertBusinessStatus(() -> essayService.getEssayTags(2L, viewer), status);
        assertThat(countValue("view_count", 2L)).isZero();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsInvalidArticleId(Long id) {
        assertBusinessStatus(() -> essayService.getEssay(id, null), 400);
    }

    @ParameterizedTest
    @ValueSource(longs = {3, 999})
    void hidesDeletedAndMissingArticlesEvenFromAdmin(long id) {
        assertBusinessStatus(() -> essayService.getEssay(id, admin), 404);
    }

    @Test
    void detailsReturnOrderedTagsAndCurrentUsersLikeState() {
        jdbc.update("INSERT INTO essay_tag (essay_id, tag_id) VALUES (1, 2), (1, 1)");
        essayService.likeEssay(1L, member);

        EssayDetailVO own = essayService.getEssayDetail(1L, member);
        EssayDetailVO other = essayService.getEssayDetail(1L, user(3L, "0"));
        EssayDetailVO guest = essayService.getEssayDetail(1L, null);

        assertThat(own.isLiked()).isTrue();
        assertThat(other.isLiked()).isFalse();
        assertThat(guest.isLiked()).isFalse();
        assertThat(own.getTags()).extracting(Tag::getId).containsExactly(1L, 2L);
        assertThat(own.getEssay()).isEqualTo("正文1");
        assertThat(own.getLikeCount()).isEqualTo(1);
        assertThat(countValue("view_count", 1L)).isEqualTo(3);
    }

    @Test
    void duplicateLikeDoesNotIncreaseCounter() {
        assertThat(essayService.likeEssay(1L, member)).isTrue();
        assertBusinessStatus(() -> essayService.likeEssay(1L, member), 409);

        assertThat(countValue("like_count", 1L)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_like WHERE essay_id = 1", Long.class)).isEqualTo(1);
    }

    @Test
    void unlikeIsIdempotentAndKeepsOtherUsersLikes() {
        essayService.likeEssay(1L, member);
        essayService.likeEssay(1L, user(3L, "0"));

        assertThat(essayService.unlikeEssay(1L, member)).isTrue();
        assertThat(essayService.unlikeEssay(1L, member)).isTrue();

        assertThat(countValue("like_count", 1L)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT user_id FROM essay_like WHERE essay_id = 1", Long.class))
                .containsExactly(3L);
    }

    @ParameterizedTest
    @ValueSource(longs = {2, 3, 999})
    void rejectsLikingUnavailableArticles(long id) {
        assertBusinessStatus(() -> essayService.likeEssay(id, member), 404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_like", Long.class)).isZero();
    }

    @Test
    void likesRequireLogin() {
        assertBusinessStatus(() -> essayService.likeEssay(1L, null), 401);
        assertBusinessStatus(() -> essayService.unlikeEssay(1L, null), 401);
    }

    @Test
    void replacesDeduplicatesAndClearsTags() {
        jdbc.update("INSERT INTO essay_tag (essay_id, tag_id) VALUES (1, 1), (2, 1)");
        SetEssayTagsRequest request = new SetEssayTagsRequest();
        request.setTagIds(List.of(2L, 2L));

        assertThat(essayService.setEssayTags(1L, request, admin)).isTrue();
        assertThat(essayService.getEssayTags(1L, null)).extracting(Tag::getId).containsExactly(2L);
        assertThat(essayService.getEssayTags(2L, admin)).extracting(Tag::getId).containsExactly(1L);

        request.setTagIds(List.of());
        assertThat(essayService.setEssayTags(1L, request, admin)).isTrue();
        assertThat(essayService.getEssayTags(1L, null)).isEmpty();
    }

    @Test
    void missingReplacementTagDoesNotRemoveExistingTags() {
        jdbc.update("INSERT INTO essay_tag (essay_id, tag_id) VALUES (1, 1)");
        SetEssayTagsRequest request = new SetEssayTagsRequest();
        request.setTagIds(List.of(999L));

        assertBusinessStatus(() -> essayService.setEssayTags(1L, request, admin), 404);
        assertThat(essayService.getEssayTags(1L, null)).extracting(Tag::getId).containsExactly(1L);
    }

    @Test
    void movesBetweenPublishedDraftAndRecycleStates() {
        assertThat(essayService.offlineEssay(1L, admin)).isTrue();
        assertThat(state(1L)).isZero();
        assertThat(draftService.ToEssay(1L, admin)).isTrue();
        assertThat(state(1L)).isEqualTo(1);
        assertThat(essayService.delectEssay(1L, admin)).isTrue();
        assertThat(state(1L)).isEqualTo(2);
        assertThat(essayService.restoreEssay(1L, admin)).isTrue();
        assertThat(state(1L)).isZero();
        assertBusinessStatus(() -> essayService.restoreEssay(1L, admin), 404);
    }

    @Test
    void recycleListsOnlyDeletedArticlesAndOmitsBody() {
        var page = essayService.getRecycleEssays(1L, 10L, admin);

        assertThat(page.getTotal()).isEqualTo(1);
        assertThat(page.getRecords()).extracting(Essay::getId).containsExactly(3L);
        assertThat(page.getRecords()).extracting(Essay::getStatus).containsExactly(2);
        assertThat(page.getRecords()).extracting(Essay::getEssay).containsOnlyNulls();
    }

    @ParameterizedTest
    @CsvSource({"guest, 401", "member, 403"})
    void protectsAdministrativeOperations(String role, int status) {
        User actor = role.equals("guest") ? null : member;
        assertBusinessStatus(() -> essayService.offlineEssay(1L, actor), status);
        assertBusinessStatus(() -> essayService.delectEssay(1L, actor), status);
        assertBusinessStatus(() -> essayService.restoreEssay(3L, actor), status);
        assertBusinessStatus(() -> essayService.permanentDeleteEssay(3L, actor), status);
        assertBusinessStatus(() -> essayService.getRecycleEssays(1L, 10L, actor), status);
        assertBusinessStatus(() -> draftService.getAllDraft(actor), status);
        assertBusinessStatus(() -> draftService.addDraft(new CreateDraftRequest(), actor), status);
        assertBusinessStatus(() -> draftService.ToEssay(2L, actor), status);
    }

    @Test
    void permanentDeletionRemovesRelationsAndRepliesBeforeParents() {
        jdbc.update("INSERT INTO essay_tag (essay_id, tag_id) VALUES (3, 1), (1, 1)");
        jdbc.update("INSERT INTO essay_like (essay_id, user_id) VALUES (3, 2), (1, 2)");
        jdbc.update("INSERT INTO comment_message (id, essay_id, user_id, content) VALUES (1, 3, 2, 'parent')");
        jdbc.update("INSERT INTO comment_message (id, essay_id, user_id, content, parent_id) VALUES (2, 3, 2, 'reply', 1)");

        assertThat(essayService.permanentDeleteEssay(3L, admin)).isTrue();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_message WHERE id = 3", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM comment_message WHERE essay_id = 3", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_tag WHERE essay_id = 3", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_like WHERE essay_id = 3", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_tag WHERE essay_id = 1", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_like WHERE essay_id = 1", Long.class)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2})
    void permanentDeletionRequiresRecycleState(long id) {
        assertBusinessStatus(() -> essayService.permanentDeleteEssay(id, admin), 404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_message", Long.class)).isEqualTo(3);
    }

    @Test
    void savesEmptyDraftThenEditsAndPublishesIt() {
        Long id = draftService.addDraft(new CreateDraftRequest(), admin);
        assertThat(id).isGreaterThan(0);
        Essay empty = essayService.getEssay(id, admin);
        assertThat(empty.getTitle()).isEmpty();
        assertThat(empty.getEssay()).isEmpty();
        assertThat(empty.getStatus()).isZero();
        assertBusinessStatus(() -> draftService.ToEssay(id, admin), 400);

        Essay edit = new Essay();
        edit.setTitle("完成的草稿");
        edit.setEssay("草稿正文");
        assertThat(draftService.updateDraft(id, edit, admin)).isTrue();
        assertThat(draftService.ToEssay(id, admin)).isTrue();
        assertThat(state(id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT publish_time FROM essay_message WHERE id = ?", LocalDateTime.class, id)).isNotNull();
        assertBusinessStatus(() -> draftService.updateDraft(id, edit, admin), 404);
    }

    @Test
    void draftDeletionMovesOnlyDraftToRecycle() {
        assertThat(draftService.getAllDraft(admin)).extracting(Essay::getId).containsExactly(2L);
        assertThat(draftService.delectDraft(2L, admin)).isTrue();
        assertThat(state(2L)).isEqualTo(2);
        assertBusinessStatus(() -> draftService.delectDraft(1L, admin), 404);
    }

    @Test
    void updateClearsOptionalFieldsAndPreservesCountersAndState() {
        jdbc.update("UPDATE essay_message SET summary = 'old', cover_url = '/old.png', like_count = 5, view_count = 8 WHERE id = 1");
        Essay edit = new Essay();
        edit.setTitle("新标题");
        edit.setEssay("新正文");
        edit.setStatus(2);
        edit.setLikeCount(999L);

        assertThat(essayService.updateEssay(1L, edit, admin)).isTrue();

        assertThat(state(1L)).isEqualTo(1);
        assertThat(countValue("like_count", 1L)).isEqualTo(5);
        assertThat(countValue("view_count", 1L)).isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT summary FROM essay_message WHERE id = 1", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT cover_url FROM essay_message WHERE id = 1", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT category_id FROM essay_message WHERE id = 1", Long.class)).isNull();
    }

    @Test
    void adjacentArticlesUsePublishTimeAndIdAndIgnoreDrafts() {
        LocalDateTime time = LocalDateTime.of(2026, 1, 1, 12, 0);
        jdbc.update("INSERT INTO essay_message (id, title, essay, status, publish_time, is_top) VALUES (4, 'older', 'body', 1, ?, 1)", time.minusDays(1));
        jdbc.update("INSERT INTO essay_message (id, title, essay, status, publish_time) VALUES (5, 'same time', 'body', 1, ?)", time);

        assertThat(essayService.getFrontEssay(1L).getId()).isEqualTo(4L);
        assertThat(essayService.getUnderEssay(1L).getId()).isEqualTo(5L);
        assertThat(essayService.getFrontEssay(4L)).isNull();
        assertThat(essayService.getUnderEssay(5L)).isNull();
    }

    @Test
    void editDetailReturnsPublishedEssayWithoutCountingView() {
        jdbc.update("UPDATE essay_message SET view_count = 7 WHERE id = 1");

        EssayDetailVO detail = essayService.getEssayEditDetail(1L, admin);

        assertThat(detail.getId()).isEqualTo(1L);
        assertThat(detail.getTitle()).isEqualTo("文章1");
        assertThat(detail.getEssay()).isEqualTo("正文1");
        assertThat(detail.getStatus()).isEqualTo(1);
        assertThat(detail.getCategoryId()).isEqualTo(1L);
        assertThat(countValue("view_count", 1L)).isEqualTo(7);

        // 连续读取两次仍不能改变阅读数。
        essayService.getEssayEditDetail(1L, admin);
        assertThat(countValue("view_count", 1L)).isEqualTo(7);
    }

    @Test
    void editDetailRejectsAnonymousNonAdminAndUnpublished() {
        assertBusinessStatus(() -> essayService.getEssayEditDetail(1L, null), 401);
        assertBusinessStatus(() -> essayService.getEssayEditDetail(1L, member), 403);
        assertBusinessStatus(() -> essayService.getEssayEditDetail(0L, admin), 400);
        assertBusinessStatus(() -> essayService.getEssayEditDetail(2L, admin), 404);
        assertBusinessStatus(() -> essayService.getEssayEditDetail(3L, admin), 404);
        assertBusinessStatus(() -> essayService.getEssayEditDetail(99L, admin), 404);
    }

    private int state(Long id) {
        return jdbc.queryForObject("SELECT status FROM essay_message WHERE id = ?", Integer.class, id);
    }

    private long countValue(String column, Long id) {
        // column 只由本测试中的固定字符串传入。
        return jdbc.queryForObject("SELECT " + column + " FROM essay_message WHERE id = ?", Long.class, id);
    }

    private static User user(long id, String access) {
        User user = new User();
        user.setId(id);
        user.setAccess(access);
        return user;
    }

    private static void assertBusinessStatus(Runnable action, int status) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getStatus()).isEqualTo(status));
    }
}
