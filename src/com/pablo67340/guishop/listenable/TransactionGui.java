package com.pablo67340.guishop.listenable;

import com.cryptomorin.xseries.XEnchantment;
import com.cryptomorin.xseries.XMaterial;
import com.cryptomorin.xseries.XSound;
import com.pablo67340.guishop.GUIShop;
import com.pablo67340.guishop.config.Config;
import com.pablo67340.guishop.definition.Item;
import com.pablo67340.guishop.definition.ItemType;
import com.pablo67340.guishop.definition.PotionInfo;
import com.pablo67340.guishop.gui.SimpleGui;
import com.pablo67340.guishop.statistics.StatisticsManager;
import com.pablo67340.guishop.util.NameUtil;
import com.pablo67340.guishop.util.PDCUtil;
import com.pablo67340.guishop.util.SchedulerUtil;
import com.pablo67340.guishop.util.SkullCreator;
import com.pablo67340.guishop.util.StringUtil;
import lombok.Getter;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.math.BigDecimal;
import java.util.*;

public class TransactionGui {

    private final Item item;
    private SimpleGui GUI;
    private final Shop currentShop;

    @Getter
    private final Player player;

    private boolean clickedBack = false;
    private final int returnPage;

    private int guiRows = 3;
    private int sellSlot1 = -1, sellSlot2 = -1, sellSlot3 = -1;
    private int buySlot1 = -1, buySlot2 = -1, buySlot3 = -1;
    private int itemDisplaySlot = -1;
    private int playerHeadSlot = -1;
    private int backButtonSlot = -1;

    private int selectedQuantity = 1;

    private List<Integer> getQuantitiesList() {
        int maxStackSize = getItemMaxStackSize();
        if (maxStackSize >= 64) {
            List<Integer> list = new ArrayList<>();
            for (int q : Config.getTransactionGuiConfig().getQuantities()) {
                list.add(q);
            }
            return list;
        } else if (maxStackSize == 1) {
            return Arrays.asList(1, 1, 1);
        } else {
            int half = Math.max(1, maxStackSize / 2);
            return Arrays.asList(1, half, maxStackSize);
        }
    }

    private int getItemMaxStackSize() {
        if (item == null || item.getMaterial() == null) {
            return 64;
        }
        try {
            Optional<XMaterial> material = XMaterial.matchXMaterial(item.getMaterial());
            if (material.isPresent() && material.get().parseMaterial() != null) {
                return Math.max(1, material.get().parseMaterial().getMaxStackSize());
            }
        } catch (Exception ignored) {
        }
        return 64;
    }

    private boolean isStackableBuyable() {
        boolean fixedQty = item.getQuantityValue() != null && item.getQuantityValue().getQuantity() > -1;
        return item.hasBuyPrice() && getItemMaxStackSize() > 1 && !fixedQty;
    }

    private void loadSlotPositions() {
        org.bukkit.configuration.file.FileConfiguration config =
            GUIShop.getINSTANCE().getConfigManager().getTransactionConfig();

        guiRows = config.getInt("rows", 3);

        org.bukkit.configuration.ConfigurationSection layout = config.getConfigurationSection("layout");
        if (layout == null) {
            sellSlot3 = 10; sellSlot2 = 11; sellSlot1 = 12;
            itemDisplaySlot = 13;
            buySlot1 = 14; buySlot2 = 15; buySlot3 = 16;
            playerHeadSlot = 18;
            backButtonSlot = 26;
            return;
        }

        for (String slotKey : layout.getKeys(false)) {
            int slot;
            try {
                slot = Integer.parseInt(slotKey);
            } catch (NumberFormatException e) {
                continue;
            }

            String type = layout.getString(slotKey + ".type", "DUMMY");
            switch (type.toUpperCase()) {
                case "ITEM_DISPLAY" -> itemDisplaySlot = slot;
                case "BUY_1" -> buySlot1 = slot;
                case "BUY_2" -> buySlot2 = slot;
                case "BUY_3" -> buySlot3 = slot;
                case "SELL_1" -> sellSlot1 = slot;
                case "SELL_2" -> sellSlot2 = slot;
                case "SELL_3" -> sellSlot3 = slot;
                case "BACK" -> backButtonSlot = slot;
                case "PLAYER_HEAD" -> playerHeadSlot = slot;
            }
        }
    }

