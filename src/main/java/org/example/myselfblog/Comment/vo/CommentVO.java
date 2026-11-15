package org.example.myselfblog.Comment.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class CommentVO {

    private Long id;

    private Long userId;

    private String userName;

    private String content;

    private LocalDateTime createTime;

    private Long parentId;

    private List<CommentVO> replies = new ArrayList<>();
}
