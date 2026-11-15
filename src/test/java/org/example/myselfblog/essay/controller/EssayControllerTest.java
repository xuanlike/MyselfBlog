package org.example.myselfblog.essay.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.myselfblog.common.exception.AllExceptionHandler;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.essay.mapper.EssayMapper;
import org.example.myselfblog.essay.request.CreateEssayRequest;
import org.example.myselfblog.essay.service.EssayService;
import org.example.myselfblog.essay.vo.EssayDetailVO;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.http.HttpMethod;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class EssayControllerTest {

    @Mock
    private EssayService essayService;
    @Mock
    private EssayMapper essayMapper;
    @Mock
    private UserMapper userMapper;
    @InjectMocks
    private EssayController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        // 使用真实的参数绑定和异常处理，Service、Mapper 则使用测试替身。
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new AllExceptionHandler())
                .build();
    }

    @Test
    void publishesForLoggedInUserAndReturnsUnifiedResponse() throws Exception {
        User user = new User();
        user.setId(1L);
        when(userMapper.selectById(1L)).thenReturn(user);
        when(essayService.addEssay(any(CreateEssayRequest.class), eq(user))).thenReturn(true);

        mockMvc.perform(post("/essay/add")
                        .sessionAttr("loginUserId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Spring Boot", "essay":"正文"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("文章发布成功"));

        CreateEssayRequest expected = new CreateEssayRequest();
        expected.setTitle("Spring Boot");
        expected.setEssay("正文");
        verify(essayService).addEssay(expected, user);
        verifyNoInteractions(essayMapper);
    }

    @Test
    void rejectsPublishingWithoutLogin() throws Exception {
        mockMvc.perform(post("/essay/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"标题\",\"essay\":\"正文\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("请先登录"));

        verifyNoInteractions(essayService, essayMapper, userMapper);
    }

    @Test
    void translatesFailedPublishResultToServerError() throws Exception {
        User user = new User();
        when(userMapper.selectById(1L)).thenReturn(user);
        when(essayService.addEssay(any(CreateEssayRequest.class), eq(user))).thenReturn(false);

        mockMvc.perform(post("/essay/add")
                        .sessionAttr("loginUserId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"标题\",\"essay\":\"正文\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("文章发布失败，请稍后重试"));
    }

    @Test
    void delegatesGuestDetailQueryToService() throws Exception {
        EssayDetailVO essay = new EssayDetailVO();
        essay.setId(7L);
        essay.setTitle("文章标题");
        when(essayService.getEssayDetail(7L, null)).thenReturn(essay);

        mockMvc.perform(get("/essay/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.title").value("文章标题"));

        verify(essayService).getEssayDetail(7L, null);
        verifyNoInteractions(essayMapper, userMapper);
    }

    @Test
    void suppliesLoggedInUserToDetailQuery() throws Exception {
        User user = new User();
        when(userMapper.selectById(1L)).thenReturn(user);
        when(essayService.getEssayDetail(7L, user)).thenReturn(new EssayDetailVO());

        mockMvc.perform(get("/essay/7").sessionAttr("loginUserId", 1L))
                .andExpect(status().isOk());

        verify(essayService).getEssayDetail(7L, user);
    }

    @Test
    void defaultsToFirstPageOfTenWithoutLogin() throws Exception {
        when(essayService.getAllEssay(1L, 10L, null, null, null)).thenReturn(new Page<>(1, 10, 0));

        mockMvc.perform(get("/essay/essays"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.current").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty());

        verify(essayService).getAllEssay(1L, 10L, null, null, null);
        verifyNoInteractions(essayMapper, userMapper);
    }

    @Test
    void returnsRequestedPageAndItsMetadata() throws Exception {
        Essay essay = new Essay();
        essay.setId(3L);
        essay.setTitle("第三篇文章");
        Page<Essay> page = new Page<>(2, 2, 3);
        page.setRecords(List.of(essay));
        when(essayService.getAllEssay(2L, 2L, null, null, null)).thenReturn(page);

        mockMvc.perform(get("/essay/essays").param("pageNum", "2").param("pageSize", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(2))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.pages").value(2))
                .andExpect(jsonPath("$.data.records.length()").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(3));

        verify(essayService).getAllEssay(2L, 2L, null, null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pageNum", "pageSize", "categoryId", "tagId"})
    void rejectsNonNumericPaginationParameters(String parameter) throws Exception {
        mockMvc.perform(get("/essay/essays").param(parameter, "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("参数 " + parameter + " 类型不正确"));

        verifyNoInteractions(essayService, essayMapper, userMapper);
    }

    @Test
    void preservesPaginationBusinessErrorStatusAndMessage() throws Exception {
        when(essayService.getAllEssay(0L, 10L, null, null, null))
                .thenThrow(new BusinessException(400, "页码必须大于等于1！"));

        mockMvc.perform(get("/essay/essays").param("pageNum", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("页码必须大于等于1！"));
    }

    @Test
    void forwardsAllSearchFilters() throws Exception {
        when(essayService.getAllEssay(2L, 5L, "Spring", 3L, 4L))
                .thenReturn(new Page<>(2, 5, 0));

        mockMvc.perform(get("/essay/essays").param("pageNum", "2").param("pageSize", "5")
                        .param("keyword", "Spring").param("categoryId", "3").param("tagId", "4"))
                .andExpect(status().isOk());

        verify(essayService).getAllEssay(2L, 5L, "Spring", 3L, 4L);
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /essay/update/7, {}",
            "POST, /essay/delect/7, {}",
            "POST, /essay/isTop/7, {}",
            "POST, /essay/like/7, {}",
            "DELETE, /essay/like/7, {}",
            "POST, /essay/tags/7, {}",
            "POST, /essay/offline/7, {}",
            "GET, /essay/recycle, {}",
            "POST, /essay/restore/7, {}",
            "DELETE, /essay/permanent/7, {}"
    })
    void protectsManagementAndLikeEndpointsWithoutLogin(String method, String path, String body) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), path)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("请先登录"));

        verifyNoInteractions(essayService, essayMapper, userMapper);
    }

    @Test
    void returnsConflictForDuplicateLike() throws Exception {
        User user = new User();
        when(userMapper.selectById(1L)).thenReturn(user);
        when(essayService.likeEssay(7L, user)).thenThrow(new BusinessException(409, "你已经给这篇文章点过赞了"));

        mockMvc.perform(post("/essay/like/7").sessionAttr("loginUserId", 1L))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("你已经给这篇文章点过赞了"));
    }

    @Test
    void delegatesUnlikeForLoggedInUser() throws Exception {
        User user = new User();
        when(userMapper.selectById(1L)).thenReturn(user);
        when(essayService.unlikeEssay(7L, user)).thenReturn(true);

        mockMvc.perform(delete("/essay/like/7").sessionAttr("loginUserId", 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("取消点赞成功"));

        verify(essayService).unlikeEssay(7L, user);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "{\"categoryId\":\"abc\"}"})
    void rejectsMissingOrMalformedJsonBeforeCallingService(String body) throws Exception {
        mockMvc.perform(post("/essay/add").sessionAttr("loginUserId", 1L)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请求体格式错误或字段类型有错误"));

        verifyNoInteractions(essayService, essayMapper, userMapper);
    }

    @Test
    void returnsForbiddenWhenServiceRejectsOrdinaryUser() throws Exception {
        User user = new User();
        when(userMapper.selectById(1L)).thenReturn(user);
        when(essayService.addEssay(any(CreateEssayRequest.class), eq(user)))
                .thenThrow(new BusinessException(403, "只有管理员可以发布文章"));

        mockMvc.perform(post("/essay/add").sessionAttr("loginUserId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"标题\",\"essay\":\"正文\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("只有管理员可以发布文章"));
    }

    @Test
    void hidesDatabaseDetailsFromResponse() throws Exception {
        when(essayService.getAllEssay(1L, 10L, null, null, null))
                .thenThrow(new DuplicateKeyException("internal SQL and connection details"));

        mockMvc.perform(get("/essay/essays"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("数据库操作失败，请稍后"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }
}
