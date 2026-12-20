package com.p2wn.diary.listeners;

import com.p2wn.diary.DiaryPlugin;
import com.p2wn.diary.config.ConfigManager;
import com.p2wn.diary.item.DiaryItem;
import com.p2wn.diary.logic.DiaryService;
import com.p2wn.diary.logic.RestrictionService;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.BundleMeta;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DiaryProtectionTest {
    private final DiaryPlugin plugin = mock(DiaryPlugin.class);
    private final ConfigManager config = mock(ConfigManager.class);
    private final YamlConfiguration settings = new YamlConfiguration();
    private final DiaryItem items = mock(DiaryItem.class);
    private final ItemStack diary = mock(ItemStack.class);
    private final ItemStack other = mock(ItemStack.class);
    private final RestrictionService rules = new RestrictionService(config, items);

    DiaryProtectionTest() {
        when(config.cfg()).thenReturn(settings);
        when(plugin.configManager()).thenReturn(config);
        when(plugin.restrictionService()).thenReturn(rules);
        when(items.isDiary(diary)).thenReturn(true);
        when(diary.getType()).thenReturn(Material.WRITABLE_BOOK);
        when(other.getType()).thenReturn(Material.APPLE);
    }

    private ItemStack bundle(ItemStack content) {
        var stack = mock(ItemStack.class);
        var meta = mock(BundleMeta.class);
        when(stack.getType()).thenReturn(Material.RED_BUNDLE);
        when(stack.hasItemMeta()).thenReturn(true);
        when(stack.getItemMeta()).thenReturn(meta);
        when(meta.getItems()).thenReturn(List.of(content));
        return stack;
    }

    @Test void nestedDyedBundlesAreInspected() {
        assertTrue(rules.isDiaryOrNestedDiary(bundle(bundle(bundle(diary)))));
        assertFalse(rules.isDiaryOrNestedDiary(bundle(other)));
    }

    private InventoryClickEvent click(InventoryAction action, ItemStack cursor, ItemStack current, InventoryType type) {
        var event = mock(InventoryClickEvent.class);
        var view = mock(InventoryView.class);
        var top = mock(Inventory.class);
        when(event.getView()).thenReturn(view);
        when(view.getTopInventory()).thenReturn(top);
        when(event.getClickedInventory()).thenReturn(top);
        when(top.getType()).thenReturn(type);
        when(event.getCursor()).thenReturn(cursor);
        when(event.getCurrentItem()).thenReturn(current);
        when(event.getAction()).thenReturn(action);
        new BundleGuardListener(plugin).onInventoryClick(event);
        return event;
    }

    @Test void bothBundleInsertionDirectionsAreProtected() {
        verify(click(InventoryAction.PICKUP_ALL_INTO_BUNDLE, bundle(other), diary, InventoryType.CHEST)).setCancelled(true);
        verify(click(InventoryAction.PLACE_SOME_INTO_BUNDLE, diary, bundle(other), InventoryType.CHEST)).setCancelled(true);
        verify(click(InventoryAction.PLACE_ALL_INTO_BUNDLE, other, bundle(other), InventoryType.CHEST), never()).setCancelled(true);
    }

    @Test void unloadingCannotBypassIndependentContainerRules() {
        settings.set("restrictions.bundles", false);
        settings.set("restrictions.shulkers", true);
        for (var type : List.of(InventoryType.ENDER_CHEST, InventoryType.SHULKER_BOX)) {
            verify(click(InventoryAction.PLACE_FROM_BUNDLE, bundle(diary), null, type)).setCancelled(true);
            verify(click(InventoryAction.PLACE_ALL_INTO_BUNDLE, diary, bundle(other), type)).setCancelled(true);
        }
        verify(click(InventoryAction.PLACE_FROM_BUNDLE, bundle(diary), null, InventoryType.CHEST), never()).setCancelled(true);
    }

    private PlayerDeathEvent death(EntityDamageEvent.DamageCause cause, boolean keep) {
        var player = mock(Player.class);
        var service = mock(DiaryService.class);
        when(plugin.diaryService()).thenReturn(service);
        when(service.isDiary(diary)).thenReturn(true);
        when(diary.clone()).thenReturn(diary);
        var event = mock(PlayerDeathEvent.class);
        var damage = mock(EntityDamageEvent.class);
        when(damage.getCause()).thenReturn(cause);
        when(player.getLastDamageCause()).thenReturn(damage);
        when(event.getEntity()).thenReturn(player);
        when(event.getKeepInventory()).thenReturn(keep);
        when(event.getDrops()).thenReturn(new ArrayList<>(List.of(other, diary)));
        when(event.getItemsToKeep()).thenReturn(new ArrayList<>());
        new DropTrackListener(plugin).onDeath(event);
        return event;
    }

    @Test void voidKeepsOnlyDiaryWithoutGroundDrop() {
        var event = death(EntityDamageEvent.DamageCause.VOID, false);
        assertEquals(List.of(other), event.getDrops());
        assertEquals(List.of(diary), event.getItemsToKeep());
    }

    @Test void normalDropsAndKeepInventoryStayIndependent() {
        assertTrue(death(EntityDamageEvent.DamageCause.FALL, false).getItemsToKeep().isEmpty());
        assertTrue(death(EntityDamageEvent.DamageCause.VOID, true).getItemsToKeep().isEmpty());
        settings.set("void.return-to-dropper", false);
        assertTrue(death(EntityDamageEvent.DamageCause.VOID, false).getItemsToKeep().isEmpty());
    }
}
