package org.example.myselfblog.statistics.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.example.myselfblog.Comment.eneity.Comment;
import org.example.myselfblog.Comment.mapper.CommentMapper;
import org.example.myselfblog.common.exception.BusinessException;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.essay.mapper.EssayMapper;
import org.example.myselfblog.statistics.service.StatisticsService;
import org.example.myselfblog.statistics.vo.StatisticsVO;
import org.example.myselfblog.user.entity.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class StatisticImpl implements StatisticsService {

    @Autowired
    private EssayMapper essayMapper;

    @Autowired
    private CommentMapper commentMapper;

    @Override
    public StatisticsVO getStatistics(User user) {
        if (user == null) {
            throw new BusinessException(401, "请先登录");
        }

        if (!"1".equals(user.getAccess())) {
            throw new BusinessException(403, "只有管理员可以查看后台统计");
        }

        StatisticsVO statisticsVO = new StatisticsVO();

        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Comment::getStatus, 0);

        statisticsVO.setEssayCount(essayMapper.selectCount(null));
        statisticsVO.setPendingCommentCount(commentMapper.selectCount(wrapper));
        statisticsVO.setTotalViewCount(essayMapper.selectTotalViewCount());

        LambdaQueryWrapper<Essay> queryWrapper=new LambdaQueryWrapper<>();
        queryWrapper.eq(Essay::getStatus,1);
        statisticsVO.setPublishedCount(essayMapper.selectCount(queryWrapper));

        LambdaQueryWrapper<Essay> queryWrapper1=new LambdaQueryWrapper<>();
        queryWrapper1.eq(Essay::getStatus,2);
        statisticsVO.setRecycleCount(essayMapper.selectCount(queryWrapper1));

        LambdaQueryWrapper<Essay> queryWrapper2=new LambdaQueryWrapper<>();
        queryWrapper2.eq(Essay::getStatus,0);
        statisticsVO.setDraftCount(essayMapper.selectCount(queryWrapper2));

        return statisticsVO;
    }
}
