package com.xiaozhi.message.service;

import com.xiaozhi.common.model.bo.MessageBO;
import com.xiaozhi.message.dal.mysql.mapper.ChatKnowledgeMapper;
import com.xiaozhi.message.model.ChatDocument;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Web 私有知识库。登录用户、角色必须同时匹配，不按设备主人推断说话人。 */
@Service
@RequiredArgsConstructor
public class ChatKnowledgeService {
    private static final Pattern REMEMBER = Pattern.compile("^记住[：:]\\s*(.{1,240})$");
    private static final String PERSON = "([\\p{IsHan}A-Za-z]{1,20}?)";
    private static final String KIN = "(爸爸|妈妈|父亲|母亲|儿子|女儿|哥哥|姐姐|弟弟|妹妹|丈夫|妻子|朋友|同事|老师)";
    private static final Pattern RELATION = Pattern.compile(PERSON + "是" + PERSON + "的" + KIN + "[。.]?");
    private static final Pattern REVERSE = Pattern.compile(PERSON + "的" + KIN + "是" + PERSON + "[。.]?");
    private static final Pattern WORD = Pattern.compile("[\\p{IsHan}]{2,}|[a-z0-9]{2,}");
    private final ChatKnowledgeMapper mapper;

    public record Edge(String from, String relation, String to) {}
    public record Fact(long messageId, String text, Edge edge) {}
    public record Hit(String source, String text, int score) {}

    public static boolean shouldRemember(MessageBO message) {
        return MessageBO.SOURCE_WEB.equals(message.getSource()) && MessageBO.SENDER_USER.equals(message.getSender())
            && message.getUserId() != null && message.getRoleId() != null && message.getMessage() != null
            && REMEMBER.matcher(message.getMessage().strip()).matches();
    }

    public List<Fact> facts(int userId, int roleId, Long before) {
        return mapper.facts(userId, roleId, before, 100).stream().map(row -> {
            String text = row.getMessage().strip().substring(3).strip();
            return new Fact(row.getMessageId(), text, edge(text));
        }).toList();
    }

    static Edge edge(String text) {
        var direct = RELATION.matcher(text);
        if (direct.matches()) {
            return new Edge(direct.group(2), direct.group(3), direct.group(1));
        }
        var reverse = REVERSE.matcher(text);
        return reverse.matches() ? new Edge(reverse.group(1), reverse.group(2), reverse.group(3)) : null;
    }

    public int forget(int userId, int roleId, long messageId) {
        return mapper.forget(userId, roleId, messageId);
    }

    public List<ChatDocument> documents(int userId, int roleId) {
        return mapper.documents(userId, roleId, false);
    }

    @Transactional
    public void addDocument(int userId, int roleId, String name, String content) {
        // 在同一角色的并发上传间串行检查容量。
        if (mapper.lockRole(roleId) == null) {
            throw new IllegalArgumentException("角色不存在");
        }
        if (documents(userId, roleId).size() >= 16) {
            throw new IllegalArgumentException("每个角色最多保留 16 份文档，请先删除旧文档");
        }
        mapper.insertDocument(userId, roleId, name, content);
    }

    public int deleteDocument(int userId, int roleId, long documentId) {
        return mapper.deleteDocument(userId, roleId, documentId);
    }

    /** 同分时优先最近事实。文档只返回命中的片段，分段重叠防止关键词刚好落在边界。 */
    public List<Hit> recall(int userId, int roleId, String query) {
        Set<String> words = keywords(query);
        List<Hit> hits = new ArrayList<>();
        facts(userId, roleId, null).stream()
            .map(f -> new Hit("长期记忆", f.text(), score(words, f.text())))
            .sorted(Comparator.comparingInt(Hit::score).reversed()).limit(4).forEach(hits::add);
        if (!words.isEmpty()) {
            List<Hit> passages = new ArrayList<>();
            for (ChatDocument doc : mapper.documents(userId, roleId, true)) {
                int[] chars = doc.content().codePoints().toArray();
                for (int start = 0; start < chars.length; start += 320) {
                    String text = new String(chars, start, Math.min(360, chars.length - start));
                    int score = score(words, text);
                    if (score > 0) {
                        passages.add(new Hit(doc.name(), text, score));
                    }
                    if (start + 360 >= chars.length) {
                        break;
                    }
                }
            }
            passages.stream().sorted(Comparator.comparingInt(Hit::score).reversed()).limit(3).forEach(hits::add);
        }
        return hits;
    }

    private static int score(Set<String> words, String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return (int) words.stream().filter(lower::contains).count();
    }

    private static Set<String> keywords(String query) {
        Set<String> words = new HashSet<>();
        var matcher = WORD.matcher(query.toLowerCase(Locale.ROOT));
        while (matcher.find() && words.size() < 32) {
            String token = matcher.group();
            if (Character.UnicodeScript.of(token.codePointAt(0)) == Character.UnicodeScript.HAN) {
                int[] chars = token.codePoints().toArray();
                for (int i = 1; i < chars.length && words.size() < 32; i++) {
                    words.add(new String(chars, i - 1, 2));
                }
            } else {
                words.add(token);
            }
        }
        return words;
    }
}
