package org.example.myselfblog.blogconfig.controller;

import org.example.myselfblog.blogconfig.entity.BlogConfig;
import org.example.myselfblog.blogconfig.request.UpdateBlogConfigRequest;
import org.example.myselfblog.blogconfig.service.BlogConfigService;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.response.Result;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/blogconfig")
public class BlogConfigController {

    @Autowired
    private BlogConfigService blogConfigService;

    @Autowired
    private UserMapper userMapper;

    @GetMapping("/get")
    public Result<BlogConfig> getBlogConfig() {
        BlogConfig config = blogConfigService.getBlogConfig();

        return new Result<>(true, "查询成功", config);
    }

    @PostMapping("/update")
    public Result<Void> updateBlogConfig(@RequestBody UpdateBlogConfigRequest request,
                                         @SessionAttribute(name = "loginUserId", required = false) Long userId) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        User user = userMapper.selectById(userId);
        boolean success = blogConfigService.updateBlogConf1g(request, user);
        if (!success) {
            throw new BusinessException(500, "博客配置失败，请稍后重试");
        }

        return new Result<>(true, "博客配置更新成功", null);
    }
}
