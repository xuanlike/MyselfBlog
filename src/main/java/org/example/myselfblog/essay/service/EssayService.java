package org.example.myselfblog.essay.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.myselfblog.essay.entity.Essay;
import org.example.myselfblog.essay.request.CreateEssayRequest;
import org.example.myselfblog.essay.request.SetEssayTagsRequest;
import org.example.myselfblog.essay.vo.EssayDetailVO;
import org.example.myselfblog.tag.entity.Tag;
import org.example.myselfblog.user.entity.User;

import java.util.List;

public interface EssayService {

    boolean addEssay(CreateEssayRequest request, User user);

    Essay getEssay(Long id, User user);

    boolean updateEssay(Long id, Essay essay, User user);

    Page<Essay> getAllEssay(Long pageNum, Long pageSize, String keyword, Long categoryId, Long tagId);

    boolean delectEssay(Long id, User user);

    boolean isTop(Essay essay, User user, Long id);

    boolean likeEssay(Long essayId, User user);

    boolean unlikeEssay(Long essayId, User user);

    Essay getFrontEssay(Long id);

    Essay getUnderEssay(Long id);

    boolean setEssayTags(Long essayId, SetEssayTagsRequest request, User user);

    List<Tag> getEssayTags(Long essayId, User user);

    EssayDetailVO getEssayDetail(Long essayId, User user);

    EssayDetailVO getEssayEditDetail(Long essayId, User user);

    boolean offlineEssay(Long id, User user);

    Page<Essay> getRecycleEssays(Long pageNum, Long pageSize, User user);

    boolean restoreEssay(Long essayId, User user);

    boolean permanentDeleteEssay(Long essayId, User user);
}
