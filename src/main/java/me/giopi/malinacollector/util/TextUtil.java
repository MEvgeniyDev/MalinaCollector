package me.giopi.malinacollector.util;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class TextUtil {
    private static final Pattern BRACE_HEX = Pattern.compile("\\{#([0-9A-Fa-f]{6})}");
    private static final Pattern AMP_HEX = Pattern.compile("&#([0-9A-Fa-f]{6})");
    private static final Pattern MINI_HEX = Pattern.compile("<#([0-9A-Fa-f]{6})>");
    private static final Pattern CLOSING_TAG = Pattern.compile("</[A-Za-z0-9_\\-]+>");
    private static final Map<String, String> MINI_COLORS = new LinkedHashMap<String, String>();

    static {
        MINI_COLORS.put("black", "&0");
        MINI_COLORS.put("dark_blue", "&1");
        MINI_COLORS.put("dark_green", "&2");
        MINI_COLORS.put("dark_aqua", "&3");
        MINI_COLORS.put("dark_red", "&4");
        MINI_COLORS.put("dark_purple", "&5");
        MINI_COLORS.put("gold", "&6");
        MINI_COLORS.put("gray", "&7");
        MINI_COLORS.put("grey", "&7");
        MINI_COLORS.put("dark_gray", "&8");
        MINI_COLORS.put("dark_grey", "&8");
        MINI_COLORS.put("blue", "&9");
        MINI_COLORS.put("green", "&a");
        MINI_COLORS.put("aqua", "&b");
        MINI_COLORS.put("red", "&c");
        MINI_COLORS.put("light_purple", "&d");
        MINI_COLORS.put("yellow", "&e");
        MINI_COLORS.put("white", "&f");
        MINI_COLORS.put("bold", "&l");
        MINI_COLORS.put("b", "&l");
        MINI_COLORS.put("italic", "&o");
        MINI_COLORS.put("i", "&o");
        MINI_COLORS.put("underlined", "&n");
        MINI_COLORS.put("underline", "&n");
        MINI_COLORS.put("strikethrough", "&m");
        MINI_COLORS.put("obfuscated", "&k");
        MINI_COLORS.put("reset", "&r");
    }

    private TextUtil() {
    }

    public static void send(CommandSender sender, String text) {
        sender.sendMessage(colorize(text));
    }

    public static void sendActionBar(Player player, String text) {
        if (player == null) {
            return;
        }
        try {
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(colorize(text)));
        } catch (Throwable ignored) {
            player.sendMessage(colorize(text));
        }
    }

    public static String colorize(String text) {
        String raw = text == null ? "" : text;
        raw = normalizeMiniTags(raw);
        raw = replaceHex(BRACE_HEX.matcher(raw));
        raw = replaceHex(AMP_HEX.matcher(raw));
        raw = replaceHex(MINI_HEX.matcher(raw));
        return ChatColor.translateAlternateColorCodes('&', raw);
    }

    public static String stripColorSyntax(String text) {
        return ChatColor.stripColor(colorize(text));
    }

    public static String applyTokens(String template, Map<String, String> tokens) {
        String result = template == null ? "" : template;
        if (tokens == null) {
            return result;
        }
        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            String value = entry.getValue() == null ? "" : entry.getValue();
            result = result.replace("%" + key + "%", value).replace("{" + key + "}", value);
        }
        return result;
    }

    public static String normalizeColors(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        return colorize(raw);
    }

    private static String normalizeMiniTags(String raw) {
        String result = raw;
        for (Map.Entry<String, String> entry : MINI_COLORS.entrySet()) {
            result = result.replace("<" + entry.getKey() + ">", entry.getValue());
        }
        result = CLOSING_TAG.matcher(result).replaceAll("");
        return result;
    }

    private static String replaceHex(Matcher matcher) {
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(toSectionHex(matcher.group(1))));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String toSectionHex(String hex) {
        StringBuilder builder = new StringBuilder("\u00A7x");
        for (int i = 0; i < hex.length(); i++) {
            builder.append('\u00A7').append(hex.charAt(i));
        }
        return builder.toString();
    }
}
