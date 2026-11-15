package org.example.myselfblog.tag.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.EssayTag;
import org.example.myselfblog.essay.mapper.EssayTagMapper;
import org.example.myselfblog.tag.entity.Tag;
import org.example.myselfblog.tag.mapper.TagMapper;
import org.example.myselfblog.tag.request.CreateTagRequest;
import org.example.myselfblog.tag.request.UpdateTagRequest;
import org.example.myselfblog.user.entity.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class TagImpl implements TagService {

    @Autowired
    private TagMapper tagMapper;

    @Autowired
    private EssayTagMapper essayTagMapper;

    @Override
    public boolean addTag(CreateTagRequest request, User user) {
        validateAdmin(user, "只有管理员才能添加标签");

        if (request == null) {
            throw new BusinessException(400, "请求体不能为空");
        }

        String name = validateTagName(request.getName(), "名称格式不合理,最长50个字");

        LambdaQueryWrapper<Tag> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Tag::getName, name);
        Long rows = tagMapper.selectCount(wrapper);
        if (rows > 0) {
            throw new BusinessException(409, "标签名称已经存在");
        }

        Tag tag = new Tag();
        tag.setName(name);

        try {
            return tagMapper.insert(tag) > 0;
        } catch (DuplicateKeyException e) {
            throw new BusinessException(409, "标签名称已经存在");
        }
    }

    @Override
    public List<Tag> getTag() {
        LambdaQueryWrapper<Tag> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.orderByDesc(Tag::getId);

        return tagMapper.selectList(queryWrapper);
    }

    @Override
    public boolean updateTag(Long id, UpdateTagRequest request, User user) {
        validateAdmin(user, "只有管理员可以修改标签");
        validateTagId(id);

        if (request == null) {
            throw new BusinessException(400, "请求内容不能为空");
        }

        String name = validateTagName(request.getName(), "标签名称不能为空白，名称不能超过50个字符");
        Tag existing = tagMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(404, "标签不存在或已被删除");
        }

        if (name.equals(existing.getName())) {
            return true;
        }

        LambdaQueryWrapper<Tag> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Tag::getName, name).ne(Tag::getId, id);
        Long count = tagMapper.selectCount(wrapper);
        if (count > 0) {
            throw new BusinessException(409, "标签名称已经存在");
        }

        Tag tag = new Tag();
        tag.setId(id);
        tag.setName(name);

        try {
            int rows = tagMapper.updateById(tag);
            if (rows < 1) {
                throw new BusinessException(404, "标签不存在或已被删除");
            }

            return true;
        } catch (DuplicateKeyException e) {
            throw new BusinessException(409, "标签名称已经存在");
        }
    }

    @Override
    public boolean deleteTag(Long id, User user) {
        validateAdmin(user, "只有管理员可以删除标签");
        validateTagId(id);

        Tag existing = tagMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(404, "标签不存在或已被删除");
        }

        LambdaQueryWrapper<EssayTag> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(EssayTag::getTagId, id);
        Long count = essayTagMapper.selectCount(wrapper);
        if (count > 0) {
            throw new BusinessException(409, "该标签下存在文章，请先调整文章标签");
        }

        try {
            int rows = tagMapper.deleteById(id);
            if (rows <= 0) throw new BusinessException(404, "标签不存在或已被删除");

            return true;
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(409, "该标签仍被文章引用，无法删除");
        }
    }

    private void validateAdmin(User user, String message) {
        if (user == null) {
            throw new BusinessException(401, "请先登录");
        }

        if (!"1".equals(user.getAccess())) {
            throw new BusinessException(403, message);
        }
    }

    private void validateTagId(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(400, "标签ID必须为正整数");
        }
    }

    private String validateTagName(String rawName, String message) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isBlank() || name.length() > 50) {
            throw new BusinessException(400, message);
        }

        return name;
    }
}
