package org.example.myselfblog.statistics.service;

import org.example.myselfblog.statistics.vo.StatisticsVO;
import org.example.myselfblog.user.entity.User;

public interface StatisticsService {

    StatisticsVO getStatistics(User user);
}
