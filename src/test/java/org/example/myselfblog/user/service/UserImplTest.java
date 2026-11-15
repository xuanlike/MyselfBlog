package org.example.myselfblog.user.service;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.exception.EmailCodeMismatchException;
import org.example.myselfblog.mail.service.EmailCodeService;
import org.example.myselfblog.mail.service.ResetEmailCodeService;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.example.myselfblog.user.request.CreateUserRequest;
import org.example.myselfblog.user.request.LoginRequest;
import org.example.myselfblog.user.service.impl.UserImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserImplTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private EmailCodeService emailCodeService;
    @Mock
    private ResetEmailCodeService resetEmailCodeService;
    @InjectMocks
    private UserImpl service;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Test
    void loginChecksHashAndReturnsUserId() {
        User user = new User();
        user.setId(7L);
        user.setPasswordHash(encoder.encode("correct-password"));
        when(userMapper.selectOne(any())).thenReturn(user);

        assertThat(service.login(login("  account  ", "correct-password"))).isEqualTo(7L);
        assertBusinessStatus(() -> service.login(login("account", "wrong-password")), 401);
    }

    @Test
    void loginDoesNotRevealWhetherAccountExists() {
        assertBusinessStatus(() -> service.login(login("missing", "password")), 401);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void rejectsMissingLoginPasswordBeforeQueryingDatabase(String password) {
        assertBusinessStatus(() -> service.login(login("account", password)), 400);
        verifyNoInteractions(userMapper);
    }

    @Test
    void rejectsPasswordLongerThanSeventyTwoUtf8Bytes() {
        // 25 个汉字占 75 个 UTF-8 字节；BCrypt 的限制按字节计算。
        assertBusinessStatus(() -> service.login(login("account", "密".repeat(25))), 400);
        verifyNoInteractions(userMapper);
    }

    @Test
    void registrationConsumesCodeAndStoresHashWithoutClientAssignedId() {
        when(userMapper.insert(any(User.class))).thenReturn(1);

        assertThat(service.addUser(registration())).isTrue();

        verify(emailCodeService).verifyAndConsume("member@example.invalid", "123456");
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(saved.capture());
        assertThat(saved.getValue().getId()).isNull();
        assertThat(saved.getValue().getAccount()).isEqualTo("member");
        assertThat(saved.getValue().getName()).isEqualTo("嘉丰");
        assertThat(saved.getValue().getEmail()).isEqualTo("member@example.invalid");
        assertThat(saved.getValue().getAccess()).isNotEqualTo("1");
        assertThat(saved.getValue().getPasswordHash()).isNotEqualTo("secret123");
        assertThat(encoder.matches("secret123", saved.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void invalidEmailCodePreventsUserInsert() {
        doThrow(new EmailCodeMismatchException()).when(emailCodeService)
                .verifyAndConsume("member@example.invalid", "123456");

        assertBusinessStatus(() -> service.addUser(registration()), 400);
        verifyNoInteractions(userMapper);
    }

    @Test
    void duplicateRegistrationReturnsConflict() {
        when(userMapper.insert(any(User.class))).thenThrow(new DuplicateKeyException("duplicate account"));

        assertBusinessStatus(() -> service.addUser(registration()), 409);
    }

    @Test
    void failedRegistrationInsertReturnsServerError() {
        when(userMapper.insert(any(User.class))).thenReturn(0);

        assertBusinessStatus(() -> service.addUser(registration()), 500);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 121})
    void rejectsInvalidAgeBeforeVerifyingCode(int age) {
        CreateUserRequest request = registration();
        request.setYear(age);

        assertBusinessStatus(() -> service.addUser(request), 400);
        verifyNoInteractions(userMapper, emailCodeService);
    }

    @Test
    void currentUserRequiresLiveSession() {
        assertBusinessStatus(() -> service.getCurrentUser(null), 401);
        verifyNoInteractions(userMapper);
        assertBusinessStatus(() -> service.getCurrentUser(999L), 401);
    }

    private static LoginRequest login(String account, String password) {
        LoginRequest request = new LoginRequest();
        request.setAccount(account);
        request.setPassword(password);
        return request;
    }

    private static CreateUserRequest registration() {
        CreateUserRequest request = new CreateUserRequest();
        request.setAccount("  member  ");
        request.setPassword("secret123");
        request.setName(" 嘉丰 ");
        request.setSex("男");
        request.setYear(20);
        request.setEmail("member@example.invalid");
        request.setEmailCode("123456");
        return request;
    }

    private static void assertBusinessStatus(Runnable action, int status) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(status));
    }
}
