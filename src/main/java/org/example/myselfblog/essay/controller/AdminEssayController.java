package org.example.myselfblog.essay.controller;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.response.Result;
import org.example.myselfblog.essay.service.EssayService;
import org.example.myselfblog.essay.vo.EssayDetailVO;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

/**
 * 后台文章接口。
 * <p>
 * 与面向读者的 {@link EssayController} 分开，保证后台读取编辑内容时不增加阅读次数。
 */
@RestController
@RequestMapping("/admin/essays")
public class AdminEssayController {

    @Autowired
    private EssayService essayService;

    @Autowired
    private UserMapper userMapper;

    @GetMapping("/{id}")
    public Result<EssayDetailVO> getEssayEditDetail(
            @PathVariable Long id,
            @SessionAttribute(name = "loginUserId", required = false) Long userId) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(401, "登录已失效，请重新登录");
        }

        EssayDetailVO detail = essayService.getEssayEditDetail(id, user);

        return new Result<>(true, "文章编辑详情查询成功", detail);
    }
}
