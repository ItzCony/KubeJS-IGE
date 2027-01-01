package kubejsige;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

/** Reads the scripts of the player and finds what they do with tags, as they can undo what the editor does. */
final class Scripts {
    private static final String STARTUP = "startup_scripts/";
    /** What a script needs to be loaded, as KubeJS reads it. */
    private static final Pattern PROPERTY = Pattern.compile("^\\s*//\\s*(ignored?|requires|packmode)\\s*[:=]?\\s*(\\w+)\\s*$", Pattern.MULTILINE);
    /** Comments, texts in the three kinds of quotes, a regular expression, a word or any other sign. */
    private static final Pattern TOKEN = Pattern.compile("//[^\\n]*|/\\*.*?\\*/"
            + "|'([^'\\\\\\n]*+(?:\\\\.[^'\\\\\\n]*+)*+)'|\"([^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+)\"|`([^`\\\\]*+(?:\\\\.[^`\\\\]*+)*+)`"
            + "|(/(?:[^/\\\\\\n\\[]|\\\\.|\\[(?:[^]\\\\\\n]|\\\\.)*+])++/[a-z]*)|([\\w$]+)|\\S", Pattern.DOTALL);

    private enum Kind { TEXT, PATTERN, NAME, SIGN }

    private record Token(Kind kind, String text, int at) {
        boolean is(String text) {
            return (this.kind == Kind.NAME || this.kind == Kind.SIGN) && this.text.equals(text);
        }
    }

    /**
     * A call that changes tags.
     * @param kinds of what the tags are, item or block; empty when the script does not say
     * @param tag   the part that names the tag, null for every tag
     * @param of    the part that names what is added or removed, null for everything
     * @param all   the texts of the whole script, for what comes from elsewhere in it
     * @param home  the namespace of a name without one
     */
    record Call(Net.Place place, Set<String> kinds, boolean adds, @Nullable List<Token> tag, @Nullable List<Token> of, List<Token> all, String home) {}

    /** The names of all scripts and what is in them. */
    static Map<String, String> read() throws IOException {
        Map<String, String> scripts = new TreeMap<>();
        for (String folder : List.of("server_scripts/", STARTUP, "client_scripts/")) {
            read(FMLPaths.GAMEDIR.get().resolve("kubejs").resolve(folder), folder, scripts);
        }
        if (FMLEnvironment.dist.isDedicatedServer()) {
            read(FMLPaths.GAMEDIR.get().resolve("local/kubejs/local_server_scripts"), "local_server_scripts/", scripts);
        }
        return scripts;
    }

