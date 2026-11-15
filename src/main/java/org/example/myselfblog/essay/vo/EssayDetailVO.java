package org.example.myselfblog.essay.vo;

import lombok.Data;
import org.example.myselfblog.tag.entity.Tag;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class EssayDetailVO {

    private long id;

    private String title;

    private String essay;

    private String author;

    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private LocalDateTime publishTime;

    private Long categoryId;

    private String coverUrl;

    private String summary;

    private Integer isTop;

    private Long viewCount;

    private Long likeCount;

    private List<Tag> tags = new ArrayList<>();

    private boolean liked;
}
