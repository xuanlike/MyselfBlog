package org.example.myselfblog.essay.service;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.EssayTag;
import org.example.myselfblog.essay.mapper.EssayTagMapper;
import org.example.myselfblog.essay.request.CreateEssayRequest;
import org.example.myselfblog.essay.request.SetEssayTagsRequest;
import org.example.myselfblog.user.entity.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
@ActiveProfiles("test")
class EssayTransactionIntegrationTest {

    @Autowired
    private EssayService service;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoSpyBean
    private EssayTagMapper essayTagMapper;

    private User admin;

    @BeforeEach
    void setUp() {
        cleanup();
        jdbc.update("INSERT INTO tag (id, name) VALUES (101, 'original'), (102, 'replacement')");
        jdbc.update("INSERT INTO essay_message (id, title, essay, status) VALUES (101, 'existing', 'body', 1)");
        jdbc.update("INSERT INTO essay_tag (essay_id, tag_id) VALUES (101, 101)");
        admin = new User();
        admin.setId(1L);
        admin.setAccess("1");
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM essay_tag");
        jdbc.update("DELETE FROM essay_message");
        jdbc.update("DELETE FROM tag");
    }

    @Test
    void rollsBackArticleInsertWhenTagInsertFails() {
        failTagInsert();
        CreateEssayRequest request = new CreateEssayRequest();
        request.setTitle("must roll back");
        request.setEssay("body");
        request.setTagIds(List.of(102L));

        assertThatThrownBy(() -> service.addEssay(request, admin))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(409));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM essay_message", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT essay_id FROM essay_tag", Long.class)).containsExactly(101L);
    }

    @Test
    void restoresOriginalTagsWhenReplacementInsertFails() {
        failTagInsert();
        SetEssayTagsRequest request = new SetEssayTagsRequest();
        request.setTagIds(List.of(102L));

        assertThatThrownBy(() -> service.setEssayTags(101L, request, admin))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(409));

        assertThat(jdbc.queryForList("SELECT tag_id FROM essay_tag WHERE essay_id = 101", Long.class))
                .containsExactly(101L);
    }

    private void failTagInsert() {
        // 不给测试方法加 @Transactional：让 Service 自己结束事务后，再查询回滚结果。
        doThrow(new DataIntegrityViolationException("simulated stale tag"))
                .when(essayTagMapper).insert(any(EssayTag.class));
    }
}
