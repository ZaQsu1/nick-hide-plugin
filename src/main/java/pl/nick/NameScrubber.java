package pl.nick;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;


public final class NameScrubber {

    private final NickManager manager;

    public NameScrubber(NickManager manager) {
        this.manager = manager;
    }

    public Component scrub(Component component) {
        if (component == null || !manager.hasDisguised()) {
            return component;
        }

        Map<String, String> names = manager.disguisedNames();
        Set<UUID> uuids = manager.disguisedUuids();
        if (names.isEmpty() && uuids.isEmpty()) {
            return component;
        }

        Component out = strip(component, names.keySet(), uuids);
        for (Map.Entry<String, String> entry : names.entrySet()) {
            out = out.replaceText(TextReplacementConfig.builder()
                    .match(Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(entry.getKey()) + "(?![A-Za-z0-9_])"))
                    .replacement(entry.getValue())
                    .build());
        }
        return out;
    }

    private Component strip(Component component, Collection<String> names, Set<UUID> uuids) {
        Component out = component;

        HoverEvent<?> hover = out.hoverEvent();
        if (hover != null && hover.action() == HoverEvent.Action.SHOW_ENTITY
                && hover.value() instanceof HoverEvent.ShowEntity entity
                && uuids.contains(entity.id())) {
            out = out.hoverEvent(null);
        }

        ClickEvent click = out.clickEvent();
        if (click != null) {
            String repr = String.valueOf(click);
            for (String name : names) {
                if (repr.contains(name)) {
                    out = out.clickEvent(null);
                    break;
                }
            }
        }

        if (!out.children().isEmpty()) {
            List<Component> children = new ArrayList<>();
            for (Component child : out.children()) {
                children.add(strip(child, names, uuids));
            }
            out = out.children(children);
        }

        if (out instanceof TranslatableComponent translatable && !translatable.arguments().isEmpty()) {
            List<ComponentLike> args = new ArrayList<>();
            for (TranslationArgument arg : translatable.arguments()) {
                if (arg.value() instanceof Component argComponent) {
                    args.add(strip(argComponent, names, uuids));
                } else {
                    args.add(Component.text(String.valueOf(arg.value())));
                }
            }
            out = translatable.arguments(args);
        }

        return out;
    }
}
