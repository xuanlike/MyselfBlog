package org.example.myselfblog.blogconfig.service;

import org.example.myselfblog.blogconfig.entity.BlogConfig;
import org.example.myselfblog.blogconfig.request.UpdateBlogConfigRequest;
import org.example.myselfblog.user.entity.User;

public interface BlogConfigService {

    BlogConfig getBlogConfig();

    boolean updateBlogConf1g(UpdateBlogConfigRequest request, User user);
}
