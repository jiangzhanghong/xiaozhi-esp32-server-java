package com.xiaozhi.communication.common;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** 按用户、房间选出距离最小的设备。第一台结束等待时冻结结果，后到设备不能再抢答。 */
@Component
@RequiredArgsConstructor
public class WakeElection {
    private final StringRedisTemplate redis;

    private static final RedisScript<Long> JOIN = RedisScript.of("""
        if redis.call('HEXISTS', KEYS[1], 'frozen') == 1 then return 0 end
        local best = redis.call('HGET', KEYS[1], 'distance')
        if best and tonumber(best) <= tonumber(ARGV[1]) then return 0 end
        redis.call('HSET', KEYS[1], 'distance', ARGV[1], 'winner', ARGV[2])
        if not best then redis.call('PEXPIRE', KEYS[1], 1200) end
        return 1
        """, Long.class);

    private static final RedisScript<Long> DECIDE = RedisScript.of("""
        local winner = redis.call('HGET', KEYS[1], 'winner')
        if not winner then return 0 end
        redis.call('HSET', KEYS[1], 'frozen', 1)
        if winner == ARGV[1] then return 1 end
        return 0
        """, Long.class);

    public boolean wins(int userId, String room, int distanceCm) {
        List<String> key = List.of("xiaozhi:wake:" + userId + ":" + room);
        String candidate = UUID.randomUUID().toString();
        if (!Long.valueOf(1).equals(redis.execute(JOIN, key, String.valueOf(distanceCm), candidate))) {
            return false;
        }
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return Long.valueOf(1).equals(redis.execute(DECIDE, key, candidate));
    }
}
