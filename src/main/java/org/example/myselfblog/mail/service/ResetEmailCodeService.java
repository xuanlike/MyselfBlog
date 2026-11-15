package org.example.myselfblog.mail.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.exception.EmailCodeMismatchException;
import org.example.myselfblog.mail.entity.RegisterEmailCode;
import org.example.myselfblog.mail.entity.ResetEmailCode;
import org.example.myselfblog.mail.mapper.RegisterEmailCodeMapper;
import org.example.myselfblog.mail.mapper.ResetEmailCodeMapper;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;

@Service
public class ResetEmailCodeService {

    @Autowired
    private ResetEmailCodeMapper resetEmailCodeMapper;

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private UserMapper userMapper;

    @Value("${spring.mail.username}")
    private String from;

    private final BCryptPasswordEncoder codeEncoder = new BCryptPasswordEncoder();

    private final SecureRandom random = new SecureRandom();

    @Transactional
    public void sendCode(String email) {
        if (email == null || email.isBlank()) {
            throw new BusinessException(400, "请填写邮箱");
        }

        email = email.strip();
        if (email.length() > 254
                || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new BusinessException(400, "邮箱格式不正确");
        }

        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>()
                        .eq(User::getEmail, email));

        if (user == null) {
            return;
        }

        ResetEmailCode emailCode = resetEmailCodeMapper.selectOne
                (new LambdaQueryWrapper<ResetEmailCode>()
                        .eq(ResetEmailCode::getEmail, email));
        LocalDateTime now = LocalDateTime.now();
        if (emailCode != null && emailCode.getLastSentAt() != null
                && emailCode.getLastSentAt().isAfter(now.minusSeconds(60))) {
            throw new BusinessException(429, "发送间隔不足60秒，请稍后再试");
        }

        if (emailCode == null) {
            emailCode = new ResetEmailCode();
            emailCode.setEmail(email);
        }

        emailCode.setUserId(user.getId());

        String code = String.valueOf(random.nextInt(100000, 1000000));
        emailCode.setCodeHash(codeEncoder.encode(code));
        emailCode.setLastSentAt(now);
        emailCode.setExpiresAt(now.plusMinutes(5));
        emailCode.setFailedAttempts(0);
        emailCode.setUsed(0);

        LambdaUpdateWrapper<ResetEmailCode> wrapper = new LambdaUpdateWrapper<ResetEmailCode>()
                .eq(ResetEmailCode::getEmail, email)
                .le(ResetEmailCode::getLastSentAt, now.minusSeconds(60));
        int rows;
        try {
            rows = emailCode.getId() == null ?
                    resetEmailCodeMapper.insert(emailCode)
                    : resetEmailCodeMapper.update(emailCode, wrapper);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(429, "请求过于频繁，请稍后再试");
        }

        if (rows == 0) {
            throw new BusinessException(429, "发送间隔不足60秒，请稍后再试");
        }

        if (rows != 1) {
            throw new BusinessException(500, "验证码保存失败，请稍后重试");
        }

        try {
            sendRegisterCode(email, code);
        } catch (MailException e) {
            throw new BusinessException(503, "验证码发送失败，请稍后重试");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY,
            noRollbackFor = EmailCodeMismatchException.class)
    public void verifyAndConsume(String email, String code, Long userId) {
        if (email == null || email.isBlank()) {
            throw new BusinessException(400, "请填写邮箱");
        }

        email = email.strip();
        if (email.length() > 254
                || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new BusinessException(400, "邮箱格式不正确");
        }

        if (code == null || !code.matches("[0-9]{6}")) {
            throw new BusinessException(400, "验证码不正确");
        }

        ResetEmailCode resetEmailCode =
                resetEmailCodeMapper.
                        selectOne(new LambdaQueryWrapper<ResetEmailCode>()
                                .eq(ResetEmailCode::getEmail, email)
                                .eq(ResetEmailCode::getUserId, userId)
                                .last("for update"));
        if (resetEmailCode == null) {
            throw new BusinessException(400, "请输入验证码");
        }

        if (resetEmailCode.getUsed() != 0) {
            throw new BusinessException(400, "验证码已被使用，请重新获取");
        }

        if (!resetEmailCode.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BusinessException(400, "验证码已经过期了");
        }

        if (resetEmailCode.getFailedAttempts() >= 5) {
            throw new BusinessException(400, "验证码错误次数太多，请重新获取");
        }

        if (!codeEncoder.matches(code, resetEmailCode.getCodeHash())) {
            resetEmailCode.setFailedAttempts(resetEmailCode.getFailedAttempts() + 1);
            if (resetEmailCodeMapper.updateById(resetEmailCode) != 1) {
                throw new BusinessException(500, "验证次数保存失败，请稍后重试");
            }

            throw new EmailCodeMismatchException();
        }

        resetEmailCode.setUsed(1);
        if (resetEmailCodeMapper.updateById(resetEmailCode) != 1) {
            throw new BusinessException(500, "验证码状态更新失败，请稍后重试");
        }
    }

    private void sendRegisterCode(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("重置密码验证码");
        message.setText("你的重置密码验证码是：" + code
                + "，5分钟内有效，仅用于重置密码，请勿泄露。");
        mailSender.send(message);
    }
}
