package org.chat.shulkerDupe;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Map.Entry;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.ShulkerBox;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.jetbrains.annotations.NotNull;

public class ShulkerDupeProPlugin extends JavaPlugin implements Listener {
   private static final Set<Material> PICKAXES;
   private static final Set<Material> INVALID_ATTACHMENT_BLOCKS;
   private File configFile;
   private FileConfiguration config;
   private File playerDataFile;
   private FileConfiguration playerData;
   private File bannedItemsFile;
   private FileConfiguration bannedItemsConfig;
   private final Map<String, Map<String, Integer>> playerBoxCounts = new HashMap();
   private final Map<String, Long> cooldowns = new HashMap();
   private final Set<String> bannedItemFingerprints = new HashSet();

   public void onEnable() {
      try {
         this.initConfig();
         this.initPlayerData();
         this.initBannedItems();
      } catch (Exception var2) {
         this.getLogger().warning("配置加载失败: " + var2.getMessage());
      }

      Bukkit.getPluginManager().registerEvents(this, this);
      (new BukkitRunnable() {
         public void run() {
            long now = System.currentTimeMillis();
            ShulkerDupeProPlugin.this.cooldowns.entrySet().removeIf((entry) -> {
               return (Long)entry.getValue() < now;
            });
         }
      }).runTaskTimer(this, 6000L, 6000L);
      this.getLogger().info("ShulkerDupePro 插件已启用！");
   }

   public void onDisable() {
      this.savePlayerData();
      this.saveBannedItems();
   }

   private void initConfig() throws IOException {
      this.configFile = new File(this.getDataFolder(), "config.yml");
      if (!this.configFile.exists()) {
         if (!this.getDataFolder().exists() && !this.getDataFolder().mkdirs()) {
            throw new IOException("无法创建配置目录");
         }

         this.saveResource("config.yml", false);
      }

      this.config = YamlConfiguration.loadConfiguration(this.configFile);
      this.config.addDefault("dupe-times", 50);
      this.config.addDefault("global-enable", true);
      this.config.addDefault("global-msg", true);
      this.config.addDefault("enable-tip", true);
      this.config.addDefault("cooldown", 5);
      this.config.options().copyDefaults(true);
      this.config.save(this.configFile);
   }

   private void initPlayerData() throws IOException {
      this.playerDataFile = new File(this.getDataFolder(), "playerData.yml");
      if (!this.playerDataFile.exists()) {
         if (!this.getDataFolder().exists() && !this.getDataFolder().mkdirs()) {
            throw new IOException("无法创建数据目录");
         }

         if (!this.playerDataFile.createNewFile()) {
            throw new IOException("无法创建玩家数据文件");
         }
      }

      this.playerData = YamlConfiguration.loadConfiguration(this.playerDataFile);
   }

   private void initBannedItems() {
      this.bannedItemsFile = new File(this.getDataFolder(), "banned_items.yml");
      if (!this.bannedItemsFile.exists()) {
         try {
            if (!this.getDataFolder().exists() && !this.getDataFolder().mkdirs()) {
               this.getLogger().warning("无法创建插件目录");
               return;
            }

            if (!this.bannedItemsFile.createNewFile()) {
               this.getLogger().warning("无法创建黑名单文件");
               return;
            }
         } catch (IOException var2) {
            this.getLogger().log(Level.SEVERE, "无法创建黑名单文件", var2);
         }
      }

      this.bannedItemsConfig = YamlConfiguration.loadConfiguration(this.bannedItemsFile);
      if (this.bannedItemsConfig.contains("banned-items")) {
         this.bannedItemFingerprints.addAll(this.bannedItemsConfig.getStringList("banned-items"));
      }

   }

   private void savePlayerData() {
      try {
         this.playerData.save(this.playerDataFile);
      } catch (Exception var2) {
         this.getLogger().warning("保存玩家数据失败: " + var2.getMessage());
      }

   }

   private void saveBannedItems() {
      if (this.bannedItemsConfig == null) {
         this.getLogger().warning("黑名单配置为空，无法保存");
      } else {
         this.bannedItemsConfig.set("banned-items", new ArrayList(this.bannedItemFingerprints));

         try {
            this.bannedItemsConfig.save(this.bannedItemsFile);
         } catch (IOException var2) {
            this.getLogger().log(Level.SEVERE, "保存黑名单失败", var2);
         }

      }
   }

