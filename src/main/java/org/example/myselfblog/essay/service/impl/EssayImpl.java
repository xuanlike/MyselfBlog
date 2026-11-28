package org.example.myselfblog.essay.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.myselfblog.Comment.Service.CommentService;
import org.example.myselfblog.Comment.eneity.Comment;
import org.example.myselfblog.Comment.mapper.CommentMapper;
import org.example.myselfblog.category.mapper.CategoryMapper;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.essay.entity.EssayLike;
import org.example.myselfblog.essay.entity.EssayTag;
import org.example.myselfblog.essay.mapper.EssayLikeMapper;
import org.example.myselfblog.essay.mapper.EssayMapper;
import org.example.myselfblog.essay.mapper.EssayTagMapper;
import org.example.myselfblog.essay.request.CreateEssayRequest;
import org.example.myselfblog.essay.request.SetEssayTagsRequest;
import org.example.myselfblog.essay.vo.EssayDetailVO;
import org.example.myselfblog.tag.entity.Tag;
import org.example.myselfblog.tag.mapper.TagMapper;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.essay.service.EssayService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
public class EssayImpl implements EssayService {

    @Autowired
    private EssayMapper essayMapper;

    @Autowired
    private CategoryMapper categoryMapper;

    @Autowired
    private EssayLikeMapper essayLikeMapper;

    @Autowired
    private EssayTagMapper essayTagMapper;

    @Autowired
    private TagMapper tagMapper;

    @Autowired
    private CommentMapper commentMapper;

    @Override
    @Transactional
    public boolean addEssay(CreateEssayRequest request, User user) {
        validateAdmin(user, "发布文章");

        if (request == null || request.getTitle() == null || request.getEssay() == null || request.getEssay().isBlank() || request.getTitle().isBlank() || request.getTitle().length() > 120) {
            throw new BusinessException(400, "文章标题和正文不能为空白，标题不能超过120个字符");
        }

        String summary = request.getSummary();
        String coverUrl = request.getCoverUrl();
        if (summary != null && summary.length() > 200) {
            throw new BusinessException(400, "摘要不能超过200个字符");
        }

        if (coverUrl != null && coverUrl.length() > 500) {
            throw new BusinessException(400, "封面地址不能超过500个字符");
        }

        Long categoryId = request.getCategoryId();
        validateCategoryId(categoryId);

        Set<Long> tagIds = validateTagIds(request.getTagIds());
        Essay essay = new Essay();
        BeanUtils.copyProperties(request, essay);
        essay.setCategoryId(categoryId);
        if (CheckEssay(essay)) {
            essay.setStatus(1);
            essay.setPublishTime(LocalDateTime.now());

            int rows = essayMapper.insert(essay);
            if (rows <= 0) {
                throw new BusinessException(500, "文章发布失败，请稍后重试");
            }

            Long essayId = essay.getId();

            for (Long tagId : tagIds) {
                EssayTag relation = new EssayTag();
                relation.setEssayId(essayId);
                relation.setTagId(tagId);

                try {
                    if (essayTagMapper.insert(relation) != 1) {
                        throw new BusinessException(500, "标签插入失败");
                    }
                } catch (DataIntegrityViolationException e) {
                    throw new BusinessException(409, "标签已失效，请刷新重试");
                }
            }

            return true;
        }

        throw new BusinessException(400, "文章标题和正文不能为空白");
    }

