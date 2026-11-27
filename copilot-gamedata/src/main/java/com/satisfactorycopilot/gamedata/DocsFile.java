package com.satisfactorycopilot.gamedata;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Un fichier CommunityResources/Docs/*.json décodé : les classes du jeu groupées par
 * "native class" (FGRecipe, FGItemDescriptor...).
 */
final class DocsFile {

    // Défaut de Jackson 3, gardé explicite : du contenu après le tableau racine est une erreur de format.
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /** Source pour les messages d'erreur : chemin du fichier, ou {@code <memory>}. */
    static final String IN_MEMORY = "<memory>";

    private final Map<String, List<JsonNode>> classesByNativeClass;
    private final String source;

    private DocsFile(Map<String, List<JsonNode>> classesByNativeClass, String source) {
        this.classesByNativeClass = classesByNativeClass;
        this.source = source;
    }

    static DocsFile read(Path path) {
        byte[] content;
        try {
            content = Files.readAllBytes(path);
        } catch (IOException e) {
            throw new GameDataFormatException("Cannot read " + path, e);
        }
        try {
            return parse(content, path.toString());
        } catch (GameDataFormatException e) {
            // Distingue le fichier de structure (en-US.json) du fichier localisé (B-27).
            throw new GameDataFormatException(path + ": " + e.getMessage(), e);
        }
    }

    static DocsFile parse(byte[] content) {
        return parse(content, IN_MEMORY);
    }

    private static DocsFile parse(byte[] content, String source) {
        JsonNode root;
        try {
            root = MAPPER.readTree(decode(content));
        } catch (JacksonException e) {
            throw new GameDataFormatException("Invalid JSON", e);
        }
        if (!root.isArray()) {
            throw new GameDataFormatException("Expected a JSON array at root");
        }
        Map<String, List<JsonNode>> byNativeClass = new LinkedHashMap<>();
        int position = 0;
        for (JsonNode group : root) {
            JsonNode rawNativeClass = group.get("NativeClass");
            if (rawNativeClass == null || !rawNativeClass.isString()) {
                throw new GameDataFormatException("Group #" + position + " has no \"NativeClass\" string");
            }
            String nativeClass = shortNativeClass(rawNativeClass.stringValue());
            JsonNode groupClasses = group.path("Classes");
            if (!groupClasses.isArray()) {
                throw new GameDataFormatException("Group " + nativeClass + " has no \"Classes\" array");
            }
            List<JsonNode> classes = byNativeClass.computeIfAbsent(nativeClass, k -> new ArrayList<>());
            for (JsonNode gameClass : groupClasses) {
                if (!gameClass.isObject()) {
                    throw new GameDataFormatException("Group " + nativeClass + " contains a " + gameClass.getNodeType()
                            + " instead of a class object");
                }
                classes.add(gameClass);
            }
            position++;
        }
        return new DocsFile(byNativeClass, source);
    }

    /** Classes d'une native class donnée, ex. {@code "FGRecipe"}. */
    List<JsonNode> classes(String nativeClass) {
        return classesByNativeClass.getOrDefault(nativeClass, List.of());
    }

    /** Native classes présentes, dans l'ordre du fichier. */
    Set<String> nativeClasses() {
        return classesByNativeClass.keySet();
    }

    /** Chemin du fichier lu, ou {@link #IN_MEMORY} (E-03). */
    String source() {
        return source;
    }

    Stream<JsonNode> allClasses() {
        return classesByNativeClass.values().stream().flatMap(List::stream);
    }

    /** Le jeu écrit ces fichiers en UTF-16 LE avec BOM ; on accepte aussi l'UTF-8 (fichiers retouchés). */
    static String decode(byte[] bytes) {
        Charset charset = StandardCharsets.UTF_8;
        int offset = 0;
        if (bytes.length >= 2 && ((bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xFE)
                || (bytes[0] == (byte) 0xFE && bytes[1] == (byte) 0xFF))) {
            charset = StandardCharsets.UTF_16; // gère le BOM et l'endianness
        } else if (bytes.length >= 3 && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF) {
            offset = 3;
        }
        return new String(bytes, offset, bytes.length - offset, charset);
    }

    /** {@code /Script/CoreUObject.Class'/Script/FactoryGame.FGRecipe'} donne {@code FGRecipe}. */
    static String shortNativeClass(String nativeClass) {
        String trimmed = nativeClass.endsWith("'") ? nativeClass.substring(0, nativeClass.length() - 1) : nativeClass;
        return trimmed.substring(trimmed.lastIndexOf('.') + 1);
    }
}
