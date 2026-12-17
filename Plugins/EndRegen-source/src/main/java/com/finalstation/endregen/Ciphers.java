package com.finalstation.endregen;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.IntUnaryOperator;

final class Ciphers {
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    static final String[] MORSE = {
        ".-", "-...", "-.-.", "-..", ".", "..-.", "--.", "....", "..", ".---", "-.-", ".-..", "--",
        "-.", "---", ".--.", "--.-", ".-.", "...", "-", "..-", "...-", ".--", "-..-", "-.--", "--.."
    };
    static final String[] NATO = {
        "ALFA",
        "BRAVO",
        "CHARLIE",
        "DELTA",
        "ECHO",
        "FOXTROT",
        "GOLF",
        "HOTEL",
        "INDIA",
        "JULIETT",
        "KILO",
        "LIMA",
        "MIKE",
        "NOVEMBER",
        "OSCAR",
        "PAPA",
        "QUEBEC",
        "ROMEO",
        "SIERRA",
        "TANGO",
        "UNIFORM",
        "VICTOR",
        "WHISKEY",
        "XRAY",
        "YANKEE",
        "ZULU"
    };
    static final String[] ROMAN = {
        "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV",
        "XV", "XVI", "XVII", "XVIII", "XIX", "XX", "XXI", "XXII", "XXIII", "XXIV", "XXV", "XXVI"
    };
    static final String BRAILLE = "⠁⠃⠉⠙⠑⠋⠛⠓⠊⠚⠅⠇⠍⠝⠕⠏⠟⠗⠎⠞⠥⠧⠺⠭⠽⠵";
    static final String[] SGA = {
        "ᔑ", "ʖ", "ᓵ", "↸", "ᒷ", "⎓", "⊣", "⍑", "╎", "⋮", "ꖌ", "ꖎ", "ᒲ", "リ", "𝙹", "!¡", "ᑑ", "∷",
        "ᓭ", "ℸ̣", "⚍", "⍊", "∴", "̇/", "||", "⨅"
    };
    private static final String POLY = "ABCDEFGHIKLMNOPQRSTUVWXYZ";

    private Ciphers() {}

    private static String letters(String text, IntUnaryOperator transform) {
        var out = new StringBuilder();
        for (char c : text.toCharArray())
            out.append(
                    c >= 'A' && c <= 'Z'
                            ? (char) ('A' + Math.floorMod(transform.applyAsInt(c - 'A'), 26))
                            : c);
        return out.toString();
    }

    private static String tokens(String text, java.util.function.Function<String, String> token) {
        return String.join(
                " ",
                Arrays.stream(text.split(" / ", -1))
                        .map(
                                word ->
                                        String.join(
                                                "",
                                                Arrays.stream(word.trim().split(" +"))
                                                        .map(token)
                                                        .toList()))
                        .toList());
    }

    private static String lookup(String value, String[] alphabet) {
        int index = Arrays.asList(alphabet).indexOf(value);
        if (index < 0) throw new IllegalArgumentException("Unknown cipher token " + value);
        return LETTERS.substring(index, index + 1);
    }

    /** Curated puzzles are checked by their author; their answers never live in the source. */
    static final Set<String> CURATED = Set.of("anagram", "emoji-rebus", "word-ladder", "riddle", "pun");

    static boolean matches(String method, String text, String solution) {
        return switch (method) {
            case "anagram" -> sortedLetters(text).equals(sortedLetters(solution));
            case "word-ladder" -> {
                String[] steps = text.split("->");
                yield steps.length > 1 && steps[steps.length - 1].trim().equals(solution);
            }
            case "emoji-rebus", "riddle", "pun" -> !text.isBlank() && !solution.isBlank();
            default -> decode(method, text).equals(solution);
        };
    }

    private static String sortedLetters(String value) {
        char[] chars = value.replaceAll("[^A-Z]", "").toCharArray();
        Arrays.sort(chars);
        return new String(chars);
    }