   private List<ItemStack> getBannedItemsInShulker(Block block) {
      BlockState state = block.getState();
      if (state instanceof ShulkerBox) {
         ShulkerBox shulker = (ShulkerBox)state;
         ArrayList bannedItems = new ArrayList();
         ItemStack[] var5 = shulker.getInventory().getContents();
         int var6 = var5.length;

         for(int var7 = 0; var7 < var6; ++var7) {
            ItemStack item = var5[var7];
            if (this.isItemBanned(item)) {
               bannedItems.add(item);
            }
         }

         return bannedItems;
      } else {
         return Collections.emptyList();
      }
   }

   private String getItemDisplayName(ItemStack item) {
      if (item == null) {
         return "未知物品";
      } else {
         ItemMeta meta = item.getItemMeta();
         return meta != null && meta.hasDisplayName() ? PlainTextComponentSerializer.plainText().serialize((Component)Objects.requireNonNull(meta.displayName())) : item.getType().toString().toLowerCase().replace("_", " ");
      }
   }

   private boolean hasValidAttachment(Block block) {
      BlockFace attachedFace = this.getAttachedFace(block);
      if (attachedFace == null) {
         return false;
      } else {
         Block attachedBlock = block.getRelative(attachedFace);
         Material attachedType = attachedBlock.getType();
         return !INVALID_ATTACHMENT_BLOCKS.contains(attachedType);
      }
   }

   private BlockFace getAttachedFace(Block block) {
      BlockData var3 = block.getBlockData();
      if (var3 instanceof Directional) {
         Directional directional = (Directional)var3;
         return directional.getFacing().getOppositeFace();
      } else {
         return BlockFace.DOWN;
      }
   }

