package org.example.myselfblog.mail.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.myselfblog.mail.entity.ResetEmailCode;
import org.springframework.boot.autoconfigure.preinitialize.BackgroundPreinitializer;

@Mapper
public interface ResetEmailCodeMapper extends BaseMapper<ResetEmailCode> {
}