    public TransactionGui(Item item, Shop shop, Player player) {
        this.item = item;
        this.currentShop = shop;
        this.player = player;
        this.returnPage = shop.getCurrentPage();

        int max = getItemMaxStackSize();
        if (item.getQuantityValue() != null && item.getQuantityValue().getQuantity() > 0) {
            this.selectedQuantity = Math.max(1, Math.min(item.getQuantityValue().getQuantity(), max));
        }
    }

    public void open() {
        GUI.setCloseHandler(this::onClose);
        GUI.setTopClickHandler(this::onClick);
        GUI.setBottomClickHandler(event -> event.setCancelled(true));
        GUI.show(player);
    }

    public TransactionGui loadInventory() {
        loadSlotPositions();

        String itemName = item.hasShopName()
            ? ChatColor.translateAlternateColorCodes('&', item.getShopName())
            : NameUtil.formatMaterialName(item.getMaterial());

        org.bukkit.configuration.file.FileConfiguration transConfig =
            GUIShop.getINSTANCE().getConfigManager().getTransactionConfig();
        String title = transConfig.getString("title", Config.getTitlesConfig().getTransactionTitle());
        title = title.replace("%item%", itemName);

        GUI = new SimpleGui(guiRows, ChatColor.translateAlternateColorCodes('&', title));

        renderAll();
        return this;
    }
    private void renderAll() {
        int maxStack = getItemMaxStackSize();
        selectedQuantity = Math.max(1, Math.min(selectedQuantity, maxStack));

        List<Integer> dynamicSlots = Arrays.asList(sellSlot1, sellSlot2, sellSlot3, buySlot1, buySlot2, buySlot3, itemDisplaySlot);
        for (int s : dynamicSlots) {
            if (s >= 0) {
                GUI.setItem(s, new ItemStack(Material.AIR));
            }
        }

        loadDummyItems();

        if (itemDisplaySlot >= 0) {
            GUI.setItem(itemDisplaySlot, createDisplayItem());
        }

        if (isStackableBuyable() && selectedQuantity > 1) {
            createDecreaseButtons();
        } else if (item.hasSellPrice()) {
            createSellButtons();
        } else {
            createNotSellableIndicator();
        }

        if (item.hasBuyPrice()) {
            if (isStackableBuyable()) {
                createBuyAdjustButtons();
            }
        } else {
            createNotBuyableIndicator();
        }

        if (playerHeadSlot >= 0) {
            createPlayerHead();
        }

        if (backButtonSlot >= 0) {
            GUI.setItem(backButtonSlot, createBackButton());
        }
    }

    private ItemStack createAdjustButton(XMaterial mat, String name, String loreLine) {
        ItemStack btn = mat.parseItem();
        ItemMeta meta = btn.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.setLore(Collections.singletonList(ChatColor.translateAlternateColorCodes('&', loreLine)));
        meta.getPersistentDataContainer().set(PDCUtil.KEY_GUI_ELEMENT, PersistentDataType.STRING, "true");
        btn.setItemMeta(meta);
        return btn;
    }

    private void createDecreaseButtons() {
        if (sellSlot1 >= 0 && selectedQuantity > 1) {
            GUI.setItem(sellSlot1, createAdjustButton(XMaterial.RED_STAINED_GLASS_PANE, "&c&l-1", "&7Decrease quantity by &f1"));
        }
        if (sellSlot2 >= 0 && selectedQuantity > 10) {
            GUI.setItem(sellSlot2, createAdjustButton(XMaterial.RED_STAINED_GLASS_PANE, "&c&l-10", "&7Decrease quantity by &f10"));
        }
        if (sellSlot3 >= 0 && selectedQuantity > 1) {
            GUI.setItem(sellSlot3, createAdjustButton(XMaterial.RED_STAINED_GLASS_PANE, "&c&lSet 1", "&7Reset quantity to &f1"));
        }
    }

