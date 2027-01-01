package kubejsige;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import kubejsige.client.EditorClient;

/** What the screens and the server say to each other. */
public final class Net {
    public static final ResourceLocation NONE = ResourceLocation.fromNamespaceAndPath(KubeJsIge.MODID, "none");

    public enum Action { LIST, GET, SAVE, DISABLE, RESTORE, HIDE, SHOW, ADD_TAG, REMOVE_TAG, ADD_BLOCK_TAG, REMOVE_BLOCK_TAG, SCRIPT, RELOAD }

    public enum State { ADDED, EDITED, DISABLED }

    /**
     * @param id   of a recipe, or of an item to hide, to show or to tag, or of a block to tag
     * @param json of the recipe to save, the name of the tag or that of the script, otherwise empty
     */
    public record Request(Action action, ResourceLocation id, String json) implements CustomPacketPayload {
        static final Type<Request> TYPE = Net.type("request");
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.map(i -> Action.values()[i], Action::ordinal), Request::action,
                ResourceLocation.STREAM_CODEC, Request::id, ByteBufCodecs.STRING_UTF8, Request::json, Request::new);

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    /**
     * One change of the script. The recipe itself may not be on the client: it is disabled, or not loaded yet.
     *
     * @param clash whether the game has something else, although the script is loaded
     */
    public record Row(ResourceLocation id, String type, State state, ItemStack icon, boolean clash) {
        static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Row::id, ByteBufCodecs.STRING_UTF8, Row::type,
                ByteBufCodecs.VAR_INT.map(i -> State.values()[i], State::ordinal), Row::state,
                ItemStack.OPTIONAL_STREAM_CODEC, Row::icon, ByteBufCodecs.BOOL, Row::clash, Row::new);
    }

    /** A place in a script. The lines count from one. */
    public record Place(String file, int line, String text) {
        static final StreamCodec<RegistryFriendlyByteBuf, Place> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Place::file, ByteBufCodecs.VAR_INT, Place::line, ByteBufCodecs.STRING_UTF8, Place::text, Place::new);
    }

    /**
     * @param block  or an item
     * @param added  or taken away
     * @param clash  whether something else takes the change back
     * @param places the scripts that do, as far as it is known
     */
    public record Tag(ResourceLocation id, boolean block, ResourceLocation tag, boolean added, boolean clash, List<Place> places) {
        static final StreamCodec<RegistryFriendlyByteBuf, Tag> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Tag::id, ByteBufCodecs.BOOL, Tag::block, ResourceLocation.STREAM_CODEC, Tag::tag,
                ByteBufCodecs.BOOL, Tag::added, ByteBufCodecs.BOOL, Tag::clash, Place.CODEC.apply(ByteBufCodecs.list()), Tag::places, Tag::new);
    }

    /**
     * @param pending the script has changed since the recipes were loaded
     * @param saved   it is the answer to saving a recipe
     */
    public record Changes(List<Row> rows, List<ResourceLocation> hidden, List<Tag> tags, boolean pending, boolean saved) implements CustomPacketPayload {
        static final Type<Changes> TYPE = Net.type("changes");
        static final StreamCodec<RegistryFriendlyByteBuf, Changes> CODEC = StreamCodec.composite(
                Row.CODEC.apply(ByteBufCodecs.list()), Changes::rows, ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), Changes::hidden,
                Tag.CODEC.apply(ByteBufCodecs.list()), Changes::tags, ByteBufCodecs.BOOL, Changes::pending, ByteBufCodecs.BOOL, Changes::saved, Changes::new);

        @Override
        public Type<Changes> type() {
            return TYPE;
        }
    }

    public record RecipeJson(ResourceLocation id, String json) implements CustomPacketPayload {
        static final Type<RecipeJson> TYPE = Net.type("recipe");
        static final StreamCodec<RegistryFriendlyByteBuf, RecipeJson> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, RecipeJson::id, ByteBufCodecs.STRING_UTF8, RecipeJson::json, RecipeJson::new);

        @Override
        public Type<RecipeJson> type() {
            return TYPE;
        }
    }

    /** @param items what drops, see {@link Drops#items} */
    public record Drop(ResourceLocation id, List<String> items) {
        static final StreamCodec<RegistryFriendlyByteBuf, Drop> CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, Drop::id,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Drop::items, Drop::new);
    }

    /** The data models in the game, which the client has too, but not as they are written, and what mobs drop, which it has not. */
    public record ModelList(List<RecipeJson> models, List<Drop> drops) implements CustomPacketPayload {
        static final Type<ModelList> TYPE = Net.type("models");
        static final StreamCodec<RegistryFriendlyByteBuf, ModelList> CODEC = StreamCodec.composite(RecipeJson.CODEC.apply(ByteBufCodecs.list()), ModelList::models,
                Drop.CODEC.apply(ByteBufCodecs.list()), ModelList::drops, ModelList::new);

        @Override
        public Type<ModelList> type() {
            return TYPE;
        }
    }

    /** @param file empty when only the names of all scripts are wanted */
    public record ScriptText(String file, String text, List<String> files) implements CustomPacketPayload {
        /** shortcut: longer scripts are cut, send them in parts when somebody has one. */
        static final int MAX = 250_000;
        static final Type<ScriptText> TYPE = Net.type("script");
        static final StreamCodec<RegistryFriendlyByteBuf, ScriptText> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ScriptText::file,
                ByteBufCodecs.stringUtf8(MAX), ScriptText::text, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), ScriptText::files, ScriptText::new);

        @Override
        public Type<ScriptText> type() {
            return TYPE;
        }
    }

    public record Failure(String text) implements CustomPacketPayload {
        static final Type<Failure> TYPE = Net.type("failure");
        static final StreamCodec<RegistryFriendlyByteBuf, Failure> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Failure::text, Failure::new);

        @Override
        public Type<Failure> type() {
            return TYPE;
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("7");
        registrar.playToServer(Request.TYPE, Request.CODEC, ServerSide::handle);
        registrar.playToClient(Changes.TYPE, Changes.CODEC, (payload, context) -> EditorClient.changes(payload));
        registrar.playToClient(RecipeJson.TYPE, RecipeJson.CODEC, (payload, context) -> EditorClient.recipe(payload));
        registrar.playToClient(ModelList.TYPE, ModelList.CODEC, (payload, context) -> EditorClient.models(payload));
        registrar.playToClient(ScriptText.TYPE, ScriptText.CODEC, (payload, context) -> EditorClient.script(payload));
        registrar.playToClient(Failure.TYPE, Failure.CODEC, (payload, context) -> EditorClient.failure(payload.text()));
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(KubeJsIge.MODID, name));
    }

    private Net() {}
}
