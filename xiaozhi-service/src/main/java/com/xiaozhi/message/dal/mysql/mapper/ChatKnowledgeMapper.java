package com.xiaozhi.message.dal.mysql.mapper;

import com.xiaozhi.message.dal.mysql.dataobject.MessageDO;
import com.xiaozhi.message.model.ChatDocument;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChatKnowledgeMapper {
    List<MessageDO> facts(@Param("userId") int userId, @Param("roleId") int roleId,
                          @Param("before") Long before, @Param("limit") int limit);

    int forget(@Param("userId") int userId, @Param("roleId") int roleId, @Param("messageId") long messageId);

    List<ChatDocument> documents(@Param("userId") int userId, @Param("roleId") int roleId,
                                 @Param("withContent") boolean withContent);

    Integer lockRole(@Param("roleId") int roleId);

    void insertDocument(@Param("userId") int userId, @Param("roleId") int roleId,
                        @Param("name") String name, @Param("content") String content);

    int deleteDocument(@Param("userId") int userId, @Param("roleId") int roleId, @Param("documentId") long documentId);
}
