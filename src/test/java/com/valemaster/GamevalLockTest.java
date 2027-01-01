package com.valemaster;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.junit.Test;

/**
 * Notices when a game update changes an ID the plugin uses, or the in-game name behind it. The build alone only
 * notices a constant that is gone. After checking a change, accept it with {@code ./gradlew test -PupdateGamevalLock}.
 */
public class GamevalLockTest {
    private static final Path LOCK = Paths.get("src/test/resources/gameval.lock");
    private static final Pattern USE = Pattern.compile("\\b([A-Za-z0-9]*ID(?:\\.\\w+)*)\\.([A-Z][A-Z0-9_]*)\\b");
    private static final Pattern CLASS = Pattern.compile("^(\\t*)(?:public )?(?:static )?(?:final )?class (\\w+)");
    private static final Pattern CONSTANT = Pattern.compile("^(\\t*)public static final int (\\w+) = (.+);");

    @Test
    public void usedConstantsAreUnchanged() throws IOException {
        Map<String, String> current = current();
        // the code compiles, so a constant not found here means this test misread RuneLite's source
        assertFalse("not found: " + current, current.containsValue("missing"));
        List<String> lines = current.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.toList());
        if (Boolean.getBoolean("updateGamevalLock")) {
            Files.createDirectories(LOCK.getParent());
            Files.write(LOCK, lines, StandardCharsets.UTF_8);
        }

        Map<String, String> locked = new TreeMap<>();
        for (String line : Files.readAllLines(LOCK, StandardCharsets.UTF_8)) {
            String[] parts = line.split("=", 2);
            locked.put(parts[0], parts[1]);
        }
        TreeSet<String> keys = new TreeSet<>(locked.keySet());
        keys.addAll(current.keySet());
        String changes = keys.stream()
                .filter(key -> !String.valueOf(locked.get(key)).equals(String.valueOf(current.get(key))))
                .map(key -> "gameval: " + key + " was " + locked.get(key) + ", now " + current.get(key))
                .collect(Collectors.joining("\n"));
        assertTrue("Check these in game, then run ./gradlew test -PupdateGamevalLock\n" + changes, changes.isEmpty());
    }

    /** Every gameval constant the plugin's source names, as "value in-game name". */
    private static Map<String, String> current() throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(Paths.get("src/main/java"))) {
            files = walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        Map<String, Map<String, String>> declared = new HashMap<>();
        Map<String, String> used = new TreeMap<>();
        try (ZipFile jar = new ZipFile(System.getProperty("gamevalSources"))) {
            for (Path file : files) {
                Matcher use = USE.matcher(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
                while (use.find()) {
                    String top = use.group(1).split("\\.")[0];
                    if (jar.getEntry("net/runelite/api/gameval/" + top + ".java") == null) {
                        continue;
                    }
                    if (!declared.containsKey(top)) {
                        declared.put(top, declarations(jar, top));
                    }
                    String key = use.group(1) + "." + use.group(2);
                    used.put(key, declared.get(top).getOrDefault(key, "missing"));
                }
            }
        }
        return used;
    }

    /** RuneLite writes each constant's in-game name in the comment above it. */
    private static Map<String, String> declarations(ZipFile jar, String top) throws IOException {
        String source = new String(
                jar.getInputStream(jar.getEntry("net/runelite/api/gameval/" + top + ".java"))
                        .readAllBytes(),
                StandardCharsets.UTF_8);
        Map<String, String> constants = new HashMap<>();
        List<String> classes = new ArrayList<>();
        String comment = "";
        for (String line : source.split("\r?\n")) {
            Matcher type = CLASS.matcher(line);
            Matcher constant = CONSTANT.matcher(line);
            if (type.find()) {
                classes.subList(type.group(1).length(), classes.size()).clear();
                classes.add(type.group(2));
                comment = "";
            } else if (constant.find()) {
                String owner =
                        String.join(".", classes.subList(0, constant.group(1).length()));
                constants.put(owner + "." + constant.group(2), (constant.group(3) + " " + comment).trim());
                comment = "";
            } else if (line.trim().startsWith("* ")) {
                comment = line.trim().substring(2);
            }
        }
        // the biggest classes continue in a parent, as ObjectID does in ObjectID1
        Matcher parent = Pattern.compile("class " + top + " extends (\\w+)").matcher(source);
        if (parent.find()) {
            declarations(jar, parent.group(1))
                    .forEach((key, value) ->
                            constants.put(top + key.substring(parent.group(1).length()), value));
        }
        return constants;
    }
}
