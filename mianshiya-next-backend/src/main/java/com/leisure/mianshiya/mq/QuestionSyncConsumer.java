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
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;

/**
 * 消费题目变更消息，回查 MySQL 后镜像到 ES
 */
@Component
@Slf4j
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
            if (question == null) {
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
