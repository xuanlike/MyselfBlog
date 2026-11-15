package org.example.myselfblog.essay.request;

import lombok.Data;

import java.util.List;

@Data
public class SetEssayTagsRequest {

    private List<Long> tagIds;
}
