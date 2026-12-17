import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** QR history file e save kore, jate app bondho korleo thake. */
public class HistoryStore {

    public static class Entry {
        final String time, type, text;

        Entry(String time, String type, String text) {
            this.time = time;
            this.type = type;
            this.text = text;
        }

        @Override
        public String toString() {
            String s = text.replaceAll("\\s+", " ");
            if (s.length() > 28) s = s.substring(0, 28) + "...";
            return time + "  [" + type + "]  " + s;
        }
    }

    private final Path file = Paths.get(System.getProperty("user.home"), ".qrcoder_history.tsv");

    public List<Entry> load() {
        List<Entry> list = new ArrayList<>();
        if (!Files.exists(file)) return list;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] p = line.split("\t");
                if (p.length != 3) continue;
                try {
                    String text = new String(Base64.getDecoder().decode(p[2]), StandardCharsets.UTF_8);
                    list.add(new Entry(p[0], p[1], text));
                } catch (IllegalArgumentException ignored) {
                    // noshto line skip
                }
            }
        } catch (IOException e) {
            System.err.println("History load hoyni: " + e.getMessage());
        }
        return list;
    }

    public static Entry newEntry(String type, String text) {
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yy HH:mm"));
        return new Entry(time, type, text);
    }

    public void save(List<Entry> entries) throws IOException {
        List<String> lines = new ArrayList<>();
        for (Entry e : entries) {
            String encoded = Base64.getEncoder().encodeToString(e.text.getBytes(StandardCharsets.UTF_8));
            lines.add(e.time + "\t" + e.type + "\t" + encoded);
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
    }
}
