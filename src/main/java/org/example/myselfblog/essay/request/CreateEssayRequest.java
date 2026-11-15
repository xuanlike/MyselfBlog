package org.example.myselfblog.essay.request;

import lombok.Data;

import java.util.List;

@Data
public class CreateEssayRequest {

    private String title;

    private String essay;

    private Long categoryId;

    private String coverUrl;

    private String summary;

    private List<Long> tagIds;
}
