package org.example.myselfblog.tag.controller;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.response.Result;
import org.example.myselfblog.tag.entity.Tag;
import org.example.myselfblog.tag.request.CreateTagRequest;
import org.example.myselfblog.tag.request.UpdateTagRequest;
import org.example.myselfblog.tag.service.TagService;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/tag")
public class TagController {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private TagService tagService;

    @PostMapping("/add")
    public Result<Void> addTag(@SessionAttribute(name = "loginUserId", required = false)
                                   Long userId, @RequestBody CreateTagRequest request) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        User user = userMapper.selectById(userId);
        boolean success = tagService.addTag(request, user);
        if (!success) {
            throw new BusinessException(500, "标签增加失败，请稍后重试");
        }

        return new Result<>(true, "成功创建标签！", null);
    }

    @GetMapping("/get")
    public Result<List<Tag>> getTag() {
        List<Tag> list = tagService.getTag();

        return new Result<>(true, "查询成功", list);
    }

    @PostMapping("/update/{id}")
    public Result<Void> updateTag(@SessionAttribute(name = "loginUserId", required = false) Long userId, @RequestBody UpdateTagRequest request, @PathVariable Long id) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        User user = userMapper.selectById(userId);
        boolean success = tagService.updateTag(id, request, user);
        if (!success) {
            throw new BusinessException(500, "标签名称修改失败，请稍后重试");
        }

        return new Result<>(true, "标签名称修改成功", null);
    }

    @PostMapping("/delect/{id}")
    public Result<Void> delectCategory(@SessionAttribute(name = "loginUserId", required = false) Long userId, @PathVariable Long id) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        User user = userMapper.selectById(userId);
        boolean success = tagService.deleteTag(id, user);
        if (!success) {
            throw new BusinessException(500, "标签删除失败，请稍后重试");
        }

        return new Result<>(true, "标签删除成功", null);
    }
}
