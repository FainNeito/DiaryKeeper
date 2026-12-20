package com.p2wn.diary.listeners;

import com.p2wn.diary.DiaryPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import com.p2wn.diary.logic.RestrictionService;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

public final class BundleGuardListener implements Listener {

    private final DiaryPlugin plugin;

    public BundleGuardListener(DiaryPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        RestrictionService rules = plugin.restrictionService();
        ItemStack cursor = event.getCursor();
        ItemStack current = event.getCurrentItem();
        boolean block = switch (event.getAction()) {
            case PICKUP_ALL_INTO_BUNDLE, PICKUP_SOME_INTO_BUNDLE ->
                    rules.isBundleRestrictionEnabled() && rules.isDiaryOrNestedDiary(current);
            case PLACE_ALL_INTO_BUNDLE, PLACE_SOME_INTO_BUNDLE ->
                    (rules.isBundleRestrictionEnabled() || restrictedSlot(event, rules))
                            && rules.isDiaryOrNestedDiary(cursor);
            case PLACE_FROM_BUNDLE -> restrictedSlot(event, rules) && rules.isDiaryOrNestedDiary(cursor);
            case SWAP_WITH_CURSOR, PLACE_ALL, PLACE_ONE, PLACE_SOME ->
                    (RestrictionService.isBundle(current) && rules.isDiaryOrNestedDiary(cursor)
                            && (rules.isBundleRestrictionEnabled() || restrictedSlot(event, rules)))
                    || (RestrictionService.isBundle(cursor) && rules.isDiaryOrNestedDiary(current)
                            && rules.isBundleRestrictionEnabled());
            default -> false;
        };
        if (block) event.setCancelled(true);
    }

    private boolean restrictedSlot(InventoryClickEvent event, RestrictionService rules) {
        var view = event.getView();
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(view.getTopInventory())) {
            return false;
        }
        return rules.isRestrictedTopContainer(view)
                || (rules.isEnderChestRestrictionEnabled() && rules.isEnderChestTop(view))
                || (rules.isShulkerRestrictionEnabled() && rules.isShulkerTop(view))
                || rules.isLumaGuildVaultTop(view);
    }
}
