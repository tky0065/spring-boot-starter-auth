package com.example.host;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Lecture des blocs de code de la documentation, repérés par un commentaire HTML {@code <!-- marqueur -->} placé
 * juste avant le bloc : les tests exécutent ainsi ce que la documentation montre, sans copie à maintenir.
 */
final class MarkdownBlocks {

    static final Path README = Path.of("README.md");
    static final Path MIGRATION = Path.of("docs", "migration-1.x-vers-2.0.md");

    private MarkdownBlocks() {
    }

    static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + file, e);
        }
    }

    /**
     * Contenu du premier bloc de code qui suit {@code <!-- marker -->}.
     */
    static String block(Path file, String marker) {
        String text = read(file);
        String tag = "<!-- " + marker + " -->";
        int at = text.indexOf(tag);
        if (at < 0) {
            throw new IllegalStateException(file + " has no marker " + tag);
        }
        if (text.indexOf(tag, at + tag.length()) >= 0) {
            throw new IllegalStateException(file + " has the marker " + tag + " more than once");
        }
        int fence = text.indexOf("```", at + tag.length());
        int start = text.indexOf('\n', fence) + 1;
        int end = text.indexOf("\n```", start);
        if (fence < 0 || end < 0) {
            throw new IllegalStateException(file + ": no code block after " + tag);
        }
        return text.substring(start, end + 1);
    }

    /**
     * Instructions SQL d'un script : commentaires {@code --} retirés, découpage sur {@code ;}.
     */
    static List<String> sqlStatements(String script) {
        String withoutComments = Arrays.stream(script.split("\n"))
                .map(line -> {
                    int comment = line.indexOf("--");
                    return comment >= 0 ? line.substring(0, comment) : line;
                })
                .reduce("", (a, b) -> a + b + "\n");
        return Arrays.stream(withoutComments.split(";"))
                .map(String::strip)
                .filter(statement -> !statement.isEmpty())
                .toList();
    }
}