   @EventHandler
   public void onBlockBreak(BlockBreakEvent event) {
      if (!event.isCancelled()) {
         Player player = event.getPlayer();
         Block block = event.getBlock();
         if (this.isShulkerBox(block)) {
            if (player.hasPermission("shulkerdupe.use") || player.isOp()) {
               if (this.config.getBoolean("global-enable", true)) {
                  if (this.isPlayerDupeEnabled(player.getName())) {
                     ItemStack tool = player.getInventory().getItemInMainHand();
                     if (PICKAXES.contains(tool.getType())) {
                        if (this.hasValidAttachment(block)) {
                           if (!this.isInCooldown(player.getName())) {
                              String contentHash = this.getShulkerContentHash(block);
                              if (contentHash != null) {
                                 String playerId = player.getName();
                                 int currentCount = (Integer)((Map)this.playerBoxCounts.computeIfAbsent(playerId, (k) -> {
                                    return new HashMap();
                                 })).getOrDefault(contentHash, 0) + 1;
                                 ((Map)this.playerBoxCounts.get(playerId)).put(contentHash, currentCount);
                                 int requiredCount = this.config.getInt("dupe-times", 50);
                                 if (currentCount >= requiredCount) {
                                    ((Map)this.playerBoxCounts.get(playerId)).put(contentHash, 0);
                                    List<ItemStack> bannedItems = this.getBannedItemsInShulker(block);
                                    if (!bannedItems.isEmpty()) {
                                       player.sendMessage("§c[n+1复制] 该潜影盒包含稀有不可再生物品，无法复制！请移除后再试");
                                       player.sendMessage("§6包含以下禁止物品:");
                                       Iterator var14 = bannedItems.iterator();

                                       while(var14.hasNext()) {
                                          ItemStack bannedItem = (ItemStack)var14.next();
                                          String itemName = this.getItemDisplayName(bannedItem);
                                          player.sendMessage("§7- " + itemName);
                                       }

                                       return;
                                    }

                                    ItemStack dupeBox = this.cloneShulkerBox(block);
                                    if (dupeBox != null) {
                                       if (player.getInventory().firstEmpty() == -1) {
                                          player.sendMessage("§c背包容量不足，无法获得复制的潜影盒！");
                                          return;
                                       }

                                       player.getInventory().addItem(new ItemStack[]{dupeBox});
                                       int total = this.playerData.getInt(playerId + ".DupeCount", 0) + 1;
                                       this.playerData.set(playerId + ".DupeCount", total);
                                       this.savePlayerData();
                                       this.applyCooldown(playerId);
                                       if (this.shouldSendMessage(playerId)) {
                                          int cooldown = this.config.getInt("cooldown", 5);
                                          String timeUnit = cooldown > 0 ? cooldown + "分钟" : "无冷却";
                                          player.sendMessage("§b[n+1复制] §a成功复制! 冷却时间: §e" + timeUnit);
                                       }
                                    }
                                 }

                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private boolean isItemBanned(ItemStack item) {
      if (item != null && item.getType() != Material.AIR) {
         String fingerprint = this.generateItemFingerprint(item);
         return this.bannedItemFingerprints.contains(fingerprint);
      } else {
         return false;
      }
   }

   private String generateItemFingerprint(ItemStack item) {
      StringBuilder fingerprint = new StringBuilder(item.getType().name());
      if (item.hasItemMeta()) {
         ItemMeta meta = item.getItemMeta();
         if (meta.hasEnchants()) {
            List<String> enchants = new ArrayList();
            Iterator var5 = meta.getEnchants().entrySet().iterator();

            while(var5.hasNext()) {
               Entry<Enchantment, Integer> entry = (Entry)var5.next();
               String var10001 = ((Enchantment)entry.getKey()).getKey().getKey();
               enchants.add(var10001 + ":" + String.valueOf(entry.getValue()));
            }

            Collections.sort(enchants);
            var5 = enchants.iterator();

            while(var5.hasNext()) {
               String enchant = (String)var5.next();
               fingerprint.append(";").append(enchant);
            }
         }

         if (meta.hasCustomModelData()) {
            fingerprint.append(";model:").append(meta.getCustomModelData());
         }

         if (meta instanceof PotionMeta) {
            PotionMeta potionMeta = (PotionMeta)meta;
            if (!potionMeta.getCustomEffects().isEmpty()) {
               fingerprint.append(";potion");
            }
         }

         if (meta instanceof SkullMeta) {
            SkullMeta skullMeta = (SkullMeta)meta;
            if (skullMeta.hasOwner()) {
               fingerprint.append(";skull");
            }
         }
      }

      return fingerprint.toString();
   }

   private boolean shouldSendMessage(String playerId) {
      return this.config.getBoolean("enable-tip", true) && this.config.getBoolean("global-msg", true) && this.isPlayerMsgEnabled(playerId);
   }

   private void applyCooldown(String playerId) {
      int cooldownMinutes = this.config.getInt("cooldown", 5);
      if (cooldownMinutes > 0) {
         long cooldownEnd = System.currentTimeMillis() + (long)(cooldownMinutes * 60) * 1000L;
         this.cooldowns.put(playerId, cooldownEnd);
      }

   }

   private boolean isInCooldown(String playerId) {
      int cooldownConfig = this.config.getInt("cooldown", 5);
      if (cooldownConfig <= 0) {
         return false;
      } else {
         Long endTime = (Long)this.cooldowns.get(playerId);
         if (endTime == null) {
            return false;
         } else {
            return System.currentTimeMillis() < endTime;
         }
      }
   }

   private String getShulkerContentHash(Block block) {
      BlockState state = block.getState();
      if (!(state instanceof ShulkerBox)) {
         return null;
      } else {
         ShulkerBox shulker = (ShulkerBox)state;
         ArrayList items = new ArrayList();
         ItemStack[] var5 = shulker.getInventory().getContents();
         int var6 = var5.length;

         for(int var7 = 0; var7 < var6; ++var7) {
            ItemStack item = var5[var7];
            if (item != null && item.getType() != Material.AIR) {
               items.add(item);
            }
         }

         items.sort(Comparator.comparing((a) -> {
            return a.getType().name();
         }).thenComparingInt(ItemStack::getAmount));
         StringBuilder signature = new StringBuilder();
         if (shulker.customName() != null) {
            signature.append(PlainTextComponentSerializer.plainText().serialize((Component)Objects.requireNonNull(shulker.customName())));
         }

         Iterator var10 = items.iterator();

         while(var10.hasNext()) {
            ItemStack item = (ItemStack)var10.next();
            signature.append(item.getType()).append(item.getAmount());
         }

         return String.valueOf(signature.toString().hashCode());
      }
   }

   private ItemStack cloneShulkerBox(Block block) {
      BlockState state = block.getState();
      if (state instanceof ShulkerBox) {
         ShulkerBox src = (ShulkerBox)state;
         ItemStack result = new ItemStack(block.getType(), 1);
         BlockStateMeta meta = (BlockStateMeta)result.getItemMeta();
         ShulkerBox itemBox = (ShulkerBox)meta.getBlockState();
         itemBox.getInventory().setContents(src.getInventory().getContents());
         itemBox.update();
         meta.setBlockState(itemBox);
         Component nameComponent = src.customName();
         if (nameComponent != null) {
            meta.displayName(nameComponent);
         }

         result.setItemMeta(meta);
         return result;
      } else {
         return null;
      }
   }

   private boolean isPlayerDupeEnabled(String playerId) {
      return this.playerData.getBoolean(playerId + ".Enable", true);
   }

   private boolean isPlayerMsgEnabled(String playerId) {
      return this.playerData.getBoolean(playerId + ".Msg", true);
   }

   public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, @NotNull String[] args) {
      if (!cmd.getName().equalsIgnoreCase("sd")) {
         return false;
      } else {
         boolean isAdmin = sender.hasPermission("shulkerdupe.admin") || sender.isOp();
         if (args.length == 0) {
            this.showHelp(sender);
            return true;
         } else {
            String subCmd = args[0].toLowerCase();
            byte var9 = -1;
            switch(subCmd.hashCode()) {
            case -934610812:
               if (subCmd.equals("remove")) {
                  var9 = 5;
               }
               break;
            case 3551:
               if (subCmd.equals("on")) {
                  var9 = 1;
               }
               break;
            case 96417:
               if (subCmd.equals("add")) {
                  var9 = 4;
               }
               break;
            case 108417:
               if (subCmd.equals("msg")) {
                  var9 = 3;
               }
               break;
            case 109935:
               if (subCmd.equals("off")) {
                  var9 = 2;
               }
               break;
            case 3237038:
               if (subCmd.equals("info")) {
                  var9 = 0;
               }
               break;
            case 3322014:
               if (subCmd.equals("list")) {
                  var9 = 6;
               }
            }

            switch(var9) {
            case 0:
            case 1:
            case 2:
            case 3:
               if (!(sender instanceof Player)) {
                  sender.sendMessage("§c该命令只能由玩家执行!");
                  return true;
               }

               Player player = (Player)sender;
               if (!player.hasPermission("shulkerdupe.use") && !player.isOp()) {
                  sender.sendMessage("§c你没有权限使用此命令!");
                  return true;
               }

               this.handlePlayerCommands(sender, player.getName(), subCmd);
               break;
            case 4:
            case 5:
            case 6:
               if (isAdmin) {
                  this.handleAdminCommands(sender, args);
               } else {
                  sender.sendMessage("§c你没有权限执行该命令!");
               }
               break;
            default:
               if (isAdmin) {
                  this.handleAdminCommands(sender, args);
               } else {
                  this.showHelp(sender);
               }
            }

            return true;
         }
      }
   }

   private void handlePlayerCommands(CommandSender sender, String playerId, String cmd) {
      byte var5 = -1;
      switch(cmd.hashCode()) {
      case 3551:
         if (cmd.equals("on")) {
            var5 = 1;
         }
         break;
      case 108417:
         if (cmd.equals("msg")) {
            var5 = 3;
         }
         break;
      case 109935:
         if (cmd.equals("off")) {
            var5 = 2;
         }
         break;
      case 3237038:
         if (cmd.equals("info")) {
            var5 = 0;
         }
      }

      switch(var5) {
      case 0:
         this.handleInfoCommand(sender, playerId);
         break;
      case 1:
      case 2:
         this.handleToggleCommand(sender, playerId, cmd);
         break;
      case 3:
         this.handleMsgToggle(sender, playerId);
      }

   }

   private void showHelp(CommandSender sender) {
      sender.sendMessage("§6==== §bShulkerDupePro §6====\n§e/sd info §7- 查询你的复制数量\n§e/sd on|off §7- 开启/关闭个人复制\n§e/sd msg §7- 切换复制提示\n§e/sd add §7- 添加手中物品到黑名单(管理)\n§e/sd remove §7- 移除手中物品从黑名单(管理)\n§e/sd list §7- 列出黑名单物品(管理)\n§e/sd reload|clear|dupe|msg §7- 管理命令");
   }

   private void handleInfoCommand(CommandSender sender, String playerId) {
      int count = this.playerData.getInt(playerId + ".DupeCount", 0);
      sender.sendMessage("§e你的潜影盒复制总数: §b" + count);
      if (this.isInCooldown(playerId)) {
         long remainingMillis = (Long)this.cooldowns.get(playerId) - System.currentTimeMillis();
         long minutes = remainingMillis / 60000L;
         long seconds = remainingMillis % 60000L / 1000L;
         sender.sendMessage("§e冷却剩余时间: §c" + minutes + "分" + seconds + "秒");
      } else {
         sender.sendMessage("§e冷却状态: §a无冷却");
      }

   }

   private void handleToggleCommand(CommandSender sender, String playerId, String arg) {
      boolean enable = arg.equalsIgnoreCase("on");
      this.playerData.set(playerId + ".Enable", enable);
      this.savePlayerData();
      sender.sendMessage("§b[n+1复制] 复制功能 " + (enable ? "§a已开启!" : "§c已关闭!"));
   }

   private void handleMsgToggle(CommandSender sender, String playerId) {
      boolean current = this.isPlayerMsgEnabled(playerId);
      this.playerData.set(playerId + ".Msg", !current);
      this.savePlayerData();
      sender.sendMessage("§b[n+1复制] 复制提示 " + (!current ? "§a已启用!" : "§c已关闭!"));
   }

   private void handleAdminCommands(CommandSender sender, String[] args) {
      if (args.length < 1) {
         this.showHelp(sender);
      } else {
         String subCmd = args[0].toLowerCase();
         byte var5 = -1;
         switch(subCmd.hashCode()) {
         case -934641255:
            if (subCmd.equals("reload")) {
               var5 = 0;
            }
            break;
         case -934610812:
            if (subCmd.equals("remove")) {
               var5 = 5;
            }
            break;
         case 96417:
            if (subCmd.equals("add")) {
               var5 = 4;
            }
            break;
         case 108417:
            if (subCmd.equals("msg")) {
               var5 = 3;
            }
            break;
         case 3095110:
            if (subCmd.equals("dupe")) {
               var5 = 2;
            }
            break;
         case 3322014:
            if (subCmd.equals("list")) {
               var5 = 6;
            }
            break;
         case 94746189:
            if (subCmd.equals("clear")) {
               var5 = 1;
            }
         }

         switch(var5) {
         case 0:
            this.reloadConfigs(sender);
            break;
         case 1:
            this.clearData(sender, args);
            break;
         case 2:
            this.toggleGlobalDupe(sender, args);
            break;
         case 3:
            this.toggleGlobalMsg(sender, args);
            break;
         case 4:
            this.handleAddBannedItem(sender);
            break;
         case 5:
            this.handleRemoveBannedItem(sender);
            break;
         case 6:
            this.handleListBannedItems(sender);
            break;
         default:
            sender.sendMessage("§c未知命令, 输入 /sd 查看帮助");
         }

      }
   }

   private void handleAddBannedItem(CommandSender sender) {
      if (sender instanceof Player) {
         Player player = (Player)sender;
         ItemStack item = player.getInventory().getItemInMainHand();
         if (item.getType() == Material.AIR) {
            player.sendMessage("§c你手上没有物品！");
         } else {
            String fingerprint = this.generateItemFingerprint(item);
            if (this.bannedItemFingerprints.contains(fingerprint)) {
               player.sendMessage("§a该物品已在黑名单中！");
            } else {
               this.bannedItemFingerprints.add(fingerprint);
               this.saveBannedItems();
               player.sendMessage("§a物品已添加到黑名单！");
            }

         }
      } else {
         sender.sendMessage("§c只有玩家才能执行此命令！");
      }
   }

   private void handleRemoveBannedItem(CommandSender sender) {
      if (sender instanceof Player) {
         Player player = (Player)sender;
         ItemStack item = player.getInventory().getItemInMainHand();
         if (item.getType() == Material.AIR) {
            player.sendMessage("§c你手上没有物品！");
         } else {
            String fingerprint = this.generateItemFingerprint(item);
            if (this.bannedItemFingerprints.contains(fingerprint)) {
               this.bannedItemFingerprints.remove(fingerprint);
               this.saveBannedItems();
               player.sendMessage("§a物品已从黑名单移除！");
            } else {
               player.sendMessage("§c该物品不在黑名单中！");
            }

         }
      } else {
         sender.sendMessage("§c只有玩家才能执行此命令！");
      }
   }

   private void handleListBannedItems(CommandSender sender) {
      if (this.bannedItemFingerprints.isEmpty()) {
         sender.sendMessage("§e黑名单中没有任何物品");
      } else {
         sender.sendMessage("§6==== §bn+1复制黑名单物品 §6====");
         int count = 1;
         Iterator var3 = this.bannedItemFingerprints.iterator();

         while(var3.hasNext()) {
            String fingerprint = (String)var3.next();

            try {
               String[] parts = fingerprint.split(";");
               Material material = Material.valueOf(parts[0]);
               StringBuilder itemInfo = new StringBuilder("§e" + count + ". §f" + String.valueOf(material));

               for(int i = 1; i < parts.length; ++i) {
                  if (parts[i].contains(":")) {
                     String[] enchantParts = parts[i].split(":");
                     itemInfo.append(" §7[").append(enchantParts[0]).append(":").append(enchantParts[1]).append("]");
                  } else if (parts[i].startsWith("model:")) {
                     itemInfo.append(" §7[模型:").append(parts[i].substring(6)).append("]");
                  } else if (parts[i].equals("potion")) {
                     itemInfo.append(" §7[药水]");
                  } else if (parts[i].equals("skull")) {
                     itemInfo.append(" §7[头颅]");
                  }
               }

               sender.sendMessage(itemInfo.toString());
               ++count;
            } catch (Exception var10) {
            }
         }

      }
   }

   private void reloadConfigs(CommandSender sender) {
      try {
         this.config = YamlConfiguration.loadConfiguration(this.configFile);
         this.playerData = YamlConfiguration.loadConfiguration(this.playerDataFile);
         this.bannedItemsConfig = YamlConfiguration.loadConfiguration(this.bannedItemsFile);
         this.bannedItemFingerprints.clear();
         this.bannedItemFingerprints.addAll(this.bannedItemsConfig.getStringList("banned-items"));
         sender.sendMessage("§a配置和玩家数据已重载!");
      } catch (Exception var3) {
         sender.sendMessage("§c重载失败: " + var3.getMessage());
      }

   }

   private void clearData(CommandSender sender, String[] args) {
      if (args.length == 1) {
         this.playerData = new YamlConfiguration();
         this.savePlayerData();
         this.playerBoxCounts.clear();
         this.cooldowns.clear();
         sender.sendMessage("§a已清空全部玩家数据!");
      } else if (args.length == 2) {
         String target = args[1];
         this.playerData.set(target, (Object)null);
         this.savePlayerData();
         this.playerBoxCounts.remove(target);
         this.cooldowns.remove(target);
         sender.sendMessage("§a已清空玩家 " + target + " 的数据!");
      } else {
         sender.sendMessage("§c用法: /sd clear [玩家]");
      }

   }

   private void toggleGlobalDupe(CommandSender sender, String[] args) {
      if (args.length == 2) {
         boolean enable = args[1].equalsIgnoreCase("on");
         this.config.set("global-enable", enable);

         try {
            this.config.save(this.configFile);
            sender.sendMessage("§a全服复制功能已" + (enable ? "§a开启" : "§c关闭"));
         } catch (Exception var5) {
            sender.sendMessage("§c保存失败: " + var5.getMessage());
         }
      } else {
         sender.sendMessage("§c用法: /sd dupe on/off");
      }

   }

   private void toggleGlobalMsg(CommandSender sender, String[] args) {
      if (args.length == 2) {
         boolean enable = args[1].equalsIgnoreCase("on");
         this.config.set("global-msg", enable);

         try {
            this.config.save(this.configFile);
            sender.sendMessage("§a全服消息提示已" + (enable ? "§a开启" : "§c关闭"));
         } catch (Exception var5) {
            sender.sendMessage("§c保存失败: " + var5.getMessage());
         }
      } else {
         sender.sendMessage("§c用法: /sd msg on/off");
      }

   }

   private boolean isShulkerBox(Block block) {
      if (block == null) {
         return false;
      } else {
         String typeName = block.getType().toString();
         return "SHULKER_BOX".equals(typeName) || typeName.endsWith("_SHULKER_BOX");
      }
   }

   static {
      PICKAXES = new HashSet(Arrays.asList(Material.WOODEN_PICKAXE, Material.STONE_PICKAXE, Material.IRON_PICKAXE, Material.GOLDEN_PICKAXE, Material.DIAMOND_PICKAXE, Material.NETHERITE_PICKAXE));
      INVALID_ATTACHMENT_BLOCKS = new HashSet(Arrays.asList(Material.AIR, Material.WATER, Material.LAVA));
   }
}
