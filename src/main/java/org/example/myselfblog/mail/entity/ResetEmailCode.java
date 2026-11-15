package org.example.myselfblog.mail.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("reset_email_code")
public class ResetEmailCode {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String email;

    private String codeHash;

    private Integer used;

    private LocalDateTime expiresAt;

    private LocalDateTime lastSentAt;

    private Integer failedAttempts;
}