    @Override
    public Essay getEssay(Long id, User user) {
        validateEssayId(id);

        Essay essay = essayMapper.selectById(id);
        if (essay == null) {
            throw new BusinessException(404, "文章不存在");
        }

        if (Integer.valueOf(1).equals(essay.getStatus())) {
            LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
            wrapper.eq(Essay::getId, id).eq(Essay::getStatus, 1).setIncrBy(Essay::getViewCount, 1);

            int rows = essayMapper.update(wrapper);
            if (rows <= 0) {
                throw new BusinessException(404, "文章不存在或当前不可访问");
            }

            essay.setViewCount(essay.getViewCount() + 1);

            return essay;
        }

        if (Integer.valueOf(0).equals(essay.getStatus())) {
            if (user == null) {
                throw new BusinessException(401, "请先登录后查看草稿");
            }

            if (!"1".equals(user.getAccess())) {
                throw new BusinessException(403, "只有管理员可以查看草稿");
            }

            return essay;
        }

        throw new BusinessException(404, "文章不存在或当前不可访问");
    }

    @Override
    public boolean updateEssay(Long id, Essay essay, User user) {
        validateAdmin(user, "修改文章");
        validateEssayId(id);

        if (essay == null) {
            throw new BusinessException(400, "文章请求内容不能为空");
        }

        if (essay.getTitle() == null || essay.getEssay() == null || essay.getEssay().isBlank() || essay.getTitle().isBlank() || essay.getTitle().length() > 120) {
            throw new BusinessException(400, "文章标题和正文不能为空白，标题不能超过120个字符");
        }

        Essay existing = essayMapper.selectById(id);
        if (existing == null || !Integer.valueOf(1).equals(existing.getStatus())) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        String summary = essay.getSummary();
        String coverUrl = essay.getCoverUrl();
        if (summary != null && summary.length() > 200) {
            throw new BusinessException(400, "摘要不能超过200个字符");
        }

        if (coverUrl != null && coverUrl.length() > 500) {
            throw new BusinessException(400, "封面地址不能超过500个字符");
        }

        Long categoryId = essay.getCategoryId();
        validateCategoryId(categoryId);

        if (Objects.equals(existing.getTitle(), essay.getTitle())
                && Objects.equals(existing.getEssay(), essay.getEssay())
                && Objects.equals(existing.getCategoryId(), categoryId)
                && Objects.equals(existing.getCoverUrl(), essay.getCoverUrl())
                && Objects.equals(existing.getSummary(), essay.getSummary())) {
            return true;
        }

        LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Essay::getId, id);
        wrapper.eq(Essay::getStatus, 1);
        wrapper.set(Essay::getTitle, essay.getTitle());
        wrapper.set(Essay::getCoverUrl, essay.getCoverUrl());
        wrapper.set(Essay::getSummary, essay.getSummary());
        wrapper.set(Essay::getEssay, essay.getEssay());
        wrapper.set(Essay::getCategoryId, categoryId);

