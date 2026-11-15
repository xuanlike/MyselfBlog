package org.example.myselfblog.tag.service;

import org.example.myselfblog.tag.entity.Tag;
import org.example.myselfblog.tag.request.CreateTagRequest;
import org.example.myselfblog.tag.request.UpdateTagRequest;
import org.example.myselfblog.user.entity.User;

import java.util.List;

public interface TagService {

    boolean addTag(CreateTagRequest request, User user);

    List<Tag> getTag();

    boolean updateTag(Long id, UpdateTagRequest request, User user);

    boolean deleteTag(Long id, User user);
}
