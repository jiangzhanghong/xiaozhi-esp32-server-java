package com.xiaozhi.ai.tool;

import org.springframework.ai.tool.ToolCallback;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** 只在会话已经授权的工具中，按名称、描述与本轮问题的重合程度排序。 */
public final class ToolSelection {
    private static final int LIMIT = 64;
    private static final Pattern WORD = Pattern.compile("[a-z0-9]+|\\p{IsHan}+");

    private ToolSelection() {
    }

    public static List<ToolCallback> select(List<ToolCallback> allowed, String question) {
        if (allowed.size() <= LIMIT) {
            return allowed;
        }
        record Match(ToolCallback tool, String name, int score) {}
        Set<String> query = terms(question);
        return allowed.stream().map(tool -> {
            var definition = tool.getToolDefinition();
            String name = definition.name();
            int score = matches(query, name) * 3 + matches(query, definition.description());
            return new Match(tool, name, score);
        }).sorted(Comparator.comparingInt(Match::score).reversed().thenComparing(Match::name))
                .limit(LIMIT).map(Match::tool).toList();
    }

    private static int matches(Set<String> query, String text) {
        Set<String> words = terms(text);
        words.retainAll(query);
        return words.size();
    }

    private static Set<String> terms(String text) {
        Set<String> terms = new HashSet<>();
        if (text == null) {
            return terms;
        }
        var matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String word = matcher.group();
            if (Character.UnicodeScript.of(word.codePointAt(0)) == Character.UnicodeScript.HAN) {
                for (int i = 1; i < word.length(); i++) {
                    terms.add(word.substring(i - 1, i + 1));
                }
            } else {
                terms.add(word);
            }
        }
        return terms;
    }
}