    private void createBuyAdjustButtons() {
        int maxStack = getItemMaxStackSize();
        if (selectedQuantity >= maxStack) {
            return;
        }
        if (buySlot1 >= 0) {
            GUI.setItem(buySlot1, createAdjustButton(XMaterial.LIME_STAINED_GLASS_PANE, "&a&l+1", "&7Add &f1 &7to quantity"));
        }
        if (buySlot2 >= 0) {
            GUI.setItem(buySlot2, createAdjustButton(XMaterial.LIME_STAINED_GLASS_PANE, "&a&l+10", "&7Add &f10 &7to quantity"));
        }
        if (buySlot3 >= 0) {
            GUI.setItem(buySlot3, createAdjustButton(XMaterial.LIME_STAINED_GLASS_PANE, "&a&l+" + maxStack, "&7Add &f" + maxStack + " &7(max stack)"));
        }
    }

    private void loadDummyItems() {
        org.bukkit.configuration.file.FileConfiguration config =
            GUIShop.getINSTANCE().getConfigManager().getTransactionConfig();
        org.bukkit.configuration.ConfigurationSection layout = config.getConfigurationSection("layout");

        if (layout == null) return;

        for (String slotKey : layout.getKeys(false)) {
            int slot;
            try {
                slot = Integer.parseInt(slotKey);
            } catch (NumberFormatException e) {
                continue;
            }

            String type = layout.getString(slotKey + ".type", "DUMMY");
            if (!"DUMMY".equalsIgnoreCase(type)) continue;

            String materialStr = layout.getString(slotKey + ".id", "BLACK_STAINED_GLASS_PANE");
            String name = layout.getString(slotKey + ".name", " ");
            List<String> lore = layout.getStringList(slotKey + ".lore");

            XMaterial xMat = XMaterial.matchXMaterial(materialStr).orElse(XMaterial.BLACK_STAINED_GLASS_PANE);
            ItemStack dummyItem = xMat.parseItem();
            ItemMeta meta = dummyItem.getItemMeta();
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            if (!lore.isEmpty()) {
                List<String> coloredLore = new ArrayList<>();
                for (String line : lore) {
                    coloredLore.add(ChatColor.translateAlternateColorCodes('&', line));
                }
                meta.setLore(coloredLore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            dummyItem.setItemMeta(meta);

            PDCUtil.setString(dummyItem, PDCUtil.KEY_GUI_ELEMENT, "true");
            GUI.setItem(slot, dummyItem);
        }
    }

    private ItemStack createDisplayItem() {
        ItemStack itemStack = XMaterial.matchXMaterial(item.getMaterial()).get().parseItem();

        if (item.hasPotion()) {
            PotionInfo pi = item.getPotionInfo();
            if (pi.getSplash()) {
                itemStack = new ItemStack(Material.SPLASH_POTION);
            }
            PotionMeta pm = (PotionMeta) itemStack.getItemMeta();
            try {
                pm.addCustomEffect(new PotionEffect(PotionEffectType.getByName(pi.getType()),
                    pi.getUpgraded() ? 2 : 1, pi.getExtended() ? 1 : 0), pi.getSplash());
            } catch (IllegalArgumentException ignored) {}
            itemStack.setItemMeta(pm);
        }

        itemStack.setAmount(selectedQuantity);
        ItemMeta itemMeta = itemStack.getItemMeta();
        List<String> lore = new ArrayList<>();

        if (item.hasBuyPrice()) {
            lore.add(ChatColor.translateAlternateColorCodes('&', "&7Quantity: &e" + selectedQuantity));
            lore.add(item.getBuyLore(selectedQuantity));
            lore.add(ChatColor.translateAlternateColorCodes('&', "&a&lClick item to confirm purchase!"));
        }
        if (item.hasSellPrice()) {
            lore.add(item.getSellLore(1));
        }

        if (item.hasShopLore()) {
            item.getShopLore().forEach(str -> lore.add(ChatColor.translateAlternateColorCodes('&', str)));
        }

        itemMeta.setLore(lore);

        if (item.hasShopName()) {
            itemMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', item.getShopName()));
        } else if (Item.isSpawnerItem(itemStack)) {
            String mobName = item.getMobType();
            mobName = mobName.toLowerCase();
            mobName = mobName.substring(0, 1).toUpperCase() + mobName.substring(1).replace("_", " ");
            itemMeta.setDisplayName(mobName + " Spawner");
        }

        if (item.hasCustomModelID()) {
            itemMeta.setCustomModelData(item.getCustomModelData());
        }

        if (item.hasItemFlags()) {
            for (String flag : item.getItemFlags()) {
                itemMeta.addItemFlags(ItemFlag.valueOf(flag));
            }
        }

        if (item.hasEnchantments()) {
            if (itemStack.getType() == Material.ENCHANTED_BOOK) {
                EnchantmentStorageMeta meta = (EnchantmentStorageMeta) itemMeta;
                for (String enc : item.getEnchantments()) {
                    String enchantment = StringUtil.substringBefore(enc, ":");
                    String level = StringUtil.substringAfter(enc, ":");
                    try {
                        meta.addStoredEnchant(XEnchantment.matchXEnchantment(enchantment).get().getEnchant(),
                            Integer.parseInt(level), true);
                    } catch (Exception ignored) {}
                }
                itemStack.setItemMeta(meta);
            } else {
                for (String enc : item.getEnchantments()) {
                    String enchantment = StringUtil.substringBefore(enc, ":");
                    String level = StringUtil.substringAfter(enc, ":");
                    try {
                        itemMeta.addEnchant(XEnchantment.matchXEnchantment(enchantment).get().getEnchant(),
                            Integer.parseInt(level), true);
                    } catch (Exception ignored) {}
                }
                itemStack.setItemMeta(itemMeta);
            }
        } else {
            itemStack.setItemMeta(itemMeta);
        }

        if (itemStack.getType() == XMaterial.matchXMaterial("PLAYER_HEAD").get().parseMaterial() && item.hasSkullUUID()) {
            itemStack = SkullCreator.itemFromBase64(itemStack, SkullCreator.getBase64FromUUID(item.getSkullUUID()), item.getSkullUUID());
        }

        if (item.hasNBT()) {
            PDCUtil.setString(itemStack, PDCUtil.KEY_CUSTOM_NBT, item.getNBT());
        }

        return itemStack;
    }
    private void createSellButtons() {
        org.bukkit.configuration.file.FileConfiguration transConfig =
            GUIShop.getINSTANCE().getConfigManager().getTransactionConfig();
        String buttonName = transConfig.getString("buttons.sell.name",
            Config.getTitlesConfig().getTransactionSellButton());
        List<String> buttonLoreTemplate = transConfig.getStringList("buttons.sell.lore");
        if (buttonLoreTemplate.isEmpty()) {
            buttonLoreTemplate = List.of(Config.getTitlesConfig().getTransactionSellLore());
        }

        List<Integer> sellSlots = Arrays.asList(sellSlot1, sellSlot2, sellSlot3);
        List<Integer> quantities = getQuantitiesList();

        for (int i = 0; i < quantities.size(); i++) {
            int slot = sellSlots.get(i);
            if (slot < 0) continue;

            int quantity = quantities.get(i);
            ItemStack sellButton = Config.getTransactionGuiConfig().getSellMaterial().parseItem();
            sellButton.setAmount(Math.min(quantity, 64));

            ItemMeta meta = sellButton.getItemMeta();
            String sellPrice = GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-prefix")
                + GUIShop.getINSTANCE().getMiscUtils().economyFormat(item.calculateSellPrice(quantity))
                + GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-suffix");

            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                buttonName.replace("%amount%", String.valueOf(quantity))));

            List<String> lore = new ArrayList<>();
            for (String line : buttonLoreTemplate) {
                lore.add(ChatColor.translateAlternateColorCodes('&',
                    line.replace("%amount%", String.valueOf(quantity))
                        .replace("%price%", sellPrice)));
            }
            meta.setLore(lore);

            sellButton.setItemMeta(meta);
            PDCUtil.setString(sellButton, PDCUtil.KEY_GUI_ELEMENT, "true");
            GUI.setItem(slot, sellButton);
        }
    }

