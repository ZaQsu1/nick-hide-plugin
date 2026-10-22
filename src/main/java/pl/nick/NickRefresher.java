package pl.nick;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

public class NickRefresher {

    private final Plugin plugin;
    private final NickManager nickManager;

    public NickRefresher(Plugin plugin, NickManager nickManager) {
        this.plugin = plugin;
        this.nickManager = nickManager;
    }

    public void refresh(Player target, UUID previousWireId) {
        NickUtil.apply(target, nickManager);
        UUID currentWireId = nickManager.wireId(target.getUniqueId());

        UUID real = target.getUniqueId();

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(target)) {
                continue;
            }

            viewer.hidePlayer(plugin, target);
            sendRemoveSilently(viewer, previousWireId);
            sweep(viewer, real, currentWireId);

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (target.isOnline() && viewer.isOnline()) {
                    viewer.showPlayer(plugin, target);
                }
            }, 2L);

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (target.isOnline() && viewer.isOnline()) {
                    sweep(viewer, real, nickManager.wireId(real));
                }
            }, 6L);
        }
    }

    private void sweep(Player viewer, UUID real, UUID currentWireId) {
        for (UUID stale : nickManager.staleEntries(viewer.getUniqueId(), real, currentWireId)) {
            sendRemoveSilently(viewer, stale);
            nickManager.untrackEntry(viewer.getUniqueId(), stale);
        }
    }

    private void sendRemoveSilently(Player viewer, UUID id) {
        PacketEvents.getAPI().getPlayerManager()
                .sendPacketSilently(viewer, new WrapperPlayServerPlayerInfoRemove(id));
    }
}
