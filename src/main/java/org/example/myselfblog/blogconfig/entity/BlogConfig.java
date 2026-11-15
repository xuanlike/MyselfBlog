package org.example.myselfblog.blogconfig.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("blog_config")
public class BlogConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String blogName;

    private String blogDescription;

    @TableField("about_me")
    private String aboutMe;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
