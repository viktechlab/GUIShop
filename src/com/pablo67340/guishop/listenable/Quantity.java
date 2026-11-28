package com.pablo67340.guishop.listenable;

import com.cryptomorin.xseries.XEnchantment;
import com.cryptomorin.xseries.XMaterial;
import com.cryptomorin.xseries.XSound;
import com.pablo67340.guishop.GUIShop;
import com.pablo67340.guishop.config.Config;
import com.pablo67340.guishop.definition.Item;
import com.pablo67340.guishop.definition.PotionInfo;
import com.pablo67340.guishop.gui.SimpleGui;
import com.pablo67340.guishop.statistics.StatisticsManager;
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
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.math.BigDecimal;
import java.util.*;

class Quantity {

    private final Item item;
    private SimpleGui GUI;
    private final Shop currentShop;

    @Getter
    private final Player player;

    private boolean clickedBack = false;
    private final int returnPage;

    private int currentQuantity = 1;
    private int maxQuantity = 64;

    Quantity(Item item, Shop shop, Player input) {
        this.item = item;
        this.currentShop = shop;
        this.player = input;
        this.returnPage = shop.getCurrentPage();

        try {
            Optional<XMaterial> mat = XMaterial.matchXMaterial(item.getMaterial());
            if (mat.isPresent() && mat.get().parseMaterial() != null) {
                this.maxQuantity = Math.max(1, mat.get().parseMaterial().getMaxStackSize());
            }
        } catch (Exception ignored) {
            this.maxQuantity = 64;
        }

        if (item.getQuantityValue() != null && item.getQuantityValue().getQuantity() > 0) {
            this.currentQuantity = Math.max(1, Math.min(item.getQuantityValue().getQuantity(), this.maxQuantity));
        }
    }

    void open() {
        GUI.setCloseHandler(this::onClose);
        GUI.setTopClickHandler(this::onQuantityClick);
        GUI.setBottomClickHandler(event -> event.setCancelled(true));
        GUI.show(player);
    }

    public Quantity loadInventory() {
        GUI = new SimpleGui(5, Config.getTitlesConfig().getQtyTitle());
        renderButtons();
        return this;
    }

    private void renderButtons() {
        currentQuantity = Math.max(1, Math.min(currentQuantity, maxQuantity));

        // Clear adjustment slots before re-rendering conditional buttons
        for (int s : new int[]{19, 20, 21, 23, 24, 25}) {
            GUI.setItem(s, new ItemStack(Material.AIR));
        }

        // Center item (click to confirm & buy)
        GUI.setItem(22, buildPreviewItem());

        boolean fixedQty = item.getQuantityValue() != null && item.getQuantityValue().getQuantity() > -1;
        boolean isStackable = maxQuantity > 1 && !fixedQty;

        if (isStackable) {
            // Left side: decrease buttons (only shown when valid so quantity can never drop below 1)
            if (currentQuantity > 1) {
                GUI.setItem(19, createAdjustButton(XMaterial.RED_STAINED_GLASS_PANE, "&c&lSet 1", "&7Reset quantity to &f1"));
                GUI.setItem(21, createAdjustButton(XMaterial.RED_STAINED_GLASS_PANE, "&c&l-1", "&7Decrease quantity by &f1"));
            }
            if (currentQuantity > 10) {
                GUI.setItem(20, createAdjustButton(XMaterial.RED_STAINED_GLASS_PANE, "&c&l-10", "&7Decrease quantity by &f10"));
            }

            // Right side: increase buttons (+1, +10, +64)
            if (currentQuantity < maxQuantity) {
                GUI.setItem(23, createAdjustButton(XMaterial.LIME_STAINED_GLASS_PANE, "&a&l+1", "&7Add &f1 &7to quantity"));
                GUI.setItem(24, createAdjustButton(XMaterial.LIME_STAINED_GLASS_PANE, "&a&l+10", "&7Add &f10 &7to quantity"));
                GUI.setItem(25, createAdjustButton(XMaterial.LIME_STAINED_GLASS_PANE, "&a&l+" + maxQuantity, "&7Add &f" + maxQuantity + " &7(max stack)"));
            }
        }

        // Back button
        GUI.setItem(44, createBackButton());
    }

