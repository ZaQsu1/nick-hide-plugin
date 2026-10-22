package pl.nick;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PlayerListener implements Listener {

    private final Nick plugin;
    private final NickManager nickManager;
    private final NameScrubber scrubber;

    public PlayerListener(Nick plugin, NickManager nickManager, NameScrubber scrubber) {
        this.plugin = plugin;
        this.nickManager = nickManager;
        this.scrubber = scrubber;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        nickManager.rememberName(event.getUniqueId(), event.getName());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        nickManager.rememberName(player.getUniqueId(), player.getName());
        NickUtil.apply(player, nickManager);

        if (nickManager.isDisguised(player.getUniqueId())) {
            event.joinMessage(Component.translatable("multiplayer.player.joined", NamedTextColor.YELLOW,
                    Component.text(nickManager.getDisplay(player))));
        } else {
            event.joinMessage(scrubber.scrub(event.joinMessage()));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        nickManager.forgetViewer(player.getUniqueId());
        if (nickManager.isDisguised(player.getUniqueId())) {
            event.quitMessage(Component.translatable("multiplayer.player.left", NamedTextColor.YELLOW,
                    Component.text(nickManager.getDisplay(player))));
        } else {
            event.quitMessage(scrubber.scrub(event.quitMessage()));
        }
    }

    @EventHandler
    public void onKick(PlayerKickEvent event) {
        Player player = event.getPlayer();
        if (nickManager.isDisguised(player.getUniqueId())) {
            event.leaveMessage(Component.translatable("multiplayer.player.left", NamedTextColor.YELLOW,
                    Component.text(nickManager.getDisplay(player))));
        } else {
            event.leaveMessage(scrubber.scrub(event.leaveMessage()));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Map<String, String> aliases = nickManager.nickToRealNames();
        if (aliases.isEmpty()) {
            return;
        }

        String[] tokens = event.getMessage().split(" ", -1);
        boolean changed = false;
        for (int i = 1; i < tokens.length; i++) {
            String real = aliases.get(tokens[i].toLowerCase(Locale.ROOT));
            if (real != null) {
                tokens[i] = real;
                changed = true;
            }
        }

        if (changed) {
            event.setMessage(String.join(" ", tokens));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        event.deathMessage(scrubber.scrub(event.deathMessage()));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        event.message(scrubber.scrub(event.message()));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                NickUtil.apply(player, nickManager);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player sender = event.getPlayer();
        if (!nickManager.isDisguised(sender.getUniqueId())) {
            return;
        }

        Component rendered = Component.translatable("chat.type.text",
                Component.text(nickManager.getDisplay(sender)), event.message());

        List<Player> receivers = new ArrayList<>();
        Iterator<Audience> iterator = event.viewers().iterator();
        while (iterator.hasNext()) {
            Audience audience = iterator.next();
            if (audience instanceof Player player) {
                receivers.add(player);
                iterator.remove();
            }
        }

        for (Player receiver : receivers) {
            receiver.sendMessage(rendered);
        }
    }
}
