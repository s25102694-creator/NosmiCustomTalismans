package ru.nosmiworld;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NosmiCustomTalismans extends JavaPlugin implements TabCompleter {

    private File talismansFile;
    private FileConfiguration talismansConfig;
    private NamespacedKey talismanKey;
    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");

    @Override
    public void onEnable() {
        saveDefaultConfig();
        talismanKey = new NamespacedKey(this, "nct_id");
        loadTalismansFile();
        if (getCommand("nct") != null) {
            getCommand("nct").setTabCompleter(this);
        }
        getLogger().info("NosmiCustomTalismans v1.1 запущен!");
    }

    private void loadTalismansFile() {
        talismansFile = new File(getDataFolder(), "talismans.yml");
        if (!talismansFile.exists()) {
            try {
                talismansFile.getParentFile().mkdirs();
                talismansFile.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        talismansConfig = YamlConfiguration.loadConfiguration(talismansFile);
    }

    private void saveTalismansFile() {
        try {
            talismansConfig.save(talismansFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String prefix = getConfig().getString("messages.prefix", "&#FFAA00[NCT] &f");
        if (!sender.hasPermission("nct.admin")) {
            sender.sendMessage(color(prefix + getConfig().getString("messages.no-perm", "&cНет прав!")));
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("создать") || sub.equals("create")) {
            handleCreate(sender, args, prefix);
            return true;
        }

        if (sub.equals("выдать") || sub.equals("give")) {
            if (args.length < 2) {
                sender.sendMessage(color(prefix + "&cИспользование: /nct выдать <айди> [игрок] [кол-во]"));
                return true;
            }
            String id = args[1].toLowerCase();
            if (!talismansConfig.contains("talismans." + id)) {
                sender.sendMessage(color(prefix + getConfig().getString("messages.not-found", "").replace("%id%", id)));
                return true;
            }
            Player target = (args.length >= 3) ? Bukkit.getPlayer(args[2]) : (sender instanceof Player p ? p : null);
            if (target == null) {
                sender.sendMessage(color(prefix + "&cИгрок не найден или не в сети!"));
                return true;
            }
            int amount = 1;
            if (args.length >= 4) {
                try { amount = Math.max(1, Integer.parseInt(args[3])); } catch (NumberFormatException ignored) {}
            }
            ItemStack item = buildTalisman(id);
            item.setAmount(amount);
            target.getInventory().addItem(item);

            String displayName = talismansConfig.getString("talismans." + id + ".name", id);
            String msg = getConfig().getString("messages.given", "")
                    .replace("%name%", displayName)
                    .replace("%amount%", String.valueOf(amount))
                    .replace("%player%", target.getName());
            sender.sendMessage(color(prefix + msg));
            return true;
        }

        if (sub.equals("удалить") || sub.equals("delete")) {
            if (args.length < 2) {
                sender.sendMessage(color(prefix + "&cИспользование: /nct удалить <айди>"));
                return true;
            }
            String id = args[1].toLowerCase();
            if (!talismansConfig.contains("talismans." + id)) {
                sender.sendMessage(color(prefix + getConfig().getString("messages.not-found", "").replace("%id%", id)));
                return true;
            }
            talismansConfig.set("talismans." + id, null);
            saveTalismansFile();
            sender.sendMessage(color(prefix + getConfig().getString("messages.deleted", "").replace("%id%", id)));
            return true;
        }

        if (sub.equals("список") || sub.equals("list")) {
            ConfigurationSection sec = talismansConfig.getConfigurationSection("talismans");
            if (sec == null || sec.getKeys(false).isEmpty()) {
                sender.sendMessage(color(prefix + "&7Пока не создано ни одного талисмана."));
                return true;
            }
            sender.sendMessage(color(prefix + "&fСписок созданных талисманов:"));
            for (String key : sec.getKeys(false)) {
                String name = sec.getString(key + ".name", key);
                sender.sendMessage(color(" &8▪ &#FFAA00" + key + " &7— " + name));
            }
            return true;
        }

        if (sub.equals("релоад") || sub.equals("reload")) {
            reloadConfig();
            loadTalismansFile();
            sender.sendMessage(color(prefix + getConfig().getString("messages.reloaded", "&aПерезагружено!")));
            return true;
        }

        sendHelp(sender);
        return true;
    }

    private void handleCreate(CommandSender sender, String[] args, String prefix) {
        if (args.length < 4) {
            sender.sendMessage(color(prefix + "&cПример: /nct создать krush \"&#FF0055Талик Крушителя\" +урон:4 +скорость:30% -хп:2"));
            return;
        }

        String id = args[1].toLowerCase().replaceAll("[^a-z0-9_]", "");
        if (id.isEmpty()) id = "talisman_" + System.currentTimeMillis();

        List<String> tokens = parseQuotedArgs(Arrays.copyOfRange(args, 2, args.length));
        if (tokens.size() < 2) {
            sender.sendMessage(color(prefix + "&cУкажите название и хотя бы одну характеристику!"));
            return;
        }

        String displayName = tokens.get(0);
        List<String> statsList = new ArrayList<>();

        for (int i = 1; i < tokens.size(); i++) {
            String rawStat = tokens.get(i).toLowerCase().replace(" ", "");
            if (rawStat.contains(":")) {
                statsList.add(rawStat);
            }
        }

        if (statsList.isEmpty()) {
            sender.sendMessage(color(prefix + "&cНе удалось распознать характеристики! Пишите так: +урон:3 +скорость:30% -хп:2"));
            return;
        }

        talismansConfig.set("talismans." + id + ".name", displayName);
        talismansConfig.set("talismans." + id + ".stats", statsList);
        saveTalismansFile();

        String msg = getConfig().getString("messages.created", "")
                .replace("%id%", id)
                .replace("%name%", displayName);
        sender.sendMessage(color(prefix + msg));

        if (sender instanceof Player p) {
            p.getInventory().addItem(buildTalisman(id));
        }
    }
    public ItemStack buildTalisman(String id) {
        String path = "talismans." + id;
        String displayName = talismansConfig.getString(path + ".name", id);
        List<String> stats = talismansConfig.getStringList(path + ".stats");

        ItemStack item = new ItemStack(Material.TOTEM_OF_UNDYING);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.displayName(color(displayName));
        meta.getPersistentDataContainer().set(talismanKey, PersistentDataType.STRING, id);

        List<Component> lore = new ArrayList<>();
        for (String h : getConfig().getStringList("talisman-format.header-lore")) {
            lore.add(color(h));
        }

        String statTemplate = getConfig().getString("talisman-format.stat-line", " &8▪ %color%%sign%%value% &f%stat_name%");
        int idx = 0;

        for (String entry : stats) {
            String[] parts = entry.split(":");
            if (parts.length != 2) continue;

            String keyPart = parts[0];
            String valPart = parts[1];

            double signMult = 1.0;
            if (keyPart.startsWith("-") || valPart.startsWith("-")) {
                signMult = -1.0;
            }

            String cleanKey = keyPart.replace("+", "").replace("-", "");
            boolean isPercent = valPart.endsWith("%");
            String cleanNum = valPart.replace("+", "").replace("-", "").replace("%", "");

            double rawVal;
            try {
                rawVal = Double.parseDouble(cleanNum) * signMult;
            } catch (NumberFormatException e) {
                continue;
            }

            Attribute attr = mapAttribute(cleanKey);
            String russianName = mapRussianName(cleanKey);
            if (attr == null || russianName == null) continue;

            double attrAmount = isPercent ? (rawVal / 100.0) : rawVal;
            AttributeModifier.Operation op = isPercent
                    ? AttributeModifier.Operation.ADD_SCALAR
                    : AttributeModifier.Operation.ADD_NUMBER;

            String safeKeyName = ("nct_" + id + "_" + (idx++)).toLowerCase().replaceAll("[^a-z0-9_]", "");
            NamespacedKey modKey = new NamespacedKey(this, safeKeyName);
            AttributeModifier modifier = new AttributeModifier(modKey, attrAmount, op, EquipmentSlotGroup.HAND);
            meta.addAttributeModifier(attr, modifier);

            String signStr = rawVal >= 0 ? "+" : "-";
            String colorStr = rawVal >= 0 ? "&#00FF80" : "&#FF5555";
            double absVal = Math.abs(rawVal);
            String numFormatted = (absVal == (long) absVal)
                    ? String.valueOf((long) absVal)
                    : String.format(Locale.US, "%.1f", absVal);
            if (isPercent) numFormatted += "%";

            String line = statTemplate
                    .replace("%color%", colorStr)
                    .replace("%sign%", signStr)
                    .replace("%value%", numFormatted)
                    .replace("%stat_name%", russianName);
            lore.add(color(line));
        }

        for (String f : getConfig().getStringList("talisman-format.footer-lore")) {
            lore.add(color(f));
        }

        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        if (getConfig().getBoolean("talisman-format.glow", true)) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        }

        item.setItemMeta(meta);
        return item;
    }

    private Attribute mapAttribute(String key) {
        String mcId = switch (key) {
            case "урон", "damage" -> "attack_damage";
            case "скорость", "speed" -> "movement_speed";
            case "хп", "здоровье", "hp", "health" -> "max_health";
            case "броня", "защита", "armor" -> "armor";
            case "твердость", "твёрдость", "toughness" -> "armor_toughness";
            case "скорость_атаки", "атака", "attackspeed" -> "attack_speed";
            case "откидывание", "антиоткидывание", "knockback" -> "knockback_resistance";
            case "удача", "luck" -> "luck";
            default -> null;
        };
        if (mcId == null) return null;
        return Registry.ATTRIBUTE.get(NamespacedKey.minecraft(mcId));
    }

    private String mapRussianName(String key) {
        return switch (key) {
            case "урон", "damage" -> "к урону";
            case "скорость", "speed" -> "к скорости передвижения";
            case "хп", "здоровье", "hp", "health" -> "к здоровью";
            case "броня", "защита", "armor" -> "к броне";
            case "твердость", "твёрдость", "toughness" -> "к твёрдости брони";
            case "скорость_атаки", "атака", "attackspeed" -> "к скорости атаки";
            case "откидывание", "антиоткидывание", "knockback" -> "к сопротивлению откидыванию";
            case "удача", "luck" -> "к удаче";
            default -> null;
        };
    }

    private List<String> parseQuotedArgs(String[] args) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (String arg : args) {
            if (!inQuotes && (arg.startsWith("\"") || arg.startsWith("«"))) {
                inQuotes = true;
                String stripped = arg.substring(1);
                if (stripped.endsWith("\"") || stripped.endsWith("»")) {
                    inQuotes = false;
                    result.add(stripped.substring(0, stripped.length() - 1));
                } else {
                    current.append(stripped);
                }
            } else if (inQuotes) {
                if (arg.endsWith("\"") || arg.endsWith("»")) {
                    inQuotes = false;
                    current.append(" ").append(arg, 0, arg.length() - 1);
                    result.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(" ").append(arg);
                }
            } else {
                result.add(arg);
            }
        }
        if (current.length() > 0) result.add(current.toString());
        return result;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(color("&#FFAA00&l[NosmiCustomTalismans] &fКоманды:"));
        sender.sendMessage(color(" &8▪ &#FFAA00/nct создать <айди> \"<название>\" +урон:3 +скорость:30% -хп:2"));
        sender.sendMessage(color(" &8▪ &#FFAA00/nct выдать <айди> [игрок] [кол-во]"));
        sender.sendMessage(color(" &8▪ &#FFAA00/nct список &7— все талисманы"));
        sender.sendMessage(color(" &8▪ &#FFAA00/nct удалить <айди>"));
        sender.sendMessage(color(" &8▪ &#FFAA00/nct релоад"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("nct.admin")) return Collections.emptyList();
        if (args.length == 1) {
            return Arrays.asList("создать", "выдать", "список", "удалить", "релоад");
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("выдать") || args[0].equalsIgnoreCase("удалить"))) {
            ConfigurationSection sec = talismansConfig.getConfigurationSection("talismans");
            if (sec != null) return new ArrayList<>(sec.getKeys(false));
        }
        if (args.length >= 4 && args[0].equalsIgnoreCase("создать")) {
            return Arrays.asList("+урон:3", "+скорость:30%", "-хп:2", "+хп:4", "+броня:5", "+твердость:4", "+скорость_атаки:20%", "+откидывание:50%");
        }
        return Collections.emptyList();
    }

    private Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        Matcher matcher = HEX_PATTERN.matcher(text);
        StringBuilder buffer = new StringBuilder();
        while (matcher.find()) {
            String hex = matcher.group(1);
            StringBuilder replacement = new StringBuilder("§x");
            for (char c : hex.toCharArray()) {
                replacement.append('§').append(c);
            }
            matcher.appendReplacement(buffer, replacement.toString());
        }
        matcher.appendTail(buffer);
        return LegacyComponentSerializer.legacySection().deserialize(buffer.toString().replace('&', '§'));
    }
}
