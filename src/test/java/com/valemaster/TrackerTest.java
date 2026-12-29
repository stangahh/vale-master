package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TrackerTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void appendsThenRollsOverKeepingOneOldFile() throws IOException {
        // RuneLite hands out the plugin's folder without creating it
        Path root = folder.getRoot().toPath().resolve("vale-master");
        Filepath directory = Filepath.Unchecked.getRooted(root);
        Path current = root.resolve("debug.log");
        Path old = root.resolve("debug.old.log");

        Tracker.append(directory, List.of("one"), 100);
        Tracker.append(directory, List.of("two"), 100);
        assertEquals(List.of("one", "two"), Files.readAllLines(current));
        assertFalse(Files.exists(old));

        Tracker.append(directory, List.of("three"), 1);
        assertEquals(List.of("three"), Files.readAllLines(current));
        assertEquals(List.of("one", "two"), Files.readAllLines(old));

        Tracker.append(directory, List.of("four"), 1);
        assertEquals(List.of("three"), Files.readAllLines(old));
    }
}
