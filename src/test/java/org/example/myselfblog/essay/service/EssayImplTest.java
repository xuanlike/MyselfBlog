package org.example.myselfblog.essay.service;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.essay.mapper.EssayMapper;
import org.example.myselfblog.essay.mapper.EssayTagMapper;
import org.example.myselfblog.category.mapper.CategoryMapper;
import org.example.myselfblog.tag.mapper.TagMapper;
import org.example.myselfblog.essay.request.CreateEssayRequest;
import org.example.myselfblog.essay.service.impl.EssayImpl;
import org.example.myselfblog.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.stream.Stream;
import java.util.List;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EssayImplTest {

    @Mock
    private EssayMapper essayMapper;
    @Mock
    private CategoryMapper categoryMapper;
    @Mock
    private TagMapper tagMapper;
    @Mock
    private EssayTagMapper essayTagMapper;
    @InjectMocks
    private EssayImpl service;

    @Test
    void publishesRequestContentWithPublishedStatus() {
        when(essayMapper.insert(any(Essay.class))).thenReturn(1);

        assertTrue(service.addEssay(validRequest(), admin()));

        ArgumentCaptor<Essay> savedEssay = ArgumentCaptor.forClass(Essay.class);
        verify(essayMapper).insert(savedEssay.capture());
        assertEquals("文章标题", savedEssay.getValue().getTitle());
        assertEquals("文章正文", savedEssay.getValue().getEssay());
        assertEquals(Integer.valueOf(1), savedEssay.getValue().getStatus());
        assertNotNull(savedEssay.getValue().getPublishTime());
    }

    @Test
    void throwsBusinessExceptionWhenInsertAffectsNoRows() {
        when(essayMapper.insert(any(Essay.class))).thenReturn(0);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.addEssay(validRequest(), admin()));

        assertEquals(500, exception.getStatus());
        assertEquals("文章发布失败，请稍后重试", exception.getMessage());
    }

    @Test
    void rejectsPublishingWithoutLoginBeforeAccessingDatabase() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.addEssay(validRequest(), null));

        assertEquals(401, exception.getStatus());
        verifyNoInteractions(essayMapper);
    }

    @Test
    void rejectsPublishingByOrdinaryUserBeforeAccessingDatabase() {
        User user = new User();
        user.setAccess("0");

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.addEssay(validRequest(), user));

        assertEquals(403, exception.getStatus());
        verifyNoInteractions(essayMapper);
    }

    @ParameterizedTest
    @MethodSource("invalidPagination")
    void rejectsInvalidPaginationBeforeAccessingDatabase(Long pageNum, Long pageSize,
                                                       String expectedMessage) {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.getAllEssay(pageNum, pageSize, null, null, null));

        assertEquals(400, exception.getStatus());
        assertEquals(expectedMessage, exception.getMessage());
        verifyNoInteractions(essayMapper);
    }

    static Stream<Arguments> invalidPagination() {
        return Stream.of(
                Arguments.of(null, 10L, "页码必须大于等于1！"),
                Arguments.of(0L, 10L, "页码必须大于等于1！"),
                Arguments.of(-1L, 10L, "页码必须大于等于1！"),
                Arguments.of(1L, null, "每页条数必须在1到50之间"),
                Arguments.of(1L, 0L, "每页条数必须在1到50之间"),
                Arguments.of(1L, -1L, "每页条数必须在1到50之间"),
                Arguments.of(1L, 51L, "每页条数必须在1到50之间")
        );
    }

    @ParameterizedTest
    @MethodSource("invalidContent")
    void rejectsInvalidContentBeforeAccessingDatabase(CreateEssayRequest request) {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.addEssay(request, admin()));

        assertEquals(400, exception.getStatus());
        verifyNoInteractions(essayMapper, categoryMapper, tagMapper, essayTagMapper);
    }

    static Stream<Arguments> invalidContent() {
        return Stream.of(
                Arguments.of((CreateEssayRequest) null),
                Arguments.of(request(null, "正文")),
                Arguments.of(request("标题", null)),
                Arguments.of(request(" \t ", "正文")),
                Arguments.of(request("标题", "\n ")),
                Arguments.of(request("题".repeat(121), "正文"))
        );
    }

    @Test
    void acceptsMaximumTitleSummaryAndCoverLengths() {
        CreateEssayRequest request = request("题".repeat(120), "正文");
        request.setSummary("摘".repeat(200));
        request.setCoverUrl("x".repeat(500));
        when(essayMapper.insert(any(Essay.class))).thenReturn(1);

        assertTrue(service.addEssay(request, admin()));

        ArgumentCaptor<Essay> saved = ArgumentCaptor.forClass(Essay.class);
        verify(essayMapper).insert(saved.capture());
        assertEquals(request.getSummary(), saved.getValue().getSummary());
        assertEquals(request.getCoverUrl(), saved.getValue().getCoverUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {"summary", "coverUrl"})
    void rejectsOverlongOptionalFields(String field) {
        CreateEssayRequest request = validRequest();
        if (field.equals("summary")) {
            request.setSummary("x".repeat(201));
        } else {
            request.setCoverUrl("x".repeat(501));
        }

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.addEssay(request, admin()));

        assertEquals(400, exception.getStatus());
        verifyNoInteractions(essayMapper, categoryMapper, tagMapper, essayTagMapper);
    }

    @ParameterizedTest
    @MethodSource("invalidTagIds")
    void rejectsInvalidTagsBeforeInsertingEssay(List<Long> tagIds) {
        CreateEssayRequest request = validRequest();
        request.setTagIds(tagIds);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.addEssay(request, admin()));

        assertEquals(400, exception.getStatus());
        verifyNoInteractions(essayMapper, tagMapper, essayTagMapper);
    }

    static Stream<Arguments> invalidTagIds() {
        return Stream.of(
                Arguments.of(Arrays.asList(1L, null)),
                Arguments.of(List.of(0L)),
                Arguments.of(List.of(-1L))
        );
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void rejectsInvalidCategoryBeforeAccessingDatabase(long id) {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.getAllEssay(1L, 10L, null, id, null));

        assertEquals(400, exception.getStatus());
        verifyNoInteractions(essayMapper, categoryMapper, tagMapper);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void rejectsInvalidTagBeforeAccessingDatabase(long id) {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.getAllEssay(1L, 10L, null, null, id));

        assertEquals(400, exception.getStatus());
        verifyNoInteractions(essayMapper, categoryMapper, tagMapper);
    }

    private static CreateEssayRequest request(String title, String body) {
        CreateEssayRequest request = new CreateEssayRequest();
        request.setTitle(title);
        request.setEssay(body);
        return request;
    }

    private CreateEssayRequest validRequest() {
        CreateEssayRequest request = new CreateEssayRequest();
        request.setTitle("文章标题");
        request.setEssay("文章正文");
        return request;
    }

    private User admin() {
        User user = new User();
        user.setId(1L);
        user.setAccess("1");
        return user;
    }
}
