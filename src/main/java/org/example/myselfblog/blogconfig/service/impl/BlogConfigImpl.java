package org.example.myselfblog.blogconfig.service.impl;

import org.example.myselfblog.blogconfig.entity.BlogConfig;
import org.example.myselfblog.blogconfig.mapper.BlogConfigMapper;
import org.example.myselfblog.blogconfig.request.UpdateBlogConfigRequest;
import org.example.myselfblog.blogconfig.service.BlogConfigService;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Objects;

@Service
public class BlogConfigImpl implements BlogConfigService {

    @Autowired
    private BlogConfigMapper blogConfigMapper;

    @Autowired
    private UserMapper userMapper;

    @Override
    public BlogConfig getBlogConfig() {
        BlogConfig config = blogConfigMapper.selectById(1L);
        if (config == null) {
            throw new BusinessException(404, "博客配置尚未初始化");
        }

        return config;
    }

    @Override
    public boolean updateBlogConf1g(UpdateBlogConfigRequest request, User user) {
        if (user == null) {
            throw new BusinessException(401, "请先登录");
        }

        if (!"1".equals(user.getAccess())) {
            throw new BusinessException(403, "只有管理员可以修改博客配置");
        }

        if (request == null || request.getBlogName() == null
                || request.getBlogDescription() == null
                || request.getAboutMe() == null
                || request.getBlogName().trim().isBlank()
                || request.getBlogName().length() > 100
                || request.getBlogDescription().length() > 500) {
            throw new BusinessException(400, "请求格式不正确");
        }

        BlogConfig config = getBlogConfig();
        if (config == null) {
            throw new BusinessException(404, "博客配置尚未初始化");
        }

        if (Objects.equals(config.getBlogName(), request.getBlogName())
                && Objects.equals(config.getBlogDescription(), request.getBlogDescription())
                && Objects.equals(config.getAboutMe(), request.getAboutMe())) {
            return true;
        }

        config.setBlogName(request.getBlogName().trim());
        config.setBlogDescription(request.getBlogDescription());
        config.setAboutMe(request.getAboutMe());
        config.setUpdateTime(LocalDateTime.now());

        return blogConfigMapper.updateById(config) > 0;
    }
}