    private void createNotSellableIndicator() {
        org.bukkit.configuration.file.FileConfiguration transConfig =
            GUIShop.getINSTANCE().getConfigManager().getTransactionConfig();
        String indicatorName = transConfig.getString("buttons.not-sellable.name",
            Config.getTitlesConfig().getTransactionNotSellable());
        List<String> indicatorLore = transConfig.getStringList("buttons.not-sellable.lore");

        ItemStack notSellable = Config.getTransactionGuiConfig().getNotSellableMaterial().parseItem();
        ItemMeta meta = notSellable.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', indicatorName));
        if (!indicatorLore.isEmpty()) {
            List<String> coloredLore = new ArrayList<>();
            for (String line : indicatorLore) {
                coloredLore.add(ChatColor.translateAlternateColorCodes('&', line));
            }
            meta.setLore(coloredLore);
        }
        notSellable.setItemMeta(meta);
        PDCUtil.setString(notSellable, PDCUtil.KEY_GUI_ELEMENT, "true");

        if (sellSlot2 >= 0) GUI.setItem(sellSlot2, notSellable);
        else if (sellSlot1 >= 0) GUI.setItem(sellSlot1, notSellable);
        else if (sellSlot3 >= 0) GUI.setItem(sellSlot3, notSellable);
    }