    private static void read(Path folder, String name, Map<String, String> scripts) throws IOException {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder, 10, FileVisitOption.FOLLOW_LINKS)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String path = folder.relativize(file).toString().replace('\\', '/');
                if (path.endsWith(".js") || path.endsWith(".ts") && !path.endsWith(".d.ts")) {
                    try {
                        scripts.put(name + path, Files.readString(file).replace("\r\n", "\n"));
                    } catch (IOException e) { // KubeJS cannot read it either
                        KubeJsIge.LOGGER.warn("Script {} cannot be read: {}", file, e.toString());
                    }
                }
            }
        }
    }

    /** What all scripts but the one of the editor do with tags. */
    static List<Call> calls(Map<String, String> scripts, String packMode) {
        List<Call> calls = new ArrayList<>();
        scripts.forEach((file, text) -> {
            if (!file.startsWith("client_scripts/") && !file.equals("server_scripts/" + Script.FILE.getFileName()) && isLoaded(text, packMode)) {
                calls(file, text, calls);
            }
        });
        return calls;
    }

    /** The mode of the pack, which some scripts are only for. */
    static String packMode() {
        try {
            return GsonHelper.getAsString(GsonHelper.parse(Files.readString(FMLPaths.GAMEDIR.get().resolve("kubejs/config/common.json"))), "packmode", "");
        } catch (IOException | RuntimeException e) {
            return ""; // as KubeJS has it without the file
        }
    }

    private static boolean isLoaded(String text, String packMode) {
        for (Matcher m = PROPERTY.matcher(text); m.find();) {
            if (switch (m.group(1)) {
                case "requires" -> !m.group(2).equals("client") && !ModList.get().isLoaded(m.group(2));
                case "packmode" -> !m.group(2).equals(packMode);
                default -> m.group(2).equals("true");
            }) {
                return false;
            }
        }
        return true;
    }

    private static void calls(String file, String text, List<Call> calls) {
        List<Token> tokens = tokens(text);
        List<Token> all = tokens.stream().filter(t -> t.kind() == Kind.TEXT || t.kind() == Kind.PATTERN).toList();
        boolean startup = file.startsWith(STARTUP);
        int end = startup ? tokens.size() : 0; // where the tag event that is being read ends
        Set<String> kinds = Set.of();
        int line = 1;
        int counted = 0;
        for (int i = 2; i + 1 < tokens.size(); i++) {
            Token name = tokens.get(i);
            if (name.kind() != Kind.NAME || !tokens.get(i - 1).is(".") || !tokens.get(i + 1).is("(")) {
                continue;
            }
            int close = close(tokens, i + 1);
            if (!startup && name.is("tags") && tokens.get(i - 2).is("ServerEvents")) {
                end = close;
                kinds = new HashSet<>();
                for (int j = i + 2; j < close && tokens.get(j).kind() != Kind.NAME; j++) {
                    if (tokens.get(j).kind() == Kind.TEXT) {
                        kinds.add(tokens.get(j).text().replaceFirst("^minecraft:", ""));
                    }
                }
                continue;
            }
            if (i >= end) {
                continue;
            }
            List<Token> given = tokens.subList(i + 2, close);
            int comma = comma(given);
            List<Token> first = given.subList(0, comma);
            List<Token> rest = given.subList(Math.min(comma + 1, given.size()), given.size());
            int start = start(tokens, i);
            List<Token> before = start == i ? List.of() : tokens.subList(start + 2, close(tokens, start + 1));
            for (; counted < name.at(); counted++) {
                line += text.charAt(counted) == '\n' ? 1 : 0;
            }
            Net.Place place = new Net.Place(file, line, line(text, name.at()));
            if (startup) {
                Set<String> of = switch (name.text()) {
                    case "tag", "tagBoth" -> Set.of();
                    case "tagBlock" -> Set.of("block");
                    case "tagItem" -> Set.of("item");
                    default -> null;
                };
                if (of != null) {
                    calls.add(new Call(place, of, true, given, before, all, "kubejs"));
                }
                continue;
            }
            if (start != i) { // event.get('tag').add('item')
                first = before.subList(0, comma(before));
                rest = given;
            } else if (comma == given.size()) { // tag.add('item'), and what the tag is was said elsewhere
                first = List.of();
                rest = given;
            }
            switch (name.text()) {
                case "add", "remove" -> calls.add(new Call(place, kinds, name.is("add"), first, rest, all, "minecraft"));
                case "removeAll" -> calls.add(new Call(place, kinds, false, start == i ? given : first, null, all, "minecraft"));
                case "removeAllTagsFrom" -> calls.add(new Call(place, kinds, false, null, given, all, "minecraft"));
                default -> {}
            }
        }
    }

    private static List<Token> tokens(String text) {
        List<Token> tokens = new ArrayList<>();
        Matcher m = TOKEN.matcher(text);
        for (int from = 0; m.find(from);) {
            from = m.end();
            Token last = tokens.isEmpty() ? null : tokens.getLast();
            String quoted = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
            if (quoted != null) {
                tokens.add(new Token(Kind.TEXT, quoted, m.start()));
            } else if (m.group(4) != null && last != null && (last.kind() != Kind.SIGN || last.is(")") || last.is("]"))) { // it divides
                tokens.add(new Token(Kind.SIGN, "/", m.start()));
                from = m.start() + 1;
            } else if (m.group(4) != null) {
                tokens.add(new Token(Kind.PATTERN, m.group(4), m.start()));
            } else if (m.group(5) != null) {
                tokens.add(new Token(Kind.NAME, m.group(5), m.start()));
            } else if (!m.group().startsWith("//") && !m.group().startsWith("/*")) {
                tokens.add(new Token(Kind.SIGN, m.group(), m.start()));
            }
        }
        return tokens;
    }

    /** 1 for a bracket that opens, -1 for one that closes. */
    private static int depth(Token token) {
        return token.kind() != Kind.SIGN ? 0 : "([{".contains(token.text()) ? 1 : ")]}".contains(token.text()) ? -1 : 0;
    }

    /** Where the bracket at the index is closed. */
    private static int close(List<Token> tokens, int index) {
        int depth = 0;
        for (int i = index; i < tokens.size(); i++) {
            depth += depth(tokens.get(i));
            if (depth == 0) {
                return i;
            }
        }
        return tokens.size();
    }

    /** Where the first argument ends. */
    private static int comma(List<Token> tokens) {
        int depth = 0;
        for (int i = 0; i < tokens.size(); i++) {
            depth += depth(tokens.get(i));
            if (depth == 0 && tokens.get(i).is(",")) {
                return i;
            }
        }
        return tokens.size();
    }

    /** The first call of a chain: that of get in {@code event.get('a').add('b')} for the index of add. */
    private static int start(List<Token> tokens, int index) {
        while (index >= 2 && tokens.get(index - 1).is(".") && tokens.get(index - 2).is(")")) {
            int depth = 0;
            int i = index - 2;
            while (i > 0 && (depth += depth(tokens.get(i))) != 0) {
                i--;
            }
            if (i < 1 || tokens.get(i - 1).kind() != Kind.NAME) {
                return index;
            }
            index = i - 1;
        }
        return index;
    }

    private static String line(String text, int at) {
        int end = text.indexOf('\n', at);
        String line = text.substring(text.lastIndexOf('\n', at) + 1, end < 0 ? text.length() : end).trim();
        return line.length() > 160 ? line.substring(0, 160) + "…" : line;
    }

    /**
     * Where scripts add the thing to the tag, or take it out of it.
     * @param has whether the thing is in some other tag
     */
    static List<Net.Place> find(List<Call> calls, String kind, ResourceLocation id, ResourceLocation tag, boolean adds, Predicate<ResourceLocation> has) {
        return calls.stream().filter(c -> c.adds() == adds && (c.kinds().isEmpty() || c.kinds().contains(kind))
                && says(c.tag(), c.all(), t -> names(t, tag, "minecraft", other -> false))
                && says(c.of(), c.all(), t -> names(t, id, c.home(), has))).map(Call::place).distinct().limit(20).toList();
    }

    /** Whether the part of the call says it, or, when there is only a variable, something else in the script. */
    private static boolean says(@Nullable List<Token> part, List<Token> all, Predicate<Token> is) {
        if (part == null) {
            return true;
        }
        List<Token> said = part.stream().filter(t -> t.kind() == Kind.TEXT || t.kind() == Kind.PATTERN).toList();
        return (said.isEmpty() ? all : said).stream().anyMatch(is);
    }

    /** Whether KubeJS would take the text for the thing: its name, a regular expression, the mod after @ or a tag after #. */
    private static boolean names(Token token, ResourceLocation id, String home, Predicate<ResourceLocation> has) {
        String text = token.text();
        int slash = text.lastIndexOf('/');
        if (slash > 0 && text.startsWith("/")) {
            try {
                return Pattern.compile(text.substring(1, slash), text.indexOf('i', slash) > 0 ? Pattern.CASE_INSENSITIVE : 0).matcher(id.toString()).find();
            } catch (PatternSyntaxException e) { // Java knows less than JavaScript
                return false;
            }
        }
        if (text.startsWith("@")) {
            return id.getNamespace().equals(text.substring(1));
        }
        if (text.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(text.substring(1));
            return tag != null && has.test(tag);
        }
        String full = text.indexOf(':') < 0 ? home + ":" + text : text;
        if (text.contains("${")) { // `minecraft:${metal}_ingot`
            String[] parts = full.split("\\$\\{[^}]*}", -1);
            return Stream.of(parts).anyMatch(p -> !p.isEmpty() && !p.endsWith(":"))
                    && id.toString().matches(Stream.of(parts).map(Pattern::quote).collect(Collectors.joining(".*")));
        }
        return full.equals(id.toString());
    }

    private Scripts() {}
}