    private ItemStack createAdjustButton(XMaterial material, String name, String loreLine) {
        ItemStack button = material.parseItem();
        ItemMeta meta = button.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.setLore(Collections.singletonList(ChatColor.translateAlternateColorCodes('&', loreLine)));
        meta.getPersistentDataContainer().set(PDCUtil.KEY_GUI_ELEMENT, PersistentDataType.STRING, "true");
        button.setItemMeta(meta);
        return button;
    }

    private ItemStack buildPreviewItem() {
        ItemStack itemStack = XMaterial.matchXMaterial(item.getMaterial()).get().parseItem();

        if (item.hasPotion()) {
            PotionInfo pi = item.getPotionInfo();
            if (pi.getSplash()) {
                itemStack = new ItemStack(Material.SPLASH_POTION);
            }
            PotionMeta pm = (PotionMeta) itemStack.getItemMeta();
            try {
                pm.addCustomEffect(new PotionEffect(PotionEffectType.getByName(pi.getType()), pi.getUpgraded() ? 2 : 1, pi.getExtended() ? 1 : 0), pi.getSplash());
            } catch (IllegalArgumentException ex) {
                if (ex.getMessage().contains("upgradable")) {
                    pi.setUpgraded(false);
                    pm.addCustomEffect(new PotionEffect(PotionEffectType.getByName(pi.getType()), 1, pi.getExtended() ? 1 : 0), pi.getSplash());
                } else if (ex.getMessage().contains("extended")) {
                    pi.setExtended(false);
                    pm.addCustomEffect(new PotionEffect(PotionEffectType.getByName(pi.getType()), pi.getUpgraded() ? 2 : 1, 0), pi.getSplash());
                }
            }
            itemStack.setItemMeta(pm);
        }

        itemStack.setAmount(currentQuantity);
        ItemMeta itemMeta = itemStack.getItemMeta();
        List<String> lore = new ArrayList<>();

        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Quantity: &e" + currentQuantity));
        lore.add(item.getBuyLore(currentQuantity));
        lore.add(item.getSellLore(currentQuantity));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&a&lClick item to confirm purchase!"));

        if (item.hasShopLore()) {
            item.getShopLore().forEach(str -> lore.add(ChatColor.translateAlternateColorCodes('&', str)));
        }

        itemMeta.setLore(lore);

        if (item.hasShopName()) {
            itemMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', item.getShopName()));
        } else if (Item.isSpawnerItem(itemStack)) {
            String mobName = item.getMobType().toLowerCase();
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
                    meta.addStoredEnchant(XEnchantment.matchXEnchantment(enchantment).get().getEnchant(), Integer.parseInt(level), true);
                }
                itemStack.setItemMeta(meta);
            } else {
                for (String enc : item.getEnchantments()) {
                    String enchantment = StringUtil.substringBefore(enc, ":");
                    String level = StringUtil.substringAfter(enc, ":");
                    itemMeta.addEnchant(XEnchantment.matchXEnchantment(enchantment).get().getEnchant(), Integer.parseInt(level), true);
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

    private ItemStack createBackButton() {
        ItemStack backButton = XMaterial.RED_STAINED_GLASS_PANE.parseItem();
        ItemMeta meta = backButton.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lBack"));
        meta.setLore(Collections.singletonList(ChatColor.translateAlternateColorCodes('&', "&7Return to shop")));
        meta.getPersistentDataContainer().set(PDCUtil.KEY_GUI_ELEMENT, PersistentDataType.STRING, "true");
        backButton.setItemMeta(meta);
        return backButton;
    }
    private void onQuantityClick(InventoryClickEvent e) {
        e.setCancelled(true);

        if (e.getClick() == ClickType.valueOf("SWAP_OFFHAND")) {
            return;
        }

        if (e.getClickedInventory() == null || e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) {
            return;
        }

        int slot = e.getSlot();

        if (slot == 44) {
            clickedBack = true;
            currentShop.refreshDynamicPrices();
            currentShop.openAtPage(player, returnPage);
            return;
        }

        boolean fixedQty = item.getQuantityValue() != null && item.getQuantityValue().getQuantity() > -1;
        boolean isStackable = maxQuantity > 1 && !fixedQty;

        if (isStackable) {
            switch (slot) {
                case 19:
                    if (currentQuantity > 1) {
                        currentQuantity = 1;
                        renderButtons();
                        GUI.update();
                    }
                    return;
                case 20:
                    if (currentQuantity > 10) {
                        currentQuantity = Math.max(1, currentQuantity - 10);
                        renderButtons();
                        GUI.update();
                    }
                    return;
                case 21:
                    if (currentQuantity > 1) {
                        currentQuantity = Math.max(1, currentQuantity - 1);
                        renderButtons();
                        GUI.update();
                    }
                    return;
                case 23:
                    if (currentQuantity < maxQuantity) {
                        currentQuantity = Math.min(maxQuantity, currentQuantity + 1);
                        renderButtons();
                        GUI.update();
                    }
                    return;
                case 24:
                    if (currentQuantity < maxQuantity) {
                        currentQuantity = Math.min(maxQuantity, currentQuantity + 10);
                        renderButtons();
                        GUI.update();
                    }
                    return;
                case 25:
                    if (currentQuantity < maxQuantity) {
                        currentQuantity = Math.min(maxQuantity, currentQuantity + maxQuantity);
                        renderButtons();
                        GUI.update();
                    }
                    return;
                default:
                    break;
            }
        }

        // Clicking the center preview item confirms and purchases the selected quantity
        if (slot == 22) {
            if (player.getInventory().firstEmpty() == -1) {
                GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "full-inventory");
                return;
            }
            int safeQuantity = Math.max(1, Math.min(currentQuantity, maxQuantity));
            buy(item, safeQuantity);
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

    public void buy(Item item, int quantity) {
        if (!item.hasBuyPrice()) {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "cant-buy");
            return;
        }

        if (player.getInventory().firstEmpty() == -1) {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "full-inventory");
            return;
        }

        if (quantity <= 0) {
            quantity = 1;
        }

        boolean tooHighQuantity = false;
        int maxStackSize = 64;

        try {
            Optional<XMaterial> material = XMaterial.matchXMaterial(item.getMaterial());
            if (material.isPresent() && material.get().parseMaterial().getMaxStackSize() < quantity) {
                tooHighQuantity = true;
                maxStackSize = material.get().parseMaterial().getMaxStackSize();
            }
        } catch (NoSuchElementException | NullPointerException ignored) {
        }

        if (tooHighQuantity) {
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
            priceToPay = dynamicProvider.calculateBuyPrice(itemString, quantity, item.getBuyPriceAsDecimal(), item.getSellPriceAsDecimal());
        } else {
            priceToPay = item.getBuyPriceAsDecimal().multiply(BigDecimal.valueOf(quantity));
        }

        String currencyPrefix = GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-prefix");
        String currencySuffix = GUIShop.getINSTANCE().getConfigManager().getMessageSystem().translate("messages.currency-suffix");
        String amount = currencyPrefix + priceToPay + currencySuffix;

        if (GUIShop.getINSTANCE().getMiscUtils().getECONOMY().withdrawPlayer(player, priceToPay.doubleValue()).transactionSuccess()) {
            if (Config.isSoundEnabled()) {
                player.playSound(player.getLocation(), XSound.matchXSound(Config.getSound()).get().parseSound(), 1, 1);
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
                    "Player " + player.getName() + " bought item " + item.getMaterial() + " in shop " + currentShop.getShop() + " for " + priceToPay.toPlainString() + " money! Stacksize: " + quantity);

            StatisticsManager statsManager = StatisticsManager.getInstance();
            if (statsManager != null && statsManager.isAvailable()) {
                statsManager.recordPurchase(player, item.getMaterial(), quantity, priceToPay);
            }
        } else {
            GUIShop.getINSTANCE().getMiscUtils().sendPrefix(player, "not-enough-money", amount);
        }
    }
}
