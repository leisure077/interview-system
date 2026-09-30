package  com.leisure.mianshiya.mapper;

import  com.leisure.mianshiya.model.entity.Post;
import java.util.Date;
import java.util.List;
import javax.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 帖子数据库操作测试
 *
 */
@SpringBootTest
class PostMapperTest {

    @Resource
    private PostMapper postMapper;

    @Test
    void listPostAfterWatermark() {
        List<Post> postList = postMapper.listPostAfterWatermark(new Date(0), 0L, 5, 100);
        Assertions.assertNotNull(postList);
    }
}