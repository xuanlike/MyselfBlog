package org.example.myselfblog.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.exception.EmailCodeMismatchException;
import org.example.myselfblog.mail.service.EmailCodeService;
import org.example.myselfblog.mail.service.ResetEmailCodeService;
import org.example.myselfblog.user.request.*;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.example.myselfblog.user.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
public class UserImpl implements UserService {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private EmailCodeService emailCodeService;

    @Autowired
    private ResetEmailCodeService resetEmailCodeService;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Override
    public Long login(LoginRequest request) {
        if (request == null || request.getAccount() == null || request.getPassword() == null) {
            throw new BusinessException(400, "请填写账号和密码");
        }

        String account = request.getAccount().strip();
        String password = request.getPassword();
        if (account.isEmpty() || account.length() > 50 || password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(400, "账号或密码格式不正确");
        }

        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(User::getAccount, account);
        User user = userMapper.selectOne(wrapper);

        if (user == null || user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            throw new BusinessException(401, "账号或密码不正确");
        }

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException(401, "账号或密码不正确");
        }

        return user.getId();
    }

    @Override
    @Transactional(noRollbackFor = EmailCodeMismatchException.class)
    public boolean addUser(CreateUserRequest request) {
        if (request == null || request.getAccount() == null
                || request.getPassword() == null
                || request.getName() == null || request.getSex() == null
                || request.getYear() == null) {
            throw new BusinessException(400, "注册资料不完整，请填写账号、密码、姓名、性别和年龄");
        }

        User user = new User();
        String account = request.getAccount().strip();
        if (account.isEmpty() || account.length() > 50) {
            throw new BusinessException(400, "账号长度必须为1到50个字符");
        } else {
            user.setAccount(account);
        }

        user.setName(validateName(request.getName()));
        user.setSex(validateSex(request.getSex()));
        validateYear(request.getYear());

        user.setYear(request.getYear());

        String password = request.getPassword();
        if (password.isBlank()) {
            throw new BusinessException(400, "密码不能全为空白");
        }

        if (password.codePointCount(0, password.length()) < 6) {
            throw new BusinessException(400, "密码至少需要6个字符");
        }

        validatePasswordByteLength(password);

        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));

        String email = request.getEmail();
        emailCodeService.verifyAndConsume(email, request.getEmailCode());
        user.setEmail(email.strip());

        try {
            int rows = userMapper.insert(user);
            if (rows <= 0) {
                throw new BusinessException(500, "注册失败，请稍后重试");
            }

            return true;
        } catch (DuplicateKeyException e) {
            throw new BusinessException(409, "账号或邮箱已被注册");
        }
    }

    @Override
    public boolean updateUser(Long userId, UpdateUserRequest request) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        if (userId <= 0) {
            throw new BusinessException(400, "用户ID必须为正整数");
        }

        if (request == null) {
            throw new BusinessException(400, "修改资料不能为空");
        }

        if (request.getName() == null && request.getSex() == null
                && request.getYear() == null) {
            throw new BusinessException(400, "请至少填写一项需要修改的资料");
        }

        if (request.getName() != null) {
            request.setName(validateName(request.getName()));
        }

        if (request.getSex() != null) {
            request.setSex(validateSex(request.getSex()));
        }

        if (request.getYear() != null) {
            validateYear(request.getYear());
        }

        User currentUser = getCurrentUser(userId);
        boolean nameUnchanged = request.getName() == null
                || Objects.equals(request.getName(), currentUser.getName());
        boolean sexUnchanged = request.getSex() == null
                || Objects.equals(request.getSex(), currentUser.getSex());
        boolean yearUnchanged = request.getYear() == null
                || Objects.equals(request.getYear(), currentUser.getYear());
        if (nameUnchanged && sexUnchanged && yearUnchanged) {
            return true;
        }

        LambdaUpdateWrapper<User> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(User::getId, userId);
        wrapper.set(request.getName() != null, User::getName, request.getName());
        wrapper.set(request.getSex() != null, User::getSex, request.getSex());
        wrapper.set(request.getYear() != null, User::getYear, request.getYear());
        wrapper.set(User::getUpdateTime, LocalDateTime.now());

        int rows = userMapper.update(null, wrapper);
        if (rows <= 0) {
            throw new BusinessException(404, "用户不存在，无法更新资料");
        }

        return true;
    }

    @Override
    public void changePassword(Long userId, ChangePasswordRequest request) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(401, "请先登录");
        }

        if (request == null || request.getOldPassword() == null
                || request.getNewPassword() == null
                || request.getConfirmPassword() == null) {
            throw new BusinessException(400, "请填写旧密码、新密码和确认密码");
        }

        String oldPassword = request.getOldPassword();
        String newPassword = request.getNewPassword();
        String confirmPassword = request.getConfirmPassword();
        if (oldPassword.isBlank() || newPassword.isBlank()) {
            throw new BusinessException(400, "密码不能全为空白");
        }

        validatePasswordByteLength(oldPassword);
        validatePasswordByteLength(newPassword);

        if (newPassword.codePointCount(0, newPassword.length()) < 6) {
            throw new BusinessException(400, "新密码至少需要6个字符");
        }

        validatePasswordMatch(newPassword, confirmPassword);

        if (newPassword.equals(oldPassword)) {
            throw new BusinessException(400, "新密码不能与旧密码相同");
        }

        User user = userMapper.selectById(userId);
        if (user == null || user.getPasswordHash() == null
                || user.getPasswordHash().isBlank()) {
            throw new BusinessException(401, "登录状态已失效，请重新登录");
        }

        String oldHash = user.getPasswordHash();
        if (!passwordEncoder.matches(oldPassword, oldHash)) {
            throw new BusinessException(400, "旧密码不正确");
        }

        String newHash = passwordEncoder.encode(newPassword);

        LambdaUpdateWrapper<User> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(User::getId, userId)
                .eq(User::getPasswordHash, oldHash)
                .set(User::getPasswordHash, newHash);

        int rows = userMapper.update(null, wrapper);
        if (rows != 1) {
            throw new BusinessException(409, "密码状态已变化，请重新登录后再试");
        }
    }

    @Override
    @Transactional(noRollbackFor = EmailCodeMismatchException.class)
    public void resetPassword(ResetPasswordRequest request) {
        if (request == null || request.getEmail() == null
                || request.getEmailCode() == null
                || request.getNewPassword() == null
                || request.getConfirmPassword() == null) {
            throw new BusinessException(400, "请填写邮箱、验证码、新密码和确认密码");
        }

        String email = request.getEmail().strip();
        String newPassword = request.getNewPassword();
        String confirmPassword = request.getConfirmPassword();
        if (email.isEmpty() || email.length() > 254
                || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new BusinessException(400, "邮箱格式不正确");
        }

        if (newPassword.isBlank()
                || newPassword.codePointCount(0, newPassword.length()) < 6) {
            throw new BusinessException(400, "新密码至少需要6个字符且不能全为空白");
        }

        validatePasswordByteLength(newPassword);
        validatePasswordMatch(newPassword, confirmPassword);

        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>()
                        .eq(User::getEmail, email));

        if (user == null || user.getPasswordHash() == null
                || user.getPasswordHash().isBlank()) {
            throw new BusinessException(400, "邮箱验证码不正确");
        }

        resetEmailCodeService.verifyAndConsume(
                email, request.getEmailCode(), user.getId());

        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessException(400, "新密码不能与原密码相同");
        }

        String newHash = passwordEncoder.encode(newPassword);

        LambdaUpdateWrapper<User> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(User::getId, user.getId())
                .eq(User::getEmail, email)
                .eq(User::getPasswordHash, user.getPasswordHash())
                .set(User::getPasswordHash, newHash);

        int rows = userMapper.update(null, wrapper);
        if (rows != 1) {
            throw new BusinessException(409, "账号状态已变化，请重新操作");
        }
    }

    @Override
    public User getCurrentUser(Long userId) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(401, "登录已失效，请重新登录");
        }

        return user;
    }

    private String validateName(String rawName) {
        String name = rawName.strip();
        if (name.isEmpty() || name.length() > 20) {
            throw new BusinessException(400, "姓名长度必须为1到20个字符");
        }

        return name;
    }

    private String validateSex(String rawSex) {
        String sex = rawSex.strip();
        if (sex.isEmpty() || sex.length() > 1) {
            throw new BusinessException(400, "性别不能为空且只能填写1个字符");
        }

        return sex;
    }

    private void validateYear(int year) {
        if (year > 120 || year < 0) {
            throw new BusinessException(400, "年龄必须在0到120之间");
        }
    }

    private void validatePasswordByteLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(400, "密码的UTF-8编码长度不能超过72字节");
        }
    }

    private void validatePasswordMatch(String newPassword, String confirmPassword) {
        if (!newPassword.equals(confirmPassword)) {
            throw new BusinessException(400, "两次输入的新密码不一致");
        }
    }
}
