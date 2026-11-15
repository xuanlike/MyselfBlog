package org.example.myselfblog.mail.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.exception.EmailCodeMismatchException;
import org.example.myselfblog.mail.entity.RegisterEmailCode;
import org.example.myselfblog.mail.mapper.RegisterEmailCodeMapper;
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
public class EmailCodeService {

    @Autowired
    private RegisterEmailCodeMapper registerEmailCodeMapper;

    @Autowired
    private JavaMailSender mailSender;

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

        RegisterEmailCode emailCode = registerEmailCodeMapper.selectOne
                (new LambdaQueryWrapper<RegisterEmailCode>()
                        .eq(RegisterEmailCode::getEmail, email));
        LocalDateTime now = LocalDateTime.now();
        if (emailCode != null && emailCode.getLastSentAt() != null
                && emailCode.getLastSentAt().isAfter(now.minusSeconds(60))) {
            throw new BusinessException(429, "发送间隔不足60秒，请稍后再试");
        }

        if (emailCode == null) {
            emailCode = new RegisterEmailCode();
            emailCode.setEmail(email);
        }

        String code = String.valueOf(random.nextInt(100000, 1000000));
        emailCode.setCodeHash(codeEncoder.encode(code));
        emailCode.setLastSentAt(now);
        emailCode.setExpiresAt(now.plusMinutes(5));
        emailCode.setFailedAttempts(0);
        emailCode.setUsed(0);

        LambdaUpdateWrapper<RegisterEmailCode> wrapper = new LambdaUpdateWrapper<RegisterEmailCode>()
                .eq(RegisterEmailCode::getEmail, email)
                .le(RegisterEmailCode::getLastSentAt, now.minusSeconds(60));
        int rows;
        try {
            rows = emailCode.getId() == null ?
                    registerEmailCodeMapper.insert(emailCode)
                    : registerEmailCodeMapper.update(emailCode, wrapper);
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
    public void verifyAndConsume(String email, String code) {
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

        RegisterEmailCode registerEmailCode =
                registerEmailCodeMapper.
                        selectOne(new LambdaQueryWrapper<RegisterEmailCode>()
                                .eq(RegisterEmailCode::getEmail, email)
                                .last("for update"));
        if (registerEmailCode == null) {
            throw new BusinessException(400, "请输入验证码");
        }

        if (registerEmailCode.getUsed() != 0) {
            throw new BusinessException(400, "验证码已被使用，请重新获取");
        }

        if (!registerEmailCode.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BusinessException(400, "验证码已经过期了");
        }

        if (registerEmailCode.getFailedAttempts() >= 5) {
            throw new BusinessException(400, "验证码错误次数太多，请重新获取");
        }

        if (!codeEncoder.matches(code, registerEmailCode.getCodeHash())) {
            registerEmailCode.setFailedAttempts(registerEmailCode.getFailedAttempts() + 1);
            if (registerEmailCodeMapper.updateById(registerEmailCode) != 1) {
                throw new BusinessException(500, "验证次数保存失败，请稍后重试");
            }

            throw new EmailCodeMismatchException();
        }

        registerEmailCode.setUsed(1);
        if (registerEmailCodeMapper.updateById(registerEmailCode) != 1) {
            throw new BusinessException(500, "验证码状态更新失败，请稍后重试");
        }
    }

    private void sendRegisterCode(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("注册验证码");
        message.setText("你的注册验证码是：" + code + "，5分钟内有效，请勿泄露");
        mailSender.send(message);
    }
}
