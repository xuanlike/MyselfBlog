package org.example.myselfblog.essay.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.myselfblog.essay.entity.EssayTag;

@Mapper
public interface EssayTagMapper extends BaseMapper<EssayTag> {
}
