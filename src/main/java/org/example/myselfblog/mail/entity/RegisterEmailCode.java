package org.example.myselfblog.mail.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("register_email_code")
public class RegisterEmailCode {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String email;

    private String codeHash;

    private Integer used;

    @TableField("nullTime")
    private LocalDateTime expiresAt;

    @TableField("lastTime")
    private LocalDateTime lastSentAt;

    @TableField("failed")
    private Integer failedAttempts;
}