    private void createNotBuyableIndicator() {
        org.bukkit.configuration.file.FileConfiguration transConfig =
            GUIShop.getINSTANCE().getConfigManager().getTransactionConfig();
        String indicatorName = transConfig.getString("buttons.not-buyable.name",
            Config.getTitlesConfig().getTransactionNotBuyable());
        List<String> indicatorLore = transConfig.getStringList("buttons.not-buyable.lore");

        ItemStack notBuyable = Config.getTransactionGuiConfig().getNotBuyableMaterial().parseItem();
        ItemMeta meta = notBuyable.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', indicatorName));
        if (!indicatorLore.isEmpty()) {
            List<String> coloredLore = new ArrayList<>();
            for (String line : indicatorLore) {
                coloredLore.add(ChatColor.translateAlternateColorCodes('&', line));
            }
            meta.setLore(coloredLore);
        }
        notBuyable.setItemMeta(meta);
        PDCUtil.setString(notBuyable, PDCUtil.KEY_GUI_ELEMENT, "true");

        if (buySlot2 >= 0) GUI.setItem(buySlot2, notBuyable);
        else if (buySlot1 >= 0) GUI.setItem(buySlot1, notBuyable);
        else if (buySlot3 >= 0) GUI.setItem(buySlot3, notBuyable);
    }

