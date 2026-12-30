package com.xiaozhi.communication.common;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WakeElectionTest {
    @Test
    void onlyTheFrozenWinnerInTheSameUserRoomContinues() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), anyList(), anyString(), anyString())).thenReturn(1L);
        when(redis.execute(any(RedisScript.class), anyList(), anyString())).thenReturn(1L, 0L);
        WakeElection election = new WakeElection(redis);
        assertThat(election.wins(7, "书房", 50)).isTrue();
        assertThat(election.wins(7, "书房", 40)).isFalse();
        verify(redis, times(4)).execute(any(RedisScript.class),
                eq(List.of("xiaozhi:wake:7:书房")), any(Object[].class));
    }
}