        int rows = essayMapper.update(null, wrapper);
        if (rows <= 0) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        return true;
    }

    @Override
    public Page<Essay> getAllEssay(Long pageNum, Long pageSize, String keyword, Long categoryId, Long tagId) {
        if (pageNum == null || pageNum < 1) {
            throw new BusinessException(400, "页码必须大于等于1！");
        }

        if (pageSize == null || pageSize < 1 || pageSize > 50) {
            throw new BusinessException(400, "每页条数必须在1到50之间");
        }

        validateCategoryId(categoryId);
        validateTagId(tagId);

        LambdaQueryWrapper<Essay> Wrapper = new LambdaQueryWrapper<>();
        if (categoryId != null) {
            Wrapper.eq(Essay::getCategoryId, categoryId);
        }

        Wrapper.eq(Essay::getStatus, 1);
        if (tagId != null) {
            Wrapper.apply(
                    "EXISTS (SELECT 1 FROM essay_tag et " +
                            "WHERE et.essay_id = essay_message.id AND et.tag_id = {0})",
                    tagId);
        }

        if (keyword != null && !keyword.isBlank()) {
            String searchWord = keyword.trim();
            Wrapper.and(w -> w.like(Essay::getTitle, searchWord)
                    .or()
                    .like(Essay::getEssay, searchWord));
        }

        Wrapper.orderByDesc(Essay::getIsTop, Essay::getPublishTime, Essay::getId);
        Page<Essay> page = new Page<>(pageNum, pageSize);
        Wrapper.select(
                Essay::getId, Essay::getTitle, Essay::getCategoryId,
                Essay::getCoverUrl, Essay::getSummary,
                Essay::getViewCount, Essay::getLikeCount,
                Essay::getPublishTime, Essay::getIsTop
        );

        return essayMapper.selectPage(page, Wrapper);
    }

    @Override
    @Transactional
    public boolean delectEssay(Long id, User user) {
        validateAdmin(user, "删除文章");
        validateEssayId(id);

        LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Essay::getId, id);
        wrapper.eq(Essay::getStatus, 1);
        wrapper.set(Essay::getStatus, 2);
        wrapper.set(Essay::getUpdateTime, LocalDateTime.now());

        int rows = essayMapper.update(null, wrapper);
        if (rows <= 0) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        return true;
    }

    @Override
    public boolean isTop(Essay essay, User user, Long id) {
        validateAdmin(user, "修改文章");
        validateEssayId(id);

        if (essay == null) {
            throw new BusinessException(400, "文章请求内容不能为空");
        }

        if (!Integer.valueOf(0).equals(essay.getIsTop()) &&
                !Integer.valueOf(1).equals(essay.getIsTop())) {
            throw new BusinessException(400, "置顶失败");
        }

        Essay existing = essayMapper.selectById(id);
        if (existing == null || !Integer.valueOf(1).equals(existing.getStatus())) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        if (Objects.equals(existing.getIsTop(), essay.getIsTop())) {
            return true;
        }

        LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Essay::getId, id);
        wrapper.eq(Essay::getStatus, 1);
        wrapper.set(Essay::getIsTop, essay.getIsTop());

        int rows = essayMapper.update(null, wrapper);
        if (rows <= 0) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        return true;
    }

    @Override
    @Transactional
    public boolean likeEssay(Long essayId, User user) {
        validateLogin(user);
        validateEssayId(essayId);

        Essay essay = essayMapper.selectById(essayId);
        if (essay == null || !Integer.valueOf(1).equals(essay.getStatus())) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        EssayLike essayLike = new EssayLike();
        essayLike.setEssayId(essayId);
        essayLike.setUserId(user.getId());

        try {
            int rows = essayLikeMapper.insert(essayLike);
            if (rows != 1) {
                throw new BusinessException(500, "点赞失败，稍后重试");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(409, "你已经给这篇文章点过赞了");
        }

        LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Essay::getId, essayId).eq(Essay::getStatus, 1)
                .setIncrBy(Essay::getLikeCount, 1);

        int updateRows = essayMapper.update(wrapper);
        if (updateRows != 1) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        return true;
    }

    @Override
    @Transactional
    public boolean unlikeEssay(Long essayId, User user) {
        validateLogin(user);
        validateEssayId(essayId);

        Essay essay = essayMapper.selectById(essayId);
        if (essay == null || !Integer.valueOf(1).equals(essay.getStatus())) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        LambdaQueryWrapper<EssayLike> deleteWrapper = new LambdaQueryWrapper<>();
        deleteWrapper.eq(EssayLike::getEssayId, essayId).eq(EssayLike::getUserId, user.getId());

        int deleteRows = essayLikeMapper.delete(deleteWrapper);
        if (deleteRows == 0) {
            return true;
        }

        LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Essay::getId, essayId)
                .eq(Essay::getStatus, 1)
                .gt(Essay::getLikeCount, 0)
                .setDecrBy(Essay::getLikeCount, 1);

        int rows = essayMapper.update(wrapper);
        if (rows != 1) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        return true;
    }

    @Override
    public Essay getFrontEssay(Long id) {
        validateEssayId(id);

        Essay essay = essayMapper.selectById(id);
        if (essay == null || !Integer.valueOf(1).equals(essay.getStatus())) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        LocalDateTime time = essay.getPublishTime();
        if (time == null) {
            throw new BusinessException(500, "文章发布时间缺失，请联系管理员");
        }

        LambdaQueryWrapper<Essay> query = new LambdaQueryWrapper<>();
        query.eq(Essay::getStatus, 1);
        query.and(w -> w.lt(Essay::getPublishTime, time)
                .or(v -> v.eq(Essay::getPublishTime, time)
                        .lt(Essay::getId, id)));
        query.orderByDesc(Essay::getPublishTime, Essay::getId);
        query.last("LIMIT 1");

        return essayMapper.selectOne(query);
    }

    @Override
    public Essay getUnderEssay(Long id) {
        validateEssayId(id);

        Essay essay = essayMapper.selectById(id);
        if (essay == null || !Integer.valueOf(1).equals(essay.getStatus())) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        LocalDateTime time = essay.getPublishTime();
        if (time == null) {
            throw new BusinessException(500, "文章发布时间缺失，请联系管理员");
        }

        LambdaQueryWrapper<Essay> query = new LambdaQueryWrapper<>();
        query.eq(Essay::getStatus, 1);
        query.and(w -> w.gt(Essay::getPublishTime, time)
                .or(v -> v.eq(Essay::getPublishTime, time)
                        .gt(Essay::getId, id)));
        query.orderByAsc(Essay::getPublishTime, Essay::getId);
        query.last("LIMIT 1");

        return essayMapper.selectOne(query);
    }

    @Override
    @Transactional
    public boolean setEssayTags(Long essayId, SetEssayTagsRequest request, User user) {
        validateAdmin(user, "添加标签");
        validateEssayId(essayId);

        if (request == null || request.getTagIds() == null) {
            throw new BusinessException(400, "标签ID列表不能为空，清空请传空数组");
        }

        List<Long> rawTagIds = request.getTagIds();

        for (Long tagId : rawTagIds) {
            if (tagId == null || tagId <= 0) {
                throw new BusinessException(400, "标签ID必须为正整数");
            }
        }

        Set<Long> tagIds = new LinkedHashSet<>(rawTagIds);

        LambdaQueryWrapper<Essay> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Essay::getId, essayId).in(Essay::getStatus, 0, 1);
        wrapper.last("for update");
        Essay essay = essayMapper.selectOne(wrapper);
        if (essay == null) {
            throw new BusinessException(404, "文章不存在或当前不可设置标签");
        }

        if (!tagIds.isEmpty()) {
            LambdaQueryWrapper<Tag> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.in(Tag::getId, tagIds);
            Long count = tagMapper.selectCount(queryWrapper);
            if (count != tagIds.size()) {
                throw new BusinessException(404, "某个标签不存在");
            }
        }

        LambdaQueryWrapper<EssayTag> query = new LambdaQueryWrapper<>();
        query.eq(EssayTag::getEssayId, essayId);
        essayTagMapper.delete(query);

        for (Long tagId : tagIds) {
            EssayTag essayTag = new EssayTag();
            essayTag.setEssayId(essayId);
            essayTag.setTagId(tagId);

            try {
                if (essayTagMapper.insert(essayTag) != 1) {
                    throw new BusinessException(500, "标签插入失败");
                }
            } catch (DataIntegrityViolationException e) {
                throw new BusinessException(409, "文章或标签已失效，请刷新重试");
            }
        }

        return true;
    }

    @Override
    public List<Tag> getEssayTags(Long essayId, User user) {
        validateEssayReadable(essayId, user);

        LambdaQueryWrapper<EssayTag> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(EssayTag::getEssayId, essayId);
        List<EssayTag> essayTagList = essayTagMapper.selectList(queryWrapper);
        if (essayTagList.isEmpty()) {
            return new ArrayList<>();
        }

        List<Long> tagIds = new ArrayList<>();
        for (EssayTag tag : essayTagList) {
            tagIds.add(tag.getTagId());
        }

        LambdaQueryWrapper<Tag> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(Tag::getId, tagIds).orderByAsc(Tag::getId);

        return tagMapper.selectList(wrapper);
    }

    @Override
    public EssayDetailVO getEssayDetail(Long essayId, User user) {
        Essay essay = getEssay(essayId, user);
        EssayDetailVO detail = new EssayDetailVO();
        BeanUtils.copyProperties(essay, detail);
        List<Tag> tags = getEssayTags(essayId, user);

        if (user == null) {
            detail.setLiked(false);
        } else {
            LambdaQueryWrapper<EssayLike> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(EssayLike::getEssayId, essayId)
                    .eq(EssayLike::getUserId, user.getId());
            Long rows = essayLikeMapper.selectCount(wrapper);
            detail.setLiked(true);
            if (rows == 0) {
                detail.setLiked(false);
            }
        }
        detail.setTags(tags);

        return detail;
    }

    @Override
    public EssayDetailVO getEssayEditDetail(Long essayId, User user) {
        // 后台编辑只读详情：不写库、不累加 view_count，也不复用面向读者的 getEssay。
        validateAdmin(user, "读取文章编辑详情");
        validateEssayId(essayId);

        Essay essay = essayMapper.selectById(essayId);
        if (essay == null || !Integer.valueOf(1).equals(essay.getStatus())) {
            throw new BusinessException(404, "已发布文章不存在");
        }

        EssayDetailVO detail = new EssayDetailVO();
        BeanUtils.copyProperties(essay, detail);

        return detail;
    }

    @Override
    public boolean offlineEssay(Long id, User user) {
        validateAdmin(user, "下架文章");
        validateEssayId(id);

        LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Essay::getId, id)
                .eq(Essay::getStatus, 1)
                .set(Essay::getStatus, 0)
                .set(Essay::getUpdateTime, LocalDateTime.now());

        int rows = essayMapper.update(null, wrapper);
        if (rows <= 0) {
            throw new BusinessException(404, "已发布文章不存在或状态已变更");
        }

        return true;
    }

    @Override
    public Page<Essay> getRecycleEssays(Long pageNum, Long pageSize, User user) {
        validateAdmin(user, "查看回收站");

        if (pageNum == null || pageNum < 1) {
            throw new BusinessException(400, "页码必须大于等于1！");
        }

        if (pageSize == null || pageSize < 1 || pageSize > 50) {
            throw new BusinessException(400, "每页条数必须在1到50之间");
        }

        LambdaQueryWrapper<Essay> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Essay::getStatus, 2)
                .orderByDesc(Essay::getUpdateTime)
                .orderByDesc(Essay::getId);

        Page<Essay> page = new Page<>(pageNum, pageSize);
        wrapper.select(
                Essay::getId, Essay::getTitle, Essay::getCategoryId,
                Essay::getCoverUrl, Essay::getSummary,
                Essay::getUpdateTime, Essay::getStatus
        );

        return essayMapper.selectPage(page, wrapper);
    }

    @Override
    public boolean restoreEssay(Long essayId, User user) {
        validateAdmin(user, "恢复文章");
        validateEssayId(essayId);

        LambdaUpdateWrapper<Essay> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Essay::getId, essayId)
                .eq(Essay::getStatus, 2)
                .set(Essay::getStatus, 0)
                .set(Essay::getUpdateTime, LocalDateTime.now());

        int rows = essayMapper.update(null, wrapper);
        if (rows <= 0) {
            throw new BusinessException(404, "回收站文章不存在或状态已变更");
        }

        return true;
    }

    @Override
    @Transactional
    public boolean permanentDeleteEssay(Long essayId, User user) {
        validateAdmin(user, "彻底删除文章");
        validateEssayId(essayId);

        Essay essay = essayMapper.selectById(essayId);

        if (essay == null || !Integer.valueOf(2).equals(essay.getStatus())) {
            throw new BusinessException(404, "回收站文章不存在或状态已变更");
        }

        LambdaQueryWrapper<Comment> replyWrapper = new LambdaQueryWrapper<>();
        replyWrapper.eq(Comment::getEssayId, essayId).isNotNull(Comment::getParentId);
        commentMapper.delete(replyWrapper);

        LambdaQueryWrapper<Comment> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Comment::getEssayId, essayId);
        commentMapper.delete(queryWrapper);

        LambdaQueryWrapper<EssayLike> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(EssayLike::getEssayId, essayId);
        essayLikeMapper.delete(wrapper);

        LambdaQueryWrapper<EssayTag> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.eq(EssayTag::getEssayId, essayId);
        essayTagMapper.delete(lambdaQueryWrapper);

        LambdaUpdateWrapper<Essay> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Essay::getId, essayId).eq(Essay::getStatus, 2);

        int rows = essayMapper.delete(updateWrapper);
        if (rows == 0) {
            throw new BusinessException(404, "回收站文章不存在或状态已变更");
        }

        return true;
    }

    private void validateLogin(User user) {
        if (user == null) {
            throw new BusinessException(401, "请先登录");
        }
    }

    private void validateAdmin(User user, String operation) {
        validateLogin(user);

        if (!"1".equals(user.getAccess())) {
            throw new BusinessException(403, "只有管理员可以" + operation);
        }
    }

    private void validateEssayId(Long essayId) {
        if (essayId == null || essayId <= 0) {
            throw new BusinessException(400, "文章ID必须为正整数");
        }
    }

    private void validateCategoryId(Long categoryId) {
        if (categoryId == null) {
            return;
        }

        if (categoryId <= 0) {
            throw new BusinessException(400, "分类ID必须为正整数");
        }

        if (categoryMapper.selectById(categoryId) == null) {
            throw new BusinessException(404, "所选分类不存在");
        }
    }

    private void validateTagId(Long tagId) {
        if (tagId == null) {
            return;
        }

        if (tagId <= 0) {
            throw new BusinessException(400, "标签ID必须为正整数");
        }

        if (tagMapper.selectById(tagId) == null) {
            throw new BusinessException(404, "所选标签不存在");
        }
    }

    private void validateEssayReadable(Long essayId, User user) {
        validateEssayId(essayId);

        Essay essay = essayMapper.selectById(essayId);
        if (essay == null) {
            throw new BusinessException(404, "文章不存在");
        }

        if (Integer.valueOf(1).equals(essay.getStatus())) {
            return;
        }

        if (Integer.valueOf(0).equals(essay.getStatus())) {
            if (user == null) {
                throw new BusinessException(401, "请先登录后查看草稿标签");
            }

            if (!"1".equals(user.getAccess())) {
                throw new BusinessException(403, "只有管理员可以查看草稿标签");
            }

            return;
        }

        throw new BusinessException(404, "文章不存在或当前不可访问");
    }

    private Set<Long> validateTagIds(List<Long> rawTagIds) {
        if (rawTagIds == null || rawTagIds.isEmpty()) {
            return new LinkedHashSet<>();
        }

        for (Long tagId : rawTagIds) {
            if (tagId == null || tagId <= 0) {
                throw new BusinessException(400, "该标签不存在");
            }
        }

        LinkedHashSet<Long> tagIds = new LinkedHashSet<>(rawTagIds);

        LambdaQueryWrapper<Tag> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(Tag::getId, tagIds);
        Long count = tagMapper.selectCount(wrapper);
        if (count != tagIds.size()) {
            throw new BusinessException(404, "所选标签不存在");
        }

        return tagIds;
    }

    public boolean CheckEssay(Essay essay) {
        if (essay == null || essay.getTitle() == null || essay.getEssay() == null || essay.getEssay().isBlank() || essay.getTitle().isBlank()) {
            return false;
        }

        return true;
    }
}