    private void createPlayerHead() {
        if (playerHeadSlot < 0) return;

        ItemStack playerHead = XMaterial.PLAYER_HEAD.parseItem();
        SkullMeta skullMeta = (SkullMeta) playerHead.getItemMeta();
        skullMeta.setOwningPlayer(player);

        double balance = GUIShop.getINSTANCE().getMiscUtils().getECONOMY().getBalance(player);
        String formattedBalance = GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-prefix")
            + GUIShop.getINSTANCE().getMiscUtils().economyFormat(BigDecimal.valueOf(balance))
            + GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-suffix");

        skullMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
            Config.getTitlesConfig().getTransactionBalanceTitle().replace("%player%", player.getName())));

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&',
            Config.getTitlesConfig().getTransactionBalanceLore().replace("%balance%", formattedBalance)));
        skullMeta.setLore(lore);

        playerHead.setItemMeta(skullMeta);
        PDCUtil.setString(playerHead, PDCUtil.KEY_GUI_ELEMENT, "true");
        GUI.setItem(playerHeadSlot, playerHead);
    }

    private ItemStack createBackButton() {
        ItemStack backButton = XMaterial.RED_STAINED_GLASS_PANE.parseItem();
        ItemMeta meta = backButton.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lBack"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Return to shop"));
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(PDCUtil.KEY_GUI_ELEMENT, PersistentDataType.STRING, "true");
        meta.getPersistentDataContainer().set(PDCUtil.KEY_ITEM_TYPE, PersistentDataType.STRING, ItemType.BACK.name());
        backButton.setItemMeta(meta);
        return backButton;
    }
    private void onClick(InventoryClickEvent e) {
        e.setCancelled(true);

        if (e.getClick() == ClickType.valueOf("SWAP_OFFHAND")) {
            return;
        }

        int slot = e.getSlot();
        List<Integer> quantities = getQuantitiesList();
        int maxStack = getItemMaxStackSize();

        if (slot == backButtonSlot && backButtonSlot >= 0) {
            clickedBack = true;
            currentShop.refreshDynamicPrices();
            currentShop.openAtPage(player, returnPage);
            return;
        }

        if (slot == itemDisplaySlot && itemDisplaySlot >= 0 && item.hasBuyPrice()) {
            int safeQty = Math.max(1, Math.min(selectedQuantity, maxStack));
            buy(safeQty);
            return;
        }

        if (isStackableBuyable()) {
            if (slot == buySlot1 && selectedQuantity < maxStack) {
                selectedQuantity = Math.min(maxStack, selectedQuantity + 1);
                renderAll();
                GUI.update();
                return;
            } else if (slot == buySlot2 && selectedQuantity < maxStack) {
                selectedQuantity = Math.min(maxStack, selectedQuantity + 10);
                renderAll();
                GUI.update();
                return;
            } else if (slot == buySlot3 && selectedQuantity < maxStack) {
                selectedQuantity = Math.min(maxStack, selectedQuantity + maxStack);
                renderAll();
                GUI.update();
                return;
            }

            if (selectedQuantity > 1) {
                if (slot == sellSlot1) {
                    selectedQuantity = Math.max(1, selectedQuantity - 1);
                    renderAll();
                    GUI.update();
                    return;
                } else if (slot == sellSlot2 && selectedQuantity > 10) {
                    selectedQuantity = Math.max(1, selectedQuantity - 10);
                    renderAll();
                    GUI.update();
                    return;
                } else if (slot == sellSlot3) {
                    selectedQuantity = 1;
                    renderAll();
                    GUI.update();
                    return;
                }
            }
        }

        if (item.hasSellPrice() && (!isStackableBuyable() || selectedQuantity == 1)) {
            if (slot == sellSlot1) {
                sell(quantities.get(0));
                return;
            } else if (slot == sellSlot2) {
                sell(quantities.get(1));
                return;
            } else if (slot == sellSlot3) {
                sell(quantities.get(2));
                return;
            }
        }
    }

    private void onClose(InventoryCloseEvent e) {
        if (clickedBack) {
            clickedBack = false;
            return;
        }

        if ((!Config.isDisableEscapeBack() || !Config.isDisableEscapeBackQuantity()) && !GUIShop.getINSTANCE().isReload) {
            SchedulerUtil.runAtEntityLater(player, () -> {
                currentShop.refreshDynamicPrices();
                currentShop.openAtPage(player, returnPage);
            }, 1L);
        }
    }
    private void sell(int quantity) {
        if (!GUIShop.getINSTANCE().getMiscUtils().getPerms().playerHas(player, "guishop.sell")) {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "no-permission");
            return;
        }

        int amountRemoved = 0;
        for (int i = 0; i < player.getInventory().getSize() && amountRemoved < quantity; i++) {
            ItemStack invItem = player.getInventory().getItem(i);
            if (invItem == null || invItem.getType().isAir()) {
                continue;
            }

            if (item.isItemFromItemStack(invItem)) {
                int canTake = Math.min(invItem.getAmount(), quantity - amountRemoved);
                amountRemoved += canTake;

                if (canTake >= invItem.getAmount()) {
                    player.getInventory().setItem(i, null);
                } else {
                    invItem.setAmount(invItem.getAmount() - canTake);
                }
            }
        }

        if (amountRemoved > 0) {
            BigDecimal moneyToGive = item.calculateSellPrice(amountRemoved);
            Sell.roundAndGiveMoney(player, moneyToGive);

            if (item.hasBuyPrice() && item.shouldUseDynamicPricing()) {
                com.pablo67340.guishop.api.DynamicPriceProvider dynamicProvider =
                    GUIShop.getINSTANCE().getMiscUtils().getDYNAMICPRICING();
                if (dynamicProvider != null) {
                    dynamicProvider.sellItem(item.getItemString(), amountRemoved);
                }
            }

            StatisticsManager statsManager = StatisticsManager.getInstance();
            if (statsManager != null && statsManager.isAvailable()) {
                statsManager.recordSale(player, item.getMaterial(), amountRemoved, moneyToGive);
            }

            GUIShop.getINSTANCE().getLogUtil().transactionLog(
                "Player " + player.getName() + " sold " + amountRemoved + " " + item.getMaterial() +
                " for " + moneyToGive.toPlainString());

            if (Config.isSoundEnabled()) {
                try {
                    player.playSound(player.getLocation(), XSound.matchXSound(Config.getSound()).get().parseSound(), 1, 1);
                } catch (Exception ignored) {}
            }

            refreshGui();
        } else {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "alt-sell-not-enough", quantity);
        }
    }

    private void buy(int quantity) {
        if (!item.hasBuyPrice()) {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "cant-buy");
            return;
        }

        if (player.getInventory().firstEmpty() == -1) {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "full-inventory");
            return;
        }

        int maxStackSize = getItemMaxStackSize();
        if (quantity < 1 || quantity > maxStackSize) {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "too-high-quantity", maxStackSize);
            return;
        }

        BigDecimal priceToPay;
        Runnable dynamicPricingUpdate = null;

        com.pablo67340.guishop.api.DynamicPriceProvider dynamicProvider =
            item.shouldUseDynamicPricing() ? GUIShop.getINSTANCE().getMiscUtils().getDYNAMICPRICING() : null;

        if (dynamicProvider != null && item.hasSellPrice()) {
            String itemString = item.getItemString();
            int finalQuantity = quantity;
            dynamicPricingUpdate = () -> dynamicProvider.buyItem(itemString, finalQuantity);
            priceToPay = dynamicProvider.calculateBuyPrice(
                itemString, quantity, item.getBuyPriceAsDecimal(), item.getSellPriceAsDecimal());
        } else {
            priceToPay = item.getBuyPriceAsDecimal().multiply(BigDecimal.valueOf(quantity));
        }

        String currencyPrefix = GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-prefix");
        String currencySuffix = GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-suffix");
        String amount = currencyPrefix + priceToPay + currencySuffix;

        if (GUIShop.getINSTANCE().getMiscUtils().getECONOMY().withdrawPlayer(player, priceToPay.doubleValue()).transactionSuccess()) {
            if (Config.isSoundEnabled()) {
                try {
                    player.playSound(player.getLocation(), XSound.matchXSound(Config.getSound()).get().parseSound(), 1, 1);
                } catch (Exception ignored) {}
            }

            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "purchase", amount);

            if (dynamicPricingUpdate != null) {
                dynamicPricingUpdate.run();
            }

            ItemStack purchasedItem = item.toBuyItemStack(quantity, player, currentShop);
            HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(purchasedItem);

            if (!overflow.isEmpty()) {
                int itemsNotAdded = overflow.values().stream().mapToInt(ItemStack::getAmount).sum();
                if (itemsNotAdded > 0 && itemsNotAdded < quantity) {
                    BigDecimal refundPerItem = item.getBuyPriceAsDecimal();
                    BigDecimal refundAmount = refundPerItem.multiply(BigDecimal.valueOf(itemsNotAdded));
                    GUIShop.getINSTANCE().getMiscUtils().getECONOMY().depositPlayer(player, refundAmount.doubleValue());
                    GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "partial-purchase", quantity - itemsNotAdded);
                } else if (itemsNotAdded == quantity) {
                    GUIShop.getINSTANCE().getMiscUtils().getECONOMY().depositPlayer(player, priceToPay.doubleValue());
                    GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "full-inventory");
                    return;
                }
                for (ItemStack overflowItem : overflow.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), overflowItem);
                }
            }

            GUIShop.getINSTANCE().getLogUtil().transactionLog(
                "Player " + player.getName() + " bought item " + item.getMaterial() + " in shop " + currentShop.getShop() +
                " for " + priceToPay.toPlainString() + " money! Stacksize: " + quantity);

            StatisticsManager statsManager = StatisticsManager.getInstance();
            if (statsManager != null && statsManager.isAvailable()) {
                statsManager.recordPurchase(player, item.getMaterial(), quantity, priceToPay);
            }

            refreshGui();
        } else {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "not-enough-money", amount);
        }
    }

    private void refreshGui() {
        renderAll();
        GUI.update();
    }
}
