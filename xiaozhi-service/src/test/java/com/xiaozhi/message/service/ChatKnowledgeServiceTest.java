package com.xiaozhi.message.service;

import com.xiaozhi.common.model.bo.MessageBO;
import com.xiaozhi.message.dal.mysql.dataobject.MessageDO;
import com.xiaozhi.message.dal.mysql.mapper.ChatKnowledgeMapper;
import com.xiaozhi.message.model.ChatDocument;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatKnowledgeServiceTest {
    private final ChatKnowledgeMapper mapper = mock(ChatKnowledgeMapper.class);
    private final ChatKnowledgeService service = new ChatKnowledgeService(mapper);

    @Test
    void onlyExplicitShortPersonalWebFactsAreMarked() {
        MessageBO message = new MessageBO();
        message.setSource(MessageBO.SOURCE_WEB);
        message.setSender(MessageBO.SENDER_USER);
        message.setRoleId(1);
        message.setMessage("记住：我喜欢茶");
        assertThat(ChatKnowledgeService.shouldRemember(message)).isFalse();
        message.setUserId(7);
        assertThat(ChatKnowledgeService.shouldRemember(message)).isTrue();
        for (String ignored : List.of("我喜欢茶", "记住：  ", "记住：" + "茶".repeat(241), "记住：甲\n乙")) {
            message.setMessage(ignored);
            assertThat(ChatKnowledgeService.shouldRemember(message)).isFalse();
        }
        message.setMessage("记住: 我喜欢茶");
        message.setSender(MessageBO.SENDER_ASSISTANT);
        assertThat(ChatKnowledgeService.shouldRemember(message)).isFalse();
        message.setSender(MessageBO.SENDER_USER);
        message.setSource(MessageBO.SOURCE_DEVICE);
        assertThat(ChatKnowledgeService.shouldRemember(message)).isFalse();
    }

    @Test
    void graphEdgesFollowSourceFactsAndNeverCrossOwnersOrRoles() {
        MessageDO fact = new MessageDO();
        fact.setMessageId(18L);
        fact.setMessage("记住：小红是小明的姐姐。");
        when(mapper.facts(7, 2, null, 100)).thenReturn(List.of(fact)).thenReturn(List.of());
        assertThat(service.facts(7, 2, null)).containsExactly(new ChatKnowledgeService.Fact(18L,
            "小红是小明的姐姐。", new ChatKnowledgeService.Edge("小明", "姐姐", "小红")));
        assertThat(ChatKnowledgeService.edge("小明的姐姐是小红")).isEqualTo(ChatKnowledgeService.edge("小红是小明的姐姐"));
        assertThat(ChatKnowledgeService.edge("小明喜欢小红")).isNull();
        assertThat(service.facts(7, 2, null)).isEmpty();
        assertThat(service.facts(8, 2, null)).isEmpty();
        assertThat(service.facts(7, 3, null)).isEmpty();
    }

    @Test
    void ranksRelevantOverlappingPassagesAndLimitsContext() {
        var doc = new ChatDocument(3L, "指南.md", "门禁".repeat(179) + "请使用蓝牙开锁");
        when(mapper.documents(7, 2, true)).thenReturn(Collections.nCopies(6, doc));
        var hits = service.recall(7, 2, "如何蓝牙开锁？");
        assertThat(hits).hasSize(3).allSatisfy(hit -> {
            assertThat(hit.source()).isEqualTo("指南.md");
            assertThat(hit.text()).contains("蓝牙开锁");
        });
        assertThat(service.recall(7, 2, "你好")).isEmpty();
        assertThat(service.recall(8, 2, "蓝牙开锁")).isEmpty();
    }

    @Test
    void enforcesCapacityBeforeInsertion() {
        when(mapper.lockRole(2)).thenReturn(2);
        when(mapper.documents(7, 2, false)).thenReturn(Collections.nCopies(16, new ChatDocument(1, "指南", null)));
        assertThatIllegalArgumentException().isThrownBy(() -> service.addDocument(7, 2, "新文档", "内容"));
    }
}
