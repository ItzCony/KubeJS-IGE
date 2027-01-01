package kubejsige;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/** Edits recipes of all mods in the game and writes them as a KubeJS script. */
@Mod(KubeJsIge.MODID)
public final class KubeJsIge {
    public static final String MODID = "kubejsige";
    public static final Logger LOGGER = LogUtils.getLogger();

    public KubeJsIge(IEventBus modBus) {
        modBus.addListener(Net::register);
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> ServerSide.pending = false);
        // KubeJS has just read the scripts
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event -> ServerSide.missed = false);
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() == null) { // a reload, not somebody who joins
                ServerSide.pending = ServerSide.missed;
            }
        });
    }
}
