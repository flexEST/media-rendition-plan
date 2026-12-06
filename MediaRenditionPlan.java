import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.io.*;

public class MediaRenditionPlan {
    record Asset(String id, int width, int height) {}
    record Request(String id, String asset, String mode, int width, int height, String format) {}
    record Shape(int width, int height) {}
    record Identity(String asset, String mode, int width, int height, String format) {}
    record Decision(String id, String asset, String status, String output, int width, int height, String detail) {}

    private static int integer(String value) {
        int n;
        try { n = Integer.parseInt(value); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("invalid dimension: " + value); }
        if (n < 1 || n > 100_000) throw new IllegalArgumentException("dimension must be 1..100000: " + value);
        return n;
    }
    private static String id(String s) {
        if (!s.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")) throw new IllegalArgumentException("invalid identifier: " + s);
        return s;
    }
    private static List<String[]> read(Path path, String header, int cols) throws IOException {
        List<String[]> rows = new ArrayList<>();
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            if (!header.equals(reader.readLine())) throw new IllegalArgumentException(path + ": unexpected header");
            String line;
            int number = 1;
            while ((line = reader.readLine()) != null) {
                number++;
                if (line.isBlank()) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length != cols) throw new IllegalArgumentException(path + ":" + number + ": expected " + cols + " columns");
                rows.add(parts);
            }
        }
        return rows;
    }
    static Shape fit(Asset a, Request r) {
        long w = a.width(), h = a.height();
        if (w <= r.width() && h <= r.height()) return new Shape(a.width(), a.height());
        if ((long) r.width() * h <= (long) r.height() * w)
            return new Shape(r.width(), (int) Math.max(1L, h * r.width() / w));
        return new Shape((int) Math.max(1L, w * r.height() / h), r.height());
    }
    private static List<Decision> plan(Path originals, Path specifications) throws IOException {
        Map<String, Asset> assets = new HashMap<>();
        for (String[] row : read(originals, "asset\twidth\theight", 3)) {
            Asset a = new Asset(id(row[0]), integer(row[1]), integer(row[2]));
            if (assets.putIfAbsent(a.id(), a) != null) throw new IllegalArgumentException("duplicate asset: " + a.id());
        }
        Map<String, Request> requests = new TreeMap<>();
        for (String[] row : read(specifications, "request\tasset\tmode\twidth\theight\tformat", 6)) {
            Request r = new Request(id(row[0]), id(row[1]), row[2], integer(row[3]), integer(row[4]), row[5]);
            if (!assets.containsKey(r.asset())) throw new IllegalArgumentException("unknown asset: " + r.asset());
            if (!Set.of("fit", "crop").contains(r.mode())) throw new IllegalArgumentException("invalid mode: " + r.mode());
            if (!Set.of("jpg", "png", "webp", "avif").contains(r.format())) throw new IllegalArgumentException("invalid format: " + r.format());
            if (requests.putIfAbsent(r.id(), r) != null) throw new IllegalArgumentException("duplicate request: " + r.id());
        }
        Map<Identity, String> seen = new HashMap<>();
        List<Decision> decisions = new ArrayList<>();
        for (Request r : requests.values()) {
            Asset a = assets.get(r.asset());
            boolean crop = r.mode().equals("crop");
            if (crop && (r.width() > a.width() || r.height() > a.height())) {
                decisions.add(new Decision(r.id(), a.id(), "SKIP", "-", 0, 0, "crop would require upscaling"));
                continue;
            }
            Shape out = crop ? new Shape(r.width(), r.height()) : fit(a, r);
            // A crop with exactly the original aspect ratio does not need cropping.
            boolean trim = crop && (long) out.width() * a.height() != (long) out.height() * a.width();
            String transform = trim ? "crop" : "scale";
            Identity key = new Identity(a.id(), transform, out.width(), out.height(), r.format());
            String output = a.id() + "/" + transform + "-" + out.width() + "x" + out.height() + "." + r.format();
            String prior = seen.putIfAbsent(key, r.id());
            String explanation = prior != null ? "same output as " + prior
                : trim ? "center crop and scale"
                : out.width() == a.width() && out.height() == a.height()
                  ? "keep source dimensions; encode requested format" : "resize proportionally";
            decisions.add(new Decision(r.id(), a.id(), prior == null ? "BUILD" : "REUSE",
                                       output, out.width(), out.height(), explanation));
        }
        return decisions;
    }
    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println("Usage: java MediaRenditionPlan.java ORIGINALS.tsv REQUESTS.tsv"); return;
        }
        if (args.length != 2) {
            System.err.println("Usage: java MediaRenditionPlan.java ORIGINALS.tsv REQUESTS.tsv"); System.exit(2);
        }
        try {
            var decisions = plan(Path.of(args[0]), Path.of(args[1]));
            System.out.println("request\tasset\tstatus\toutput\twidth\theight\tdetail");
            for (Decision d : decisions)
                System.out.printf("%s\t%s\t%s\t%s\t%d\t%d\t%s%n", d.id(), d.asset(), d.status(),
                    d.output(), d.width(), d.height(), d.detail());
            if (decisions.stream().anyMatch(d -> d.status().equals("SKIP"))) System.exit(1);
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage()); System.exit(2);
        }
    }
}
