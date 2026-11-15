package org.example.myselfblog.statistics.controller;

import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.common.response.Result;
import org.example.myselfblog.statistics.service.StatisticsService;
import org.example.myselfblog.statistics.vo.StatisticsVO;
import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

@RestController
@RequestMapping("/statistic")
public class StatisticController {

    @Autowired
    private StatisticsService statisticsService;

    @Autowired
    private UserMapper userMapper;

    @GetMapping("/get")
    public Result<StatisticsVO> getStatistics(
            @SessionAttribute(name = "loginUserId", required = false) Long userId) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        User user = userMapper.selectById(userId);
        StatisticsVO statisticsVO = statisticsService.getStatistics(user);

        return new Result<>(true, "查询成功", statisticsVO);
    }
}
