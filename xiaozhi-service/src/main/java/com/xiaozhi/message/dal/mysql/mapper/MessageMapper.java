package com.xiaozhi.message.dal.mysql.mapper;

import com.xiaozhi.message.model.DailyUsage;
import java.util.List;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xiaozhi.message.dal.mysql.dataobject.MessageDO;
import com.xiaozhi.message.model.MessageProjection;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

@Mapper
public interface MessageMapper extends BaseMapper<MessageDO> {

    List<DailyUsage> dailyUsage(@Param("userId") Integer userId,
                                @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    IPage<MessageProjection> selectPage(Page<MessageProjection> page,
                                        @Param("deviceId") String deviceId,
                                        @Param("deviceName") String deviceName,
                                        @Param("sender") String sender,
                                        @Param("messageType") String messageType,
                                        @Param("roleId") Integer roleId,
                                        @Param("startTime") LocalDateTime startTime,
                                        @Param("endTime") LocalDateTime endTime,
                                        @Param("userId") Integer userId,
                                        @Param("sessionId") String sessionId,
                                        @Param("source") String source);
}
