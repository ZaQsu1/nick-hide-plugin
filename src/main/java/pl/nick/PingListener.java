package pl.nick;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class PingListener implements Listener {

    private final NickManager nickManager;

    public PingListener(NickManager nickManager) {
        this.nickManager = nickManager;
    }

    @EventHandler
    public void onPing(PaperServerListPingEvent event) {
        List<PaperServerListPingEvent.ListedPlayerInfo> listed = event.getListedPlayers();

        if (listed.isEmpty()) {
            return;
        }

        List<PaperServerListPingEvent.ListedPlayerInfo> result = new ArrayList<>();

        for (PaperServerListPingEvent.ListedPlayerInfo info : listed) {
            UUID id = info.id();
            if (nickManager.isDisguised(id)) {
                // The ping sample exposes the UUID as well, so it is replaced with the fake one.
                result.add(new PaperServerListPingEvent.ListedPlayerInfo(
                        nickManager.displayFor(id, info.name()), nickManager.fakeUuid(id)));
            } else {
                result.add(info);
            }
        }

        listed.clear();
        listed.addAll(result);
    }
}
