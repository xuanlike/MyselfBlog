package org.example.myselfblog.statistics.vo;

import lombok.Data;

@Data
public class StatisticsVO {

    private Long essayCount;

    private Long pendingCommentCount;

    private Long totalViewCount;

    private Long publishedCount;

    private Long draftCount;

    private Long recycleCount;
}
