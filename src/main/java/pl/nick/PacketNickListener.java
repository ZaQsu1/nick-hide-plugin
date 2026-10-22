package pl.nick;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSpectate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTabComplete;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class PacketNickListener extends PacketListenerAbstract {

    private final NickManager manager;
    private final NameScrubber scrubber;

    public PacketNickListener(NickManager manager, NameScrubber scrubber) {
        super(PacketListenerPriority.NORMAL);
        this.manager = manager;
        this.scrubber = scrubber;
    }

    private UUID viewerId(PacketSendEvent event) {
        return event.getUser() == null ? null : event.getUser().getUUID();
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PacketTypeCommon type = event.getPacketType();

        if (type == PacketType.Play.Server.PLAYER_INFO_UPDATE) {
            infoUpdate(event);
            return;
        }

        if (type == PacketType.Play.Server.PLAYER_INFO_REMOVE) {
            infoRemove(event);
            return;
        }

        if (!manager.hasDisguised()) {
            return;
        }

        if (type == PacketType.Play.Server.SPAWN_ENTITY) {
            spawnEntity(event);
        } else if (type == PacketType.Play.Server.SYSTEM_CHAT_MESSAGE) {
            systemChat(event);
        } else if (type == PacketType.Play.Server.TAB_COMPLETE) {
            tabComplete(event);
        } else if (type == PacketType.Play.Server.TEAMS) {
            teams(event);
        }
    }

    private void infoUpdate(PacketSendEvent event) {
        WrapperPlayServerPlayerInfoUpdate packet = new WrapperPlayServerPlayerInfoUpdate(event);
        EnumSet<Action> actions = packet.getActions();
        boolean add = actions.contains(Action.ADD_PLAYER);
        UUID viewer = viewerId(event);
        boolean changed = false;

        for (PlayerInfo entry : packet.getEntries()) {
            UserProfile profile = entry.getGameProfile();
            if (profile == null || profile.getUUID() == null) {
                continue;
            }

            UUID real = profile.getUUID();
            String realName = profile.getName();
            if (add) {
                manager.rememberName(real, realName);
            }

            if (!manager.isDisguised(real)) {
                if (add) {
                    manager.trackEntry(viewer, real, real);
                }
                continue;
            }

            boolean self = real.equals(viewer);

            if (add) {
                profile.setName(manager.displayFor(real, realName));
            }

            if (!self) {
                profile.setUUID(manager.fakeUuid(real));
                if (actions.contains(Action.INITIALIZE_CHAT)) {
                    entry.setChatSession(null);
                }
            }

            if (add) {
                manager.trackEntry(viewer, profile.getUUID(), real);
            }

            if (actions.contains(Action.UPDATE_DISPLAY_NAME) && entry.getDisplayName() != null) {
                entry.setDisplayName(scrubber.scrub(entry.getDisplayName()));
            }

            changed = true;
        }

        if (changed) {
            event.markForReEncode(true);
        }
    }

    private void infoRemove(PacketSendEvent event) {
        WrapperPlayServerPlayerInfoRemove packet = new WrapperPlayServerPlayerInfoRemove(event);
        UUID viewer = viewerId(event);
        List<UUID> ids = new ArrayList<>();
        boolean changed = false;

        for (UUID id : packet.getProfileIds()) {
            UUID sent = id;
            if (manager.isDisguised(id) && !id.equals(viewer)) {
                sent = manager.fakeUuid(id);
                changed = true;
            }
            ids.add(sent);
            manager.untrackEntry(viewer, sent);
        }

        if (changed) {
            packet.setProfileIds(ids);
            event.markForReEncode(true);
        }
    }

    private void spawnEntity(PacketSendEvent event) {
        WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(event);
        if (spawn.getEntityType() != EntityTypes.PLAYER) {
            return;
        }

        Optional<UUID> id = spawn.getUUID();
        if (id.isEmpty()) {
            return;
        }

        UUID real = id.get();
        if (!manager.isDisguised(real) || real.equals(viewerId(event))) {
            return;
        }

        spawn.setUUID(Optional.of(manager.fakeUuid(real)));
        event.markForReEncode(true);
    }

    private void systemChat(PacketSendEvent event) {
        WrapperPlayServerSystemChatMessage packet = new WrapperPlayServerSystemChatMessage(event);
        Component original = packet.getMessage();
        if (original == null) {
            return;
        }

        Component scrubbed = scrubber.scrub(original);
        if (!scrubbed.equals(original)) {
            packet.setMessage(scrubbed);
            event.markForReEncode(true);
        }
    }

    private void tabComplete(PacketSendEvent event) {
        Map<String, String> names = manager.disguisedNames();
        if (names.isEmpty() || isAdmin(viewerId(event))) {
            return;
        }

        WrapperPlayServerTabComplete packet = new WrapperPlayServerTabComplete(event);
        List<WrapperPlayServerTabComplete.CommandMatch> kept = new ArrayList<>();
        for (WrapperPlayServerTabComplete.CommandMatch match : packet.getCommandMatches()) {
            if (!names.containsKey(match.getText())) {
                kept.add(match);
            }
        }

        if (kept.size() != packet.getCommandMatches().size()) {
            packet.setCommandMatches(kept);
            event.markForReEncode(true);
        }
    }

    private void teams(PacketSendEvent event) {
        Map<String, String> names = manager.disguisedNames();
        if (names.isEmpty()) {
            return;
        }

        WrapperPlayServerTeams packet = new WrapperPlayServerTeams(event);
        Collection<String> players = packet.getPlayers();
        if (players == null || players.isEmpty()) {
            return;
        }

        UUID viewer = viewerId(event);
        String viewerName = viewer == null ? null : manager.realName(viewer);

        List<String> mapped = new ArrayList<>();
        boolean changed = false;
        for (String name : players) {
            String replacement = names.get(name);
            if (replacement != null && !name.equals(viewerName)) {
                mapped.add(replacement);
                changed = true;
            } else {
                mapped.add(name);
            }
        }

        if (changed) {
            packet.setPlayers(mapped);
            event.markForReEncode(true);
        }
    }

    private boolean isAdmin(UUID viewer) {
        if (viewer == null) {
            return false;
        }
        Player player = Bukkit.getPlayer(viewer);
        return player != null && player.hasPermission("nick.admin");
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.SPECTATE || !manager.hasDisguised()) {
            return;
        }

        WrapperPlayClientSpectate packet = new WrapperPlayClientSpectate(event);
        UUID real = manager.realFromFake(packet.getTargetUUID());
        if (real != null) {
            packet.setTargetUUID(real);
            event.markForReEncode(true);
        }
    }
}