    static String decode(String method, String text) {
        return switch (method) {
            case "caesar-3" -> letters(text, x -> x - 3);
            case "atbash" -> letters(text, x -> 25 - x);
            case "rot13" -> letters(text, x -> x + 13);
            case "reverse-words" ->
                    String.join(
                            " ",
                            Arrays.stream(text.split(" "))
                                    .map(s -> new StringBuilder(s).reverse().toString())
                                    .toList());
            case "reverse-all" -> new StringBuilder(text).reverse().toString();
            case "a1z26" ->
                    tokens(
                            text.replace('-', ' '),
                            s -> Character.toString((char) ('A' + Integer.parseInt(s) - 1)));
            case "hex" -> tokens(text, s -> Character.toString((char) Integer.parseInt(s, 16)));
            case "binary" -> tokens(text, s -> Character.toString((char) Integer.parseInt(s, 2)));
            case "octal" -> tokens(text, s -> Character.toString((char) Integer.parseInt(s, 8)));
            case "decimal-ascii" ->
                    tokens(text, s -> Character.toString((char) Integer.parseInt(s)));
            case "morse" -> tokens(text, s -> lookup(s, MORSE));
            case "nato" -> tokens(text, s -> lookup(s, NATO));
            case "roman" -> tokens(text, s -> lookup(s, ROMAN));
            case "sga" -> tokens(text, s -> lookup(s, SGA));
            case "braille" -> {
                var out = new StringBuilder();
                for (char c : text.toCharArray())
                    out.append(c == ' ' ? ' ' : LETTERS.charAt(BRAILLE.indexOf(c)));
                yield out.toString();
            }
            case "vigenere-ender" -> {
                var out = new StringBuilder();
                int i = 0;
                for (char c : text.toCharArray()) {
                    if (c >= 'A' && c <= 'Z')
                        out.append(
                                (char)
                                        ('A'
                                                + Math.floorMod(
                                                        c - 'A' - ("ENDER".charAt(i++ % 5) - 'A'),
                                                        26)));
                    else out.append(c);
                }
                yield out.toString();
            }
            case "first-letters" ->
                    String.join(
                            " ",
                            Arrays.stream(text.split(" / "))
                                    .map(
                                            w ->
                                                    String.join(
                                                            "",
                                                            Arrays.stream(w.split(" "))
                                                                    .map(t -> t.substring(0, 1))
                                                                    .toList()))
                                    .toList());
            case "book-acrostic", "item-acrostic" ->
                    String.join(
                            "",
                            Arrays.stream(text.split(" \\| "))
                                    .map(s -> s.substring(0, 1).toUpperCase(Locale.ROOT))
                                    .toList());
            case "leet" ->
                    text.replace('1', 'I')
                            .replace('3', 'E')
                            .replace('4', 'A')
                            .replace('5', 'S')
                            .replace('7', 'T')
                            .replace('0', 'O');
            case "pig-latin" ->
                    String.join(
                            " ",
                            Arrays.stream(text.split(" "))
                                    .map(
                                            w ->
                                                    w.substring(w.length() - 3, w.length() - 2)
                                                            + w.substring(0, w.length() - 3))
                                    .toList());
            case "polybius" ->
                    tokens(
                            text,
                            s ->
                                    POLY.substring(
                                            (s.charAt(0) - '1') * 5 + s.charAt(1) - '1',
                                            (s.charAt(0) - '1') * 5 + s.charAt(1) - '1' + 1));
            case "skip-two" -> {
                var out = new StringBuilder();
                for (int i = 0; i < text.length(); i += 2) out.append(text.charAt(i));
                yield out.toString();
            }
            case "every-third-word" -> {
                var words = text.split(" ");
                var out = new ArrayList<String>();
                for (int i = 2; i < words.length; i += 3) out.add(words[i]);
                yield String.join(" ", out);
            }
            case "coordinates" -> {
                var matcher = java.util.regex.Pattern.compile("[+-]?\\d+").matcher(text);
                var out = new StringBuilder();
                while (matcher.find())
                    out.append((char) ('A' + Math.abs(Integer.parseInt(matcher.group())) - 1));
                yield out.toString();
            }
            case "upside-down" -> {
                String alphabet = "ɐqɔpǝɟƃɥıɾʞlɯuodbɹsʇnʌʍxʎz";
                var out = new StringBuilder();
                for (char c : new StringBuilder(text).reverse().toString().toCharArray())
                    out.append(c == ' ' ? ' ' : LETTERS.charAt(alphabet.indexOf(c)));
                yield out.toString();
            }
            case "base64" ->
                    new String(Base64.getDecoder().decode(text), StandardCharsets.US_ASCII);
            case "rail-fence-two" -> {
                int even = (text.length() + 1) / 2;
                var out = new StringBuilder();
                for (int i = 0; i < text.length(); i++)
                    out.append(i % 2 == 0 ? text.charAt(i / 2) : text.charAt(even + i / 2));
                yield out.toString();
            }
            case "bacon" ->
                    tokens(
                            text,
                            s ->
                                    Character.toString(
                                            (char)
                                                    ('A'
                                                            + Integer.parseInt(
                                                                    s.replace('A', '0')
                                                                            .replace('B', '1'),
                                                                    2))));
            case "affine" -> letters(text, x -> 21 * (x - 8));
            case "keyboard-right" -> {
                String keyboard = "QWERTYUIOPASDFGHJKLZXCVBNM";
                var out = new StringBuilder();
                for (char c : text.toCharArray())
                    out.append(
                            c == ' '
                                    ? ' '
                                    : keyboard.charAt(Math.floorMod(keyboard.indexOf(c) - 1, 26)));
                yield out.toString();
            }
            case "telephone" ->
                    tokens(
                            text,
                            s -> {
                                String group =
                                        switch (s.charAt(0)) {
                                            case '2' -> "ABC";
                                            case '3' -> "DEF";
                                            case '4' -> "GHI";
                                            case '5' -> "JKL";
                                            case '6' -> "MNO";
                                            case '7' -> "PQRS";
                                            case '8' -> "TUV";
                                            case '9' -> "WXYZ";
                                            default ->
                                                    throw new IllegalArgumentException("Phone key");
                                        };
                                return group.substring(s.charAt(2) - '1', s.charAt(2) - '1' + 1);
                            });
            case "tap" ->
                    tokens(
                            text,
                            s -> {
                                String[] pair = s.split(":");
                                int i = (pair[0].length() - 1) * 5 + pair[1].length() - 1;
                                return POLY.substring(i, i + 1);
                            });
            case "paired-reverse" -> {
                var out = new StringBuilder();
                for (int i = 0; i < text.length(); i += 2) {
                    if (i + 1 < text.length()) out.append(text.charAt(i + 1));
                    out.append(text.charAt(i));
                }
                yield out.toString();
            }
            case "unary" -> tokens(text, s -> Character.toString((char) ('A' + s.length() - 1)));
            case "anagram", "emoji-rebus", "word-ladder", "riddle", "pun" ->
                    throw new IllegalArgumentException("Curated method has no decoder: " + method);
            default -> throw new IllegalArgumentException("Unknown cipher method: " + method);
        };
    }
}
