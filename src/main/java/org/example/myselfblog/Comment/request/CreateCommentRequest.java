package org.example.myselfblog.Comment.request;

import lombok.Data;

@Data
public class CreateCommentRequest {

    private String content;

    private Long parentId;
}
