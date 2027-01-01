package kubejsige;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

/** The KubeJS script this mod writes. It is also where the changes are read from, so there is no second copy of them. */
public final class Script {
    public static final Path FILE = FMLPaths.GAMEDIR.get().resolve("kubejs/server_scripts/kubejs_ige.js");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** The priority runs it after other scripts, whose recipes can be changed too. */
    private static final String HEAD = """
            // priority: -100
            // Written by KubeJS IGE, which also reads it. Put scripts of your own into other files.
            ServerEvents.recipes(event => {
            """;
    /** KubeJS removes only what came from datapacks. The name of a recipe without one is made of the whole recipe, so that is written first. */
    private static final String OTHERS = """
              // Also recipes that other scripts added can be removed
              event.addedRecipes.forEach(r => event.originalRecipes.put(r.serializeChanges().getOrCreateId(), r))
            """;
    /** KubeJS sends this to all players, and then JEI, REI or EMI leaves the items out. */
    private static final String HIDE = "\nRecipeViewerEvents.removeEntries('item', event => {\n";
    private static final Pattern HIDDEN = Pattern.compile("^  event\\.remove\\('([^']+)'\\)$", Pattern.MULTILINE);
    private static final String ADD_TAGS = "\nServerEvents.tags('%s', event => {\n";
    /** What the tags are of, or the tag and what is added to it. */
    private static final Pattern ADDED_TAG = Pattern.compile("^ServerEvents\\.tags\\('(item|block)'|^  event\\.add\\('([^']+)', '([^']+)'\\)$", Pattern.MULTILINE);
    /** The remove of the event above leaves in an item that is in the tag through another tag, and would also undo this. */
    private static final String REMOVE_TAGS = "\n// Takes %ss out of tags, also those that are there through another tag\nServerEvents.generateData('last', event => {\n";
    private static final Pattern REMOVED_TAG = Pattern.compile("^  event\\.json\\('([^':]+):tags/(item|block)/([^']+)', \\{ values: \\[], remove: \\['(.+)'] }\\)$", Pattern.MULTILINE);
    private static final String MODELS = "\n// Data models of Hostile Neural Networks\nServerEvents.generateData('last', event => {\n";
    private static final String DROPS = "\n// What mobs drop\nServerEvents.generateData('last', event => {\n";
    private static final String MODEL_OFF = "{ 'neoforge:conditions': [{ type: 'neoforge:false' }] }";
    /** The note behind a model or a loot table tells that there is none without the script. */
    private static final String MODEL_NEW = " // new";
    private static final Pattern MODEL = Pattern.compile("^  event\\.json\\('([^':]+:(?:data_models|loot_table)/[^']+)', (?:\\{ '[^\n]*|(\\{$.*?^  }))\\)( // new)?$", Pattern.MULTILINE | Pattern.DOTALL);
    private static final Pattern STATEMENT = Pattern.compile(
            "^  event\\.(?:remove\\(\\{ id: '([^']+)' }\\)|custom\\((\\{.*?^  })\\)\\.id\\('([^']+)'\\))$", Pattern.MULTILINE | Pattern.DOTALL);

    /**
     * @param replaces the recipe exists without the script and is taken away by it
     * @param json     the recipe to add, null when it is only taken away
     */
    public record Change(boolean replaces, @Nullable JsonObject json) {}

