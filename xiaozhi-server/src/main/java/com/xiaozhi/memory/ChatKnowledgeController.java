package com.xiaozhi.memory;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.xiaozhi.common.annotation.AuditLog;
import com.xiaozhi.common.annotation.CheckOwner;
import com.xiaozhi.common.web.ApiResponse;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.message.model.ChatDocument;
import com.xiaozhi.message.service.ChatKnowledgeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/memory/{roleId}")
public class ChatKnowledgeController {
    private final ChatKnowledgeService knowledge;

    @GetMapping("/facts")
    @SaCheckPermission("system:chat")
    @CheckOwner(resource = "role", id = "#roleId")
    public ApiResponse<List<ChatKnowledgeService.Fact>> facts(@PathVariable Integer roleId,
                                                              @RequestParam(required = false) Long before) {
        return ApiResponse.success(knowledge.facts(CurrentUser.id(), roleId, before));
    }

    @DeleteMapping("/facts/{messageId}")
    @SaCheckPermission("system:chat")
    @CheckOwner(resource = "role", id = "#roleId")
    @AuditLog(module = "记忆管理", operation = "取消长期记忆")
    public ApiResponse<Integer> forget(@PathVariable Integer roleId, @PathVariable Long messageId) {
        return ApiResponse.success(knowledge.forget(CurrentUser.id(), roleId, messageId));
    }

    @GetMapping("/documents")
    @SaCheckPermission("system:chat")
    @CheckOwner(resource = "role", id = "#roleId")
    public ApiResponse<List<ChatDocument>> documents(@PathVariable Integer roleId) {
        return ApiResponse.success(knowledge.documents(CurrentUser.id(), roleId));
    }

    @PostMapping("/documents")
    @SaCheckPermission("system:chat:api:stream")
    @CheckOwner(resource = "role", id = "#roleId")
    @AuditLog(module = "记忆管理", operation = "导入知识文档")
    public ApiResponse<Void> upload(@PathVariable Integer roleId, @RequestParam MultipartFile file) {
        var document = KnowledgeDocumentReader.read(file);
        knowledge.addDocument(CurrentUser.id(), roleId, document.name(), document.content());
        return ApiResponse.success();
    }

    @DeleteMapping("/documents/{documentId}")
    @SaCheckPermission("system:chat")
    @CheckOwner(resource = "role", id = "#roleId")
    @AuditLog(module = "记忆管理", operation = "删除知识文档")
    public ApiResponse<Integer> deleteDocument(@PathVariable Integer roleId, @PathVariable Long documentId) {
        return ApiResponse.success(knowledge.deleteDocument(CurrentUser.id(), roleId, documentId));
    }
}
