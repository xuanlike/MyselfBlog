package org.example.myselfblog.Comment.Service.Impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.myselfblog.Comment.Service.CommentService;
import org.example.myselfblog.Comment.eneity.Comment;
import org.example.myselfblog.Comment.mapper.CommentMapper;
import org.example.myselfblog.Comment.request.CreateCommentRequest;
import org.example.myselfblog.Comment.request.ReviewCommentRequest;
import org.example.myselfblog.Comment.vo.CommentVO;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.essay.mapper.EssayMapper;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static net.sf.jsqlparser.parser.feature.Feature.comment;

@Service
public class CommentImpl implements CommentService {

    @Autowired
    private CommentMapper commentMapper;

    @Autowired
    private EssayMapper essayMapper;

    @Autowired
    private UserMapper userMapper;

    @Override
    public boolean addComment(Long essayId, CreateCommentRequest request, User user) {
        validateLogin(user);
        validateEssayId(essayId);

        if (request == null || request.getContent() == null || request.getContent().isBlank() || request.getContent().length() > 1000) {
            throw new BusinessException(400, "不能评论空白内容，评论不能超过1000个字符");
        }

        validatePublishedEssay(essayId);

        Long parentId = request.getParentId();
        if (parentId != null) {
            validateCommentId(parentId);

            Comment paeentComment = getCommentOrThrow(parentId);
            if (!Objects.equals(paeentComment.getEssayId(), essayId)) {
                throw new BusinessException(400, "父评论不属于当前文章");
            }

            if (!Integer.valueOf(1).equals(paeentComment.getStatus())) {
                throw new BusinessException(400, "只能回复审核通过的评论");
            }

            if (paeentComment.getParentId() != null) {
                throw new BusinessException(400, "暂不支持回复二级评论");
            }
        }

        Comment comment = new Comment();
        comment.setEssayId(essayId);
        comment.setUserId(user.getId());
        comment.setContent(request.getContent());
        comment.setStatus(0);
        comment.setParentId(parentId);

        return commentMapper.insert(comment) > 0;
    }

    @Override
    public Page<CommentVO> getComments(Long essayId, Long pageNum, Long pageSize) {
        validateEssayId(essayId);
        validatePagination(pageNum, pageSize);
        validatePublishedEssay(essayId);

        LambdaQueryWrapper<Comment> query = new LambdaQueryWrapper<>();
        query.orderByDesc(Comment::getId);
        Page<Comment> page = new Page<>(pageNum, pageSize);
        query.eq(Comment::getEssayId, essayId);
        query.eq(Comment::getStatus, 1);
        query.isNull(Comment::getParentId);
        query.select(Comment::getId, Comment::getUserId, Comment::getContent,
                Comment::getCreateTime, Comment::getParentId);
        Page<Comment> commentPage = commentMapper.selectPage(page, query);
        List<Comment> rootComments = commentPage.getRecords();
        Page<CommentVO> resultPage = new Page<>(
                commentPage.getCurrent(),
                commentPage.getSize(),
                commentPage.getTotal());
        if (rootComments.isEmpty()) {
            return resultPage;
        }

        List<Long> parentIds = new ArrayList<>();
        for (Comment rootComment : rootComments) {
            parentIds.add(rootComment.getId());
        }

        LambdaQueryWrapper<Comment> replyQuery = new LambdaQueryWrapper<>();
        replyQuery.eq(Comment::getEssayId, essayId)
                .eq(Comment::getStatus, 1)
                .in(Comment::getParentId, parentIds)
                .orderByAsc(Comment::getId);
        List<Comment> replyComments = commentMapper.selectList(replyQuery);
        Set<Long> userIds = new HashSet<>();
        for (Comment rootComment : rootComments) {
            userIds.add(rootComment.getUserId());
        }

        for (Comment replyComment : replyComments) {
            userIds.add(replyComment.getUserId());
        }

        LambdaQueryWrapper<User> userQuery = new LambdaQueryWrapper<>();
        userQuery.in(User::getId, userIds)
                .select(User::getId, User::getName);

        List<User> users = userMapper.selectList(userQuery);
        Map<Long, String> userNameMap = new HashMap<>();

        for (User user : users) {
            userNameMap.put(user.getId(), user.getName());
        }

        List<CommentVO> rootVOs = new ArrayList<>();
        for (Comment rootComment : rootComments) {
            CommentVO rootVO = new CommentVO();
            BeanUtils.copyProperties(rootComment, rootVO);
            rootVO.setUserName(
                    userNameMap.getOrDefault(rootComment.getUserId(), "未知用户")
            );

            for (Comment replyComment : replyComments) {
                if (Objects.equals(replyComment.getParentId(), rootComment.getId())) {
                    CommentVO replyVO = new CommentVO();
                    BeanUtils.copyProperties(replyComment, replyVO);
                    replyVO.setUserName(
                            userNameMap.getOrDefault(replyComment.getUserId(), "未知用户")
                    );
                    rootVO.getReplies().add(replyVO);
                }
            }

            rootVOs.add(rootVO);
        }

        resultPage.setRecords(rootVOs);

        return resultPage;
    }

