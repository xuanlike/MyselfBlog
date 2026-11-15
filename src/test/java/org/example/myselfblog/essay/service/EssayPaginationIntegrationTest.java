package org.example.myselfblog.essay.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EssayPaginationIntegrationTest {

    @Autowired
    private EssayService essayService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void prepareEssays() {
        // 所有写入都发生在 H2 内存库，并在每个测试结束后回滚。
        jdbcTemplate.update("DELETE FROM essay_message");
        List<Object[]> essays = new ArrayList<>();
        for (long id = 1; id <= 55; id++) {
            essays.add(new Object[]{id, "文章" + id, "正文" + id,
                    id <= 53 ? 1 : 0, LocalDateTime.of(2026, 1, 1, 0, 0).plusMinutes(id)});
        }
        jdbcTemplate.batchUpdate(
                "INSERT INTO essay_message (id, title, essay, status, publish_time) VALUES (?, ?, ?, ?, ?)", essays);
    }

    @Test
    void paginatesPublishedEssaysInDescendingOrderWithoutDuplicates() {
        Page<Essay> first = page(1L, 10L);
        Page<Essay> second = page(2L, 10L);

        assertThat(first.getTotal()).isEqualTo(53);
        assertThat(first.getPages()).isEqualTo(6);
        assertThat(first.getCurrent()).isEqualTo(1);
        assertThat(first.getRecords()).extracting(Essay::getId)
                .containsExactlyElementsOf(descendingIds(53, 44));
        assertThat(second.getCurrent()).isEqualTo(2);
        assertThat(second.getTotal()).isEqualTo(53);
        assertThat(second.getRecords()).extracting(Essay::getId)
                .containsExactlyElementsOf(descendingIds(43, 34));
        assertThat(first.getRecords()).extracting(Essay::getEssay).containsOnlyNulls();
    }

    @Test
    void returnsOnlyRemainingEssaysOnLastPage() {
        Page<Essay> page = page(6L, 10L);

        assertThat(page.getTotal()).isEqualTo(53);
        assertThat(page.getSize()).isEqualTo(10);
        assertThat(page.getRecords()).extracting(Essay::getId).containsExactly(3L, 2L, 1L);
    }

    @Test
    void returnsEmptyRecordsBeyondLastPageWhilePreservingTotal() {
        Page<Essay> page = page(7L, 10L);

        assertThat(page.getRecords()).isEmpty();
        assertThat(page.getTotal()).isEqualTo(53);
        assertThat(page.getPages()).isEqualTo(6);
        assertThat(page.getCurrent()).isEqualTo(7);
    }

    @Test
    void returnsEmptyPageWhenTableIsEmpty() {
        jdbcTemplate.update("DELETE FROM essay_message");

        Page<Essay> page = page(1L, 10L);

        assertThat(page.getRecords()).isEmpty();
        assertThat(page.getTotal()).isZero();
        assertThat(page.getPages()).isZero();
    }

    @Test
    void returnsEmptyPageWhenOnlyDraftsExist() {
        jdbcTemplate.update("DELETE FROM essay_message WHERE status = 1");

        Page<Essay> page = page(1L, 10L);

        assertThat(page.getRecords()).isEmpty();
        assertThat(page.getTotal()).isZero();
    }

    @Test
    void honorsFiftyPerPageOnBothFirstAndSecondPages() {
        // 防止插件上限变回 20、与 Service 允许的 50 不一致。
        Page<Essay> first = page(1L, 50L);
        Page<Essay> second = page(2L, 50L);

        assertThat(first.getSize()).isEqualTo(50);
        assertThat(first.getTotal()).isEqualTo(53);
        assertThat(first.getPages()).isEqualTo(2);
        assertThat(first.getRecords()).extracting(Essay::getId)
                .containsExactlyElementsOf(descendingIds(53, 4));
        assertThat(second.getSize()).isEqualTo(50);
        assertThat(second.getTotal()).isEqualTo(53);
        assertThat(second.getPages()).isEqualTo(2);
        assertThat(second.getRecords()).extracting(Essay::getId).containsExactly(3L, 2L, 1L);
    }

    @Test
    void sortsByPinnedThenPublishTimeThenId() {
        jdbcTemplate.update("UPDATE essay_message SET is_top = 1 WHERE id IN (1, 2)");
        jdbcTemplate.update("UPDATE essay_message SET publish_time = ? WHERE id IN (1, 2)",
                LocalDateTime.of(2025, 1, 1, 0, 0));
        jdbcTemplate.update("UPDATE essay_message SET publish_time = ? WHERE id IN (52, 53)",
                LocalDateTime.of(2026, 2, 1, 0, 0));

        assertThat(page(1L, 4L).getRecords()).extracting(Essay::getId)
                .containsExactly(2L, 1L, 53L, 52L);
    }

    @Test
    void searchesTitleOrBodyWithoutLeakingDraftsOrDeletedEssays() {
        jdbcTemplate.update("UPDATE essay_message SET title = 'Spring guide' WHERE id = 1");
        jdbcTemplate.update("UPDATE essay_message SET essay = 'Learn Spring' WHERE id = 2");
        jdbcTemplate.update("UPDATE essay_message SET title = 'Spring draft' WHERE id = 54");
        jdbcTemplate.update("UPDATE essay_message SET title = 'Spring deleted', status = 2 WHERE id = 55");

        Page<Essay> result = essayService.getAllEssay(1L, 10L, " Spring ", null, null);

        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getRecords()).extracting(Essay::getId).containsExactly(2L, 1L);
        assertThat(result.getRecords()).extracting(Essay::getEssay).containsOnlyNulls();
    }

    @Test
    void combinesKeywordCategoryAndTagBeforeCountingAndPaging() {
        jdbcTemplate.update("INSERT INTO category (id, name) VALUES (1, 'Java'), (2, 'Life')");
        jdbcTemplate.update("INSERT INTO tag (id, name) VALUES (1, 'Spring'), (2, 'Testing')");
        jdbcTemplate.update("UPDATE essay_message SET category_id = 1 WHERE id IN (1, 2, 3, 54)");
        jdbcTemplate.update("UPDATE essay_message SET category_id = 2 WHERE id = 4");
        jdbcTemplate.update("UPDATE essay_message SET title = 'Spring' WHERE id IN (1, 2, 4, 54)");
        jdbcTemplate.update("INSERT INTO essay_tag (essay_id, tag_id) VALUES (1, 1), (1, 2), (2, 1), (3, 1), (4, 1), (54, 1)");

        Page<Essay> result = essayService.getAllEssay(2L, 1L, "Spring", 1L, 1L);

        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getPages()).isEqualTo(2);
        assertThat(result.getRecords()).extracting(Essay::getId).containsExactly(1L);
    }

    @Test
    void treatsBlankKeywordAsNoFilterAndAcceptsOnePerPage() {
        Page<Essay> result = essayService.getAllEssay(1L, 1L, " \t ", null, null);

        assertThat(result.getTotal()).isEqualTo(53);
        assertThat(result.getPages()).isEqualTo(53);
        assertThat(result.getRecords()).extracting(Essay::getId).containsExactly(53L);
    }

    @Test
    void treatsSqlLookingKeywordAsData() {
        Page<Essay> result = essayService.getAllEssay(1L, 10L, "' OR 1=1 --", null, null);

        assertThat(result.getRecords()).isEmpty();
        assertThat(result.getTotal()).isZero();
    }

    @Test
    void rejectsMissingCategoryAndTag() {
        assertThatThrownBy(() -> essayService.getAllEssay(1L, 10L, null, 999L, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("所选分类不存在");
        assertThatThrownBy(() -> essayService.getAllEssay(1L, 10L, null, null, 999L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("所选标签不存在");
    }

    private Page<Essay> page(long number, long size) {
        return essayService.getAllEssay(number, size, null, null, null);
    }

    private List<Long> descendingIds(long highest, long lowest) {
        return LongStream.rangeClosed(lowest, highest)
                .map(id -> highest + lowest - id)
                .boxed()
                .toList();
    }
}
