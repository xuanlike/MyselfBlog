package org.example.myselfblog.mail.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.mail.entity.ResetEmailCode;
import org.example.myselfblog.mail.mapper.ResetEmailCodeMapper;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.SocketTimeoutException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResetEmailCodeServiceTest {

    private static final String EMAIL = "member@example.invalid";

    @Mock private ResetEmailCodeMapper resetEmailCodeMapper;
    @Mock private JavaMailSender mailSender;
    @Mock private UserMapper userMapper;
    @InjectMocks private ResetEmailCodeService service;

    private final Logger logger = (Logger) LoggerFactory.getLogger(ResetEmailCodeService.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "from", "sender@example.invalid");
        User user = new User();
        user.setId(7L);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(resetEmailCodeMapper.insert(any(ResetEmailCode.class))).thenReturn(1);
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(logs);
        logs.stop();
    }

    @Test
    void reportsSmtpAuthenticationFailureWithoutLoggingReplyText() {
        var cause = new AuthenticationFailedException("535 拒绝认证 " + EMAIL);
        ILoggingEvent logged = failSending(new MailAuthenticationException(cause));

        assertThat(logged.getFormattedMessage())
                .contains("重置验证码发信失败", "MailAuthenticationException", "AuthenticationFailedException",
                        "SMTP 状态码=[535]")
                .doesNotContain("拒绝认证", EMAIL);
        assertThat(logged.getThrowableProxy()).isNull();
    }

    @Test
    void reportsTimeoutNestedInPerMessageFailure() {
        var failure = new MessagingException("发送失败 " + EMAIL, new SocketTimeoutException("读取超时"));
        ILoggingEvent logged = failSending(new MailSendException("未发送", null, Map.of(EMAIL, failure)));

        assertThat(logged.getFormattedMessage())
                .contains("MailSendException", "MessagingException", "SocketTimeoutException", "SMTP 状态码=[]")
                .doesNotContain("读取超时", EMAIL);
        assertThat(logged.getThrowableProxy()).isNull();
    }

    private ILoggingEvent failSending(MailException failure) {
        doThrow(failure).when(mailSender).send(any(SimpleMailMessage.class));
        assertThatThrownBy(() -> service.sendCode(EMAIL))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(503);
                    assertThat(e).hasMessage("验证码发送失败，请稍后重试");
                });
        assertThat(logs.list).hasSize(1);
        return logs.list.get(0);
    }
}