    @Override
    @Transactional
    public boolean deleteComment(Long commentId, User user) {
        validateLogin(user);
        validateCommentId(commentId);

        Comment comment = getCommentOrThrow(commentId);
        Long parentId = comment.getParentId();
        boolean isAdmin = "1".equals(user.getAccess());
        boolean isOwner = Objects.equals(comment.getUserId(), user.getId());
        if (!isAdmin && !isOwner) {
            throw new BusinessException(403, "只能删除自己的评论");
        }

        if (parentId == null) {
            LambdaQueryWrapper<Comment> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(Comment::getParentId, commentId);
            commentMapper.delete(queryWrapper);
        }

        int rows = commentMapper.deleteById(commentId);
        if (rows <= 0) {
            throw new BusinessException(404, "评论不存在或已删除");
        }

        return true;
    }

    @Override
    public Page<Comment> getAdminComments(Long pageNum, Long pageSize, User user, Integer status) {
        validateAdmin(user, "只有管理员才能查看未审核评论");
        validatePagination(pageNum, pageSize);

        if (status != null
                && !Integer.valueOf(0).equals(status)
                && !Integer.valueOf(1).equals(status)
                && !Integer.valueOf(2).equals(status)) {
            throw new BusinessException(400, "非法参数");
        }
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(status != null, Comment::getStatus, status)
                .orderByAsc(Comment::getId);

        Page<Comment> page = new Page<>(pageNum, pageSize);

        return commentMapper.selectPage(page, wrapper);
    }

    @Override
    public boolean reviewComment(Long commentId, ReviewCommentRequest request, User user) {
        validateAdmin(user, "只有管理员才能审核评论");
        validateCommentId(commentId);

        if (request == null || request.getStatus() == null || (request.getStatus() != 1 && request.getStatus() != 2)) {
            throw new BusinessException(400, "审核结果不可以为空");
        }

        Comment comment = getCommentOrThrow(commentId);

        if (!Integer.valueOf(0).equals(comment.getStatus())) {
            throw new BusinessException(409, "评论已被审核，请刷新列表");
        }

        LambdaUpdateWrapper<Comment> update = new LambdaUpdateWrapper<>();
        update.eq(Comment::getId, commentId)
                .eq(Comment::getStatus, 0)
                .set(Comment::getStatus, request.getStatus());

        int rows = commentMapper.update(null, update);

        if (rows != 1) {
            throw new BusinessException(409, "评论已被处理或删除，请刷新列表");
        }

        return true;
    }

    private void validateLogin(User user) {
        if (user == null) {
            throw new BusinessException(401, "请先登录");
        }
    }

    private void validateAdmin(User user, String message) {
        validateLogin(user);

        if (!"1".equals(user.getAccess())) {
            throw new BusinessException(403, message);
        }
    }

    private void validateEssayId(Long essayId) {
        if (essayId == null || essayId <= 0) {
            throw new BusinessException(400, "文章ID必须为正整数");
        }
    }

    private void validateCommentId(Long commentId) {
        if (commentId == null || commentId <= 0) {
            throw new BusinessException(400, "评论ID必须为正整数");
        }
    }

    private void validatePagination(Long pageNum, Long pageSize) {
        if (pageNum == null || pageNum < 1) {
            throw new BusinessException(400, "页码必须大于等于1！");
        }

        if (pageSize == null || pageSize < 1 || pageSize > 50) {
            throw new BusinessException(400, "每页条数必须在1到50之间");
        }
    }

    private void validatePublishedEssay(Long essayId) {
        Essay essay = essayMapper.selectById(essayId);
        if (essay == null) {
            throw new BusinessException(404, "文章不存在");
        }

        if (!Integer.valueOf(1).equals(essay.getStatus())) {
            throw new BusinessException(400, "只能评论已发布的文章");
        }
    }

    private Comment getCommentOrThrow(Long commentId) {
        Comment comment = commentMapper.selectById(commentId);
        if (comment == null) {
            throw new BusinessException(404, "评论不存在或已删除");
        }

        return comment;
    }
}
