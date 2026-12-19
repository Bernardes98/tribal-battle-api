package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.ModerationWord;
import com.tribalbattle.tribal_battle_api.game.repository.ModerationWordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hides the words the administrators listed behind asterisks, in whatever players write for
 * others to read: messages, tribe chat, forum, profile and tribe description.
 * Matching ignores case and accents, and only takes whole words.
 */
@Component
@RequiredArgsConstructor
public class WordFilter {

    private final ModerationWordRepository repository;
    private volatile List<String> words;

    /** The text with every listed word replaced by asterisks; null stays null. */
    public String clean(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        List<String> list = words();
        if (list.isEmpty()) {
            return text;
        }
        String folded = fold(text);
        StringBuilder result = new StringBuilder(text);
        for (String word : list) {
            Matcher matcher = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(word) + "(?![\\p{L}\\p{N}])").matcher(folded);
            while (matcher.find()) {
                for (int i = matcher.start(); i < matcher.end(); i++) {
                    if (!Character.isWhitespace(result.charAt(i))) {
                        result.setCharAt(i, '*');
                    }
                }
            }
        }
        return result.toString();
    }

    /** Lower case without accents, keeping the same length so positions match the original text. */
    public static String fold(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String base = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            out.append(base.length() == 1 ? base.toLowerCase(Locale.ROOT).charAt(0) : Character.toLowerCase(c));
        }
        return out.toString();
    }

    public List<String> words() {
        List<String> current = words;
        if (current == null) {
            current = repository.findAll().stream().map(ModerationWord::getWord).sorted().toList();
            words = current;
        }
        return current;
    }

    /** Forgets the cached list after the administrators changed it. */
    public void reload() {
        words = null;
    }
}
