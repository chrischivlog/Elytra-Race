package de.elytrarace;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

final class MetumStyle {
    private MetumStyle() {
    }

    static Component network(Component message) {
        return gameMessage(message);
    }

    static Component info(Component message) {
        return gameMessage(message);
    }

    static Component success(Component message) {
        return gameMessage(message);
    }

    static Component error(Component message) {
        return gameMessage(message.color(NamedTextColor.RED));
    }

    static Component warning(Component message) {
        return gameMessage(message.color(NamedTextColor.GOLD));
    }

    static Component arenaChat(Component playerName, Component message) {
        return Component.text("[", NamedTextColor.DARK_GRAY)
                .append(Component.text("Spieler", NamedTextColor.GRAY))
                .append(Component.text("] ", NamedTextColor.DARK_GRAY))
                .append(playerName.color(NamedTextColor.WHITE))
                .append(Component.text(" » ", NamedTextColor.DARK_GRAY))
                .append(message.color(NamedTextColor.GRAY));
    }

    static Component text(String value) {
        return Component.text(value, NamedTextColor.GRAY);
    }

    static Component value(String value) {
        return Component.text(value, NamedTextColor.WHITE);
    }

    static Component gray(String value) {
        return Component.text(value, NamedTextColor.GRAY);
    }

    static Component yellow(String value) {
        return Component.text(value, NamedTextColor.YELLOW);
    }

    static Component game(String value) {
        return Component.text(value, NamedTextColor.AQUA);
    }

    static Component gameTitle(String value) {
        return Component.text(value, NamedTextColor.AQUA, TextDecoration.BOLD);
    }

    private static Component gameMessage(Component message) {
        return gameTitle("Elytra Race")
                .append(Component.text(" » ", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false))
                .append(message.decoration(TextDecoration.BOLD, false));
    }
}
