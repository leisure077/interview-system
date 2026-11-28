package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.agent.rag.RagIndexService;
import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.mapper.QuestionMapper;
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
 * 消费题目变更消息，重建该题的 RAG 切片。
 * <p>
 * 装配条件用配置属性：@ConditionalOnBean(RabbitTemplate) 在普通 @Component 上永远为 false（见 QuestionChangeEventListener）。
 */
@Component
@Slf4j
@ConditionalOnProperty(name = "spring.rabbitmq.host")
public class QuestionRagSyncConsumer {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private RagIndexService ragIndexService;

    @RabbitListener(queues = RabbitMqConfig.QUESTION_RAG_QUEUE)
    public void onQuestionChanged(Long questionId, Message message, Channel channel) {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            Question question = questionMapper.getQuestionByIdWithDelete(questionId);
            // 删题是逻辑删除：行还在但 isDelete=1，必须按标记分流，否则会把已删题目重新索引进 RAG
            if (question == null || Integer.valueOf(1).equals(question.getIsDelete())) {
                ragIndexService.deleteByQuestionId(questionId);
            } else {
                ragIndexService.rebuild(questionId, question);
            }
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("QuestionRagSyncConsumer failed, questionId {}", questionId, e);
            try {
                channel.basicNack(deliveryTag, false, false);
            } catch (IOException ioException) {
                log.error("QuestionRagSyncConsumer nack failed, deliveryTag {}", deliveryTag, ioException);
            }
        }
    }
}
