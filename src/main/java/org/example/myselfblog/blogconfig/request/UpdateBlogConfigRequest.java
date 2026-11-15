package org.example.myselfblog.blogconfig.request;

import lombok.Data;

import java.security.SecureRandom;

@Data
public class UpdateBlogConfigRequest {

    private String blogName;

    private String blogDescription;

    private String aboutMe;
}
