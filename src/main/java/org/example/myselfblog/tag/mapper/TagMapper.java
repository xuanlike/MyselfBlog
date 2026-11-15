package org.example.myselfblog.tag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.myselfblog.tag.entity.Tag;

@Mapper
public interface TagMapper extends BaseMapper<Tag> {
}
