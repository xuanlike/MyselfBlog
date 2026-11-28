package org.example.myselfblog.essay.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 后台编辑详情接口的端到端测试：真实 Controller、Service、H2 数据库和统一异常处理。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AdminEssayControllerTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mockMvc;

    @BeforeEach
    void prepareData() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

        jdbc.update("DELETE FROM essay_tag");
        jdbc.update("DELETE FROM essay_message");
        jdbc.update("DELETE FROM usermessage");
        jdbc.update("DELETE FROM category");
        jdbc.update("INSERT INTO usermessage (id, account, access) VALUES (1, 'admin', '1'), (2, 'member', '0')");
        jdbc.update("INSERT INTO category (id, name) VALUES (1, 'Java')");
        jdbc.update("INSERT INTO essay_message (id, title, essay, status, category_id, summary, cover_url, view_count) "
                + "VALUES (1, '已发布文章', '完整正文', 1, 1, '摘要内容', '/images/cover.jpg', 5)");
        jdbc.update("INSERT INTO essay_message (id, title, essay, status) VALUES (2, '草稿文章', '草稿正文', 0)");
        jdbc.update("INSERT INTO essay_message (id, title, essay, status) VALUES (3, '回收站文章', '回收站正文', 2)");
    }

    @Test
    void returnsFullBodyForAdminWithoutIncreasingViewCount() throws Exception {
        mockMvc.perform(get("/admin/essays/1").session(session(1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("文章编辑详情查询成功"))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.title").value("已发布文章"))
                .andExpect(jsonPath("$.data.essay").value("完整正文"))
                .andExpect(jsonPath("$.data.summary").value("摘要内容"))
                .andExpect(jsonPath("$.data.coverUrl").value("/images/cover.jpg"))
                .andExpect(jsonPath("$.data.categoryId").value(1))
                .andExpect(jsonPath("$.data.status").value(1));

        // 后台编辑读取不能产生副作用：连续两次请求后阅读数仍是 5。
        mockMvc.perform(get("/admin/essays/1").session(session(1L)))
                .andExpect(status().isOk());
        assertThat(countValue("view_count", 1L)).isEqualTo(5L);
    }

    @Test
    void rejectsAnonymousVisitor() throws Exception {
        mockMvc.perform(get("/admin/essays/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("请先登录"));
    }

    @Test
    void rejectsSessionWhoseUserNoLongerExists() throws Exception {
        mockMvc.perform(get("/admin/essays/1").session(session(999L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("登录已失效，请重新登录"));
    }

    @Test
    void rejectsOrdinaryUser() throws Exception {
        mockMvc.perform(get("/admin/essays/1").session(session(2L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("只有管理员可以读取文章编辑详情"));
    }

    @Test
    void rejectsDraftRecycledAndMissingEssay() throws Exception {
        for (long id : new long[]{2L, 3L, 99L}) {
            mockMvc.perform(get("/admin/essays/" + id).session(session(1L)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("已发布文章不存在"));
        }
    }

    @Test
    void rejectsNonNumericId() throws Exception {
        mockMvc.perform(get("/admin/essays/abc").session(session(1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("参数 id 类型不正确"));
    }

    private static MockHttpSession session(long loginUserId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("loginUserId", loginUserId);
        return session;
    }

    private long countValue(String column, Long id) {
        // column 只由本测试中的固定字符串传入。
        return jdbc.queryForObject("SELECT " + column + " FROM essay_message WHERE id = ?", Long.class, id);
    }
}
