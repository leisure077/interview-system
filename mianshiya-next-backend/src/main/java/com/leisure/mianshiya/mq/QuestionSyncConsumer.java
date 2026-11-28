package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.Question;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;

/**
 * 消费题目变更消息，回查 MySQL 后镜像到 ES。
 * <p>
 * 装配条件用配置属性：@ConditionalOnBean(RabbitTemplate) 在普通 @Component 上永远为 false（见 QuestionChangeEventListener）；
 * ES 客户端由 ElasticsearchClientConfig 手动声明，运行期不可用时由消费逻辑自行降级。
 */
@Component
@Slf4j
@ConditionalOnProperty(name = "spring.rabbitmq.host")
public class QuestionSyncConsumer {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private QuestionEsDao questionEsDao;

    /**
     * 消息只带 id、状态一律回查数据库：重复投递和乱序都收敛到最新值，无需额外幂等表
     */
    @RabbitListener(queues = RabbitMqConfig.QUESTION_SYNC_QUEUE)
    public void onQuestionChanged(Long questionId, Message message, Channel channel) {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            Question question = questionMapper.getQuestionByIdWithDelete(questionId);
            // 删题是逻辑删除：行还在但 isDelete=1，必须按标记分流，否则已删题目会残留在 ES 搜索里
            if (question == null || Integer.valueOf(1).equals(question.getIsDelete())) {
                questionEsDao.deleteById(questionId);
            } else {
                questionEsDao.save(QuestionEsDTO.objToDto(question));
            }
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("QuestionSyncConsumer failed, questionId {}", questionId, e);
            try {
                channel.basicNack(deliveryTag, false, false);
            } catch (IOException ioException) {
                log.error("QuestionSyncConsumer nack failed, deliveryTag {}", deliveryTag, ioException);
            }
        }
    }
}