    /**
     * @param hidden the items that JEI does not list
     * @param tags   of items, true for a tag that was added and false for one that was taken away
     */
    record Content(Map<ResourceLocation, Change> changes, Set<ResourceLocation> hidden, Map<ResourceLocation, Map<ResourceLocation, Boolean>> tags,
                   Map<ResourceLocation, Map<ResourceLocation, Boolean>> blockTags) {
        Content() {
            this(new LinkedHashMap<>(), new LinkedHashSet<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        }

        Map<ResourceLocation, Map<ResourceLocation, Boolean>> tags(boolean ofBlocks) {
            return ofBlocks ? this.blockTags : this.tags;
        }

        Map<ResourceLocation, Boolean> tagsOf(boolean block, ResourceLocation id) {
            return this.tags(block).computeIfAbsent(id, i -> new LinkedHashMap<>());
        }
    }

    /** Whether it is a file of a datapack that is written whole, and not a recipe. */
    public static boolean isFile(ResourceLocation id) {
        return Models.is(id) || Drops.is(id);
    }

    static String text(Content content) {
        StringBuilder out = new StringBuilder(HEAD);
        StringBuilder models = new StringBuilder();
        StringBuilder drops = new StringBuilder();
        if (content.changes().entrySet().stream().anyMatch(e -> e.getValue().replaces() && !isFile(e.getKey()))) {
            out.append(OTHERS);
        }
        content.changes().forEach((id, change) -> {
            if (isFile(id)) {
                (Drops.is(id) ? drops : models).append("  event.json('").append(id).append("', ").append(change.json() == null ? MODEL_OFF : json(change)).append(")")
                        .append(change.replaces() ? "" : MODEL_NEW).append("\n");
                return;
            }
            if (change.replaces()) {
                out.append("  event.remove({ id: '").append(id).append("' })\n");
            }
            if (change.json() != null) {
                out.append("  event.custom(").append(json(change)).append(").id('").append(id).append("')\n");
            }
        });
        out.append("})\n");
        if (!content.hidden().isEmpty()) {
            out.append(HIDE);
            content.hidden().forEach(item -> out.append("  event.remove('").append(item).append("')\n"));
            out.append("})\n");
        }
        if (!models.isEmpty()) {
            out.append(MODELS).append(models).append("})\n");
        }
        if (!drops.isEmpty()) {
            out.append(DROPS).append(drops).append("})\n");
        }
        tags(out, "item", content.tags());
        tags(out, "block", content.blockTags());
        return out.toString();
    }

    private static String json(Change change) {
        return GSON.toJson(change.json()).replace("\n", "\n  ");
    }

    private static void tags(StringBuilder out, String kind, Map<ResourceLocation, Map<ResourceLocation, Boolean>> all) {
        // sorted, so that what was read is written the same again
        StringBuilder added = new StringBuilder();
        Map<ResourceLocation, List<String>> removed = new TreeMap<>();
        new TreeMap<>(all).forEach((id, tags) -> new TreeMap<>(tags).forEach((tag, add) -> {
            if (add) {
                added.append("  event.add('").append(tag).append("', '").append(id).append("')\n");
            } else {
                removed.computeIfAbsent(tag, t -> new ArrayList<>()).add("'" + id + "'");
            }
        }));
        if (!added.isEmpty()) {
            out.append(ADD_TAGS.formatted(kind)).append(added).append("})\n");
        }
        if (!removed.isEmpty()) {
            out.append(REMOVE_TAGS.formatted(kind));
            removed.forEach((tag, ids) -> out.append("  event.json('").append(tag.withPrefix("tags/" + kind + "/")).append("', { values: [], remove: [")
                    .append(String.join(", ", ids)).append("] })\n"));
            out.append("})\n");
        }
    }

    static Content parse(String text) {
        Content content = new Content();
        Map<ResourceLocation, Change> changes = content.changes();
        for (Matcher m = HIDDEN.matcher(text); m.find();) {
            content.hidden().add(ResourceLocation.parse(m.group(1)));
        }
        boolean block = false;
        for (Matcher m = ADDED_TAG.matcher(text); m.find();) {
            if (m.group(1) != null) {
                block = m.group(1).equals("block");
            } else {
                content.tagsOf(block, ResourceLocation.parse(m.group(3))).put(ResourceLocation.parse(m.group(2)), true);
            }
        }
        for (Matcher m = REMOVED_TAG.matcher(text); m.find();) {
            for (String id : m.group(4).split("', '")) {
                content.tagsOf(m.group(2).equals("block"), ResourceLocation.parse(id)).put(ResourceLocation.fromNamespaceAndPath(m.group(1), m.group(3)), false);
            }
        }
        for (Matcher m = STATEMENT.matcher(text); m.find();) {
            if (m.group(1) != null) {
                changes.put(ResourceLocation.parse(m.group(1)), new Change(true, null));
            } else {
                ResourceLocation id = ResourceLocation.parse(m.group(3));
                changes.put(id, new Change(changes.containsKey(id), JsonParser.parseString(m.group(2)).getAsJsonObject()));
            }
        }
        for (Matcher m = MODEL.matcher(text); m.find();) {
            changes.put(ResourceLocation.parse(m.group(1)), new Change(m.group(3) == null, m.group(2) == null ? null : JsonParser.parseString(m.group(2)).getAsJsonObject()));
        }
        return content;
    }

    static Content read() throws IOException {
        return Files.exists(FILE) ? read(Files.readString(FILE).replace("\r\n", "\n")) : new Content();
    }

    /** @throws IOException when somebody wrote into the file what would be lost by writing it again */
    static Content read(String text) throws IOException {
        try {
            Content content = parse(text);
            String again = text(content);
            if (again.equals(text) || again.replace(OTHERS, "").equals(text)) { // up to version 1.13.0 without it
                return content;
            }
        } catch (RuntimeException e) {
            // told below
        }
        throw new IOException(FILE.getFileName() + " was changed by hand and cannot be read. Rename it to keep it as a script of your own.");
    }

    static void write(Content content) throws IOException {
        Files.createDirectories(FILE.getParent());
        Path fresh = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        Files.writeString(fresh, text(content));
        Files.move(fresh, FILE, StandardCopyOption.REPLACE_EXISTING);
    }

    private Script() {}
}
